package nl.inversion.homeywidgets.Utils;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Services.GeofenceTransitionIntentService;
import nl.inversion.homeywidgets.containers.LocationInfo;
import timber.log.Timber;

public class GeoUtil {

    @SuppressWarnings("HardCodedStringLiteral")
    public static final String PREF_GEOFENCE_ENABLED = "pref_geofenceEnabled";
    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_GEOFENCE_NOTIFICATIONS_ENABLED = "pref_geofenceNotificationEnabled";
    @SuppressWarnings({"HardCodedStringLiteral", "FieldCanBeLocal"})
    private final String PREF_GEOFENCE_NOTIFICATIONS_VIBRATE = "pref_geofenceNotification_vibrate";
    @SuppressWarnings({"HardCodedStringLiteral", "FieldCanBeLocal"})
    private final String PREF_GEOFENCE_ERROR_NOTIFICATIONS_ENABLED = "pref_notification_sound_error";
    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_GEOFENCE_LOCATIONS = "pref_GeofenceLocations";

    public static boolean geofencesAlreadyRegistered = false;
    private final Context context;

    private final SharedPreferences prefs;
    private final SharedPreferences.Editor editor;

    private final GeofencingClient mGeofencingClient;
    private final PendingIntent mGeofencePendingIntent;

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("CommitPrefEdits")
    public GeoUtil(Context context) {
        this.context = context;

        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = prefs.edit();

        mGeofencePendingIntent = null;
        mGeofencingClient = LocationServices.getGeofencingClient(context);
    }

    /**
     * Remove the active Geofences from the client
     */
    public void RemoveGeofences() {
        Timber.i("Removing Geofences");
        if (mGeofencingClient != null)
            mGeofencingClient.removeGeofences(getGeofencePendingIntent());
    }

    /**
     * Add the Geofences to the client and start them
     */
    public void startGeofences() {
        if (isGeofenceEnabled()) {
            final List<Geofence> mGeofenceList = getEnabledGeofences();
            if (mGeofenceList != null && mGeofenceList.size() > 0) {
                if (ActivityCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    return;
                if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Access background location required for SDK29 and higher
                    // https://developer.android.com/training/location/geofencing#RequestGeofences
                    if (ActivityCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED)
                        return;
                }

                Timber.i("Starting Geofences");
                if (mGeofencingClient != null) {
                    RemoveGeofences(); //clear existing ones
                    mGeofencingClient.addGeofences(getGeofencingRequest(mGeofenceList), getGeofencePendingIntent());
                }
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

        Intent intent = new Intent(context, GeofenceTransitionIntentService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        } else {
            return PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT);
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

    public boolean isGeofenceNotificationsEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, false);
    }

    @SuppressWarnings({"unused", "RedundantSuppression"})
    public void setGeofenceNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, enabled);
        editor.apply();
    }

    public boolean isGeofenceWebhookErrorNotificationEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ERROR_NOTIFICATIONS_ENABLED, false);
    }

    public boolean isGeofenceEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ENABLED, false);
    }

    @SuppressWarnings("SameParameterValue")
    public void setGeofenceEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_ENABLED, enabled);
        editor.apply();
    }

    public List<Geofence> getEnabledGeofences() {
        final List<Geofence> mGeofenceList = new ArrayList<>();
        final List<LocationInfo> locations = getLocations();

        if (locations == null) return null;

        for (LocationInfo locationInfo : locations)
            if (locationInfo.isEnabled())
                mGeofenceList.add(locationInfo.toGeofence());
        return mGeofenceList;
    }

    public List<LocationInfo> getLocations() {
        List<LocationInfo> returnValue = new ArrayList<>();
        List<LocationInfo> locations;
        boolean incorrectDetected = false;

        if (prefs.contains(PREF_GEOFENCE_LOCATIONS)) {
            String jsonLocations = prefs.getString(PREF_GEOFENCE_LOCATIONS, null);
            Gson gson = new Gson();
            LocationInfo[] locationItem = gson.fromJson(jsonLocations, LocationInfo[].class);
            locations = Arrays.asList(locationItem);

            for (LocationInfo l : locations) {
                if (l.toGeofence() != null) {
                    returnValue.add(l);
                } else {
                    incorrectDetected = true;
                }
            }
            if (incorrectDetected) {
                saveLocations(returnValue);
                Toast.makeText(context,
                        R.string.sharedPrefHelper_error_errorCreatingGeofences,
                        Toast.LENGTH_LONG).show();
            }
        } else return new ArrayList<>();

        return returnValue;
    }

    public LocationInfo getLocation(String id) {
        List<LocationInfo> locations = getLocations();
        for (LocationInfo l : locations) {
            if (l.getId().equals(id))
                return l;
        }

        return null;
    }

    public void saveLocations(List<LocationInfo> locations) {
        Gson gson = new Gson();
        String jsonLocations = gson.toJson(locations);
        editor.putString(PREF_GEOFENCE_LOCATIONS, jsonLocations);
        editor.apply();
    }

    public void saveLocation(LocationInfo locationInfo ) {
        List<LocationInfo> locations = getLocations();
        locations.add(locationInfo);
        saveLocations(locations);
    }

    public void changeLocation(LocationInfo locationInfo) {
        List<LocationInfo> locations = getLocations();

        for (int i = 0; i < locations.size(); i++) {
            if (locations.get(i).getId().equals(locationInfo.getId())) {
                locations.set(i, locationInfo);
                break;
            }
        }
        saveLocations(locations);
    }

    public void removeLocation(LocationInfo locationInfo) {
        List<LocationInfo> locations = getLocations();

        for (LocationInfo l : locations) {
            Timber.d("Loaded %s", l.getId());
            if (l.getId().equals(locationInfo.getId())) {
                locations.remove(l);
                break;
            }
        }
        saveLocations(locations);
    }

    @SuppressWarnings("WeakerAccess")
    public boolean getGeofenceNotificationVibrate() {
        return prefs.getBoolean(PREF_GEOFENCE_NOTIFICATIONS_VIBRATE, true);
    }

    @SuppressWarnings({"unused", "RedundantSuppression"})
    public int getNumberOfGeofences() {
        return getLocations().size();
    }
}