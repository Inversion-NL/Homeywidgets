package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.UUID;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Encrypted as a single transaction. Keeps an immutable head and at most one newer observation. */
final class AndroidAutoState {
    private static final long MAX_SAFE = 9_007_199_254_740_991L;
    private final PhoneBindingProtocol.Binding binding;
    final JsonObject data;

    /** Only an explicit choice on this binding can enter BASELINE. */
    enum Phase { OFF, DISABLE, BASELINE, ACTIVE }

    AndroidAutoState(JsonObject saved, PhoneBindingProtocol.Binding binding, String generation, String credential) {
        this.binding = binding;
        if (!HomeyRestClient.phoneId(binding.deviceId) || !HomeyRestClient.phoneId(binding.installationId)
                || binding.bindingVersion <= 0 || binding.bindingVersion > MAX_SAFE) throw new IllegalArgumentException();
        data = saved.has("generation") && generation.equals(saved.get("generation").getAsString())
                ? saved : new JsonObject();
        data.addProperty("generation", generation);
        if (!credential.equals(string("credential"))) {
            data.addProperty("credential", credential);
            if ("AUTH_REQUIRED".equals(string("error"))) {
                data.remove("error");
                data.remove("paused");
                data.remove("due");
            }
        }
    }

    String string(String key) { return data.has(key) ? data.get(key).getAsString() : ""; }
    long number(String key) { return data.has(key) ? data.get(key).getAsLong() : 0; }
    Phase phase() { return data.has("phase") ? Phase.valueOf(string("phase")) : Phase.OFF; }
    boolean enabled() { return phase() == Phase.BASELINE || phase() == Phase.ACTIVE; }
    boolean declaration() { return phase() == Phase.BASELINE || phase() == Phase.DISABLE; }
    boolean pending() { return declaration() || data.has("head") || data.has("fresh"); }
    boolean paused() { return data.has("paused"); }

    /** A durable veto survives interruption between the preference and encrypted state writes. */
    void reconcile(boolean stopping, boolean preference, long now) {
        if (stopping || !preference) consent(false, now);
    }

    /** Revocation supersedes all previous attempts, including an unacknowledged baseline. */
    void consent(boolean enabled, long now) {
        if (enabled == enabled()) return;
        clearQueue();
        data.addProperty("phase", (enabled ? Phase.BASELINE : Phase.DISABLE).name());
        rotate();
        if (!paused()) data.remove("error");
        advance(now);
    }

    private void rotate() { data.addProperty("token", UUID.randomUUID().toString()); }

    private void clearQueue() {
        data.remove("head");
        data.remove("latest");
        data.remove("fresh");
        data.remove("due");
        data.remove("failures");
    }

    /** Creates the wire image once. A wall clock rollback never synthesizes a newer measurement. */
    private String payload(String state, long now) {
        JsonObject wire = new JsonObject();
        wire.addProperty("protocolVersion", 1);
        wire.addProperty("deviceId", binding.deviceId);
        wire.addProperty("installationId", binding.installationId);
        wire.addProperty("bindingVersion", binding.bindingVersion);
        wire.addProperty("messageId", UUID.randomUUID().toString());
        wire.addProperty("state", state);
        wire.addProperty("measuredAt", now);
        wire.addProperty("expiresAt", now + HomeyRestClient.TTL_MS);
        wire.addProperty("sharing", enabled());
        data.addProperty("watermark", now);
        return wire.toString();
    }

    private boolean newer(long now) {
        return now > number("watermark") && now <= MAX_SAFE - HomeyRestClient.TTL_MS;
    }

    /** A pre-ACK observer cannot supply the first known sample, even if its callback was delayed. */
    void sample(String token, String value, long measured, long now) {
        if (phase() != Phase.ACTIVE || !token.equals(string("token")) || paused()
                || measured + HomeyRestClient.TTL_MS <= now || measured > now) return;
        if (!newer(measured)) {
            data.addProperty("fresh", true);
            return;
        }
        data.remove("fresh");
        data.addProperty(data.has("head") ? "latest" : "head", payload(value, measured));
    }

    private void pop() {
        data.remove("head");
        data.remove("failures");
        data.remove("due");
        if (data.has("latest")) data.add("head", data.remove("latest"));
    }

    /** Expired observations are discarded. Only consent declarations can be regenerated here. */
    void advance(long now) {
        while (data.has("head") && head().expires <= now) {
            pop();
            if (!data.has("head") && phase() == Phase.ACTIVE) data.addProperty("fresh", true);
        }
        if (declaration() && (!paused() || !enabled()) && !data.has("head") && now >= number("due") && newer(now)) {
            data.addProperty("head", payload("unknown", now));
        }
    }

    /** Known accepted receipts include opt-outs. Homey remains authoritative after a lost ACK. */
    private long capacityDelay(long now) {
        JsonArray receipts = data.getAsJsonArray("receipts");
        if (receipts == null) return 0;
        long first = Long.MAX_VALUE;
        for (int i = receipts.size() - 1; i >= 0; i--) {
            long expiry = receipts.get(i).getAsLong();
            if (expiry <= now) receipts.remove(i);
            else first = Math.min(first, expiry);
        }
        return receipts.size() >= (enabled() ? 63 : 64) ? first - now : 0;
    }

    /** Returns milliseconds until the next eligible action, or -1 when idle or blocked. */
    long delay(long now) {
        if (paused() || !pending()) return -1;
        long wait = Math.max(0, number("due") - now);
        if (!data.has("head")) {
            if (!newer(now)) wait = Math.max(wait, Math.min(60_000, Math.max(100, number("watermark") - now + 1)));
            return wait;
        }
        Attempt attempt = head();
        if (attempt.measured > now) wait = Math.max(wait, Math.min(60_000, attempt.measured - now));
        return Math.max(0, Math.min(attempt.expires - now, Math.max(wait, capacityDelay(now))));
    }

    Attempt head() { return data.has("head") ? new Attempt(this) : null; }

    /** A detached snapshot of one attempt, guarded across routing and receipt handling. */
    static final class Attempt {
        final String body, id, generation, credential, token;
        final long measured, expires;
        final boolean sharing;

        Attempt(AndroidAutoState state) {
            body = state.string("head");
            JsonObject wire = JsonParser.parseString(body).getAsJsonObject();
            id = wire.get("messageId").getAsString();
            measured = wire.get("measuredAt").getAsLong();
            expires = wire.get("expiresAt").getAsLong();
            sharing = wire.get("sharing").getAsBoolean();
            generation = state.string("generation");
            credential = state.string("credential");
            token = state.string("token");
        }

        boolean current(AndroidAutoState state) {
            return generation.equals(state.string("generation")) && credential.equals(state.string("credential"))
                    && token.equals(state.string("token")) && body.equals(state.string("head"))
                    && sharing == state.enabled() && !state.paused();
        }
    }

    /** Applies a response only to its original immutable head and consent generation. */
    void complete(Attempt sent, HomeyRestClient.Reply reply, long now, long jitter) {
        if (!sent.current(this)) return;
        AndroidAutoReceipt receipt = AndroidAutoReceipt.decode(reply, sent.id, sent.measured, sent.expires);
        data.addProperty("error", receipt.code.name());
        switch (receipt.code) {
            case OK:
                data.remove("error");
                data.addProperty("success", receipt.receivedAt);
                capacityDelay(now);
                if (!data.has("receipts")) data.add("receipts", new JsonArray());
                data.getAsJsonArray("receipts").add(sent.expires);
                boolean reconnect = number("failures") > 0 || now - sent.measured > 30_000;
                pop();
                if (phase() == Phase.ACTIVE && reconnect && !data.has("head")) {
                    rotate();
                    data.addProperty("fresh", true);
                }
                if (phase() == Phase.BASELINE) {
                    data.addProperty("phase", Phase.ACTIVE.name());
                    rotate();
                    data.addProperty("fresh", true);
                } else if (phase() == Phase.DISABLE) {
                    data.addProperty("phase", Phase.OFF.name());
                }
                break;
            case EXPIRED: case STALE_SAMPLE: case CLOCK_SKEW: case MESSAGE_CONFLICT:
                clearQueue();
                if (phase() == Phase.ACTIVE) data.addProperty("fresh", true);
                data.addProperty("due", now + (receipt.code == Code.EXPIRED ? 1000 : 60_000));
                break;
            case OFFLINE: case TIMEOUT: case TRANSPORT_LOSS: case CANCELLED: case STORAGE_ERROR:
            case BUSY: case DEVICE_UNAVAILABLE: case CAPACITY: case RATE_LIMITED: case INVALID_RESPONSE:
                int failures = (int) Math.min(6, number("failures"));
                long backoff = Math.min(60_000, 1000L << failures) + Math.max(0, Math.min(999, jitter));
                long hint = Math.min(HomeyRestClient.TTL_MS, SnapshotDelivery.retryAfter(reply.retryAfter, now));
                data.addProperty("due", Math.min(sent.expires, now + Math.max(hint, backoff)));
                data.addProperty("failures", failures + 1);
                break;
            default:
                // Includes uncertain durable state. Neither toggling nor an auth repair may bypass it.
                data.addProperty("paused", true);
                break;
        }
        advance(now);
    }
}
