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
import java.util.UUID;
import java.util.function.BooleanSupplier;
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

    static boolean claimBatteryUpload() {
        return BATTERY_UPLOAD_ACTIVE.compareAndSet(false, true);
    }

    static void releaseBatteryUpload() {
        BATTERY_UPLOAD_ACTIVE.set(false);
    }

    static final String APP_ID = "nl.inversion.homeytools";
    static final String PREFIX = "/api/app/" + APP_ID;
    static final long TTL_MS = 60_000;
    private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
    private static final long[] BACKOFF_MS = {1000, 2000, 4000};

    /** Supported method and path pairs under the Homey app prefix. */
    enum Operation {
        INFO("GET", "/v1/info"), PHONE("GET", "/v1/phone"), ECHO("POST", "/v1/test"),
        INVALID_ECHO("POST", "/v1/test"), BATTERY("POST", "/v1/battery");

        final String method;
        final String path;

        Operation(String method, String path) {
            this.method = method;
            this.path = path;
        }
    }

    enum Code {
        OK, AUTH_REQUIRED, SCOPE_DENIED, REDIRECT, HTTP_ERROR, ROUTE_ERROR,
        OFFLINE, TIMEOUT, TLS_ERROR, TRANSPORT_LOSS, INVALID_RESPONSE, CANCELLED,
        INVALID_REQUEST, UNKNOWN_DEVICE, SINGLE_PHONE_REQUIRED, DEVICE_UNAVAILABLE,
        EXPIRED, CLOCK_SKEW, STALE_SAMPLE, MESSAGE_CONFLICT, BUSY, CAPACITY, UPDATE_UNCERTAIN,
        LOCAL_PERMISSION_REQUIRED, PHONE_REQUIRED, BATTERY_UNAVAILABLE, STORAGE_ERROR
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

    static final class Reply {
        final int status;
        final String body;
        final Code transportFailure;

        Reply(int status, String body) {
            this(status, body, null);
        }

        Reply(int status, String body, Code transportFailure) {
            this.status = status;
            this.body = body;
            this.transportFailure = transportFailure;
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

    /**
     * Serializes a single phone battery reading. The request body, message ID
     * and expiry stay fixed for the lifetime of the sample, including retries.
     */
    static final class Sample {
        final long expiresAt;
        final String messageId = UUID.randomUUID().toString();
        final String body;

        Sample(String deviceId, int battery, long measuredAt) throws JSONException {
            if (!phoneId(deviceId) || battery < 0 || battery > 100 || measuredAt <= 0
                    || measuredAt > 9_007_199_254_740_991L - TTL_MS) throw new IllegalArgumentException();
            expiresAt = measuredAt + TTL_MS;
            body = new JSONObject().put("protocolVersion", 1).put("deviceId", deviceId)
                    .put("messageId", messageId).put("battery", battery)
                    .put("measuredAt", measuredAt).put("expiresAt", expiresAt).toString();
        }
    }

    private final Transport transport;
    private final LongSupplier now;
    private final Pause pause;

    HomeyRestClient(Transport transport, LongSupplier now, Pause pause) {
        this.transport = transport;
        this.now = now;
        this.pause = pause;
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

    /** Runs one identity, phone, or echo request. A null key omits authorization. */
    Result test(URI origin, String key, Operation operation) {
        if (operation == Operation.BATTERY) throw new IllegalArgumentException();
        String body = null;
        if (operation == Operation.ECHO) body = "{\"message\":\"hello\",\"battery\":78}";
        if (operation == Operation.INVALID_ECHO) body = "{\"message\":\"invalid\",\"battery\":-1}";
        return request(origin, key, operation, body, null, 15_000);
    }

    /**
     * Sends one sample and retries transport loss or temporary server rejections
     * within its original expiry. Checks cancellation before each attempt.
     * An uncertain update or an ambiguous HTTP error ends the operation.
     */
    Result upload(URI origin, String key, Sample sample, BooleanSupplier cancelled) {
        for (int attempt = 0; ; attempt++) {
            if (cancelled.getAsBoolean()) return Result.of(Code.CANCELLED, 0);
            long remaining = sample.expiresAt - now.getAsLong();
            if (remaining <= 0) return Result.of(Code.EXPIRED, 0);
            Result result = request(origin, key, Operation.BATTERY, sample.body, sample.messageId,
                    (int) Math.min(15_000, remaining));
            if (!retryable(result.code) || attempt == BACKOFF_MS.length
                    || sample.expiresAt - now.getAsLong() <= BACKOFF_MS[attempt]) return result;
            try {
                pause.sleep(BACKOFF_MS[attempt]);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return Result.of(Code.CANCELLED, result.status);
            }
        }
    }

    private static boolean retryable(Code code) {
        return code == Code.BUSY || code == Code.CAPACITY || code == Code.OFFLINE
                || code == Code.TIMEOUT || code == Code.TRANSPORT_LOSS;
    }

    private Result request(URI origin, String key, Operation operation, String body,
                           String messageId, int deadlineMs) {
        try {
            return decode(transport.send(origin, key, operation, body, deadlineMs), operation, messageId, key);
        } catch (SocketTimeoutException timeout) {
            return Result.of(Code.TIMEOUT, 0);
        } catch (UnknownHostException offline) {
            return Result.of(Code.OFFLINE, 0);
        } catch (SSLException tls) {
            return Result.of(Code.TLS_ERROR, 0);
        } catch (IOException lost) {
            return Result.of(Code.TRANSPORT_LOSS, 0);
        }
    }

    private static Result decode(Reply reply, Operation operation, String messageId, String key) {
        int status = reply.status;
        if (reply.transportFailure != null) return Result.of(reply.transportFailure, status);
        if (status == 401) return Result.of(Code.AUTH_REQUIRED, status);
        if (status == 403) return Result.of(Code.SCOPE_DENIED, status);
        if (status >= 300 && status < 400) return Result.of(Code.REDIRECT, status);
        if (status == 404) return Result.of(Code.ROUTE_ERROR, status);
        if (status < 200 || status >= 300) return Result.of(Code.HTTP_ERROR, status);

        try (JsonReader reader = new JsonReader(new StringReader(reply.body))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) return Result.of(Code.INVALID_RESPONSE, status);
            reader.skipValue();
            if (reader.peek() != JsonToken.END_DOCUMENT) return Result.of(Code.INVALID_RESPONSE, status);
            JSONObject json = new JSONObject(reply.body);
            if (!integer(json.opt("protocolVersion"), 1)) return Result.of(Code.INVALID_RESPONSE, status);
            switch (operation) {
                case INFO:
                    return identity(json, status, key);
                case ECHO:
                    JSONObject echo = json.optJSONObject("echo");
                    if (echo != null && "hello".equals(echo.opt("message")) && integer(echo.opt("battery"), 78)) {
                        return Result.of(Code.OK, status);
                    }
                    break;
                case PHONE:
                case BATTERY:
                    return accepted(json, status, operation, messageId);
                default:
                    break;
            }
        } catch (IOException | JSONException invalid) {
            return Result.of(Code.INVALID_RESPONSE, status);
        }
        return Result.of(Code.INVALID_RESPONSE, status);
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

    private static Result accepted(JSONObject json, int status, Operation operation, String messageId) {
        if (Boolean.FALSE.equals(json.opt("accepted"))) {
            JSONObject error = json.optJSONObject("error");
            return Result.of(error == null ? Code.INVALID_RESPONSE : errorCode(error.optString("code")), status);
        }
        if (Boolean.TRUE.equals(json.opt("accepted"))) {
            if (operation == Operation.PHONE && "single-phone-poc".equals(json.opt("authorization"))
                    && phoneId(json.optString("deviceId"))) {
                return new Result(Code.OK, status, null, json.optString("deviceId"));
            }
            if (operation == Operation.BATTERY && messageId.equals(json.opt("messageId"))
                    && json.opt("duplicate") instanceof Boolean) {
                return new Result(Code.OK, status, (Boolean) json.opt("duplicate"), null);
            }
        }
        return Result.of(Code.INVALID_RESPONSE, status);
    }

    private static boolean integer(Object value, int expected) {
        return value instanceof Integer && (Integer) value == expected;
    }

    private static Code errorCode(String value) {
        switch (value) {
            case "INVALID_REQUEST": case "UNKNOWN_DEVICE": case "SINGLE_PHONE_REQUIRED":
            case "DEVICE_UNAVAILABLE": case "EXPIRED": case "CLOCK_SKEW": case "STALE_SAMPLE":
            case "MESSAGE_CONFLICT": case "BUSY": case "CAPACITY": case "UPDATE_UNCERTAIN":
                return Code.valueOf(value);
            default:
                return Code.INVALID_RESPONSE;
        }
    }

    static String redact(String detail, String key) {
        return key == null || key.isEmpty() ? detail : detail.replace(key, "•••");
    }
}
