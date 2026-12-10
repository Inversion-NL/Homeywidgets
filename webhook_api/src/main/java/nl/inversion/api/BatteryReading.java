package nl.inversion.api;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;

/** A battery snapshot with explicit defaults for unavailable readings. */
public final class BatteryReading {
    public int level = -1;
    public float temperatureCelsius = Float.NaN;
    public int status = BatteryManager.BATTERY_STATUS_UNKNOWN;
    public int plugged = -1;
    public double powerWatts = Double.NaN;
    public int health = BatteryManager.BATTERY_HEALTH_UNKNOWN;
    public int voltageMillivolts = -1;
    public String technology;
    public int averageCurrentMicroAmps = Integer.MIN_VALUE;
    public int chargeCounterMicroAmpHours = Integer.MIN_VALUE;
    public int currentMicroAmps = Integer.MIN_VALUE;
    public long energyNanowattHours = -1L;
    public long chargeTimeMillis = -1L;
    public long timestamp = 0L;

    /** Reads the sticky battery broadcast and the properties supported by the device. */
    public static BatteryReading read(Context context) {
        BatteryReading result = new BatteryReading();
        Intent batteryIntent = context.registerReceiver(
                null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        if (batteryIntent == null || !batteryIntent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) return result;

        int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0 && level <= scale) {
            result.level = Math.round(level * 100f / scale);
        }

        result.status = batteryIntent.getIntExtra(
                BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        result.plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && batteryManager != null) {
            result.currentMicroAmps = batteryManager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            result.energyNanowattHours = batteryManager.getLongProperty(
                    BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                result.chargeTimeMillis = batteryManager.computeChargeTimeRemaining();
            }
            result.averageCurrentMicroAmps = batteryManager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            result.chargeCounterMicroAmpHours = batteryManager.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        }
        result.updatePower();

        result.timestamp = System.currentTimeMillis();
        return result;
    }

    /** Estimates the magnitude of battery power from current and voltage. */
    public void updatePower() {
        powerWatts = currentMicroAmps == Integer.MIN_VALUE || voltageMillivolts <= 0
                ? Double.NaN
                : Math.abs((double) currentMicroAmps) * voltageMillivolts / 1_000_000_000d;
    }
}
