package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.Test;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

import static org.junit.Assert.*;

public class EventsProtocolTest {
    private static final String DEVICE = "11111111-1111-4111-8111-111111111111";
    private static final String INSTALLATION = "22222222-2222-4222-8222-222222222222";
    private static final String EVENT = "33333333-3333-4333-8333-333333333333";
    private static final String MESSAGE = "44444444-4444-4444-8444-444444444444";
    private static final long TAP = 1_800_000_000_000L;
    private static final PhoneBindingProtocol.Binding BINDING =
            new PhoneBindingProtocol.Binding(DEVICE, INSTALLATION, 1);

    @Test
    public void buildsExactRequestsAndMatchesAcknowledgement() throws Exception {
        JsonObject projection = EventsProtocol.tuple(BINDING);
        EventsProtocol.exact(projection, "protocolVersion", "deviceId", "installationId", "bindingVersion");
        EventsProtocol.Trigger trigger = trigger(TAP + 30_000);
        JsonObject wire = EventsProtocol.object(trigger.body);
        EventsProtocol.exact(wire, "protocolVersion", "deviceId", "installationId", "bindingVersion",
                "eventId", "messageId", "occurredAt", "expiresAt");
        assertEquals(TAP, wire.get("occurredAt").getAsLong());
        assertEquals(trigger.body, trigger(TAP + 30_000).body);

        JsonObject ack = ack();
        EventsProtocol.Result received = EventsProtocol.acknowledgement(reply(ack), BINDING, trigger);
        assertEquals(Code.OK, received.code);
        assertEquals(TAP + 30, received.receivedAt);
        assertTrue(received.duplicate);
        ack.addProperty("messageId", DEVICE);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.acknowledgement(reply(ack), BINDING, trigger).code);
        ack = ack();
        ack.addProperty("bindingVersion", "1");
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.acknowledgement(reply(ack), BINDING, trigger).code);
        ack = ack();
        ack.addProperty("duplicate", 1);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.acknowledgement(reply(ack), BINDING, trigger).code);
    }

    @Test
    public void validatesEmptyAndLargeCatalogsWithoutCoercion() {
        JsonArray rows = new JsonArray();
        JsonObject body = projection(rows);
        assertTrue(EventsProtocol.list(reply(body), BINDING).catalog.events().isEmpty());
        for (int i = 0; i < 100; i++) {
            JsonObject row = new JsonObject();
            row.addProperty("eventId", String.format("33333333-3333-4333-8333-%012x", i));
            row.addProperty("name", "Assigned event " + i);
            row.addProperty("description", String.join("", java.util.Collections.nCopies(300, "é")));
            rows.add(row);
        }
        assertTrue(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16_384);
        assertEquals(100, EventsProtocol.list(reply(body), BINDING).catalog.events().size());
        rows.remove(99);
        rows.add(rows.get(0));
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(body), BINDING).code);
        rows.remove(99);
        rows.get(0).getAsJsonObject().addProperty("description", 15);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(body), BINDING).code);
    }

    @Test
    public void rejectsImpossibleRevisionAndNonCanonicalOrDuplicateEventNames() {
        JsonArray rows = new JsonArray();
        JsonObject body = projection(rows);
        body.addProperty("catalogRevision", 0);
        assertEquals(Code.OK, EventsProtocol.list(reply(body), BINDING).code);
        JsonObject row = new JsonObject();
        row.addProperty("eventId", EVENT);
        row.addProperty("name", "Straße");
        row.add("description", com.google.gson.JsonNull.INSTANCE);
        rows.add(row);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(body), BINDING).code);
        body.addProperty("catalogRevision", 1);
        assertEquals(Code.OK, EventsProtocol.list(reply(body), BINDING).code);
        for (String invalid : new String[]{"\u00a0Name", "Name\ufeff", "e\u0301", "A\tB"}) {
            row.addProperty("name", invalid);
            assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(body), BINDING).code);
        }
        row.addProperty("name", "Straße");
        JsonObject other = row.deepCopy();
        other.addProperty("eventId", MESSAGE);
        other.addProperty("name", "STRASSE");
        rows.add(other);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(body), BINDING).code);
    }

    @Test
    public void rejectsWrongIdentitySchemaAndDuplicateNestedFields() {
        JsonObject ack = ack();
        ack.addProperty("occurredAt", TAP);
        assertEquals(Code.INVALID_RESPONSE,
                EventsProtocol.acknowledgement(reply(ack), BINDING, trigger(TAP + 30_000)).code);
        JsonObject catalog = projection(new JsonArray());
        catalog.addProperty("installationId", DEVICE);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(reply(catalog), BINDING).code);
        String malformed = "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"BUSY\",\"code\":\"BUSY\"}}";
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(new Reply(200, malformed), BINDING).code);
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(new Reply(200, ack().toString() + " []"), BINDING).code);
        String nonJson = "{\"protocolVersion\":1,\"accepted\":FALSE,\"error\":{\"code\":\"BUSY\"}}";
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.list(new Reply(200, nonJson), BINDING).code);
        assertThrows(IllegalArgumentException.class, () -> EventsProtocol.object("{\"key\":\"line\nbreak\"}"));
        assertThrows(IllegalArgumentException.class, () -> EventsProtocol.object("{\"key\":\"\\'\"}"));
        assertThrows(IllegalArgumentException.class, () -> trigger(TAP + 30_001));
    }

    @Test
    public void classifiesOnlyStrictApplicationErrorsAndEligibleHttpFailures() {
        EventsProtocol.Trigger trigger = trigger(TAP + 30_000);
        assertEquals(Code.EVENT_NOT_AVAILABLE, rejected("EVENT_NOT_AVAILABLE", trigger).code);
        assertEquals(Code.PARTIAL_DISPATCH, rejected("PARTIAL_DISPATCH", trigger).code);
        assertEquals(Code.UPDATE_UNCERTAIN, rejected("UPDATE_UNCERTAIN", trigger).code);
        assertTrue(rejected("BUSY", trigger).retryable());
        assertTrue(rejected("CAPACITY", trigger).retryable());
        assertFalse(rejected("DISPATCH_UNAVAILABLE", trigger).retryable());
        assertFalse(rejected("UPDATE_UNCERTAIN", trigger).retryable());
        assertEquals(Code.ROUTE_ERROR, EventsProtocol.acknowledgement(new Reply(404, ""), BINDING, trigger).code);
        assertEquals(Code.AUTH_REQUIRED, EventsProtocol.acknowledgement(new Reply(401, ""), BINDING, trigger).code);
        assertTrue(EventsProtocol.acknowledgement(new Reply(503, ""), BINDING, trigger).retryable());
        assertFalse(EventsProtocol.acknowledgement(new Reply(200, ""), BINDING, trigger).retryable());
    }

    @Test
    public void discoversFeatureOnlyForExpectedHomeyAndApp() {
        Reply info = new Reply(200, "{\"protocolVersion\":1,\"homeyId\":\"homey\",\"appId\":"
                + "\"nl.inversion.homeytools\",\"features\":[\"events.v1\"]}");
        assertEquals(Code.OK, EventsProtocol.discover(info, "homey"));
        assertEquals(Code.INVALID_RESPONSE, EventsProtocol.discover(info, "other"));
        Reply unsupported = new Reply(200, info.body.replace("events.v1", "battery"));
        assertEquals(Code.EVENTS_UNSUPPORTED, EventsProtocol.discover(unsupported, "homey"));
        for (HomeyRestClient.Operation op : new HomeyRestClient.Operation[]{
                HomeyRestClient.Operation.EVENTS, HomeyRestClient.Operation.EVENTS_TRIGGER}) {
            assertNull(HomeyRoutingTransport.rejectProbe(op, info, "homey"));
            assertEquals(Code.EVENTS_UNSUPPORTED,
                    HomeyRoutingTransport.rejectProbe(op, unsupported, "homey").transportFailure);
            assertEquals(Code.INVALID_RESPONSE,
                    HomeyRoutingTransport.rejectProbe(op, info, "other").transportFailure);
            Reply limited = new Reply(429, "", null, "30", 0);
            assertSame(limited, HomeyRoutingTransport.rejectProbe(op, limited, "homey"));
        }
        assertNull(HomeyRoutingTransport.rejectProbe(HomeyRestClient.Operation.STATUS, unsupported, "homey"));
    }

    private static EventsProtocol.Result rejected(String code, EventsProtocol.Trigger trigger) {
        return EventsProtocol.acknowledgement(new Reply(200, "{\"protocolVersion\":1,\"accepted\":false,"
                + "\"error\":{\"code\":\"" + code + "\"}}"), BINDING, trigger);
    }

    private static JsonObject projection(JsonArray rows) {
        JsonObject body = EventsProtocol.tuple(BINDING);
        body.addProperty("accepted", true);
        body.addProperty("catalogRevision", 1);
        body.add("events", rows);
        return body;
    }

    private static JsonObject ack() {
        JsonObject body = EventsProtocol.tuple(BINDING);
        body.addProperty("accepted", true);
        body.addProperty("eventId", EVENT);
        body.addProperty("messageId", MESSAGE);
        body.addProperty("receivedAt", TAP + 30);
        body.addProperty("duplicate", true);
        return body;
    }

    private static EventsProtocol.Trigger trigger(long expiry) {
        return EventsProtocol.trigger(BINDING, EVENT, MESSAGE, TAP, expiry);
    }

    private static Reply reply(JsonObject body) { return new Reply(200, body.toString()); }
}
