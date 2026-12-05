package nl.inversion.homeytools.BatteryStatus;

import android.content.Context;
import android.os.BatteryManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusUtil;

public class BatteryStatusAdapter extends BaseAdapter {

    private final Context context;
    private final List<String> labels = new ArrayList<>();
    private final List<String> values = new ArrayList<>();
    private final List<String> times = new ArrayList<>();

    public BatteryStatusAdapter(Context context) {
        this.context = context;
        labels.add(context.getString(R.string.batteryStatus_item_level));
        labels.add(context.getString(R.string.batteryStatus_item_temperature));
        labels.add(context.getString(R.string.batteryStatus_item_charging));
        labels.add(context.getString(R.string.batteryStatus_item_power));
        labels.add(context.getString(R.string.batteryStatus_item_charger_type));
        labels.add(context.getString(R.string.batteryStatus_item_health));
        labels.add(context.getString(R.string.batteryStatus_item_voltage));
        labels.add(context.getString(R.string.batteryStatus_item_technology));
        labels.add(context.getString(R.string.batteryStatus_item_average_current));
        labels.add(context.getString(R.string.batteryStatus_item_charge_remaining));
        reload();
    }

    public void reload() {
        BatteryStatusUtil.BatteryStatus status = BatteryStatusUtil.readSaved(context);
        String time = status.timestamp == 0L
                ? context.getString(R.string.batteryStatus_unknown)
                : DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(new Date(status.timestamp));

        values.clear();
        values.add(status.level < 0
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_percentage, status.level));
        values.add(Float.isNaN(status.temperatureCelsius)
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_temperature,
                        status.temperatureCelsius));
        values.add(chargingLabel(status.status));
        values.add(Double.isNaN(status.powerWatts)
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_power, status.powerWatts));
        values.add(chargerLabel(status.plugged));
        values.add(healthLabel(status.health));
        values.add(status.voltageMillivolts < 0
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
        values.add(status.chargeCounterMicroAmpHours == Integer.MIN_VALUE
                ? context.getString(R.string.batteryStatus_unknown)
                : context.getString(R.string.batteryStatus_charge,
                        status.chargeCounterMicroAmpHours / 1000f));

        times.clear();
        for (int i = 0; i < labels.size(); i++) {
            times.add(time);
        }
        notifyDataSetChanged();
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

    @Override
    public int getCount() {
        return labels.size();
    }

    @Override
    public Object getItem(int position) {
        return labels.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView == null
                ? LayoutInflater.from(context).inflate(R.layout.row_battery_status, parent, false)
                : convertView;
        ((TextView) view.findViewById(R.id.battery_item)).setText(labels.get(position));
        ((TextView) view.findViewById(R.id.battery_value)).setText(values.get(position));
        ((TextView) view.findViewById(R.id.battery_time)).setText(times.get(position));
        return view;
    }
}
