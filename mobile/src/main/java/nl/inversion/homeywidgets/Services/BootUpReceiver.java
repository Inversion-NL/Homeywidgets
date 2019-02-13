package nl.inversion.homeywidgets.Services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import nl.inversion.homeywidgets.Utils.WidgetUtil;
import timber.log.Timber;

public class BootUpReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {

        if (intent.getAction() != null) {
            switch(intent.getAction()){
                case Intent.ACTION_BOOT_COMPLETED:
                    if (context != null) {
                        startGeofenceService(context);
                        WidgetUtil.RefreshAllWidgets(context);
                    }
                    break;
            }
        }
    }

    private void startGeofenceService(Context context) {
        SharedPrefHelper mSharedPrefHelper = new SharedPrefHelper(context);
        if (mSharedPrefHelper.isGeofenceEnabled()) {
            GeoUtil.geofencesAlreadyRegistered = false;
            new GeoUtil(context).AddGeofences();
            Timber.i("Boot up received, starting geofences");
        }
    }
}