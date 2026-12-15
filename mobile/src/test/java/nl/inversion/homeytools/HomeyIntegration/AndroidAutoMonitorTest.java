package nl.inversion.homeytools.HomeyIntegration;

import androidx.car.app.connection.CarConnection;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import nl.inversion.homeytools.HomeyIntegration.AndroidAutoMonitor.Status;

import static org.junit.Assert.*;

/** Fake provider registrations exercise the production observer lifecycle without a car. */
public class AndroidAutoMonitorTest {
    private final List<Consumer<Integer>> callbacks = new ArrayList<>();
    private final List<String> samples = new ArrayList<>();
    private int active;
    private long clock = 1234;
    private final AndroidAutoMonitor monitor = new AndroidAutoMonitor(callback -> {
        assertEquals(0, active++);
        callbacks.add(callback);
        return () -> active--;
    }, () -> clock, (token, status, measured) -> samples.add(token + "/" + status.wire + "/" + measured));

    @Test public void mapsOnlyProjectionAndExplicitNotConnectedToKnownStates() {
        assertEquals(Status.CONNECTED, Status.from(CarConnection.CONNECTION_TYPE_PROJECTION));
        assertEquals(Status.DISCONNECTED, Status.from(CarConnection.CONNECTION_TYPE_NOT_CONNECTED));
        assertEquals(Status.NATIVE, Status.from(CarConnection.CONNECTION_TYPE_NATIVE));
        assertEquals("unknown", Status.NATIVE.wire);
        assertEquals(Status.UNKNOWN, Status.from(null));
        assertEquals(Status.UNKNOWN, Status.from(999));
    }

    @Test public void singleRegistrationDeduplicatesAndDiscardsPostDetachCallbacks() {
        monitor.update("a", false);
        monitor.update("a", false);
        assertEquals(1, callbacks.size());
        callbacks.get(0).accept(2);
        callbacks.get(0).accept(2);
        monitor.update("b", false);
        callbacks.get(0).accept(0);
        callbacks.get(1).accept(0);
        monitor.update(null, false);
        monitor.update(null, false);
        callbacks.get(1).accept(2);
        assertEquals(0, active);
        assertEquals(Arrays.asList("a/connected/1234", "b/disconnected/1234"), samples);
    }

    @Test public void periodicRefreshWaitsForANewCallbackAndNeverRetimestampsCache() {
        monitor.update("a", false);
        callbacks.get(0).accept(2);
        long old = monitor.revision();
        clock += 900_000;
        monitor.update("a", true);
        monitor.timeout(old);
        callbacks.get(0).accept(2);
        assertEquals(1, samples.size());
        callbacks.get(1).accept(2);
        monitor.timeout(monitor.revision());
        assertEquals(Arrays.asList("a/connected/1234", "a/connected/901234"), samples);
        assertEquals(1, active);
    }

    @Test public void queryTimeoutAndRegistrationFailureAreUnknown() {
        monitor.update("a", false);
        monitor.timeout(monitor.revision());
        callbacks.get(0).accept(null);
        callbacks.get(0).accept(0);
        AndroidAutoMonitor unavailable = new AndroidAutoMonitor(callback -> { throw new SecurityException(); },
                () -> 9, (token, status, measured) -> samples.add(status.wire));
        unavailable.update("b", false);
        unavailable.update("b", false);
        assertEquals(Arrays.asList("a/unknown/1234", "a/disconnected/1234", "unknown"), samples);
    }
}
