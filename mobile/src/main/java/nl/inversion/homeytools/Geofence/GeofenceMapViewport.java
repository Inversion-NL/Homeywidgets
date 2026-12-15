package nl.inversion.homeytools.Geofence;

/** Fits a geographic bounding box into the integer zoom levels used by Maps Lite. */
final class GeofenceMapViewport {
    private static final double MAX_MERCATOR_LATITUDE = 85.05112878;
    private static final double WORLD_WIDTH_DP = 256;
    private static final int MAX_ZOOM = 21;

    final double latitude;
    final double longitude;
    final int zoom;

    private GeofenceMapViewport(double latitude, double longitude, int zoom) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.zoom = zoom;
    }

    /** Fits the bounds in the available size after subtracting the marker and circle margins. */
    static GeofenceMapViewport fit(double south, double west, double north, double east,
                                   double availableWidthDp, double availableHeightDp) {
        double longitudeSpan = east - west;
        if (longitudeSpan < 0) longitudeSpan += 360;

        double northY = mercatorY(north);
        double southY = mercatorY(south);
        double widthAtZero = WORLD_WIDTH_DP * longitudeSpan / 360;
        double heightAtZero = WORLD_WIDTH_DP * (southY - northY);
        double scale = Math.min(availableWidthDp / widthAtZero, availableHeightDp / heightAtZero);
        // Rounding up would crop part of the bounds at the next Lite zoom level.
        int zoom = Math.max(0, Math.min(MAX_ZOOM, (int) Math.floor(Math.log(scale) / Math.log(2))));

        double centerY = (northY + southY) / 2;
        double latitude = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * centerY))));
        double longitude = west + longitudeSpan / 2;
        if (longitude >= 180) longitude -= 360;
        return new GeofenceMapViewport(latitude, longitude, zoom);
    }

    /** Returns the normalized vertical position in Google's Web Mercator world. */
    private static double mercatorY(double latitude) {
        double clamped = Math.max(-MAX_MERCATOR_LATITUDE, Math.min(MAX_MERCATOR_LATITUDE, latitude));
        double sine = Math.sin(Math.toRadians(clamped));
        return 0.5 - Math.log((1 + sine) / (1 - sine)) / (4 * Math.PI);
    }
}
