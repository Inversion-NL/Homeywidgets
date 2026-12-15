package nl.inversion.homeytools.Geofence;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GeofenceMapViewportTest {
    @Test
    public void nearbyFencesZoomInAndSmallerViewZoomsOut() {
        GeofenceMapViewport large = GeofenceMapViewport.fit(51.96, 4.94, 51.97, 4.96, 300, 180);
        GeofenceMapViewport compact = GeofenceMapViewport.fit(51.96, 4.94, 51.97, 4.96, 300, 90);
        assertEquals(13, large.zoom);
        assertEquals(12, compact.zoom);
        assertEquals(4.95, compact.longitude, 0.00001);
        assertTrue(compact.latitude > 51.96 && compact.latitude < 51.97);
    }

    @Test
    public void fitsEntireCircleInsteadOfJustItsMarker() {
        GeofenceMapViewport circle = GeofenceMapViewport.fit(-0.002, -0.002, 0.002, 0.002, 280, 100);
        double circleHeightDp = 256 * Math.scalb(1.0, circle.zoom) * 0.004 / 360;
        assertTrue(circleHeightDp <= 100);
        assertTrue(circleHeightDp * 2 > 100);
    }

    @Test
    public void fitsAcrossTheDateLineWithoutZoomingOutToTheWholeWorld() {
        GeofenceMapViewport view = GeofenceMapViewport.fit(-0.01, 179.99, 0.01, -179.99, 300, 90);
        assertEquals(-180, view.longitude, 0.00001);
        assertEquals(12, view.zoom);
    }
}
