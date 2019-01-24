package nl.inversion.homeywidgets.Utils;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

import java.util.List;

import androidx.core.app.ActivityCompat;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Services.GeofenceTransitionIntentService;
import timber.log.Timber;

public class GeoUtil {


    public static boolean geofencesAlreadyRegistered = false;
    private Context mContext;
    @SuppressWarnings("FieldCanBeLocal")

    private SharedPrefHelper sharedPrefHelper;
    private GeofencingClient mGeofencingClient;
    private PendingIntent mGeofencePendingIntent;

    public GeoUtil(Context mContext) {
        this.mContext = mContext;
        this.sharedPrefHelper = new SharedPrefHelper(mContext);

        mGeofencePendingIntent = null;
        mGeofencingClient = LocationServices.getGeofencingClient(mContext);
    }

    /**
     * Remove the active Geofences from the client
     */
    @SuppressWarnings("WeakerAccess")
    public void RemoveGeofences() {
        Timber.i("Removing Geofences");
        if (mGeofencingClient != null)
            mGeofencingClient.removeGeofences(getGeofencePendingIntent());
    }

    /**
     * Add the Geofences to the client
     */
    public void AddGeofences() {
        if (sharedPrefHelper.isGeofenceEnabled()) {
            if (PermissionUtil.canAccessLocation(mContext)) {
                final List<Geofence> mGeofenceList = sharedPrefHelper.getEnabledGeofences();
                if (mGeofenceList != null && mGeofenceList.size() > 0) {
                    if (ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                        return;
                    Timber.i("Starting Geofences");
                    if (mGeofencingClient != null) {
                        RemoveGeofences(); //clear existing ones
                        mGeofencingClient.addGeofences(getGeofencingRequest(mGeofenceList), getGeofencePendingIntent());
                    }
                }
            } else {
                sharedPrefHelper.setGeofenceEnabled(false);
                Toast.makeText(mContext, R.string.geofencing_noPermission, Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * Gets a PendingIntent to send with the request to add or remove Geofences. Location Services
     * issues the Intent inside this PendingIntent whenever a geofence transition occurs for the
     * current list of geofences.
     *
     * @return A PendingIntent for the IntentService that handles geofence transitions.
     */
    private PendingIntent getGeofencePendingIntent() {
        // Reuse the PendingIntent if we already have it.
        if (mGeofencePendingIntent != null) {
            return mGeofencePendingIntent;
        }

        Intent intent = new Intent(mContext, GeofenceTransitionIntentService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(mContext, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        } else {
            return PendingIntent.getService(mContext, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        }
    }

    /**
     * Builds and returns a GeofencingRequest. Specifies the list of geofences to be monitored.
     * Also specifies how the geofence notifications are initially triggered.
     */
    private GeofencingRequest getGeofencingRequest(List<Geofence> mGeofenceList) {
        GeofencingRequest.Builder builder = new GeofencingRequest.Builder();
        builder.setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_DWELL);
        builder.addGeofences(mGeofenceList);
        return builder.build();
    }

}