package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Result;

/** Delivers a single immutable snapshot and validates Homey's mutation receipt. */
final class SnapshotDelivery {
    private static final long[] BACKOFF_MS = {1000, 2000, 4000};
    private static final String[] PROGRESS = {"appliedMetrics", "unchangedMetrics",
            "uncertainMetrics", "notAppliedMetrics"};
    private static final Set<String> STATES = new HashSet<>(Arrays.asList(
            "unknown", "available", "unavailable", "not_shared", "uncertain", "stale"));

    private final HomeyRestClient client;
    private final LongSupplier now;
    private final HomeyRestClient.Pause pause;

    /** Uses the existing HTTPS client with injectable wall time and waiting for tests. */
    SnapshotDelivery(HomeyRestClient client, LongSupplier now, HomeyRestClient.Pause pause) {
        this.client = client;
        this.now = now;
        this.pause = pause;
    }

    /**
     * Retries only eligible failures within the original expiry and records actual attempts.
     *
     * @param binding verified origin, phone and key for this operation
     * @param sample immutable snapshot shared by all attempts
     * @param cancelled eligibility check for opt-out, selection changes and lifecycle cancellation
     * @param attempts counters for this logical upload
     * @return validated receipt or a safe failure code
     */
    Result upload(Binding binding, BatterySnapshot sample, BooleanSupplier cancelled, UploadAttempts attempts) {
        int status = 0;
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(
                Math.max(0, sample.expiresAt - now.getAsLong()));
        for (int attempt = 0; ; attempt++) {
            if (cancelled.getAsBoolean()) {
                return Result.of(attempts.count == 0 ? Code.CANCELLED : Code.REVOKED_IN_FLIGHT, status);
            }
            long remaining = remaining(sample, deadlineNanos);
            if (remaining <= 0) return Result.of(Code.EXPIRED, status);
            Reply reply = client.exchange(binding.origin, binding.key, Operation.SNAPSHOT,
                    sample.body, (int) Math.min(15_000, remaining));
            status = reply.status;
            attempts.add(reply, sample.touched.size() - sample.disabled.size());
            Result result = receipt(reply, sample);
            if (cancelled.getAsBoolean() && result.code != Code.AUTH_REQUIRED
                    && result.code != Code.SCOPE_DENIED && result.code != Code.SNAPSHOT_UNSUPPORTED
                    && result.code != Code.PARTIAL_UPDATE && result.code != Code.UPDATE_UNCERTAIN) {
                String detail = result.code.name() + (result.detail == null ? "" : "\n" + result.detail);
                return new Result(Code.REVOKED_IN_FLIGHT, result.status, result.duplicate, detail);
            }
            if (!retryable(result) || attempt == BACKOFF_MS.length) return result;
            long wait = BACKOFF_MS[attempt];
            if (result.code == Code.RATE_LIMITED) {
                long after = retryAfter(reply.retryAfter, now.getAsLong());
                wait = after >= 0 ? Math.max(wait, after)
                        : wait + ThreadLocalRandom.current().nextLong(250);
            }
            if (wait >= remaining(sample, deadlineNanos)) return Result.of(Code.EXPIRED, status);
            try {
                pause.sleep(wait);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return Result.of(Code.REVOKED_IN_FLIGHT, status);
            }
        }
    }

    /** Returns milliseconds before either the wall-clock expiry or monotonic deadline. */
    private long remaining(BatterySnapshot sample, long deadlineNanos) {
        return Math.min(sample.expiresAt - now.getAsLong(),
                TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime()));
    }

    /** Performs one protected status read and returns only validated metric names and states. */
    Result status(Binding binding) {
        if (binding.tuple == null) return Result.of(Code.PHONE_REQUIRED, 0);
        Reply reply;
        try {
            reply = client.exchange(binding.origin, binding.key, Operation.STATUS,
                    binding.tuple.envelope().toString(), 15_000);
        } catch (JSONException invalid) {
            return Result.of(Code.INVALID_REQUEST, 0);
        }
        Result failure = httpFailure(reply);
        if (failure != null) return failure;
        try {
            JSONObject json = envelope(reply);
            if (Boolean.FALSE.equals(json.opt("accepted"))) return rejection(json, reply.status);
            JSONObject metrics = json.getJSONObject("metrics");
            if (!binding.tuple.matches(json) || !epoch(json.opt("serverTime"))
                    || !Integer.valueOf(3_600_000).equals(json.opt("staleAfterMs"))
                    || metrics.length() != BatterySnapshot.NAMES.size()) throw new JSONException("Invalid status");
            StringBuilder states = new StringBuilder();
            for (String name : BatterySnapshot.NAMES) {
                JSONObject metric = metrics.getJSONObject(name);
                String state = metric.getString("state");
                Object when = metric.get("measuredAt");
                if (!STATES.contains(state) || (when != JSONObject.NULL && !epoch(when))) {
                    throw new JSONException("Invalid metric state");
                }
                if (states.length() != 0) states.append('\n');
                states.append(name).append(": ").append(state);
            }
            return new Result(Code.OK, reply.status, null, states.toString());
        } catch (IOException | JSONException invalid) {
            return Result.of(Code.INVALID_RESPONSE, reply.status);
        }
    }

    /** Validates HTTP, envelope, message UUID and disjoint result arrays against the submitted metrics. */
    static Result receipt(Reply reply, BatterySnapshot sample) {
        Result failure = httpFailure(reply);
        if (failure != null) return failure;
        try {
            JSONObject json = envelope(reply);
            boolean accepted = Boolean.TRUE.equals(json.opt("accepted"));
            Code code = accepted ? Code.OK : rejection(json, reply.status).code;
            if (json.has("messageId") && !sample.id.equals(json.opt("messageId"))) {
                throw new JSONException("Wrong message");
            }
            boolean progress = false;
            for (String field : PROGRESS) progress |= json.has(field);
            if (!accepted && code != Code.PARTIAL_UPDATE && !progress) {
                if (code == Code.UPDATE_UNCERTAIN && json.has("retryable")
                        && !Boolean.FALSE.equals(json.opt("retryable"))) throw new JSONException("Invalid retry");
                if (json.has("duplicate") && !(json.opt("duplicate") instanceof Boolean)) {
                    throw new JSONException("Invalid duplicate");
                }
                return new Result(code, reply.status, (Boolean) json.opt("duplicate"), null);
            }
            if (!(accepted || code == Code.PARTIAL_UPDATE || code == Code.UPDATE_UNCERTAIN || code == Code.EXPIRED)
                    || !sample.id.equals(json.opt("messageId")) || !(json.opt("duplicate") instanceof Boolean)
                    || (!accepted && !Boolean.FALSE.equals(json.opt("retryable")))) {
                throw new JSONException("Invalid receipt");
            }
            Set<String> returned = new HashSet<>();
            StringBuilder details = new StringBuilder();
            for (int index = 0; index < PROGRESS.length; index++) {
                String field = PROGRESS[index];
                JSONArray names = json.getJSONArray(field);
                if (accepted && index >= 2 && names.length() != 0) throw new JSONException("Invalid success");
                details.append(field).append(": ");
                for (int i = 0; i < names.length(); i++) {
                    String name = names.getString(i);
                    if (!sample.touched.contains(name) || !returned.add(name)) throw new JSONException("Invalid metric");
                    if (i != 0) details.append(", ");
                    details.append(name);
                }
                details.append('\n');
            }
            if (!returned.equals(sample.touched)) throw new JSONException("Incomplete receipt");
            return new Result(code, reply.status, (Boolean) json.opt("duplicate"), details.toString().trim());
        } catch (IOException | JSONException invalid) {
            return Result.of(Code.INVALID_RESPONSE, reply.status);
        }
    }

    /** Reads one strict v1 JSON object with a boolean accepted field. */
    private static JSONObject envelope(Reply reply) throws IOException, JSONException {
        JSONObject json = HomeyRestClient.strictObject(reply.body);
        if (!Integer.valueOf(1).equals(json.opt("protocolVersion"))
                || !(json.opt("accepted") instanceof Boolean)) throw new JSONException("Invalid envelope");
        return json;
    }

    /** Decodes a known server error code without reflecting arbitrary response text. */
    private static Result rejection(JSONObject json, int status) throws JSONException {
        return Result.of(HomeyRestClient.errorCode(json.getJSONObject("error").getString("code")), status);
    }

    /** Maps transport and non-success HTTP results before decoding an application receipt. */
    private static Result httpFailure(Reply reply) {
        int status = reply.status;
        if (reply.transportFailure != null) return Result.of(reply.transportFailure, status);
        if (status == 401) return Result.of(Code.AUTH_REQUIRED, status);
        if (status == 403) return Result.of(Code.SCOPE_DENIED, status);
        if (status == 404) return Result.of(Code.SNAPSHOT_UNSUPPORTED, status);
        if (status == 429) return Result.of(Code.RATE_LIMITED, status);
        if (status >= 300 && status < 400) return Result.of(Code.REDIRECT, status);
        return status < 200 || status >= 300 ? Result.of(Code.HTTP_ERROR, status) : null;
    }

    /** Allows temporary transport, rate, capacity and busy failures to retry the same UUID. */
    private static boolean retryable(Result result) {
        switch (result.code) {
            case BUSY: case CAPACITY: case TIMEOUT: case OFFLINE: case TRANSPORT_LOSS: case RATE_LIMITED:
                return true;
            case HTTP_ERROR:
                return result.status >= 500 && result.status <= 599;
            default:
                return false;
        }
    }

    /** Returns the required delay in milliseconds, minus one for an invalid header, or a saturated delay on overflow. */
    static long retryAfter(String header, long now) {
        if (header == null) return -1;
        String raw = header.trim();
        if (raw.matches("[0-9]+")) {
            try {
                return Math.multiplyExact(Long.parseLong(raw), 1000);
            } catch (NumberFormatException | ArithmeticException overflow) {
                return Long.MAX_VALUE;
            }
        }
        try {
            return Math.max(0, ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli() - now);
        } catch (DateTimeParseException | ArithmeticException invalid) {
            // HTTP-date recipients also accept the two obsolete HTTP-date formats.
            TimeZone gmt = TimeZone.getTimeZone("GMT");
            Calendar window = Calendar.getInstance(gmt, Locale.US);
            window.setTimeInMillis(now);
            int firstYear = window.get(Calendar.YEAR) - 49;
            window.clear();
            window.set(firstYear, Calendar.JANUARY, 1);
            for (String pattern : new String[]{"EEEE, dd-MMM-yy HH:mm:ss 'GMT'", "EEE MMM d HH:mm:ss yyyy"}) {
                SimpleDateFormat parser = new SimpleDateFormat(pattern, Locale.US);
                parser.setLenient(false);
                parser.setTimeZone(gmt);
                parser.set2DigitYearStart(window.getTime());
                ParsePosition position = new ParsePosition(0);
                Date parsed = parser.parse(raw, position);
                if (parsed != null && position.getIndex() == raw.length()) {
                    return Math.max(0, parsed.getTime() - now);
                }
            }
            return -1;
        }
    }

    /** Checks a positive, safe-integer epoch-millisecond value. */
    private static boolean epoch(Object value) {
        if (!(value instanceof Integer || value instanceof Long)) return false;
        long time = ((Number) value).longValue();
        return time > 0 && time <= 9_007_199_254_740_991L;
    }
}
