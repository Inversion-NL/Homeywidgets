package nl.inversion.homeywidgets.Services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import nl.inversion.homeywidgets.Utils.BatteryUtil;

public class BatteryStatusReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        // TODO: This method is called when the BroadcastReceiver is receiving
        // an Intent broadcast.

        int batteryLevel = BatteryUtil.getBatteryPercentage(context);

        throw new UnsupportedOperationException("Not yet implemented");
    }
}