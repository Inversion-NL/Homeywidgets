package nl.inversion.homeytools.Tools.BatteryStatus;

import android.content.Context;
import android.os.BatteryManager;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.R;

/** Formats and binds the battery values for a single device. */
final class BatteryStatusAdapter {
    private final Context context;
    private final List<String> values = new ArrayList<>();

    BatteryStatusAdapter(Context context, BatteryReading status) {
        this.context = context;
        values.add(status.level < 0 || status.level > 100
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_percentage, status.level));
        values.add(Float.isNaN(status.temperatureCelsius)
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.tools_battery_temperature,
                        status.temperatureCelsius, status.temperatureCelsius * 9f / 5f + 32f));
        values.add(chargingLabel(status.status));
        values.add(Double.isNaN(status.powerWatts)
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_power, status.powerWatts));
        values.add(chargerLabel(status.plugged));
        values.add(healthLabel(status.health));
        values.add(status.voltageMillivolts <= 0
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_voltage,
                        status.voltageMillivolts / 1000f));
        values.add(status.technology == null || status.technology.trim().isEmpty()
                ? context.getString(R.string.batteryStatus_unknown)
                : status.technology);
        values.add(status.averageCurrentMicroAmps == Integer.MIN_VALUE
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_current,
                        status.averageCurrentMicroAmps / 1000f));
        values.add(status.chargeCounterMicroAmpHours < 0
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_charge,
                        status.chargeCounterMicroAmpHours / 1000f));

        values.add(status.currentMicroAmps == Integer.MIN_VALUE
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_current, status.currentMicroAmps / 1000f));
        values.add(status.energyNanowattHours < 0
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_energy, status.energyNanowattHours / 1_000_000_000d));
        values.add(status.chargeTimeMillis < 0
                ? context.getString(R.string.batteryStatus_unknown)
                : DateUtils.formatElapsedTime(status.chargeTimeMillis / 1000L));
    }

    private String chargingLabel(int status) {
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING:
                return context.getString(R.string.batteryStatus_charging);
            case BatteryManager.BATTERY_STATUS_FULL:
                return context.getString(R.string.batteryStatus_full);
            case BatteryManager.BATTERY_STATUS_DISCHARGING:
                return context.getString(R.string.batteryStatus_discharging);
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING:
                return context.getString(R.string.batteryStatus_not_charging);
            default:
                return context.getString(R.string.batteryStatus_unknown);
        }
    }

    private String healthLabel(int health) {
        switch (health) {
            case BatteryManager.BATTERY_HEALTH_GOOD:
                return context.getString(R.string.batteryStatus_health_good);
            case BatteryManager.BATTERY_HEALTH_OVERHEAT:
                return context.getString(R.string.batteryStatus_health_overheat);
            case BatteryManager.BATTERY_HEALTH_DEAD:
                return context.getString(R.string.batteryStatus_health_dead);
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE:
                return context.getString(R.string.batteryStatus_health_over_voltage);
            case BatteryManager.BATTERY_HEALTH_COLD:
                return context.getString(R.string.batteryStatus_health_cold);
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE:
                return context.getString(R.string.batteryStatus_health_failure);
            default:
                return context.getString(R.string.batteryStatus_unknown);
        }
    }

    private String chargerLabel(int plugged) {
        switch (plugged) {
            case 0:
                return context.getString(R.string.batteryStatus_charger_none);
            case BatteryManager.BATTERY_PLUGGED_AC:
                return context.getString(R.string.batteryStatus_charger_ac);
            case BatteryManager.BATTERY_PLUGGED_USB:
                return context.getString(R.string.batteryStatus_charger_usb);
            case BatteryManager.BATTERY_PLUGGED_WIRELESS:
                return context.getString(R.string.batteryStatus_charger_wireless);
            case BatteryManager.BATTERY_PLUGGED_DOCK:
                return context.getString(R.string.batteryStatus_charger_dock);
            default:
                return context.getString(R.string.batteryStatus_unknown);
        }
    }

    View createRow(BatteryMetric metric, String source, Set<String> selected, ViewGroup parent) {
        View row = LayoutInflater.from(context).inflate(R.layout.row_battery_status, parent, false);
        ((ImageView) row.findViewById(R.id.battery_icon)).setImageResource(metric.icon);
        ((TextView) row.findViewById(R.id.battery_item)).setText(metric.label);
        ((TextView) row.findViewById(R.id.battery_value)).setText(values.get(metric.ordinal()));

        String key = BatterySelection.selectionKey(source, metric);
        SwitchCompat toggle = row.findViewById(R.id.battery_metric_switch);
        toggle.setContentDescription(context.getString(metric.label));
        toggle.setChecked(selected.contains(key));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked) selected.add(key);
            else selected.remove(key);
        });
        return row;
    }
}
