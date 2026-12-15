package nl.inversion.homeytools.Geofence;

final class GeofenceOverviewPresence {
    private GeofenceOverviewPresence() {}

    /** Classifies a screen-only estimate when the whole accuracy range is on one side. */
    static String classify(float distance, float accuracy, int radius) {
        if (!Float.isFinite(distance) || distance < 0 || !Float.isFinite(accuracy)
                || accuracy <= 0 || radius <= 0) return null;
        if (distance + accuracy < radius) return "inside";
        if (distance - accuracy > radius) return "outside";
        return null;
    }
}
