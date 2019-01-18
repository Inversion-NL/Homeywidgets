package inversion.nl.homeywidgets.Services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import inversion.nl.homeywidgets.UI.DialogUtil;
import inversion.nl.homeywidgets.Utils.GeoUtil;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class BootUpReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context != null) {
            startGeofenceService(context);
            //WidgetUtils.RefreshWidgets(context);
            DialogUtil.simpleAlertDialog(context, "Boot up received", "Boot up received");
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