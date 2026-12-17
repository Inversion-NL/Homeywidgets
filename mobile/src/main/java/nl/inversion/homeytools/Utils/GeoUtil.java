package nl.inversion.homeytools.Utils;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.preference.PreferenceManager;
import androidx.core.app.ActivityCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.homeytools.HomeyIntegration.GeofenceRestIntegration;
import java.util.UUID;
import nl.inversion.homeytools.Geofence.GeofenceTransitionIntentService;
import nl.inversion.homeytools.containers.LocationInfo;

public class GeoUtil {

    @SuppressWarnings("HardCodedStringLiteral")
    public static final String PREF_GEOFENCE_ENABLED = "pref_geofenceEnabled";
    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_GEOFENCE_LOCATIONS = "pref_GeofenceLocations";

    public static boolean geofencesAlreadyRegistered = false;
    private final Context context;

    private final SharedPreferences prefs;
    private final SharedPreferences.Editor editor;

    private final GeofencingClient mGeofencingClient;
    private static volatile String monitorSession;
    private static volatile boolean monitorReady;
    private static volatile String registeredGeometry;

    @SuppressLint("CommitPrefEdits")
    public GeoUtil(Context context) {
        this.context = context;

        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = prefs.edit();

        mGeofencingClient = LocationServices.getGeofencingClient(context);
    }

    /** Invalidates the current monitoring generation before asking Play Services to remove it. */
    public void RemoveGeofences() {
        monitoringLost();
        mGeofencingClient.removeGeofences(getGeofencePendingIntent());
    }

    /** Registers the current geometry once per process/generation without fabricating presence. */
    @SuppressLint("MissingPermission")
    public void startGeofences() {
        if (!canMonitor()) {
            monitoringLost();
            return;
        }
        List<LocationInfo> locations = getLocations();
        String fingerprint = monitoredGeometry(locations);
        if (fingerprint.isEmpty()) {
            if (monitorSession != null) RemoveGeofences();
            return;
        }
        final String session;
        synchronized (GeoUtil.class) {
            if (fingerprint.equals(registeredGeometry) && monitorSession != null) return;
            registeredGeometry = fingerprint;
            monitorReady = false;
            session = UUID.randomUUID().toString();
            monitorSession = session;
        }
        GeofenceRestIntegration.schedule(context);
        List<Geofence> fences = new ArrayList<>();
        for (LocationInfo fence : locations) {
            if (fence.isEnabled()) fences.add(fence.toGeofence(session + "/" + fence.getId()));
        }
        PendingIntent pending = getGeofencePendingIntent();
        // Adding a replacement generation after removal prevents stale callbacks from reopening it.
        mGeofencingClient.removeGeofences(pending).addOnCompleteListener(removed -> {
            if (!session.equals(monitorSession)) return;
            if (!removed.isSuccessful() || !canMonitor()) {
                monitoringLost();
                return;
            }
            mGeofencingClient.addGeofences(getGeofencingRequest(fences), pending).addOnCompleteListener(added -> {
                synchronized (GeoUtil.class) {
                    if (!session.equals(monitorSession)) return;
                    monitorReady = added.isSuccessful();
                }
                if (added.isSuccessful()) {
                    GeofenceRestIntegration.schedule(context);
                } else {
                    monitoringLost();
                }
            });
        });
    }

    /** Reports continuity only while platform location and required permissions are available. */
    public boolean isMonitoringContinuous() {
        return monitorReady && monitorToken() != null;
    }

    /** Reads the registration token and readiness together for a periodic refresh. */
    public Monitoring monitoring() {
        List<LocationInfo> locations = getLocations();
        synchronized (GeoUtil.class) {
            String token = monitorToken(locations);
            return new Monitoring(token, token != null && monitorReady);
        }
    }

    /** Snapshot of the current Play Services registration. A token can exist while registration is pending. */
    public static final class Monitoring {
        public final String token;
        public final boolean ready;

        private Monitoring(String token, boolean ready) {
            this.token = token;
            this.ready = ready;
        }
    }

    /** Returns the callback namespace only for the current saved geometry and permissions. */
    public String monitorToken() {
        return monitorToken(getLocations());
    }

    /** Returns a trusted token for the exact local catalog snapshot supplied by a transaction. */
    public String monitorToken(List<LocationInfo> locations) {
        synchronized (GeoUtil.class) {
            return monitorSession != null && canMonitor() && monitoredGeometry(locations).equals(registeredGeometry)
                    ? monitorSession : null;
        }
    }

    /** Compares the enabled fences and geometry, ignoring labels and list ordering. */
    private static String monitoredGeometry(List<LocationInfo> locations) {
        List<String> geometry = new ArrayList<>();
        for (LocationInfo fence : locations) {
            if (fence.isEnabled()) geometry.add(fence.getId() + "/" + fence.getLatLng() + "/" + fence.getRadius());
        }
        java.util.Collections.sort(geometry);
        return geometry.isEmpty() ? "" : geometry.toString();
    }

    /** Invalidates callbacks and schedules a silent unknown report off the main thread. */
    public void monitoringLost() {
        synchronized (GeoUtil.class) {
            if (monitorSession == null) return;
            monitorSession = null;
            monitorReady = false;
            registeredGeometry = null;
        }
        GeofenceRestIntegration.schedule(context);
    }

    /** Checks local monitoring prerequisites without requesting new permissions or a location fix. */
    private boolean canMonitor() {
        android.location.LocationManager manager = context.getSystemService(android.location.LocationManager.class);
        return isGeofenceEnabled() && manager != null
                && androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)
                && ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                    || ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        == PackageManager.PERMISSION_GRANTED);
    }

    /**
     * Gets a PendingIntent to send with the request to add or remove Geofences. Location Services
     * issues the Intent inside this PendingIntent whenever a geofence transition occurs for the
     * current list of geofences.
     *
     * @return A PendingIntent for the IntentService that handles geofence transitions.
     */
    private PendingIntent getGeofencePendingIntent() {
        Intent intent = new Intent(context, GeofenceTransitionIntentService.class);
        // Mutable: Play services adds the geofence transition extras to this intent
        return PendingIntent.getForegroundService(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    /**
     * Builds and returns a GeofencingRequest. Specifies the list of geofences to be monitored.
     * Also specifies how the geofence notifications are initially triggered.
     */
    private GeofencingRequest getGeofencingRequest(List<Geofence> mGeofenceList) {
        GeofencingRequest.Builder builder = new GeofencingRequest.Builder();
        // Play Services can establish either baseline. The first callback for the generation is silent.
        builder.setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_DWELL
                | GeofencingRequest.INITIAL_TRIGGER_EXIT);
        builder.addGeofences(mGeofenceList);
        return builder.build();
    }

    /**
     * Returns whether geofence sharing is active.
     *
     * <p>Geofence REST synchronization is mandatory for the bound Homey integration; there is no
     * user-facing sharing switch. The geofencing master switch still controls monitoring.</p>
     *
     * @return always {@code true} when the integration is queried
     */
    public boolean isGeofenceRestSharingEnabled() {
        return true;
    }

    /** Returns the selected offline event lifetime in milliseconds, constrained to one hour. */
    public long eventTtlMs() {
        try {
            long minutes = Long.parseLong(prefs.getString(GeofenceRestIntegration.PREF_TTL, "5"));
            return Math.max(1, Math.min(60, minutes)) * 60_000L;
        } catch (NumberFormatException invalid) {
            return 300_000L;
        }
    }

    /** Returns whether Android monitoring is enabled locally. */
    public boolean isGeofenceEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ENABLED, false);
    }

    /** Persists the monitoring switch and reconciles unknown presence when disabled. */
    @SuppressWarnings("SameParameterValue")
    public void setGeofenceEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_ENABLED, enabled);
        editor.apply();
        if (!enabled) monitoringLost();
        GeofenceRestIntegration.schedule(context);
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

    /** Returns valid local fences without mutating storage or triggering UI from a worker. */
    public List<LocationInfo> getLocations() {
        List<LocationInfo> returnValue = new ArrayList<>();
        List<LocationInfo> locations;

        if (prefs.contains(PREF_GEOFENCE_LOCATIONS)) {
            String jsonLocations = prefs.getString(PREF_GEOFENCE_LOCATIONS, null);
            Gson gson = new Gson();
            LocationInfo[] locationItem = gson.fromJson(jsonLocations, LocationInfo[].class);
            if (locationItem == null) return returnValue;
            locations = Arrays.asList(locationItem);

            for (LocationInfo l : locations) {
                if (l != null && l.toGeofence() != null) returnValue.add(l);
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

    /** Saves local geometry and signals the bound REST catalog. */
    public void saveLocations(List<LocationInfo> locations) {
        Gson gson = new Gson();
        String jsonLocations = gson.toJson(locations);
        editor.putString(PREF_GEOFENCE_LOCATIONS, jsonLocations);
        editor.apply();
        // Configuration changes are synchronized asynchronously; geometry stays local.
        GeofenceRestIntegration.schedule(context);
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
            if (l.getId().equals(locationInfo.getId())) {
                locations.remove(l);
                break;
            }
        }
        saveLocations(locations);
    }

    @SuppressWarnings({"unused", "RedundantSuppression"})
    public int getNumberOfGeofences() {
        return getLocations().size();
    }
}