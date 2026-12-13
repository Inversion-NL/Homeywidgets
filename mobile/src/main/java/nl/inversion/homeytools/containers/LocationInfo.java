package nl.inversion.homeytools.containers;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.maps.model.LatLng;

/** Local geofence metadata and geometry. Coordinates and radius are never REST properties. */
public class LocationInfo {
    private String name;
    private LatLng latLng;
    private String id;
    private int radius;
    private boolean enabled;

    /** Creates a local geofence with its stable ID, center and radius in metres. */
    public LocationInfo(String id, String name, LatLng latLng, int radius) {
        this.id = id;
        this.name = name;
        this.latLng = latLng;
        this.radius = radius;
    }

    /** Returns the stable catalog ID. */
    public String getId() { return id; }

    /** Assigns a new identity when creating a copy. */
    public void setId(String id) { this.id = id; }

    /** Returns the catalog display name. */
    public String getName() { return name; }

    /** Changes the catalog label without changing identity. */
    public void setName(String name) { this.name = name; }

    /** Returns the local center. */
    public LatLng getLatLng() { return latLng; }

    /** Sets the local center selected in the editor. */
    public void setLatLng(LatLng latLng) { this.latLng = latLng; }

    /** Returns the effective radius in metres. */
    public int getRadius() { return radius > 0 ? radius : 400; }

    /** Sets the local radius in metres. */
    public void setRadius(int radius) { this.radius = radius; }

    /** Returns whether the fence participates in monitoring. */
    public boolean isEnabled() { return enabled; }

    /** Changes whether the fence participates in monitoring. */
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    /** Builds a local fence for validation using the stable ID. */
    public Geofence toGeofence() { return toGeofence(id); }

    /** Builds a monitored fence with a generation-qualified callback ID. */
    public Geofence toGeofence(String requestId) {
        try {
            return new Geofence.Builder().setRequestId(requestId)
                    .setCircularRegion(latLng.latitude, latLng.longitude, getRadius())
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL | Geofence.GEOFENCE_TRANSITION_EXIT)
                    .setLoiteringDelay(3000).build();
        } catch (RuntimeException invalid) {
            return null;
        }
    }
}
