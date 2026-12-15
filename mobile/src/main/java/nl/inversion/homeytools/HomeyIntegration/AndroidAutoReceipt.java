package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

/** Strict v1 decoder. Only local result codes and the verified receipt time leave this class. */
final class AndroidAutoReceipt {
    final Code code;
    final long receivedAt;

    private AndroidAutoReceipt(Code code, long receivedAt) {
        this.code = code;
        this.receivedAt = receivedAt;
    }

    private static AndroidAutoReceipt failure(Code code) {
        return new AndroidAutoReceipt(code, 0);
    }

    /** Rejects coercion, repeated keys, trailing JSON and receipts for other attempts. */
    static AndroidAutoReceipt decode(Reply reply, String id, long measured, long expires) {
        if (reply.status == 401 || reply.status == 403) return failure(Code.AUTH_REQUIRED);
        if (reply.status == 429) return failure(Code.RATE_LIMITED);
        if (reply.status >= 500 && reply.status < 600) return failure(Code.TRANSPORT_LOSS);
        if (reply.transportFailure != null) return failure(reply.transportFailure);
        if (reply.status != 200) return failure(Code.HTTP_ERROR);
        if (reply.body == null || reply.body.length() > 4096) return failure(Code.INVALID_RESPONSE);
        try (JsonReader in = new JsonReader(new StringReader(reply.body))) {
            Set<String> keys = new HashSet<>();
            boolean accepted = false;
            long time = 0;
            Code error = null;
            in.beginObject();
            while (in.hasNext()) {
                String name = in.nextName();
                if (!keys.add(name)) return failure(Code.INVALID_RESPONSE);
                switch (name) {
                    case "protocolVersion":
                        if (in.peek() != JsonToken.NUMBER || !"1".equals(in.nextString())) return failure(Code.INVALID_RESPONSE);
                        break;
                    case "accepted":
                        if (in.peek() != JsonToken.BOOLEAN) return failure(Code.INVALID_RESPONSE);
                        accepted = in.nextBoolean();
                        break;
                    case "messageId":
                        if (in.peek() != JsonToken.STRING || !id.equals(in.nextString())) return failure(Code.INVALID_RESPONSE);
                        break;
                    case "duplicate":
                        if (in.peek() != JsonToken.BOOLEAN) return failure(Code.INVALID_RESPONSE);
                        in.nextBoolean();
                        break;
                    case "receivedAt":
                        if (in.peek() != JsonToken.NUMBER) return failure(Code.INVALID_RESPONSE);
                        time = Long.parseLong(in.nextString());
                        if (time <= 0 || time < measured - 30_000 || time >= expires) return failure(Code.INVALID_RESPONSE);
                        break;
                    case "error":
                        in.beginObject();
                        if (!"code".equals(in.nextName()) || in.peek() != JsonToken.STRING) return failure(Code.INVALID_RESPONSE);
                        error = Code.valueOf(in.nextString());
                        in.endObject();
                        break;
                    default: return failure(Code.INVALID_RESPONSE);
                }
            }
            in.endObject();
            if (in.peek() != JsonToken.END_DOCUMENT || !keys.contains("protocolVersion")
                    || !keys.contains("accepted")) return failure(Code.INVALID_RESPONSE);
            if (accepted && keys.size() == 5 && error == null) return new AndroidAutoReceipt(Code.OK, time);
            if (!accepted && keys.size() == 3 && error != null) {
                switch (error) {
                    case INVALID_REQUEST: case PAYLOAD_TOO_LARGE: case UNKNOWN_DEVICE:
                    case BINDING_REQUIRED: case BINDING_MISMATCH: case DEVICE_UNAVAILABLE:
                    case CLOCK_SKEW: case EXPIRED: case MESSAGE_CONFLICT: case STALE_SAMPLE:
                    case CAPACITY: case BUSY: case STATE_UNAVAILABLE: case UPDATE_UNCERTAIN:
                        return failure(error);
                    default: break;
                }
            }
        } catch (IOException | RuntimeException invalid) {
            // Treat malformed replies as unconfirmed. Never log the body.
        }
        return failure(Code.INVALID_RESPONSE);
    }
}
