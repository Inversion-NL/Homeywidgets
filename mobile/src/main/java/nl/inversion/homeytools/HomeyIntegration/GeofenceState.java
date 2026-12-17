package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Mutable transaction state, loaded and saved under a short storage lock by its caller. */
final class GeofenceState {
    static final long REFRESH_MS = 15 * 60_000L;
    static final long FRESH_MS = 60 * 60_000L;
    private static final long MAX_INTEGER = 9_007_199_254_740_991L;
    private final JsonObject data;
    private static final String UNKNOWN = "unknown";

    /** Uses one dedicated geofence record. The caller owns persistence and synchronization. */
    GeofenceState(JsonObject data) { this.data = data; }

    /** Local generation plus the exact server routing tuple. */
    static final class Generation {
        final String device, installation, epoch;
        final long version;

        /** Identifiers are from the currently confirmed binding. Epoch is local only. */
        Generation(String device, String installation, long version, String epoch) {
            this.device = device;
            this.installation = installation;
            this.version = version;
            this.epoch = epoch;
        }

        /** Stable storage namespace, never included on the wire. */
        String identity() { return device + "/" + installation + "/" + version + "/" + epoch; }
    }

    /** The local metadata used to detect revisions, including geometry changes. */
    static final class Fence {
        final String id, name, geometry;
        final boolean enabled;

        /** Geometry is used only for local equality checks. */
        Fence(String id, String name, boolean enabled, String geometry) {
            this.id = id;
            this.name = name;
            this.enabled = enabled;
            this.geometry = geometry;
        }
    }

    /** Immutable delivery snapshot. Retries reuse body bytes; generation is local only. */
    static final class Attempt {
        final String generation, body, fence, messageId;
        final long revision, sequence, expiresAt;
        int failures;

        /** Captures the persisted wire document and its compare-and-swap identity. */
        Attempt(String generation, JsonObject request) {
            this.generation = generation;
            body = request.toString();
            fence = string(request, "geofenceId");
            messageId = string(request, "messageId");
            revision = number(request, "revision");
            sequence = number(request, "sequence");
            expiresAt = event() ? number(request, "expiresAt") : Long.MAX_VALUE;
        }

        /** Returns whether the request can represent a Flow-triggering transition. */
        boolean event() { return !fence.isEmpty(); }
    }

    /** Detects loss of initialized counters while allowing an explicitly replaced generation. */
    static boolean historyMissing(String active, String initialized, String saved) {
        return active.equals(initialized) && !active.equals(saved);
    }

    /** Returns the record to save atomically. */
    JsonObject json() { return data; }

    /**
     * Reconciles the desired catalog. Turning sharing off replaces any pending non-empty sync
     * with a higher-revision empty one, even if the earlier request has not been acknowledged.
     */
    void configure(Generation generation, boolean sharing, List<Fence> desired, String monitor, long now) {
        if (!generation.identity().equals(string(data, "generation"))) {
            data.entrySet().clear();
            data.addProperty("generation", generation.identity());
            JsonObject tuple = new JsonObject();
            tuple.addProperty("protocolVersion", 1);
            tuple.addProperty("deviceId", generation.device);
            tuple.addProperty("installationId", generation.installation);
            tuple.addProperty("bindingVersion", generation.version);
            data.add("tuple", tuple);
        }
        JsonObject old = object(data, "fences");
        JsonObject updated = new JsonObject();
        String session = monitor == null ? "" : monitor;
        boolean sameMonitor = Objects.equals(session, string(data, "monitor"));
        boolean wasSharing = flag(data, "sharing");
        if (sharing && flag(data, "revoking")) return;
        for (Fence fence : desired) {
            JsonObject before = object(old, fence.id);
            JsonObject entry = new JsonObject();
            entry.addProperty("name", fence.name);
            entry.addProperty("geometry", fence.geometry);
            entry.addProperty("enabled", fence.enabled);
            JsonObject report = object(before, "report");
            if (report.size() == 0) report = report(UNKNOWN, 1, now);
            else if (!sameMonitor || !fence.geometry.equals(string(before, "geometry"))
                    || fence.enabled != flag(before, "enabled") || sharing != wasSharing) {
                report = report(UNKNOWN, increment(number(report, "sequence")), now);
            }
            entry.add("report", report);
            if (fence.geometry.equals(string(before, "geometry"))
                    && fence.enabled == flag(before, "enabled")) {
                JsonObject history = object(before, "diagnostics");
                if (!sameMonitor) history.remove("unknownReason");
                entry.add("diagnostics", history);
            }
            updated.add(fence.id, entry);
        }
        boolean changed = sharing != wasSharing || !metadata(old).equals(metadata(updated));
        data.add("fences", updated);
        data.addProperty("monitor", session);
        data.addProperty("sharing", sharing);
        if (changed && (sharing || wasSharing)) {
            data.addProperty("revision", increment(number(data, "revision")));
            if (!sharing) data.addProperty("revoking", true);
            data.remove("events");
            data.remove("sync");
            data.addProperty("dirty", true);
            data.remove("error");
        } else if (!sameMonitor && sharing) {
            data.remove("events");
            markSilent();
        }
    }

    /** Keeps local geometry in the comparison and excludes volatile reports. */
    private static JsonObject metadata(JsonObject fences) {
        JsonObject metadata = fences.deepCopy();
        for (Map.Entry<String, JsonElement> fence : metadata.entrySet()) {
            fence.getValue().getAsJsonObject().remove("report");
            fence.getValue().getAsJsonObject().remove("diagnostics");
        }
        return metadata;
    }

    /** Records a callback. First observations after discontinuity update only the silent baseline. */
    void observe(String id, String presence, long now, long ttl) {
        JsonObject fence = object(object(data, "fences"), id);
        if (!flag(data, "sharing") || !flag(fence, "enabled") || string(data, "monitor").isEmpty()
                || !("inside".equals(presence) || "outside".equals(presence))) return;
        JsonObject diagnostics = diagnostics(fence);
        diagnostics.addProperty("callbackAt", now);
        diagnostics.addProperty("observed", presence);
        diagnostics.remove("unknownReason");
        JsonObject previous = object(fence, "report");
        if (presence.equals(string(previous, "state"))) return;
        long sequence = increment(number(previous, "sequence"));
        fence.add("report", report(presence, sequence, now));
        if (UNKNOWN.equals(string(previous, "state")) || flag(data, "paused")) {
            markSilent();
            return;
        }
        JsonObject events = events();
        JsonObject prior = object(object(events, id), "prior");
        JsonObject request = envelope();
        request.addProperty("geofenceId", id);
        request.addProperty("sequence", sequence);
        request.addProperty("transition", "inside".equals(presence) ? "enter" : "exit");
        request.addProperty("occurredAt", now);
        request.addProperty("expiresAt", now + Math.max(60_000, Math.min(3_600_000, ttl)));
        JsonObject slot = slot(request);
        slot.add("prior", prior.size() == 0 ? previous : prior);
        events.add(id, slot);
    }

    /** Reads only fresh reports from the current monitoring generation. */
    java.util.Map<String, String> knownPresence(String monitor, long now) {
        java.util.Map<String, String> result = new java.util.HashMap<>();
        if (monitor == null || monitor.isEmpty() || !monitor.equals(string(data, "monitor"))
                || !flag(data, "sharing") || flag(data, "revoking")) return result;
        for (java.util.Map.Entry<String, JsonElement> entry : object(data, "fences").entrySet()) {
            JsonObject fence = entry.getValue().getAsJsonObject();
            if (!flag(fence, "enabled")) continue;
            JsonObject report = object(fence, "report");
            long reportedAt = number(report, "reportedAt");
            String state = string(report, "state");
            if (reportedAt > 0 && reportedAt <= now + 30_000 && now - reportedAt < FRESH_MS
                    && ("inside".equals(state) || "outside".equals(state))) {
                result.put(entry.getKey(), state);
            }
        }
        return result;
    }

    /** Records a worker run, deferring while the new platform registration is still pending. */
    void periodicRefresh(String token, boolean ready, long now) {
        data.addProperty("lastRefresh", now);
        String monitor = token == null ? "" : token;
        if (!monitor.equals(string(data, "monitor")) || (token != null && !ready)) return;
        refresh(ready, now);
    }

    /** Updates report time only with trusted recent monitoring, or invalidates to unknown. */
    void refresh(boolean trusted, long now) {
        if (!flag(data, "sharing")) return;
        for (Map.Entry<String, JsonElement> item : object(data, "fences").entrySet()) {
            JsonObject fence = item.getValue().getAsJsonObject();
            JsonObject prior = object(fence, "report");
            if (!flag(fence, "enabled") || UNKNOWN.equals(string(prior, "state"))) continue;
            if (!trusted || now - number(prior, "reportedAt") >= FRESH_MS
                    || number(prior, "reportedAt") > now + 30_000) {
                object(data, "events").remove(item.getKey());
                fence.add("report", report(UNKNOWN, increment(number(prior, "sequence")), now));
                diagnostics(fence).addProperty("unknownReason", trusted ? "stale" : "inactive");
                markSilent();
            } else if (now - number(prior, "reportedAt") >= REFRESH_MS) {
                fence.add("report", report(string(prior, "state"), number(prior, "sequence"), now));
                markSilent();
            }
        }
    }

    /** Selects a due request after pruning expiry. The caller persists before any HTTP. */
    Attempt next(long now) {
        prune(now);
        if (flag(data, "paused") || now < number(data, "rateUntil")) return null;
        long revision = number(data, "revision");
        if (revision == 0) return null;
        boolean catalogRequired = number(data, "ackedRevision") != revision || flag(data, "configRequired");
        if (catalogRequired) return due(sync(), now);
        for (Map.Entry<String, JsonElement> item : object(data, "events").entrySet()) {
            Attempt candidate = due(item.getValue().getAsJsonObject(), now);
            if (candidate != null) return candidate;
        }
        return due(sync(), now);
    }

    /** Checks whether the same request is still current immediately before contacting Homey. */
    boolean current(Attempt attempt, long now) {
        return matching(attempt).size() != 0 && !flag(data, "paused")
                && now >= number(data, "rateUntil") && now < attempt.expiresAt;
    }

    /** Reserves a send durably so process death cannot reset the retry budget. */
    boolean reserve(Attempt attempt, long now) {
        if (!current(attempt, now)) return false;
        JsonObject slot = matching(attempt);
        if (now < number(slot, "notBefore")) return false;
        long starts = attempt.failures + 1L;
        slot.addProperty("failures", starts);
        long heldUntil = until(now, 15_000L + (1_000L << attempt.failures));
        if (starts == 4) heldUntil = attempt.event() ? attempt.expiresAt : until(now, REFRESH_MS);
        slot.addProperty("notBefore", heldUntil);
        recordDelivery(attempt, now, false);
        return true;
    }

    /** Applies a receipt only to the same generation, revision, message and sequence. */
    void complete(Attempt attempt, GeofenceDelivery.Outcome outcome, long now, long delay) {
        if (!attempt.generation.equals(string(data, "generation"))) return;
        if (outcome == GeofenceDelivery.Outcome.RATE_LIMIT) {
            data.addProperty("rateUntil", Math.max(number(data, "rateUntil"), until(now, delay)));
        }
        if (outcome == GeofenceDelivery.Outcome.AUTH || outcome == GeofenceDelivery.Outcome.BINDING) {
            data.addProperty("paused", true);
            data.addProperty("error", outcome.name());
            data.remove("events");
            if (flag(data, "sharing")) markSilent();
            return;
        }
        JsonObject current = matching(attempt);
        if (current.size() == 0) return;
        switch (outcome) {
            case ACK:
                recordDelivery(attempt, now, true);
                remove(attempt);
                if (!attempt.event()) {
                    data.addProperty("ackedRevision", attempt.revision);
                    data.remove("configRequired");
                    data.remove("revoking");
                }
                data.remove("error");
                break;
            case CONFIG_REQUIRED:
                if (!attempt.event() || number(current, "resync") != 0 || attempt.failures >= 3) {
                    reject(attempt, current);
                    break;
                }
                current.addProperty("resync", 1);
                current.addProperty("notBefore", now);
                data.addProperty("configRequired", true);
                markSilent();
                break;
            case RATE_LIMIT:
                defer(attempt, current, now, delay);
                break;
            case RETRY:
                defer(attempt, current, now, delay);
                break;
            case EXPIRED:
                remove(attempt);
                if (attempt.event()) markSilent();
                break;
            default:
                reject(attempt, current);
        }
    }

    /** Exposes only a fence's bounded diagnostic snapshot, separate from the wire payload. */
    JsonObject diagnosticSnapshot(String id) {
        return object(object(object(data, "fences"), id), "diagnostics").deepCopy();
    }

    /** Returns the current desired REST report for a fence, whether delivered or not. */
    JsonObject desiredReport(String id) {
        return object(object(object(data, "fences"), id), "report").deepCopy();
    }

    long lastRefresh() { return number(data, "lastRefresh"); }

    /** Separates this fence's state confirmation from work pending for other fences. */
    String fenceSyncStatus(String id, long now) {
        if (data.has("error")) return "error";
        if (!flag(data, "sharing")) return "off";
        if (flag(data, "dirty") || data.has("sync") || object(data, "events").has(id)
                || number(data, "ackedRevision") != number(data, "revision")) return "pending";
        JsonObject desired = desiredReport(id);
        if (UNKNOWN.equals(string(desired, "state")) || now - number(desired, "reportedAt") >= FRESH_MS
                || number(desired, "reportedAt") > now + 30_000) return "unknown";
        if (!desired.equals(object(diagnosticSnapshot(id), "confirmed"))) return "unconfirmed";
        return "synced";
    }

    /** Clears diagnostic history on credential changes, preserving the existing outbox semantics. */
    void clearDiagnostics() {
        data.remove("lastRefresh");
        for (Map.Entry<String, JsonElement> fence : object(data, "fences").entrySet()) {
            fence.getValue().getAsJsonObject().remove("diagnostics");
        }
    }

    private static JsonObject diagnostics(JsonObject fence) {
        JsonObject value = object(fence, "diagnostics");
        fence.add("diagnostics", value);
        return value;
    }

    /** Records what was actually in the reserved request or validated receipt. */
    private void recordDelivery(Attempt attempt, long now, boolean acknowledged) {
        JsonObject wire = com.google.gson.JsonParser.parseString(attempt.body).getAsJsonObject();
        if (attempt.event()) {
            String state = "enter".equals(string(wire, "transition")) ? "inside" : "outside";
            recordReport(attempt.fence, report(state, attempt.sequence, number(wire, "occurredAt")),
                    now, acknowledged);
        } else {
            for (JsonElement entry : wire.getAsJsonArray("geofences")) {
                JsonObject item = entry.getAsJsonObject();
                recordReport(string(item, "id"), report(string(item, "state"), number(item, "sequence"),
                        number(item, "reportedAt")), now, acknowledged);
            }
        }
    }

    private void recordReport(String id, JsonObject report, long now, boolean acknowledged) {
        JsonObject fence = object(object(data, "fences"), id);
        if (fence.size() == 0) return;
        JsonObject diagnostics = diagnostics(fence);
        if (acknowledged) {
            JsonObject previous = object(diagnostics, "confirmed");
            long sequence = number(report, "sequence");
            if (sequence < number(previous, "sequence") || (sequence == number(previous, "sequence")
                    && number(report, "reportedAt") < number(previous, "reportedAt"))) return;
            diagnostics.add("confirmed", report);
            diagnostics.addProperty("confirmedAt", now);
        } else {
            diagnostics.add("attempted", report);
            diagnostics.addProperty("attemptedAt", now);
        }
    }

    /** A validated key repair resumes catalog delivery using a silent state reconciliation. */
    void repaired() {
        data.remove("paused");
        data.remove("events");
        data.remove("error");
        if (flag(data, "sharing")) markSilent();
    }

    /** Returns a safe status token without exposing catalog or credentials. */
    String status(long now) {
        if (data.has("error")) return "error";
        if (flag(data, "dirty") || data.has("sync") || object(data, "events").size() > 0) return "pending";
        if (!flag(data, "sharing")) return "off";
        for (Map.Entry<String, JsonElement> item : object(data, "fences").entrySet()) {
            JsonObject fence = item.getValue().getAsJsonObject();
            JsonObject report = object(fence, "report");
            if (flag(fence, "enabled") && (UNKNOWN.equals(string(report, "state"))
                    || now - number(report, "reportedAt") >= FRESH_MS)) return "unknown";
        }
        return "synced";
    }

    /** Earliest retry or event-pruning time, in epoch milliseconds, or zero when idle. */
    long wakeAt(long now) {
        long wake = Long.MAX_VALUE;
        long rate = number(data, "rateUntil");
        JsonObject sync = object(data, "sync");
        if (!flag(data, "paused") && flag(data, "dirty") && rate > now) wake = rate;
        if (!flag(data, "paused") && sync.size() != 0 && !flag(sync, "terminal")) {
            wake = Math.max(rate, number(sync, "notBefore"));
        }
        boolean catalogRequired = number(data, "ackedRevision") != number(data, "revision")
                || flag(data, "configRequired");
        for (Map.Entry<String, JsonElement> event : object(data, "events").entrySet()) {
            JsonObject slot = event.getValue().getAsJsonObject();
            long expiry = number(object(slot, "request"), "expiresAt");
            wake = Math.min(wake, expiry);
            if (!catalogRequired && !flag(data, "paused")) {
                wake = Math.min(wake, Math.max(rate, number(slot, "notBefore")));
            }
        }
        return wake == Long.MAX_VALUE ? 0 : Math.max(now, wake);
    }

    /** Expired events become a silent reconciliation and are never assigned a new ID. */
    private void prune(long now) {
        JsonObject events = object(data, "events");
        List<String> expired = new ArrayList<>();
        events.entrySet().forEach(item -> {
            if (now >= number(object(item.getValue().getAsJsonObject(), "request"), "expiresAt")) {
                expired.add(item.getKey());
            }
        });
        for (String id : expired) events.remove(id);
        if (!expired.isEmpty()) markSilent();
    }

    /** Defers the exact body. A catalog gets another bounded batch after a cooldown. */
    private void defer(Attempt attempt, JsonObject slot, long now, long delay) {
        long failures = attempt.failures + 1L;
        if (attempt.event() && (failures >= 4 || until(now, delay) >= attempt.expiresAt)) {
            remove(attempt);
            markSilent();
            return;
        }
        slot.addProperty("failures", failures >= 4 ? 0 : failures);
        slot.addProperty("notBefore", until(now, failures >= 4 ? Math.max(delay, REFRESH_MS) : delay));
    }

    /** Retains terminal catalog failure for UI and drops a rejected event without replay. */
    private void reject(Attempt attempt, JsonObject slot) {
        if (attempt.event()) remove(attempt);
        else slot.addProperty("terminal", true);
        data.addProperty("error", "rejected");
    }

    /** Resolves the exact persisted request slot or an empty object for a superseded attempt. */
    private JsonObject matching(Attempt attempt) {
        if (!attempt.generation.equals(string(data, "generation"))
                || attempt.revision != number(data, "revision")) return new JsonObject();
        JsonObject slot = attempt.event() ? object(object(data, "events"), attempt.fence) : object(data, "sync");
        JsonObject wire = object(slot, "request");
        return attempt.messageId.equals(string(wire, "messageId")) && attempt.sequence == number(wire, "sequence")
                ? slot : new JsonObject();
    }

    /** Removes only a previously matched request. */
    private void remove(Attempt attempt) {
        if (attempt.event()) object(data, "events").remove(attempt.fence);
        else data.remove("sync");
    }

    /** Queues new silent state and supersedes any obsolete sync at the same revision. */
    private void markSilent() {
        data.remove("sync");
        data.addProperty("dirty", true);
    }

    /** Materializes the latest catalog once, preserving pre-event states for queued transitions. */
    private JsonObject sync() {
        if (!data.has("sync") && flag(data, "dirty")) {
            JsonArray catalog = new JsonArray();
            if (flag(data, "sharing")) {
                object(data, "fences").entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(item -> {
                    JsonObject fence = item.getValue().getAsJsonObject();
                    JsonObject entry = object(object(object(data, "events"), item.getKey()), "prior");
                    entry = (entry.size() == 0 ? object(fence, "report") : entry).deepCopy();
                    entry.addProperty("id", item.getKey());
                    entry.addProperty("name", string(fence, "name"));
                    entry.addProperty("enabled", flag(fence, "enabled"));
                    catalog.add(entry);
                });
            }
            JsonObject request = envelope();
            request.add("geofences", catalog);
            JsonObject queued = slot(request);
            if (catalog.size() > 100 || request.toString().getBytes(StandardCharsets.UTF_8).length > 65_536
                    || !validCatalog(catalog)) {
                queued.addProperty("terminal", true);
                data.addProperty("error", "limit");
            }
            data.add("sync", queued);
            data.remove("dirty");
        }
        return object(data, "sync");
    }

    /** Applies Homey's identifier and name bounds locally without logging rejected names. */
    private static boolean validCatalog(JsonArray catalog) {
        for (JsonElement element : catalog) {
            JsonObject entry = element.getAsJsonObject();
            String id = string(entry, "id");
            String name = string(entry, "name");
            if (!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
                    || name.isEmpty() || name.codePointCount(0, name.length()) > 100
                    || name.codePoints().anyMatch(Character::isISOControl)) return false;
        }
        return true;
    }

    /** Returns a due attempt without retaining a reference to mutable transaction data. */
    private Attempt due(JsonObject slot, long now) {
        if (slot.size() == 0 || flag(slot, "terminal") || now < number(slot, "notBefore")) return null;
        Attempt attempt = new Attempt(string(data, "generation"), object(slot, "request"));
        long failures = number(slot, "failures");
        attempt.failures = failures >= 4 ? 0 : (int) failures;
        return attempt;
    }

    /** Builds a new wire envelope from the binding and current revision. */
    private JsonObject envelope() {
        JsonObject result = object(data, "tuple").deepCopy();
        result.addProperty("revision", number(data, "revision"));
        result.addProperty("messageId", UUID.randomUUID().toString());
        return result;
    }

    /** Returns the mutable per-fence outbox, initializing it on first use. */
    private JsonObject events() {
        if (!data.has("events")) data.add("events", new JsonObject());
        return object(data, "events");
    }

    /** Converts a new request to a durable delivery slot. */
    private static JsonObject slot(JsonObject request) {
        JsonObject result = new JsonObject();
        result.add("request", request);
        return result;
    }

    /** Encodes a report with a local observation or refresh time in epoch milliseconds. */
    private static JsonObject report(String state, long sequence, long at) {
        JsonObject result = new JsonObject();
        result.addProperty("state", state);
        result.addProperty("sequence", sequence);
        result.addProperty("reportedAt", at);
        return result;
    }

    /** Advances the protocol counter, failing closed before overflow. */
    private static long increment(long counter) {
        if (counter < 0 || counter >= MAX_INTEGER) throw new IllegalStateException("Geofence counter exhausted");
        return counter + 1;
    }

    /** Computes a future epoch deadline without long overflow. */
    private static long until(long now, long delay) {
        return delay >= Long.MAX_VALUE - now ? Long.MAX_VALUE : now + delay;
    }

    /** Reads a trusted local object or returns an empty detached object if absent. */
    static JsonObject object(JsonObject parent, String key) {
        return parent.has(key) ? parent.getAsJsonObject(key) : new JsonObject();
    }

    /** Reads a trusted stored number, with zero used for absent counters. */
    static long number(JsonObject parent, String key) {
        return parent.has(key) ? parent.get(key).getAsLong() : 0;
    }

    /** Reads a trusted string, with empty used for an absent identifier. */
    static String string(JsonObject parent, String key) {
        return parent.has(key) ? parent.get(key).getAsString() : "";
    }

    /** Reads a trusted boolean, defaulting to false. */
    private static boolean flag(JsonObject parent, String key) {
        return parent.has(key) && parent.get(key).getAsBoolean();
    }
}
