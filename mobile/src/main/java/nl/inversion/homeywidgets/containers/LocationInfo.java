package nl.inversion.homeywidgets.containers;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.maps.model.LatLng;

import java.util.ArrayList;
import java.util.List;


@SuppressWarnings("unused")
public class LocationInfo {

    private String name;
    private LatLng latLng;
    private String id;
    private int radius;         //meters
    private boolean triggerEnter;
    private boolean triggerExit;
    private boolean enabled;
    // Legacy Gson field: old geofences used one list for both transition types.
    private List<String> webhookEventIds;
    private List<String> webhookEventEnterIds = new ArrayList<>();
    private List<String> webhookEventExitIds = new ArrayList<>();

    public LocationInfo(
            String id,
            String name,
            LatLng latLng,
            int radius,
            boolean triggerEnter,
            boolean triggerExit
    ) {
        this.name = name;
        this.latLng = latLng;
        this.id = id;
        this.radius = radius;
        this.triggerEnter = triggerEnter;
        this.triggerExit = triggerExit;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LatLng getLatLng() {
        return latLng;
    }

    public void setLatLng(LatLng latLng) {
        this.latLng = latLng;
    }

    public int getRadius() {
        return radius;
    }

    public void setRadius(int radius) {
        this.radius = radius;
    }

    public boolean isTriggerEnter() {
        return triggerEnter;
    }

    public void setTriggerEnter(boolean triggerEnter) {
        this.triggerEnter = triggerEnter;
    }

    public boolean isTriggerExit() {
        return triggerExit;
    }

    public void setTriggerExit(boolean triggerExit) {
        this.triggerExit = triggerExit;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean e) {
        enabled = e;
    }

    /**
     * Creates a Location Services Geofence object from a SimpleGeofence.
     *
     * @return A Geofence object.
     */
    public Geofence toGeofence() {
        if (radius <= 0)
            radius = 400;//default
        try {
            // Build a new Geofence object.
            return new Geofence.Builder()
                    // Set the request ID of the geofence. This is a string to identify this
                    // geofence.
                    .setRequestId(id)
                    // Set the circular region of this geofence.
                    .setCircularRegion(
                            latLng.latitude, latLng.longitude, radius
                    )
                    // Set the expiration duration of the geofence. This geofence gets automatically
                    // removed after this period of time.
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    // Set the transition types of interest. Alerts are only generated for these
                    // transition. We track entry and exit transitions in this sample.
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL |
                            Geofence.GEOFENCE_TRANSITION_EXIT)
                    .setLoiteringDelay(3000)
                    // Create the geofence.
                    .build();
        } catch (Exception ex) {
            // Wrong LocationInfo data detected
            ex.printStackTrace();
            return null;
        }
    }

    public List<String> getWebhookEventEnterIds() {
        ensureWebhookEventIdsInitialized();
        return webhookEventEnterIds;
    }

    public void setWebhookEventEnterIds(List<String> webhookEventEnterIds) {
        ensureWebhookEventIdsInitialized();
        this.webhookEventEnterIds = copyIds(webhookEventEnterIds);
    }

    public List<String> getWebhookEventExitIds() {
        ensureWebhookEventIdsInitialized();
        return webhookEventExitIds;
    }

    public void setWebhookEventExitIds(List<String> webhookEventExitIds) {
        ensureWebhookEventIdsInitialized();
        this.webhookEventExitIds = copyIds(webhookEventExitIds);
    }

    /** Keeps geofences saved by earlier app versions working for both transitions. */
    private void ensureWebhookEventIdsInitialized() {
        if (webhookEventEnterIds == null || webhookEventExitIds == null) {
            List<String> legacyIds = webhookEventIds == null
                    ? new ArrayList<>()
                    : new ArrayList<>(webhookEventIds);
            if (webhookEventEnterIds == null) webhookEventEnterIds = new ArrayList<>(legacyIds);
            if (webhookEventExitIds == null) webhookEventExitIds = new ArrayList<>(legacyIds);
            webhookEventIds = null;
        }
    }

    private List<String> copyIds(List<String> ids) {
        return ids == null ? new ArrayList<>() : new ArrayList<>(ids);
    }
}