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
            String BATTERY_DEVICE_NAME = "battery_device_name";
        }
    }
}