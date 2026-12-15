package nl.inversion.homeytools.Geofence;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class GeofenceOverviewPresenceTest {
    @Test
    public void classifiesOnlyWhenAccuracyRangeStaysOnOneSide() {
        assertEquals("inside", GeofenceOverviewPresence.classify(90, 20, 150));
        assertEquals("outside", GeofenceOverviewPresence.classify(190, 20, 150));
        assertNull(GeofenceOverviewPresence.classify(145, 20, 150));
        assertNull(GeofenceOverviewPresence.classify(155, 20, 150));
        assertNull(GeofenceOverviewPresence.classify(130, 20, 150));
        assertNull(GeofenceOverviewPresence.classify(170, 20, 150));
    }

    @Test
    public void leavesInvalidEstimatesUnknown() {
        assertNull(GeofenceOverviewPresence.classify(50, Float.NaN, 150));
        assertNull(GeofenceOverviewPresence.classify(50, 0, 150));
        assertNull(GeofenceOverviewPresence.classify(-1, 10, 150));
        assertNull(GeofenceOverviewPresence.classify(50, 10, 0));
    }
}
