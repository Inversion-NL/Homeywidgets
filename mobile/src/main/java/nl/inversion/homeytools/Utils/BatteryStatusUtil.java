package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.text.TextUtils;

import java.util.Locale;

public final class BatteryStatusUtil {

    public static final String PREF_ENABLED = "pref_battery_status_enabled";
    public static final String PREF_INTERVAL_MINUTES = "pref_battery_status_interval_minutes";
    public static final String PREF_TIMESTAMP = "pref_battery_status_timestamp";
    public static final String PREF_LEVEL = "pref_battery_status_level";
    public static final String PREF_TEMPERATURE = "pref_battery_status_temperature";
    public static final String PREF_STATUS = "pref_battery_status_status";
    public static final String PREF_PLUGGED = "pref_battery_status_plugged";
    public static final String PREF_POWER_WATTS = "pref_battery_status_power_watts";
    public static final String PREF_HEALTH = "pref_battery_status_health";
    public static final String PREF_VOLTAGE = "pref_battery_status_voltage";
    public static final String PREF_TECHNOLOGY = "pref_battery_status_technology";
    public static final String PREF_CURRENT_AVERAGE = "pref_battery_status_current_average";
    public static final String PREF_CHARGE_COUNTER = "pref_battery_status_charge_counter";

    private BatteryStatusUtil() {
    }

    public static final class BatteryStatus {
        public int level = -1;
        public float temperatureCelsius = Float.NaN;
        public int status = BatteryManager.BATTERY_STATUS_UNKNOWN;
        public int plugged = 0;
        public double powerWatts = Double.NaN;
        public int health = BatteryManager.BATTERY_HEALTH_UNKNOWN;
        public int voltageMillivolts = -1;
        public String technology;
        public int averageCurrentMicroAmps = Integer.MIN_VALUE;
        public int chargeCounterMicroAmpHours = Integer.MIN_VALUE;
        public long timestamp = 0L;
    }

    public static BatteryStatus read(Context context) {
        BatteryStatus result = new BatteryStatus();
        Intent batteryIntent = context.registerReceiver(
                null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        if (batteryIntent == null) return result;

        int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0) {
            result.level = Math.round(level * 100f / scale);
        }

        result.status = batteryIntent.getIntExtra(
                BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        result.plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        result.health = batteryIntent.getIntExtra(
                BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
        result.voltageMillivolts = batteryIntent.getIntExtra(
                BatteryManager.EXTRA_VOLTAGE, -1);
        result.technology = batteryIntent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);

        int temperature = batteryIntent.getIntExtra(
                BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        if (temperature != Integer.MIN_VALUE) {
            result.temperatureCelsius = temperature / 10f;
        }

        BatteryManager batteryManager =
                (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        int currentMicroAmps = batteryManager == null
                ? Integer.MIN_VALUE
                : batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        if (batteryManager != null) {
            result.averageCurrentMicroAmps = batteryManager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            result.chargeCounterMicroAmpHours = batteryManager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        }
        if (currentMicroAmps != Integer.MIN_VALUE && result.voltageMillivolts > 0) {
            result.powerWatts = Math.abs((double) currentMicroAmps)
                    * result.voltageMillivolts / 1_000_000_000d;
        }

        result.timestamp = System.currentTimeMillis();
        return result;
    }

    public static void save(Context context, BatteryStatus status) {
        android.content.SharedPreferences preferences =
                android.preference.PreferenceManager.getDefaultSharedPreferences(context);
        android.content.SharedPreferences.Editor editor = preferences.edit()
                .putLong(PREF_TIMESTAMP, status.timestamp)
                .putInt(PREF_LEVEL, status.level)
                .putFloat(PREF_TEMPERATURE, status.temperatureCelsius)
                .putInt(PREF_STATUS, status.status)
                .putInt(PREF_PLUGGED, status.plugged)
                .putInt(PREF_HEALTH, status.health)
                .putInt(PREF_VOLTAGE, status.voltageMillivolts)
                .putInt(PREF_CURRENT_AVERAGE, status.averageCurrentMicroAmps)
                .putInt(PREF_CHARGE_COUNTER, status.chargeCounterMicroAmpHours);

        if (Double.isNaN(status.powerWatts)) {
            editor.remove(PREF_POWER_WATTS);
        } else {
            editor.putString(PREF_POWER_WATTS,
                    String.format(Locale.US, "%.4f", status.powerWatts));
        }
        if (TextUtils.isEmpty(status.technology)) {
            editor.remove(PREF_TECHNOLOGY);
        } else {
            editor.putString(PREF_TECHNOLOGY, status.technology);
        }
        editor.apply();
    }

    public static BatteryStatus readSaved(Context context) {
        android.content.SharedPreferences preferences =
                android.preference.PreferenceManager.getDefaultSharedPreferences(context);
        BatteryStatus result = new BatteryStatus();
        result.timestamp = preferences.getLong(PREF_TIMESTAMP, 0L);
        result.level = preferences.getInt(PREF_LEVEL, -1);
        result.temperatureCelsius = preferences.getFloat(PREF_TEMPERATURE, Float.NaN);
        result.status = preferences.getInt(
                PREF_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        result.plugged = preferences.getInt(PREF_PLUGGED, 0);
        result.health = preferences.getInt(
                PREF_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
        result.voltageMillivolts = preferences.getInt(PREF_VOLTAGE, -1);
        result.technology = preferences.getString(PREF_TECHNOLOGY, null);
        result.averageCurrentMicroAmps = preferences.getInt(
                PREF_CURRENT_AVERAGE, Integer.MIN_VALUE);
        result.chargeCounterMicroAmpHours = preferences.getInt(
                PREF_CHARGE_COUNTER, Integer.MIN_VALUE);

        String power = preferences.getString(PREF_POWER_WATTS, null);
        if (!TextUtils.isEmpty(power)) {
            try {
                result.powerWatts = Double.parseDouble(power);
            } catch (NumberFormatException ignored) {
                result.powerWatts = Double.NaN;
            }
        }
        return result;
    }

    public static void readAndSave(Context context) {
        save(context, read(context));
    }
}
