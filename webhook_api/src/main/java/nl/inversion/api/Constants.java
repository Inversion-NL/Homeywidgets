package nl.inversion.api;

@SuppressWarnings("HardCodedStringLiteral")
public class Constants {

    public interface BROADCAST {
        interface MESSAGE {
            int DATA_UPDATED = 0;
        }

        interface PATH {
            String MESSAGE = "message";
        }
    }

    public interface WEAR {
        interface INTENT {
            String DATA_UPDATED = "data_updated";
        }
        interface PATH {
            String WEBHOOK_EVENTS = "/webhookEvents";
            String WEBHOOK_EVENTS_REQUEST = "/webhookEvents/request";
            String WEBHOOK_START = "/webhookStart";
            String BATTERY_STATUS = "/wearBatteryStatus";
        }
        interface DATA {
            String ID = "nl.inversion.homeywidgets.send_watch_message";
            String TIME = "nl.inversion.homeywidgets.time";
            String WEBHOOK_LIST = "nl.inversion.homeywidgets.webhooks";
            String WEBHOOK_ID = "nl.inversion.homeywidgets.webhook_id";
            String BATTERY_LEVEL_PERCENT = "battery_level_percent";
            String BATTERY_SHARING_ENABLED = "battery_sharing_enabled";
            String BATTERY_DEVICE_NAME = "battery_device_name";
            String BATTERY_TEMPERATURE = "battery_temperature";
            String BATTERY_CHARGING_STATUS = "battery_charging_status";
            String BATTERY_PLUGGED = "battery_plugged";
            String BATTERY_HEALTH = "battery_health";
            String BATTERY_VOLTAGE = "battery_voltage";
            String BATTERY_TECHNOLOGY = "battery_technology";
            String BATTERY_CURRENT = "battery_current";
            String BATTERY_AVERAGE_CURRENT = "battery_average_current";
            String BATTERY_CHARGE_COUNTER = "battery_charge_counter";
            String BATTERY_ENERGY = "battery_energy";
            String BATTERY_CHARGE_TIME = "battery_charge_time";
        }
    }
}