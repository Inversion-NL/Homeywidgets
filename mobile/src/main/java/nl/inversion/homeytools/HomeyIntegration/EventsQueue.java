package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Durable Events queue state. All mutations are committed under the connection store monitor. */
final class EventsQueue {
    static final int CAPACITY = 16;
    static final int MAX_ATTEMPTS = 4;
    final List<Entry> entries = new ArrayList<>();

    /** Shares ownership across separately decoded outbox snapshots in the same process. */
    static final class Reservations {
        private final Set<String> running = new HashSet<>();

        synchronized Entry acquire(EventsQueue queue, String token, int expectedAttempts) {
            Entry entry = queue.find(token);
            return entry != null && entry.attempts == expectedAttempts && running.add(token) ? entry : null;
        }

        synchronized boolean contains(String token) { return running.contains(token); }
        synchronized void release(String token) { running.remove(token); }
    }

    static final class Entry {
        final String token;
        final EventsProtocol.Trigger trigger;
        final long tapElapsed;
        final int boot;
        long due;
        int attempts;
        boolean reserved;
        boolean handoff;
        boolean uncertain;

        Entry(String token, EventsProtocol.Trigger trigger, long tapElapsed, int boot) {
            this.token = token;
            this.trigger = trigger;
            this.tapElapsed = tapElapsed;
            this.boot = boot;
            this.due = tapElapsed;
        }

        long remaining(long wall, long elapsed, int bootNow) {
            if (boot < 0 || bootNow != boot || elapsed < tapElapsed || wall <= 0) return 0;
            long monotonic = EventsProtocol.WINDOW_MS - (elapsed - tapElapsed);
            return Math.max(0, Math.min(monotonic, trigger.expiresAt - wall));
        }

        void reserve() {
            if (reserved || attempts >= MAX_ATTEMPTS) throw new IllegalStateException("Events attempt unavailable");
            attempts++;
            reserved = true;
        }

        void queue(long when, boolean possible) {
            reserved = false;
            handoff = false;
            uncertain |= possible;
            due = when;
        }
    }

    /** Reads and verifies the entire journal before it can authorize outgoing data. */
    static EventsQueue read(JsonObject body, EventsRepository.Connection connection) throws Exception {
        EventsQueue queue = new EventsQueue();
        if (body == null || !connection.scope.equals(asString(body, "scope"))
                || !connection.credential.equals(asString(body, "credential"))) return queue;
        EventsProtocol.exact(body, "schema", "scope", "credential", "pending");
        if (EventsProtocol.number(body, "schema", 1) != 1) throw invalid();
        JsonArray pending = body.getAsJsonArray("pending");
        if (pending.size() > CAPACITY) throw invalid();
        for (JsonElement element : pending) {
            JsonObject row = element.getAsJsonObject();
            EventsProtocol.exact(row, "token", "body", "tapElapsed", "boot", "due",
                    "attempts", "reserved", "handoff", "uncertain");
            String token = EventsProtocol.string(row, "token");
            if (!HomeyRestClient.phoneId(token) || queue.find(token) != null) throw invalid();
            String wire = EventsProtocol.string(row, "body");
            JsonObject parsed = EventsProtocol.object(wire);
            EventsProtocol.Trigger trigger = EventsProtocol.trigger(connection.binding.tuple,
                    EventsProtocol.string(parsed, "eventId"), EventsProtocol.string(parsed, "messageId"),
                    EventsProtocol.number(parsed, "occurredAt", 1), EventsProtocol.number(parsed, "expiresAt", 1));
            if (!trigger.body.equals(wire) || queue.containsEvent(trigger.eventId)) throw invalid();
            int boot = Math.toIntExact(EventsProtocol.number(row, "boot", 0));
            Entry entry = new Entry(token, trigger, EventsProtocol.number(row, "tapElapsed", 0), boot);
            entry.due = EventsProtocol.number(row, "due", entry.tapElapsed);
            entry.attempts = Math.toIntExact(EventsProtocol.number(row, "attempts", 0));
            entry.reserved = EventsProtocol.bool(row, "reserved");
            entry.handoff = EventsProtocol.bool(row, "handoff");
            entry.uncertain = EventsProtocol.bool(row, "uncertain");
            if (entry.attempts > MAX_ATTEMPTS || entry.due - entry.tapElapsed >= EventsProtocol.WINDOW_MS
                    || entry.handoff && !entry.reserved || entry.reserved && entry.attempts == 0
                    || !entry.reserved && entry.attempts == MAX_ATTEMPTS) throw invalid();
            queue.entries.add(entry);
        }
        return queue;
    }

    JsonObject json(EventsRepository.Connection connection) {
        JsonObject body = new JsonObject();
        body.addProperty("schema", 1);
        body.addProperty("scope", connection.scope);
        body.addProperty("credential", connection.credential);
        JsonArray pending = new JsonArray();
        for (Entry entry : entries) {
            JsonObject row = new JsonObject();
            row.addProperty("token", entry.token);
            row.addProperty("body", entry.trigger.body);
            row.addProperty("tapElapsed", entry.tapElapsed);
            row.addProperty("boot", entry.boot);
            row.addProperty("due", entry.due);
            row.addProperty("attempts", entry.attempts);
            row.addProperty("reserved", entry.reserved);
            row.addProperty("handoff", entry.handoff);
            row.addProperty("uncertain", entry.uncertain);
            pending.add(row);
        }
        body.add("pending", pending);
        return body;
    }

    Entry find(String token) {
        for (Entry entry : entries) if (entry.token.equals(token)) return entry;
        return null;
    }

    boolean containsEvent(String id) {
        for (Entry entry : entries) if (entry.trigger.eventId.equals(id)) return true;
        return false;
    }

    static long retryDelay(int attempts, long retryAfter, long jitter) {
        long backoff = (1000L << (attempts - 1)) + jitter;
        return Math.max(backoff, retryAfter);
    }

    static EventDispatcher.Status terminal(EventsProtocol.Result result, boolean prior, boolean handedOff) {
        if (result.code == Code.OK) return EventDispatcher.Status.ACCEPTED;
        if (result.code == Code.PARTIAL_DISPATCH) return EventDispatcher.Status.PARTIAL;
        if (result.code == Code.UPDATE_UNCERTAIN || prior || handedOff && result.uncertain()) {
            return EventDispatcher.Status.UNKNOWN;
        }
        return result.code == Code.EXPIRED ? EventDispatcher.Status.EXPIRED : EventDispatcher.Status.FAILED;
    }

    private static String asString(JsonObject body, String name) {
        return body.has(name) ? EventsProtocol.string(body, name) : "";
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid Events outbox");
    }
}
