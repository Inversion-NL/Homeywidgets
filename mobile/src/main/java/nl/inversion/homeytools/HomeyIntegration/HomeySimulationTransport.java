package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

import nl.inversion.api.BatteryReading;

/**
 * Supplies deterministic offline responses for connection diagnostics, including authentication
 * rejection. Responses pass through the same protocol validator as live responses.
 */
final class HomeySimulationTransport implements HomeyRestClient.Transport {
    static final URI ORIGIN = URI.create("https://simulation.invalid");
    static final String KEY = "simulation-only";
    static final String PHONE = "11111111-1111-4111-8111-111111111111";

    private static final String REFERENCE = "22222222-2222-4222-8222-222222222222";
    private static String installation;
    private static String message;
    private static long generation;

    /** Restores the offline fixture routing generation after the app process restarts. */
    static synchronized void restore(PhoneBindingProtocol.Binding saved) {
        if (installation == null) {
            installation = saved.installationId;
            generation = saved.bindingVersion;
        }
    }

    /** Supplies a generated offline owner code without any external data. */
    static String ownerCode(long now) throws JSONException {
        return new JSONObject().put("protocolVersion", 1).put("appId", HomeyRestClient.APP_ID)
                .put("deviceType", "phone").put("homeyId", "simulation").put("deviceId", PHONE)
                .put("pairingReference", REFERENCE).put("expiresAt", now + 300_000)
                .put("localUrl", JSONObject.NULL).put("cloudUrl", JSONObject.NULL).toString();
    }

    private static final class Metrics {
        static final JSONObject STATES = new JSONObject();
    }

    /** Returns one fictional battery reading with a fresh epoch timestamp. */
    static BatteryReading reading() {
        BatteryReading fixture = new BatteryReading();
        fixture.level = 78;
        fixture.temperatureCelsius = 32.5f;
        fixture.status = 2;
        fixture.plugged = 2;
        fixture.health = 2;
        fixture.voltageMillivolts = 4100;
        fixture.technology = "Li-ion";
        fixture.averageCurrentMicroAmps = -950500;
        fixture.currentMicroAmps = -350000;
        fixture.chargeCounterMicroAmpHours = 1800000;
        fixture.energyNanowattHours = 7380000000L;
        fixture.chargeTimeMillis = 3600000;
        fixture.updatePower();
        fixture.timestamp = System.currentTimeMillis();
        return fixture;
    }

    /** Supplies offline replies for the configured simulation key without accessing a network. */
    @Override
    public HomeyRestClient.Reply send(URI origin, String key, HomeyRestClient.Operation operation,
                                      String body, int deadlineMs) {
        if (!KEY.equals(key) || (operation == HomeyRestClient.Operation.EVENTS
                || operation == HomeyRestClient.Operation.EVENTS_TRIGGER) && !ORIGIN.equals(origin)) {
            return new HomeyRestClient.Reply(401, "");
        }
        switch (operation) {
            case INFO:
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"appId\":\"nl.inversion.homeytools\","
                        + "\"appVersion\":\"0.0.0\",\"homeyId\":\"simulation\",\"features\":[\"poc.echo\",\"events.v1\"]}");
            case CLAIM:
            case VALIDATE:
                return pairing(operation, body);
            case ECHO:
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"echo\":" + body + "}");
            case INVALID_ECHO:
                return new HomeyRestClient.Reply(400, "");
            case SNAPSHOT:
            case STATUS:
                return snapshot(operation, body);
            case EVENTS:
            case EVENTS_TRIGGER:
                return events(operation, body);
            default:
                throw new AssertionError(operation);
        }
    }

    private static final String DEMO_EVENT = "33333333-3333-4333-8333-333333333333";
    private static final java.util.Map<String, DemoReceipt> EVENT_RECEIPTS = new java.util.HashMap<>();
    private static String eventsBinding = "";

    private static final class DemoReceipt {
        final EventsProtocol.Trigger trigger;
        final long receivedAt;

        DemoReceipt(EventsProtocol.Trigger trigger, long receivedAt) {
            this.trigger = trigger;
            this.receivedAt = receivedAt;
        }
    }

    /** Simulates the Events projection and duplicate ACK without touching live state. */
    private static synchronized HomeyRestClient.Reply events(HomeyRestClient.Operation op, String body) {
        try {
            com.google.gson.JsonObject request = EventsProtocol.object(body);
            if (installation == null) return rejected("BINDING_REQUIRED");
            PhoneBindingProtocol.Binding binding = new PhoneBindingProtocol.Binding(PHONE, installation, generation);
            if (!PHONE.equals(EventsProtocol.string(request, "deviceId"))
                    || !installation.equals(EventsProtocol.string(request, "installationId"))
                    || generation != EventsProtocol.number(request, "bindingVersion", 1)) {
                return rejected("BINDING_MISMATCH");
            }
            EventsProtocol.checkTuple(request, binding);
            com.google.gson.JsonObject reply = EventsProtocol.tuple(binding);
            if (!eventsBinding.equals(reply.toString())) {
                EVENT_RECEIPTS.clear();
                eventsBinding = reply.toString();
            }
            reply.addProperty("accepted", true);
            if (op == HomeyRestClient.Operation.EVENTS) {
                EventsProtocol.exact(request, "protocolVersion", "deviceId", "installationId", "bindingVersion");
                EventsProtocol.Catalog catalog = new EventsProtocol.Catalog(1,
                        java.util.Collections.singletonList(new EventsProtocol.Event(DEMO_EVENT, "Demo event", null)));
                com.google.gson.JsonObject projection = EventsProtocol.catalogJson(catalog);
                reply.add("catalogRevision", projection.get("catalogRevision"));
                reply.add("events", projection.get("events"));
            } else {
                EventsProtocol.exact(request, "protocolVersion", "deviceId", "installationId", "bindingVersion",
                        "eventId", "messageId", "occurredAt", "expiresAt");
                EventsProtocol.Trigger trigger = EventsProtocol.trigger(binding,
                        EventsProtocol.string(request, "eventId"), EventsProtocol.string(request, "messageId"),
                        EventsProtocol.number(request, "occurredAt", 1), EventsProtocol.number(request, "expiresAt", 1));
                long now = System.currentTimeMillis();
                if (trigger.occurredAt > now + EventsProtocol.WINDOW_MS) return rejected("CLOCK_SKEW");
                if (trigger.expiresAt <= now) return rejected("EXPIRED");
                EVENT_RECEIPTS.values().removeIf(receipt -> receipt.trigger.expiresAt <= now);
                DemoReceipt previous = EVENT_RECEIPTS.get(trigger.messageId);
                if (previous != null && !previous.trigger.body.equals(trigger.body)) return rejected("MESSAGE_CONFLICT");
                if (!DEMO_EVENT.equals(trigger.eventId)) return rejected("EVENT_NOT_AVAILABLE");
                if (previous == null && EVENT_RECEIPTS.size() >= 64) return rejected("CAPACITY");
                if (previous == null) EVENT_RECEIPTS.put(trigger.messageId, new DemoReceipt(trigger, now));
                reply.addProperty("eventId", trigger.eventId);
                reply.addProperty("messageId", trigger.messageId);
                reply.addProperty("receivedAt", previous == null ? now : previous.receivedAt);
                reply.addProperty("duplicate", previous != null);
            }
            return new HomeyRestClient.Reply(200, reply.toString());
        } catch (java.io.IOException | RuntimeException invalid) {
            return rejected("INVALID_REQUEST");
        }
    }

    /** Applies a fixture claim or validates its simulated binding. */
    private static synchronized HomeyRestClient.Reply pairing(HomeyRestClient.Operation operation, String body) {
        try {
            JSONObject request = new JSONObject(body);
            if (!PHONE.equals(request.opt("deviceId"))) return rejected("UNKNOWN_DEVICE");
            String id = request.getString("installationId");
            if (operation == HomeyRestClient.Operation.CLAIM) {
                if (!REFERENCE.equals(request.opt("pairingReference"))) return rejected("PAIRING_MISMATCH");
                String nextMessage = request.getString("messageId");
                if (!nextMessage.equals(message) || !id.equals(installation)) {
                    installation = id;
                    message = nextMessage;
                    generation++;
                    for (Iterator<String> names = Metrics.STATES.keys(); names.hasNext();) {
                        names.next();
                        names.remove();
                    }
                }
            } else if (!matches(request)) return rejected("BINDING_MISMATCH");
            JSONObject reply = new PhoneBindingProtocol.Binding(PHONE, installation, generation).envelope()
                    .put("accepted", true).put("state", "active");
            if (operation == HomeyRestClient.Operation.VALIDATE) {
                reply.put("homeyId", "simulation").put("appId", HomeyRestClient.APP_ID).put("available", true);
            }
            return new HomeyRestClient.Reply(200, reply.toString());
        } catch (JSONException invalid) {
            return rejected("INVALID_REQUEST");
        }
    }

    /** Rejects uploads and status for unconfirmed or replaced simulator devices. */
    private static boolean matches(JSONObject request) {
        return installation != null && PHONE.equals(request.opt("deviceId")) &&
                installation.equals(request.opt("installationId")) && generation == request.optLong("bindingVersion");
    }

    /** Formats a fixture rejection in the application envelope used by Homey. */
    private static HomeyRestClient.Reply rejected(String code) {
        return new HomeyRestClient.Reply(200,
                "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"" + code + "\"}}");
    }

    /** Updates simulated metric metadata or reads it back through the protected-status shape. */
    private static synchronized HomeyRestClient.Reply snapshot(HomeyRestClient.Operation operation, String body) {
        try {
            JSONObject request = new JSONObject(body);
            if (!matches(request)) return rejected("BINDING_MISMATCH");
            JSONObject envelope = new PhoneBindingProtocol.Binding(PHONE, installation, generation).envelope()
                    .put("accepted", true);
            if (operation == HomeyRestClient.Operation.STATUS) {
                JSONObject statuses = new JSONObject();
                for (String name : BatterySnapshot.NAMES) {
                    JSONObject state = Metrics.STATES.optJSONObject(name);
                    if (state == null) state = new JSONObject().put("state", "unknown").put("measuredAt", JSONObject.NULL);
                    statuses.put(name, state);
                }
                return new HomeyRestClient.Reply(200, envelope.put("deviceId", PHONE)
                        .put("serverTime", System.currentTimeMillis()).put("staleAfterMs", 3600000)
                        .put("metrics", statuses).toString());
            }
            envelope.remove("deviceId");
            envelope.remove("installationId");
            envelope.remove("bindingVersion");
            long when = request.getLong("measuredAt");
            JSONObject metrics = request.getJSONObject("metrics");
            JSONArray disabled = request.optJSONArray("disabledMetrics");
            JSONArray applied = new JSONArray();
            for (Iterator<String> names = metrics.keys(); names.hasNext();) {
                String name = names.next();
                boolean unknownEnum = "unknown".equals(metrics.opt(name))
                        && ("charging_status".equals(name) || "charger_type".equals(name) || "battery_health".equals(name));
                state(name, when, metrics.isNull(name) || unknownEnum ? "unavailable" : "available");
                applied.put(name);
            }
            for (int i = 0; disabled != null && i < disabled.length(); i++) {
                String name = disabled.getString(i);
                state(name, when, "not_shared");
                applied.put(name);
            }
            String reply = envelope.put("messageId", request.getString("messageId")).put("duplicate", false)
                    .put("appliedMetrics", applied).put("unchangedMetrics", new JSONArray())
                    .put("uncertainMetrics", new JSONArray()).put("notAppliedMetrics", new JSONArray()).toString();
            return new HomeyRestClient.Reply(200, reply, null, null, body.getBytes(StandardCharsets.UTF_8).length);
        } catch (JSONException invalid) {
            return new HomeyRestClient.Reply(400, "");
        }
    }

    /** Stores only validated fixture state and timestamp for a recognized metric. */
    private static void state(String name, long when, String state) throws JSONException {
        if (BatterySnapshot.NAMES.contains(name)) {
            Metrics.STATES.put(name, new JSONObject().put("state", state).put("measuredAt", when));
        }
    }
}
