package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.os.BatteryManager;
import android.text.TextUtils;

import java.util.Locale;

import nl.inversion.api.BatteryReading;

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

    private static final String PREF_CURRENT = "pref_battery_status_current";
    private static final String PREF_ENERGY = "pref_battery_status_energy";
    private static final String PREF_CHARGE_TIME = "pref_battery_status_charge_time";

    private BatteryStatusUtil() {
    }

    public static void save(Context context, BatteryReading status) {
        android.content.SharedPreferences preferences =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        android.content.SharedPreferences.Editor editor = preferences.edit()
                .putLong(PREF_TIMESTAMP, status.timestamp)
                .putInt(PREF_LEVEL, status.level)
                .putFloat(PREF_TEMPERATURE, status.temperatureCelsius)
                .putInt(PREF_STATUS, status.status)
                .putInt(PREF_PLUGGED, status.plugged)
                .putInt(PREF_HEALTH, status.health)
                .putInt(PREF_VOLTAGE, status.voltageMillivolts)
                .putInt(PREF_CURRENT_AVERAGE, status.averageCurrentMicroAmps)
                .putInt(PREF_CHARGE_COUNTER, status.chargeCounterMicroAmpHours)
                .putInt(PREF_CURRENT, status.currentMicroAmps)
                .putLong(PREF_ENERGY, status.energyNanowattHours)
                .putLong(PREF_CHARGE_TIME, status.chargeTimeMillis);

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

    public static BatteryReading readSaved(Context context) {
        android.content.SharedPreferences preferences =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        BatteryReading result = new BatteryReading();
        result.timestamp = preferences.getLong(PREF_TIMESTAMP, 0L);
        result.level = preferences.getInt(PREF_LEVEL, -1);
        result.temperatureCelsius = preferences.getFloat(PREF_TEMPERATURE, Float.NaN);
        result.status = preferences.getInt(
                PREF_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        result.plugged = preferences.getInt(PREF_PLUGGED, -1);
        result.health = preferences.getInt(
                PREF_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
        result.voltageMillivolts = preferences.getInt(PREF_VOLTAGE, -1);
        result.technology = preferences.getString(PREF_TECHNOLOGY, null);
        result.averageCurrentMicroAmps = preferences.getInt(
                PREF_CURRENT_AVERAGE, Integer.MIN_VALUE);
        result.chargeCounterMicroAmpHours = preferences.getInt(
                PREF_CHARGE_COUNTER, Integer.MIN_VALUE);

        result.currentMicroAmps = preferences.getInt(PREF_CURRENT, Integer.MIN_VALUE);
        result.energyNanowattHours = preferences.getLong(PREF_ENERGY, -1L);
        result.chargeTimeMillis = preferences.getLong(PREF_CHARGE_TIME, -1L);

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
        save(context, BatteryReading.read(context));
    }
}
