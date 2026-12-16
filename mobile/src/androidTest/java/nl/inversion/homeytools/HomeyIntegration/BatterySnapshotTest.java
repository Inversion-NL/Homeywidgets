package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.Tools.BatteryStatus.BatteryMetric;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

import static org.junit.Assert.*;

/** Verifies the v1 snapshot sender against fixtures without contacting Homey. */
public class BatterySnapshotTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final Binding BINDING = new Binding(HomeySimulationTransport.ORIGIN,
            HomeySimulationTransport.KEY, new PhoneBindingProtocol.Binding(HomeySimulationTransport.PHONE,
                    "33333333-3333-4333-8333-333333333333", 1));

    /** Checks all thirteen bundled and single-metric mappings, redaction, UUID, TTL and UTF-8 size. */
    @Test
    public void allThirteenFieldsUseContractUnitsAndCanBeSelectedIndividually() throws Exception {
        BatteryReading fixture = HomeySimulationTransport.reading();
        BatterySnapshot all = sample(fixture, EnumSet.allOf(BatteryMetric.class));
        JSONObject readings = new JSONObject(all.body).getJSONObject("metrics");
        assertEquals(13, readings.length());
        assertEquals(8, new JSONObject(all.body).length());
        assertEquals(BINDING.tuple.installationId, new JSONObject(all.body).getString("installationId"));
        assertEquals(1, new JSONObject(all.body).getLong("bindingVersion"));
        assertEquals(78, readings.getInt("battery_percent"));
        assertEquals(32.5, readings.getDouble("temperature_c"), 0);
        assertEquals("charging", readings.getString("charging_status"));
        assertEquals(1.435, readings.getDouble("power_w"), 1e-12);
        assertEquals("usb", readings.getString("charger_type"));
        assertEquals("good", readings.getString("battery_health"));
        assertEquals(4.1, readings.getDouble("voltage_v"), 0);
        assertEquals("Li-ion", readings.getString("technology"));
        assertEquals(-950.5, readings.getDouble("average_current_ma"), 0);
        assertEquals(1800, readings.getDouble("remaining_charge_mah"), 0);
        assertEquals(-350, readings.getDouble("current_ma"), 0);
        assertEquals(7.38, readings.getDouble("remaining_energy_wh"), 0);
        assertEquals(3600, readings.getLong("time_until_full_seconds"));
        assertTrue(all.bytes <= BatterySnapshot.MAX_BYTES);
        assertTrue(HomeyRestClient.phoneId(all.id));
        assertEquals(NOW, new JSONObject(all.body).getLong("measuredAt"));
        assertEquals(NOW + 300_000, all.expiresAt);
        assertFalse(all.preview().contains(BINDING.phoneId));
        assertFalse(all.preview().contains(all.id));

        for (BatteryMetric metric : BatteryMetric.values()) {
            BatterySnapshot one = sample(fixture, EnumSet.of(metric));
            JSONObject value = new JSONObject(one.body).getJSONObject("metrics");
            assertEquals(1, value.length());
            assertEquals(readings.get(metric.key), value.get(metric.key));
        }
    }

    /** Exercises wire enums, bounds, nulls and disjoint disable-only payloads. */
    @Test
    public void enumsUnavailableSentinelsAndDisableOnlyAreDistinct() throws Exception {
        BatteryReading r = new BatteryReading();
        r.technology = " invalid# ";
        JSONObject missing = new JSONObject(sample(r, EnumSet.allOf(BatteryMetric.class)).body)
                .getJSONObject("metrics");
        for (BatteryMetric metric : BatteryMetric.values()) {
            if (metric == BatteryMetric.CHARGING || metric == BatteryMetric.HEALTH) {
                assertEquals("unknown", missing.getString(metric.key));
            } else assertTrue(metric.key, missing.isNull(metric.key));
        }
        String[] statuses = {"unknown", "charging", "discharging", "not_charging", "full"};
        for (int i = 0; i < statuses.length; i++) {
            r.status = i + 1;
            assertEquals(statuses[i], BatterySnapshot.value(BatteryMetric.CHARGING, r));
        }
        String[] health = {"unknown", "good", "overheat", "dead", "over_voltage", "unspecified_failure", "cold"};
        for (int i = 0; i < health.length; i++) {
            r.health = i + 1;
            assertEquals(health[i], BatterySnapshot.value(BatteryMetric.HEALTH, r));
        }
        int[] plugs = {0, 1, 2, 4, 8, 3};
        String[] chargers = {"none", "ac", "usb", "wireless", "dock", "unknown"};
        for (int i = 0; i < plugs.length; i++) {
            r.plugged = plugs[i];
            assertEquals(chargers[i], BatterySnapshot.value(BatteryMetric.CHARGER, r));
        }
        r.technology = "  Li-ion+ (A/B) ";
        assertEquals("Li-ion+ (A/B)", BatterySnapshot.value(BatteryMetric.TECHNOLOGY, r));
        r.technology = "abcdefghijklmnopqrstuvwxyz1234567";
        assertEquals(JSONObject.NULL, BatterySnapshot.value(BatteryMetric.TECHNOLOGY, r));
        r.currentMicroAmps = 0;
        assertEquals(0d, BatterySnapshot.value(BatteryMetric.CURRENT, r));
        r.voltageMillivolts = 30_001;
        assertEquals(JSONObject.NULL, BatterySnapshot.value(BatteryMetric.VOLTAGE, r));

        BatterySnapshot disabled = new BatterySnapshot(BINDING.tuple, NOW, null, Collections.emptySet(),
                Collections.singleton("technology"));
        JSONObject body = new JSONObject(disabled.body);
        assertEquals(0, body.getJSONObject("metrics").length());
        assertEquals("technology", body.getJSONArray("disabledMetrics").getString(0));
        assertThrows(IllegalArgumentException.class, () -> new BatterySnapshot(BINDING.tuple, NOW, r,
                EnumSet.of(BatteryMetric.TECHNOLOGY), Collections.singleton("technology")));
    }

    /** Verifies Retry-After delays, identical payload retries and attempt counters. */
    @Test
    public void throttlingAndTimeoutRetryOriginalBodyAndCountAttempts() throws Exception {
        BatterySnapshot sample = sample(HomeySimulationTransport.reading(), EnumSet.of(BatteryMetric.LEVEL));
        AtomicLong clock = new AtomicLong(NOW);
        List<String> bodies = new ArrayList<>();
        List<Long> waits = new ArrayList<>();
        HomeyRestClient.Transport transport = (origin, key, op, body, deadline) -> {
            assertEquals(Operation.SNAPSHOT, op);
            bodies.add(body);
            if (bodies.size() == 1) return new Reply(429, "", null, "5", sample.bytes);
            if (bodies.size() == 2) throw new SocketTimeoutException();
            return success(sample, true);
        };
        SnapshotDelivery delivery = delivery(transport, clock, ms -> {
            waits.add(ms);
            clock.addAndGet(ms);
        });
        UploadAttempts trace = new UploadAttempts();
        HomeyRestClient.Result result = delivery.upload(BINDING, sample, () -> false, trace);
        assertEquals(Code.OK, result.code);
        assertEquals(Boolean.TRUE, result.duplicate);
        assertEquals(Arrays.asList(5000L, 2000L), waits);
        assertEquals(Arrays.asList(sample.body, sample.body, sample.body), bodies);
        assertEquals(3, trace.count);
        assertEquals(1, trace.throttled);
        assertEquals(2L * sample.bytes, trace.payloadBytes);
        assertEquals(5000, SnapshotDelivery.retryAfter("Fri, 15 Jan 2027 08:00:05 GMT",
                java.time.Instant.parse("2027-01-15T08:00:00Z").toEpochMilli()));
    }

    /** Checks that opt-out and terminal replies never replay an old payload. */
    @Test
    public void expiryOptOutPartialAndCompatibilityStopWithoutReplay() throws Exception {
        BatterySnapshot sample = sample(HomeySimulationTransport.reading(), EnumSet.of(BatteryMetric.LEVEL));
        AtomicLong clock = new AtomicLong(NOW);
        assertEquals(Code.EXPIRED, delivery((o, k, op, b, d) -> new Reply(429, "", null, "300", 1),
                clock, ms -> fail("Must not wait past expiry")).upload(BINDING, sample, () -> false,
                new UploadAttempts()).code);

        AtomicBoolean optedOut = new AtomicBoolean();
        UploadAttempts trace = new UploadAttempts();
        assertEquals(Code.REVOKED_IN_FLIGHT, delivery((o, k, op, b, d) -> new Reply(429, "", null, "5", 1),
                clock, ms -> optedOut.set(true)).upload(BINDING, sample, optedOut::get, trace).code);
        assertEquals(1, trace.count);

        JSONObject partial = new JSONObject(success(sample, false).body)
                .put("accepted", false).put("retryable", false)
                .put("appliedMetrics", new JSONArray())
                .put("uncertainMetrics", new JSONArray(sample.touched))
                .put("error", new JSONObject().put("code", "PARTIAL_UPDATE"));
        assertEquals(Code.PARTIAL_UPDATE, once(sample, new Reply(200, partial.toString())));
        assertEquals(Code.INVALID_RESPONSE, once(sample, new Reply(200, partial.put("messageId", "other").toString())));
        assertEquals(Code.UPDATE_UNCERTAIN, once(sample, new Reply(200,
                "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"UPDATE_UNCERTAIN\"}}")));
        assertEquals(Code.SNAPSHOT_UNSUPPORTED, once(sample, new Reply(404, "")));
        assertEquals(Code.AUTH_REQUIRED, once(sample, new Reply(401, "")));
        assertEquals(Code.SCOPE_DENIED, once(sample, new Reply(403, "")));
        assertEquals(Code.INVALID_RESPONSE, once(sample, new Reply(200, "{\"protocolVersion\":1,\"accepted\":true}")));
    }

    /** Checks bounded offline retries and the result if consent changes during a response. */
    @Test
    public void offlineRecoveryNeverExceedsFourAttemptsAndLateReceiptIsMarked() throws Exception {
        BatterySnapshot sample = sample(HomeySimulationTransport.reading(), EnumSet.of(BatteryMetric.LEVEL));
        AtomicLong clock = new AtomicLong(NOW);
        UploadAttempts trace = new UploadAttempts();
        SnapshotDelivery offline = delivery((o, k, op, b, d) -> {
            assertEquals(sample.body, b);
            throw new java.net.UnknownHostException();
        }, clock, clock::addAndGet);
        assertEquals(Code.OFFLINE, offline.upload(BINDING, sample, () -> false, trace).code);
        assertEquals(4, trace.count);
        AtomicBoolean optedOut = new AtomicBoolean();
        SnapshotDelivery late = delivery((o, k, op, b, d) -> {
            optedOut.set(true);
            return success(sample, false);
        }, clock, ms -> fail("Must not retry"));
        assertEquals(Code.REVOKED_IN_FLIGHT, late.upload(BINDING, sample, optedOut::get, new UploadAttempts()).code);
    }

    /** Checks fake status transitions without returning sensor values or identifiers. */
    @Test
    public void simulationReadsOnlyStatusMetadata() throws Exception {
        HomeySimulationTransport fake = new HomeySimulationTransport();
        JSONObject claim = new JSONObject(PhoneBindingProtocol.scan(HomeySimulationTransport.ownerCode(NOW), NOW)
                .claim(BINDING.tuple.installationId));
        PhoneBindingProtocol.Binding tuple = PhoneBindingProtocol.confirm(new JSONObject(fake.send(
                BINDING.origin, BINDING.key, Operation.CLAIM, claim.toString(), 1000).body), claim);
        Binding bound = new Binding(BINDING.origin, BINDING.key, tuple);
        SnapshotDelivery delivery = delivery(fake, new AtomicLong(NOW), ms -> fail("No retry"));
        BatterySnapshot sample = new BatterySnapshot(tuple, NOW, HomeySimulationTransport.reading(),
                EnumSet.of(BatteryMetric.TECHNOLOGY), Collections.emptySet());
        assertEquals(Code.OK, delivery.upload(bound, sample, () -> false, new UploadAttempts()).code);
        assertTrue(delivery.status(bound).detail.contains("technology: available"));
        BatterySnapshot disabled = new BatterySnapshot(tuple, NOW + 1, null, Collections.emptySet(),
                Collections.singleton("technology"));
        assertEquals(Code.OK, delivery.upload(bound, disabled, () -> false, new UploadAttempts()).code);
        String status = delivery.status(bound).detail;
        assertTrue(status.contains("technology: not_shared"));
        assertFalse(status.contains("Li-ion"));
        assertFalse(status.contains(BINDING.phoneId));
    }

    /** Runs a single fixture reply and asserts the sender did not retry it. */
    private static Code once(BatterySnapshot sample, Reply reply) {
        UploadAttempts attempts = new UploadAttempts();
        Code result = delivery((o, k, op, b, d) -> reply, new AtomicLong(NOW), ms -> fail("Unexpected retry"))
                .upload(BINDING, sample, () -> false, attempts).code;
        assertEquals(1, attempts.count);
        return result;
    }

    /** Builds a fresh fixture from the supplied raw battery reading and selection. */
    private static BatterySnapshot sample(BatteryReading reading, EnumSet<BatteryMetric> selected) throws Exception {
        return new BatterySnapshot(BINDING.tuple, NOW, reading, selected, Collections.emptySet());
    }

    /** Injects an offline transport, deterministic time and test waiting. */
    private static SnapshotDelivery delivery(HomeyRestClient.Transport transport, AtomicLong clock,
                                             HomeyRestClient.Pause pause) {
        return new SnapshotDelivery(new HomeyRestClient(transport, clock::get, pause), clock::get, pause);
    }

    /** Builds a validated successful fixture for the sample's complete metric set. */
    private static Reply success(BatterySnapshot sample, boolean duplicate) {
        try {
            JSONObject envelope = new JSONObject().put("protocolVersion", 1).put("accepted", true)
                    .put("messageId", sample.id).put("duplicate", duplicate)
                    .put("appliedMetrics", new JSONArray(sample.touched)).put("unchangedMetrics", new JSONArray())
                    .put("uncertainMetrics", new JSONArray()).put("notAppliedMetrics", new JSONArray());
            return new Reply(200, envelope.toString(), null, null, sample.bytes);
        } catch (org.json.JSONException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
