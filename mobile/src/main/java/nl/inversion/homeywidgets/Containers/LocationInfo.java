package nl.inversion.homeywidgets.Containers;

import android.location.Address;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.maps.model.LatLng;

import java.util.ArrayList;
import java.util.List;

import timber.log.Timber;

@SuppressWarnings("unused")
public class LocationInfo {

    private String name;
    private Address address;
    private LatLng latLng;
    private String id;
    private int radius;         //meters
    private boolean triggerEnter;
    private boolean triggerExit;
    private boolean enabled;
    private List<String> webhookEventIds = new ArrayList<>();

    public LocationInfo(String id, String name, LatLng latLng, int radius, boolean triggerEnter, boolean triggerExit) {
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

    public Address getAddress() {
        //TODO Create something to get the address from LatLng?
        return address;
    }

    public void setAddress(Address address) {
        this.address = address;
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

    public List<String> getWebhookEventIds() {
        return webhookEventIds;
    }

    public void addWebhookEventId(String webhookEventId) {
        if (webhookEventIds == null) webhookEventIds = new ArrayList<>();
        webhookEventIds.add(webhookEventId);
    }

    public void setWebhookEventIds(List<String> webhookEventIds) {
        if (this.webhookEventIds == null) {
            this.webhookEventIds = new ArrayList<>();
        } else this.webhookEventIds.clear();

        if (webhookEventIds != null) this.webhookEventIds.addAll(webhookEventIds);
    }

    public void removeWebhookEventId(String webhookEventId) {
        Timber.d("Trying to find %s for removal", webhookEventId);

        for (String id : webhookEventIds) {
            Timber.d("Loaded %s", id);
            if (id.equals(webhookEventId)) {
                Timber.d("%s matched %s, removing", id, webhookEventId);
                webhookEventIds.remove(id);
                break;
            }
        }
    }
}