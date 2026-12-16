package nl.inversion.homeytools.HomeyIntegration;

import java.net.URI;

import org.junit.Test;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;

import static org.junit.Assert.*;

public class EventsSimulationTest {
    @Test
    public void decodesFixtureCatalogAndExactDuplicateWithoutALiveOriginOrKey() {
        PhoneBindingProtocol.Binding binding = new PhoneBindingProtocol.Binding(HomeySimulationTransport.PHONE,
                "22222222-2222-4222-8222-222222222222", 1);
        HomeySimulationTransport.restore(binding);
        HomeySimulationTransport simulation = new HomeySimulationTransport();
        URI origin = HomeySimulationTransport.ORIGIN;
        String key = HomeySimulationTransport.KEY;
        assertEquals(Code.OK, EventsProtocol.discover(simulation.send(origin, key, Operation.INFO, null, 100),
                "simulation"));
        String listBody = EventsProtocol.tuple(binding).toString();
        EventsProtocol.Result list = EventsProtocol.list(
                simulation.send(origin, key, Operation.EVENTS, listBody, 100), binding);
        assertEquals(Code.OK, list.code);
        assertEquals(1, list.catalog.events().size());
        assertEquals(401, simulation.send(URI.create("https://homey.example"), key,
                Operation.EVENTS, listBody, 100).status);
        assertEquals(401, simulation.send(origin, "wrong-key", Operation.EVENTS, listBody, 100).status);

        long now = System.currentTimeMillis();
        EventsProtocol.Trigger trigger = EventsProtocol.trigger(binding, list.catalog.events().get(0).id(),
                "44444444-4444-4444-8444-444444444444", now, now + 30_000);
        EventsProtocol.Result first = EventsProtocol.acknowledgement(
                simulation.send(origin, key, Operation.EVENTS_TRIGGER, trigger.body, 100), binding, trigger);
        EventsProtocol.Result replay = EventsProtocol.acknowledgement(
                simulation.send(origin, key, Operation.EVENTS_TRIGGER, trigger.body, 100), binding, trigger);
        assertEquals(Code.OK, first.code);
        assertFalse(first.duplicate);
        assertTrue(replay.duplicate);
        assertEquals(first.receivedAt, replay.receivedAt);
    }
}
