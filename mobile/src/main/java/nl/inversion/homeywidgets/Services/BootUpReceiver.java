package nl.inversion.homeywidgets.Services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.WidgetUtil;
import timber.log.Timber;

public class BootUpReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {

        if (intent.getAction() != null) {
            //noinspection SwitchStatementWithTooFewBranches
            switch(intent.getAction()){
                case Intent.ACTION_BOOT_COMPLETED:
                    if (context != null) {
                        startGeofenceService(context);
                        new WidgetUtil(context).RefreshAllWidgets();
                    }
                    break;
            }
        }
    }

    private void startGeofenceService(Context context) {
        GeoUtil geoUtil = new GeoUtil(context);

        if (geoUtil.isGeofenceEnabled()) {
            GeoUtil.geofencesAlreadyRegistered = false;
            geoUtil.startGeofences();
            Timber.i("Boot up received, starting geofences");
        }
    }
}