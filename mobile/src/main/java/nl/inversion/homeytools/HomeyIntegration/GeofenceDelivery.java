package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;
import java.util.function.LongSupplier;

/** One lock-free HTTP attempt and strict interpretation of the resulting receipt. */
final class GeofenceDelivery {
    /** Delivery outcomes consumed by the transactional outbox. */
    enum Outcome { ACK, RETRY, RATE_LIMIT, AUTH, BINDING, CONFIG_REQUIRED, EXPIRED, REJECTED }

    /** Sends exactly the persisted payload. */
    interface Transport {
        /** Executes once outside any repository lock. */
        HomeyRestClient.Reply send(GeofenceState.Attempt attempt);
    }

    /** Commits the outcome against the current durable state. */
    interface Commit {
        /** Applies the receipt or failure and the minimum retry delay in milliseconds. */
        void apply(GeofenceState.Attempt attempt, Outcome outcome, long delay);
    }

    /** Utility class. */
    private GeofenceDelivery() { }

    /** Caps the entire route operation, including verification/failover, by event expiry. */
    static int deadlineMs(GeofenceState.Attempt attempt, long now) {
        return attempt.event() ? (int) Math.max(0, Math.min(15_000, attempt.expiresAt - now)) : 15_000;
    }

    /** Performs one attempt, honoring expiry and calculating measured retry deadlines. */
    static void deliver(GeofenceState.Attempt attempt, Transport transport, Commit commit,
                        LongSupplier clock, LongSupplier jitter) {
        if (attempt == null) return;
        if (clock.getAsLong() >= attempt.expiresAt) {
            commit.apply(attempt, Outcome.EXPIRED, 0);
            return;
        }
        HomeyRestClient.Reply reply = transport.send(attempt);
        Outcome outcome = classify(attempt, reply);
        long delay = (1_000L << Math.min(3, attempt.failures)) + Math.min(249, Math.max(0, jitter.getAsLong()));
        delay = Math.max(delay, SnapshotDelivery.retryAfter(reply.retryAfter, clock.getAsLong()));
        commit.apply(attempt, outcome, delay);
    }

    /** Evaluates HTTP status and known application failures without reflecting response text. */
    private static Outcome classify(GeofenceState.Attempt attempt, HomeyRestClient.Reply reply) {
        if (reply.status == 401 || reply.status == 403) return Outcome.AUTH;
        if (reply.status == 429) return Outcome.RATE_LIMIT;
        if (reply.status >= 500 && reply.status <= 599) return Outcome.RETRY;
        if (reply.transportFailure != null) {
            switch (reply.transportFailure) {
                case OFFLINE: case TIMEOUT: case TRANSPORT_LOSS: case CANCELLED:
                    return Outcome.RETRY;
                case EXPIRED:
                    return Outcome.EXPIRED;
                default:
                    return Outcome.REJECTED;
            }
        }
        if (accepted(attempt, reply)) return Outcome.ACK;
        if (reply.status < 200 || reply.status >= 300 || reply.body == null) return Outcome.REJECTED;
        try {
            switch (errorCode(reply.body)) {
                case "BUSY": case "CAPACITY": case "DEVICE_UNAVAILABLE":
                    return Outcome.RETRY;
                case "UNKNOWN_DEVICE": case "BINDING_REQUIRED": case "BINDING_MISMATCH":
                    return Outcome.BINDING;
                case "CONFIG_REQUIRED": return Outcome.CONFIG_REQUIRED;
                case "EXPIRED": return Outcome.EXPIRED;
                default: return Outcome.REJECTED;
            }
        } catch (IOException | RuntimeException invalid) {
            return Outcome.REJECTED;
        }
    }

    /** Validates the exact application rejection shape before acting on its code. */
    private static String errorCode(String body) throws IOException {
        if (body.length() > 4096) return "";
        try (JsonReader reader = new JsonReader(new StringReader(body))) {
            Set<String> seen = new HashSet<>();
            String code = "";
            reader.beginObject();
            while (reader.hasNext()) {
                String field = reader.nextName();
                if (!seen.add(field)) return "";
                switch (field) {
                    case "protocolVersion":
                        if (reader.peek() != JsonToken.NUMBER || !"1".equals(reader.nextString())) return "";
                        break;
                    case "accepted":
                        if (reader.peek() != JsonToken.BOOLEAN || reader.nextBoolean()) return "";
                        break;
                    case "error":
                        reader.beginObject();
                        if (!"code".equals(reader.nextName()) || reader.peek() != JsonToken.STRING) return "";
                        code = reader.nextString();
                        reader.endObject();
                        break;
                    default: return "";
                }
            }
            reader.endObject();
            return seen.size() == 3 && reader.peek() == JsonToken.END_DOCUMENT ? code : "";
        }
    }

    /** Validates the exact receipt schema and JSON token types, including duplicate fields. */
    static boolean accepted(GeofenceState.Attempt attempt, HomeyRestClient.Reply reply) {
        if (reply.status < 200 || reply.status >= 300 || reply.transportFailure != null
                || reply.body == null || reply.body.length() > 4096) return false;
        JsonObject wire = JsonParser.parseString(attempt.body).getAsJsonObject();
        Set<String> seen = new HashSet<>();
        try (JsonReader reader = new JsonReader(new StringReader(reply.body))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String field = reader.nextName();
                if (!seen.add(field)) return false;
                switch (field) {
                    case "accepted":
                        if (reader.peek() != JsonToken.BOOLEAN || !reader.nextBoolean()) return false;
                        break;
                    case "deviceId": case "installationId": case "messageId": case "geofenceId":
                        if (!wire.has(field) || reader.peek() != JsonToken.STRING
                                || !wire.get(field).getAsString().equals(reader.nextString())) return false;
                        break;
                    case "protocolVersion": case "bindingVersion": case "revision": case "sequence":
                        if (!wire.has(field) || reader.peek() != JsonToken.NUMBER
                                || !wire.get(field).getAsString().equals(reader.nextString())) return false;
                        break;
                    default: return false;
                }
            }
            reader.endObject();
            return reader.peek() == JsonToken.END_DOCUMENT && seen.size() == (attempt.event() ? 9 : 7);
        } catch (IOException | RuntimeException invalid) {
            return false;
        }
    }
}
