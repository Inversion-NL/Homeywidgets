package nl.inversion.homeytools.Tools.BatteryStatus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import nl.inversion.homeytools.Utils.BatteryUtil;

public class BatteryStatusReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        int batteryLevel = BatteryUtil.getBatteryPercentage(context);
        timber.log.Timber.d("Battery status changed: %d%%", batteryLevel);
    }
}