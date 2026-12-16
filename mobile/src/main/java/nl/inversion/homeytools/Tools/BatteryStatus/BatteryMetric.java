package nl.inversion.homeytools.Tools.BatteryStatus;

import nl.inversion.homeytools.R;

/** Identifies the existing battery UI settings and their canonical wire keys. */
public enum BatteryMetric {
    LEVEL(R.string.batteryStatus_item_level, R.drawable.ic_battery_battery,
            "battery_percent"),
    TEMPERATURE(R.string.batteryStatus_item_temperature, R.drawable.ic_battery_temperature,
            "temperature_c"),
    CHARGING(R.string.batteryStatus_item_charging, R.drawable.ic_battery_bolt,
            "charging_status"),
    POWER(R.string.batteryStatus_item_power, R.drawable.ic_battery_plug,
            "power_w"),
    CHARGER(R.string.batteryStatus_item_charger_type, R.drawable.ic_battery_charger,
            "charger_type"),
    HEALTH(R.string.batteryStatus_item_health, R.drawable.ic_battery_heart,
            "battery_health"),
    VOLTAGE(R.string.batteryStatus_item_voltage, R.drawable.ic_battery_pulse,
            "voltage_v"),
    TECHNOLOGY(R.string.batteryStatus_item_technology, R.drawable.ic_battery_layers,
            "technology"),
    AVERAGE_CURRENT(R.string.batteryStatus_item_average_current, R.drawable.ic_battery_pulse,
            "average_current_ma"),
    CHARGE(R.string.batteryStatus_item_charge_remaining, R.drawable.ic_battery_battery,
            "remaining_charge_mah"),
    CURRENT(R.string.batteryStatus_item_current, R.drawable.ic_battery_pulse,
            "current_ma"),
    ENERGY(R.string.batteryStatus_item_energy, R.drawable.ic_battery_bolt,
            "remaining_energy_wh"),
    CHARGE_TIME(R.string.batteryStatus_item_charge_time, R.drawable.ic_battery_clock,
            "time_until_full_seconds");

    final int label;
    final int icon;
    /** Canonical JSON metric name and suffix of the saved per-device selection. */
    public final String key;

    /** Associates one stable wire key with an existing label and icon. */
    BatteryMetric(int label, int icon, String key) {
        this.label = label;
        this.icon = icon;
        this.key = key;
    }
}
