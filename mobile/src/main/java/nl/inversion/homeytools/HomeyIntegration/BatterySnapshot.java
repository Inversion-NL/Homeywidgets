package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.Tools.BatteryStatus.BatteryMetric;

/** One immutable battery-snapshot-1 request. Metric values never go into the diagnostic history. */
final class BatterySnapshot {
    /** Canonical maximum byte size of the compact UTF-8 request. */
    static final int MAX_BYTES = 4096;
    static final Set<String> NAMES;

    static {
        Set<String> keys = new LinkedHashSet<>();
        for (BatteryMetric metric : BatteryMetric.values()) keys.add(metric.key);
        NAMES = Collections.unmodifiableSet(keys);
    }

    final String id = UUID.randomUUID().toString();
    final long measuredAt;
    /** Immutable epoch-millisecond deadline shared by every attempt. */
    final long expiresAt;
    final String body;
    final int bytes;
    /** Canonical union of measurement and withdrawal keys used to validate receipts. */
    final Set<String> touched;
    final Set<String> disabled;
    /** Included readings with known values, excluding nulls, unknown enums and withdrawals. */
    final int available;
    /** Percentage included in this authorized sample, or -1 if unavailable or not selected. */
    final int percentage;

    /**
     * Serializes one compact immutable request with distinct measured and disabled keys.
     *
     * @param binding confirmed Homey phone routing tuple
     * @param measuredAt epoch milliseconds for all included metrics
     * @param reading single current source or null for a disable-only frame
     * @param selected saved phone metrics to serialize
     * @param disabled withdrawn canonical metric names
     * @throws IllegalArgumentException for invalid time, identity, selection or payload size
     * @throws JSONException if the envelope cannot be serialized
     */
    BatterySnapshot(PhoneBindingProtocol.Binding binding, long measuredAt, BatteryReading reading,
                    Set<BatteryMetric> selected, Set<String> disabled) throws JSONException {
        if (binding == null || measuredAt <= 0
                || measuredAt > 9_007_199_254_740_991L - HomeyRestClient.TTL_MS
                || !NAMES.containsAll(disabled) || (selected.isEmpty() && disabled.isEmpty())) {
            throw new IllegalArgumentException();
        }
        this.measuredAt = measuredAt;
        expiresAt = measuredAt + HomeyRestClient.TTL_MS;
        this.disabled = Collections.unmodifiableSet(new LinkedHashSet<>(disabled));
        Set<String> all = new LinkedHashSet<>(disabled);
        JSONObject metrics = new JSONObject();
        int count = 0;
        for (BatteryMetric metric : selected) {
            if (!all.add(metric.key)) throw new IllegalArgumentException();
            Object value = reading == null ? JSONObject.NULL : value(metric, reading);
            boolean unknownEnum = "unknown".equals(value) && (metric == BatteryMetric.CHARGING
                    || metric == BatteryMetric.CHARGER || metric == BatteryMetric.HEALTH);
            if (value != JSONObject.NULL && !unknownEnum) count++;
            metrics.put(metric.key, value);
        }
        available = count;
        percentage = metrics.optInt("battery_percent", -1);
        touched = Collections.unmodifiableSet(all);
        JSONObject request = binding.envelope()
                .put("messageId", id).put("measuredAt", measuredAt).put("expiresAt", expiresAt)
                .put("metrics", metrics);
        if (!disabled.isEmpty()) request.put("disabledMetrics", new JSONArray(disabled));
        body = request.toString();
        bytes = body.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) throw new IllegalArgumentException();
    }

    /** Returns pretty JSON with identifying UUIDs removed for local diagnostics. */
    String preview() throws JSONException {
        return new JSONObject(body).put("deviceId", "<redacted>").put("installationId", "<redacted>").put("messageId", "<redacted>").toString(2);
    }

    /** Maps a raw Android reading to its canonical wire unit or JSON null for invalid or missing values. */
    static Object value(BatteryMetric metric, BatteryReading r) {
        switch (metric) {
            case LEVEL: return r.level >= 0 && r.level <= 100 ? r.level : JSONObject.NULL;
            case TEMPERATURE: return bounded(Double.parseDouble(Float.toString(r.temperatureCelsius)), -50, 150);
            case CHARGING: return enumAt(r.status, "unknown", "unknown", "charging", "discharging", "not_charging", "full");
            case POWER: return bounded(r.powerWatts, 0, 1000);
            case CHARGER:
                switch (r.plugged) {
                    case -1: return JSONObject.NULL;
                    case 0: return "none";
                    case 1: return "ac";
                    case 2: return "usb";
                    case 4: return "wireless";
                    case 8: return "dock";
                    default: return "unknown";
                }
            case HEALTH: return enumAt(r.health, "unknown", "unknown", "good", "overheat",
                    "dead", "over_voltage", "unspecified_failure", "cold");
            case VOLTAGE: return bounded(r.voltageMillivolts / 1000d, 0.001, 30);
            case TECHNOLOGY:
                String value = r.technology == null ? "" : r.technology.trim();
                return value.matches("[A-Za-z0-9][A-Za-z0-9 ._+()/-]{0,31}") ? value : JSONObject.NULL;
            case AVERAGE_CURRENT: return bounded(r.averageCurrentMicroAmps / 1000d, -100000, 100000);
            case CHARGE: return bounded(r.chargeCounterMicroAmpHours / 1000d, 0, 1000000);
            case CURRENT: return bounded(r.currentMicroAmps / 1000d, -100000, 100000);
            case ENERGY: return bounded(r.energyNanowattHours / 1e9, 0, 10000);
            case CHARGE_TIME:
                long seconds = r.chargeTimeMillis / 1000;
                return r.chargeTimeMillis >= 0 && seconds <= 604800 ? seconds : JSONObject.NULL;
            default: throw new AssertionError(metric);
        }
    }

    /** Keeps finite, in-range wire measurements without clamping. */
    private static Object bounded(double value, double min, double max) {
        return Double.isFinite(value) && value >= min && value <= max ? value : JSONObject.NULL;
    }

    /** Maps a platform integer to its canonical enum or unknown for unrecognized Android values. */
    private static String enumAt(int value, String... names) {
        return value >= 0 && value < names.length ? names[value] : "unknown";
    }
}
