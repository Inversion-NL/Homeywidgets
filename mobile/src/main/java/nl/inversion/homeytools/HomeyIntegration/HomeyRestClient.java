package nl.inversion.homeytools.HomeyIntegration;

import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.StringReader;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.function.LongSupplier;

import javax.net.ssl.SSLException;

/**
 * Implements the protected Homey v1 endpoints under {@value #PREFIX}.
 * Calls are synchronous and belong on a worker thread. Each call uses the
 * supplied origin and validates the endpoint-specific response before reporting success.
 */
final class HomeyRestClient {
    // Manual and automatic sends share one slot, including across live routes.
    private static final java.util.concurrent.atomic.AtomicBoolean BATTERY_UPLOAD_ACTIVE =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** Acquires the process-wide gate for delivery and binding mutations. */
    static boolean claimBatteryUpload() {
        return BATTERY_UPLOAD_ACTIVE.compareAndSet(false, true);
    }

    /** Releases the process-wide gate after a delivery or binding operation. */
    static void releaseBatteryUpload() {
        BATTERY_UPLOAD_ACTIVE.set(false);
    }

    static final String APP_ID = "nl.inversion.homeytools";
    static final String PREFIX = "/api/app/" + APP_ID;
    static final long TTL_MS = 300_000;
    private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

    /** Supported method and path pairs under the Homey app prefix. */
    enum Operation {
        INFO("GET", "/v1/info"), ECHO("POST", "/v1/test"),
        INVALID_ECHO("POST", "/v1/test"),
        CLAIM("POST", "/v1/pairing/claim"), VALIDATE("POST", "/v1/binding/validate"),
        SNAPSHOT("POST", "/v1/battery/snapshot"), STATUS("POST", "/v1/battery/status"),
        ANDROID_AUTO("POST", "/v1/android-auto"),
        GEOFENCE_SYNC("POST", "/v1/geofences/sync"),
        GEOFENCE_EVENT("POST", "/v1/geofences/event"),
        EVENTS("POST", "/v1/events"), EVENTS_TRIGGER("POST", "/v1/events/trigger");

        final String method;
        final String path;

        /** Describes the HTTP method and protected path suffix for one operation. */
        Operation(String method, String path) {
            this.method = method;
            this.path = path;
        }
    }

    /** Result codes from transport, validated Homey envelopes or local safety gates. */
    enum Code {
        OK, AUTH_REQUIRED, SCOPE_DENIED, REDIRECT, HTTP_ERROR, ROUTE_ERROR,
        OFFLINE, TIMEOUT, TLS_ERROR, TRANSPORT_LOSS, INVALID_RESPONSE, CANCELLED,
        INVALID_REQUEST, UNKNOWN_DEVICE, BINDING_REQUIRED, BINDING_MISMATCH, DEVICE_UNAVAILABLE,
        EXPIRED, CLOCK_SKEW, STALE_SAMPLE, MESSAGE_CONFLICT, BUSY, CAPACITY, UPDATE_UNCERTAIN,
        LOCAL_PERMISSION_REQUIRED, PHONE_REQUIRED, BATTERY_UNAVAILABLE, STORAGE_ERROR,
        PARTIAL_UPDATE, PAYLOAD_TOO_LARGE, SCHEMA_NOT_READY, STATE_UNAVAILABLE,
        RATE_LIMITED, SNAPSHOT_UNSUPPORTED, NOTHING_SELECTED, REVOKED_IN_FLIGHT, EVENTS_UNSUPPORTED, EVENT_NOT_AVAILABLE, DISPATCH_UNAVAILABLE, PARTIAL_DISPATCH
    }

    /**
     * Executes one request over the selected route. Implementations return the
     * HTTP status when available, including when reading the response body fails.
     */
    interface Transport {
        /**
         * Sends a single request using the chosen origin, bearer key and deadline.
         * A null key omits authorization and a null body sends no payload.
         *
         * @throws IOException if the request fails before an HTTP status is available
         */
        Reply send(URI origin, String key, Operation operation, String body, int deadlineMs)
                throws IOException;
    }

    interface Pause {
        void sleep(long millis) throws InterruptedException;
    }

    /** One transport result with HTTP status, optional retry hint and written JSON byte count. */
    static final class Reply {
        final int status;
        final String body;
        final Code transportFailure;
        final String retryAfter;
        final int payloadBytes;

        /** Creates a reply whose body stays internal to the protocol decoder. */
        Reply(int status, String body) {
            this(status, body, null);
        }

        /** Creates a reply whose body stays internal to the protocol decoder. */
        Reply(int status, String body, Code transportFailure) {
            this(status, body, transportFailure, null, 0);
        }

        /** Creates a reply whose body stays internal to the protocol decoder. */
        Reply(int status, String body, Code transportFailure, String retryAfter, int payloadBytes) {
            this.status = status;
            this.body = body;
            this.transportFailure = transportFailure;
            this.retryAfter = retryAfter;
            this.payloadBytes = payloadBytes;
        }
    }

    /** Validated outcome with optional HTTP status, duplicate receipt and response detail. */
    static final class Result {
        final Code code;
        final int status;
        final Boolean duplicate;
        final String detail;

        Result(Code code, int status, Boolean duplicate, String detail) {
            this.code = code;
            this.status = status;
            this.duplicate = duplicate;
            this.detail = detail;
        }

        static Result of(Code code, int status) {
            return new Result(code, status, null, null);
        }
    }

    private final Transport transport;

    /** Wraps the selected transport. Delivery timing and retry waits belong to SnapshotDelivery. */
    HomeyRestClient(Transport transport, LongSupplier now, Pause pause) {
        this.transport = transport;
    }

    /**
     * Normalizes an HTTPS origin for use with the fixed app prefix.
     * The caller is responsible for verifying that the host belongs to their Homey.
     *
     * @throws IllegalArgumentException if the value is insecure or includes request components
     */
    static URI origin(String value) {
        URI uri = URI.create(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !(uri.getRawPath().isEmpty()
                || "/".equals(uri.getRawPath())) || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException();
        }
        try {
            return new URI("https", null, uri.getHost().toLowerCase(Locale.ROOT),
                    uri.getPort() == 443 ? -1 : uri.getPort(), null, null, null);
        } catch (URISyntaxException invalid) {
            throw new IllegalArgumentException();
        }
    }

    static boolean phoneId(String value) {
        return value != null && value.matches(UUID_V4);
    }

    /** Runs one identity or echo request. A null key omits authorization. */
    Result test(URI origin, String key, Operation operation) {
        if (operation != Operation.INFO
                && operation != Operation.ECHO && operation != Operation.INVALID_ECHO) {
            throw new IllegalArgumentException();
        }
        String body = null;
        if (operation == Operation.ECHO) body = "{\"message\":\"hello\",\"battery\":67}";
        if (operation == Operation.INVALID_ECHO) body = "{\"message\":\"invalid\",\"battery\":-1}";
        return decode(exchange(origin, key, operation, body, 15_000), operation, key);
    }

    /** Executes one HTTPS attempt and maps connection failures to values safe for diagnostics. */
    Reply exchange(URI origin, String key, Operation operation, String body, int deadlineMs) {
        try {
            return transport.send(origin, key, operation, body, deadlineMs);
        } catch (SocketTimeoutException timeout) {
            return new Reply(0, "", Code.TIMEOUT);
        } catch (UnknownHostException offline) {
            return new Reply(0, "", Code.OFFLINE);
        } catch (SSLException tls) {
            return new Reply(0, "", Code.TLS_ERROR);
        } catch (IOException lost) {
            return new Reply(0, "", Code.TRANSPORT_LOSS);
        }
    }

    /** Checks transport and HTTP results before the strict endpoint-specific envelope. */
    private static Result decode(Reply reply, Operation operation, String key) {
        int status = reply.status;
        if (reply.transportFailure != null) return Result.of(reply.transportFailure, status);
        if (status == 401) return Result.of(Code.AUTH_REQUIRED, status);
        if (status == 403) return Result.of(Code.SCOPE_DENIED, status);
        if (status >= 300 && status < 400) return Result.of(Code.REDIRECT, status);
        if (status == 404) return Result.of(Code.ROUTE_ERROR, status);
        if (status < 200 || status >= 300) return Result.of(Code.HTTP_ERROR, status);

        try {
            JSONObject json = strictObject(reply.body);
            if (!integer(json.opt("protocolVersion"), 1)) return Result.of(Code.INVALID_RESPONSE, status);
            switch (operation) {
                case INFO:
                    return identity(json, status, key);
                case ECHO:
                    JSONObject echo = json.optJSONObject("echo");
                    if (echo != null && "hello".equals(echo.opt("message")) && integer(echo.opt("battery"), 67)) {
                        return Result.of(Code.OK, status);
                    }
                    break;
                default:
                    break;
            }
        } catch (IOException | JSONException invalid) {
            return Result.of(Code.INVALID_RESPONSE, status);
        }
        return Result.of(Code.INVALID_RESPONSE, status);
    }

    /** Rejects malformed or trailing JSON and returns exactly one top-level object. */
    static JSONObject strictObject(String body) throws IOException, JSONException {
        try (JsonReader reader = new JsonReader(new StringReader(body))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) throw new JSONException("Expected object");
            java.util.Set<String> names = new java.util.HashSet<>();
            reader.beginObject();
            while (reader.hasNext()) {
                if (!names.add(reader.nextName())) throw new JSONException("Duplicate JSON field");
                reader.skipValue();
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new JSONException("Trailing JSON");
            return new JSONObject(body);
        }
    }

    private static Result identity(JSONObject json, int status, String key) {
        Object homey = json.opt("homeyId");
        Object version = json.opt("appVersion");
        JSONArray features = json.optJSONArray("features");
        if (APP_ID.equals(json.opt("appId")) && homey instanceof String
                && ((String) homey).matches("[a-zA-Z0-9_-]{1,80}") && version instanceof String
                && ((String) version).matches("[0-9]+\\.[0-9]+\\.[0-9]+")
                && features != null && "poc.echo".equals(features.opt(0))) {
            return new Result(Code.OK, status, null, redact(APP_ID + " " + version + " · " + homey, key));
        }
        return Result.of(Code.INVALID_RESPONSE, status);
    }

    private static boolean integer(Object value, int expected) {
        return value instanceof Integer && (Integer) value == expected;
    }

    /** Accepts only canonical application error identifiers and rejects arbitrary response codes. */
    static Code errorCode(String value) {
        switch (value) {
            case "INVALID_REQUEST": case "UNKNOWN_DEVICE": case "BINDING_REQUIRED": case "BINDING_MISMATCH":
            case "DEVICE_UNAVAILABLE": case "EXPIRED": case "CLOCK_SKEW": case "STALE_SAMPLE":
            case "MESSAGE_CONFLICT": case "BUSY": case "CAPACITY": case "UPDATE_UNCERTAIN":
            case "PARTIAL_UPDATE": case "PAYLOAD_TOO_LARGE": case "SCHEMA_NOT_READY": case "STATE_UNAVAILABLE":
                return Code.valueOf(value);
            default:
                return Code.INVALID_RESPONSE;
        }
    }

    static String redact(String detail, String key) {
        return key == null || key.isEmpty() ? detail : detail.replace(key, "•••");
    }
}
