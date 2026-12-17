package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/** Exercises durable delivery with a fake clock and transport interruptions. */
public class GeofenceDeliveryTest {
    private static final String A = "55555555-5555-4555-8555-555555555555";
    private static final String B = "66666666-6666-4666-8666-666666666666";
    private static final String DEVICE = "11111111-1111-4111-8111-111111111111";
    private static final String INSTALL = "33333333-3333-4333-8333-333333333333";
    private GeofenceState state = new GeofenceState(new JsonObject());
    private GeofenceState.Generation binding = new GeofenceState.Generation(DEVICE, INSTALL, 1, "first");
    private long now = 1800000000000L;

    /** An in-flight normal ACK cannot consume a durable empty-catalog revocation. */
    @Test public void revocationSupersedesNormalSync() {
        configure(true);
        deliver(payload -> {
            configure(false);
            return ack(payload);
        });
        GeofenceState.Attempt revoke = next();
        assertNotNull(revoke);
        assertEquals(0, json(revoke).getAsJsonArray("geofences").size());
        assertEquals(2, json(revoke).get("revision").getAsLong());
        GeofenceState reopened = new GeofenceState(JsonParser.parseString(state.json().toString()).getAsJsonObject());
        assertEquals(revoke.body, reopened.next(now).body);
        deliver(this::ack);
        assertNull(next());
    }

    /** A late receipt cannot remove a newer transition for the same fence. */
    @Test public void latestEventSurvivesOlderAck() {
        baseline();
        observe(A, "outside");
        deliver(payload -> {
            observe(A, "inside");
            return ack(payload);
        });
        assertEquals("enter", json(next()).get("transition").getAsString());
        assertEquals(4, json(next()).get("sequence").getAsLong());
    }

    /** Responses from an old binding cannot advance the new binding's revision. */
    @Test public void repairDuringRequest() {
        configure(true);
        deliver(payload -> {
            binding = new GeofenceState.Generation(DEVICE, INSTALL, 2, "replacement");
            configure(true);
            return ack(payload);
        });
        assertEquals(2, json(next()).get("bindingVersion").getAsLong());
        assertEquals(1, json(next()).get("revision").getAsLong());
    }

    /** Rejects wrong types, duplicates, extra properties and mismatched sequence. */
    @Test public void strictAck() {
        baseline();
        observe(A, "outside");
        GeofenceState.Attempt attempt = next();
        String good = ack(attempt).body;
        assertTrue(GeofenceDelivery.accepted(attempt, new HomeyRestClient.Reply(200, good)));
        for (String bad : Arrays.asList(good.replace("\"accepted\":true", "\"accepted\":\"true\""),
                good.replace("\"sequence\":3", "\"sequence\":\"3\""),
                good.replace("\"sequence\":3", "\"sequence\":4"),
                good.replace("\"sequence\":3", "\"sequence\":3e0"),
                good.replace("\"accepted\":true", "\"accepted\":false,\"accepted\":true"),
                good.replace("\"accepted\":true", "\"accepted\":true,\"extra\":1"))) {
            assertFalse(bad, GeofenceDelivery.accepted(attempt, new HomeyRestClient.Reply(200, bad)));
        }
    }

    /** Supersession affects only the matching fence, and unchanged catalogs stay quiet. */
    @Test public void independentFenceQueues() {
        baseline();
        observe(A, "outside"); observe(B, "outside"); observe(A, "inside");
        assertEquals(A, json(next()).get("geofenceId").getAsString());
        assertEquals("enter", json(next()).get("transition").getAsString());
        deliver(this::ack);
        assertEquals(B, json(next()).get("geofenceId").getAsString());
        deliver(this::ack);
        assertNull(next());
    }

    /** Retries the same bytes after Retry-After and expires to a silent state report. */
    @Test public void retryAndExpiry() {
        baseline();
        observe(A, "outside");
        String body = next().body;
        deliver(p -> new HomeyRestClient.Reply(429, "", null, "30", 0));
        now += 29_999;
        assertNull(next());
        now++;
        assertEquals(body, next().body);
        now += 30_000;
        assertFalse(next().event());
        assertEquals("outside", json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
    }

    /** Coalesces initial ENTER/DWELL into a silent baseline and refreshes only trusted monitoring. */
    @Test public void initialObservationAndFreshness() {
        configure(true);
        observe(A, "inside"); observe(A, "inside");
        assertFalse(next().event());
        assertEquals("inside", json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
        deliver(this::ack);
        assertNull(next());
        now += 900_000;
        state.refresh(true, now);
        assertFalse(next().event());
        assertEquals(now, json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("reportedAt").getAsLong());
        state.refresh(false, now);
        assertEquals("unknown", json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
    }

    /** A later opt-in waits for the recorded empty catalog to be acknowledged. */
    @Test public void reenableWaitsForRevocationReceipt() {
        configure(true);
        deliver(this::ack);
        configure(false);
        GeofenceState.Attempt empty = next();
        configure(true);
        assertEquals(empty.body, next().body);
        deliver(this::ack);
        configure(true);
        assertEquals(3, json(next()).get("revision").getAsLong());
        assertEquals("unknown", json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
    }

    /** A retry run is bounded even when the process lost each in-flight response. */
    @Test public void pendingLeasesPersistAcrossRestart() {
        baseline();
        observe(A, "outside");
        String payload = next().body;
        for (long wait : new long[]{16_000, 17_000, 19_000, 8_000}) {
            GeofenceState.Attempt attempt = next();
            assertEquals(payload, attempt.body);
            assertTrue(state.reserve(attempt, now));
            GeofenceState reopened = new GeofenceState(JsonParser.parseString(state.json().toString()).getAsJsonObject());
            assertNull(reopened.next(now));
            now += wait;
        }
        assertFalse(next().event());
    }

    /** A missing catalog is restored silently before retrying the original event. */
    @Test public void configRequiredRestoresPreEventWatermark() {
        baseline();
        observe(A, "outside");
        String payload = next().body;
        deliver(p -> new HomeyRestClient.Reply(200,
                "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"CONFIG_REQUIRED\"}}"));
        JsonObject wire = json(next());
        assertEquals("inside", wire.getAsJsonArray("geofences").get(0).getAsJsonObject()
                .get("state").getAsString());
        assertFalse(wire.toString().contains("geometry"));
        deliver(this::ack);
        assertEquals(payload, next().body);
    }

    /** Losing monitoring continuity clears local assertions without synthesizing transitions. */
    @Test public void geometryChangeInvalidatesPendingTransition() {
        baseline();
        observe(A, "outside");
        state.configure(binding, true, Arrays.asList(
                new GeofenceState.Fence(A, "A", true, "new geometry"),
                new GeofenceState.Fence(B, "B", true, "geometry-b")), null, now);
        observe(A, "inside");
        assertFalse(next().event());
        JsonObject wire = json(next());
        assertEquals(2, wire.get("revision").getAsLong());
        assertEquals("unknown", wire.getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
        deliver(this::ack);
        assertNull(next());
    }

    /** Key repair synchronizes latest presence silently and drops events collected during pause. */
    @Test public void authPauseDoesNotReplayTransitions() {
        baseline();
        observe(A, "outside");
        deliver(p -> new HomeyRestClient.Reply(401, ""));
        observe(A, "inside");
        assertNull(next());
        state.repaired();
        assertFalse(next().event());
        assertEquals("inside", json(next()).getAsJsonArray("geofences").get(0)
                .getAsJsonObject().get("state").getAsString());
        deliver(this::ack);
        assertNull(next());
    }

    /** Route probing and failover share the event's remaining lifetime. */
    @Test public void httpDeadlineCannotOutliveEvent() {
        baseline();
        observe(A, "outside");
        GeofenceState.Attempt attempt = next();
        assertEquals(15_000, GeofenceDelivery.deadlineMs(attempt, now));
        assertEquals(4, GeofenceDelivery.deadlineMs(attempt, now + 59_996));
        assertEquals(0, GeofenceDelivery.deadlineMs(attempt, now + 60_000));
    }

    /** Loss of counters for a known generation fails closed until an explicit new binding. */
    @Test public void missingGenerationHistoryRequiresRepair() {
        assertTrue(GeofenceState.historyMissing("active", "active", ""));
        assertTrue(GeofenceState.historyMissing("active", "active", "other"));
        assertFalse(GeofenceState.historyMissing("active", "active", "active"));
        assertFalse(GeofenceState.historyMissing("replacement", "active", ""));
    }

    /** A rejection for the same credential pauses a newer event that superseded the old attempt. */
    @Test public void supersededEventAuthRejectionStillPauses() {
        baseline();
        observe(A, "outside");
        deliver(p -> {
            observe(A, "inside");
            return new HomeyRestClient.Reply(403, "");
        });
        assertNull(next());
        assertEquals("error", state.status(now));
    }

    /** Local expiry inside route preparation reconciles silently rather than reporting a rejection. */
    @Test public void transportExpiryDoesNotBecomeProtocolError() {
        baseline();
        observe(A, "outside");
        deliver(p -> new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.EXPIRED));
        assertEquals("pending", state.status(now));
        assertFalse(next().event());
        deliver(this::ack);
        assertEquals("synced", state.status(now));
    }

    /** Only fresh observations from the current monitor are shown in the overview. */
    @Test public void overviewPresenceRequiresFreshCurrentMonitor() {
        configure(true);
        assertTrue(state.knownPresence("monitor", now).isEmpty());

        observe(A, "inside");
        observe(B, "outside");
        String before = state.json().toString();
        assertEquals("inside", state.knownPresence("monitor", now).get(A));
        assertEquals("outside", state.knownPresence("monitor", now).get(B));
        assertTrue(state.knownPresence("previous-monitor", now).isEmpty());
        assertTrue(state.knownPresence(null, now).isEmpty());
        assertTrue(state.knownPresence("monitor", now + 60 * 60_000L).isEmpty());
        assertEquals(before, state.json().toString());
    }

    @Test public void twoHoursOfSilentInsideAndOutsideRefreshes() {
        configure(true);
        observe(A, "inside");
        observe(B, "outside");
        JsonObject first = json(next());
        deliver(this::ack);
        for (int tick = 0; tick < 8; tick++) {
            now += GeofenceState.REFRESH_MS;
            assertNull(next());
            state.periodicRefresh("monitor", true, now);
            assertEquals(now, state.lastRefresh());
            assertFalse(next().event());
            JsonObject update = json(next());
            for (int index = 0; index < 2; index++) {
                JsonObject original = first.getAsJsonArray("geofences").get(index).getAsJsonObject();
                JsonObject refreshed = update.getAsJsonArray("geofences").get(index).getAsJsonObject();
                assertEquals(original.get("state"), refreshed.get("state"));
                assertEquals(original.get("sequence"), refreshed.get("sequence"));
                assertEquals(now, refreshed.get("reportedAt").getAsLong());
            }
            deliver(this::ack);
            assertNull(next());
            assertEquals("synced", state.fenceSyncStatus(A, now));
            assertEquals("synced", state.fenceSyncStatus(B, now));
        }
    }

    @Test public void restartNeedsNewBaselineAndPendingRegistrationDoesNotEraseCallback() {
        baseline();
        now += 2 * GeofenceState.REFRESH_MS;
        state = new GeofenceState(JsonParser.parseString(state.json().toString()).getAsJsonObject());
        GeofenceState.Fence fence = new GeofenceState.Fence(A, "A", true, "geometry-a");
        state.configure(binding, true, Arrays.asList(fence), "new-monitor", now);
        state.periodicRefresh("new-monitor", false, now);
        assertEquals("unknown", GeofenceState.string(state.desiredReport(A), "state"));
        assertTrue(state.knownPresence("new-monitor", now).isEmpty());
        assertFalse(next().event());
        deliver(this::ack);

        observe(A, "outside"); // Initial EXIT on a new platform registration.
        state.periodicRefresh("new-monitor", false, now);
        assertEquals("outside", GeofenceState.string(state.desiredReport(A), "state"));
        assertFalse(next().event());
        deliver(this::ack);
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("new-monitor", true, now);
        assertFalse(next().event());
        deliver(this::ack);
        assertEquals("outside", state.knownPresence("new-monitor", now).get(A));
    }

    @Test public void missingContinuityOrExpiredEvidenceStaysUnknownUntilSilentObservation() {
        baseline();
        now += GeofenceState.FRESH_MS;
        state.periodicRefresh("monitor", true, now);
        assertFalse(next().event());
        assertEquals("unknown", GeofenceState.string(state.desiredReport(A), "state"));
        deliver(this::ack);
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        assertNull(next());
        observe(A, "inside");
        assertFalse(next().event());
        deliver(this::ack);
        assertEquals("inside", state.knownPresence("monitor", now).get(A));
    }

    @Test public void offlineSendAttemptDoesNotAdvanceReceiptAndReconnectsWithExactRetry() {
        baseline();
        long lastReceipt = now;
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        GeofenceState.Attempt attempt = next();
        assertTrue(state.reserve(attempt, now));
        deliverAttempt(attempt, p -> new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.OFFLINE));
        JsonObject history = state.diagnosticSnapshot(A);
        assertEquals(now, GeofenceState.number(history, "attemptedAt"));
        assertEquals(lastReceipt, GeofenceState.number(history, "confirmedAt"));
        assertEquals("pending", state.fenceSyncStatus(A, now));
        now += 1_000;
        GeofenceState.Attempt retry = next();
        assertEquals(attempt.body, retry.body);
        assertTrue(state.reserve(retry, now));
        deliverAttempt(retry, this::ack);
        history = state.diagnosticSnapshot(A);
        assertEquals(now, GeofenceState.number(history, "confirmedAt"));
        assertEquals(now - 1_000, GeofenceState.number(GeofenceState.object(history, "confirmed"), "reportedAt"));
    }

    @Test public void supersededReceiptsCannotOverwriteDiagnosticsOrReintroduceFences() {
        baseline();
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        GeofenceState.Attempt old = next();
        assertTrue(state.reserve(old, now));
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        deliver(this::ack);
        JsonObject latest = state.diagnosticSnapshot(A);
        deliverAttempt(old, this::ack);
        assertEquals(latest, state.diagnosticSnapshot(A));

        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        GeofenceState.Attempt removed = next();
        state.configure(binding, true, Arrays.asList(
                new GeofenceState.Fence(B, "B", false, "geometry-b")), null, now);
        deliverAttempt(removed, this::ack);
        assertTrue(state.diagnosticSnapshot(A).entrySet().isEmpty());
        assertTrue(state.diagnosticSnapshot(B).entrySet().isEmpty());
        assertEquals("unknown", GeofenceState.string(state.desiredReport(B), "state"));
        GeofenceState.Generation replacement = new GeofenceState.Generation(
                binding.device, binding.installation, binding.version + 1, "new-binding");
        state.configure(replacement, true, Arrays.asList(
                new GeofenceState.Fence(A, "A", true, "geometry-a")), null, now);
        deliverAttempt(removed, this::ack);
        assertEquals(0, state.lastRefresh());
        assertTrue(state.diagnosticSnapshot(A).entrySet().isEmpty());
    }

    @Test public void invalidReceiptNeverRecordsConfirmationAndCredentialRepairClearsHistory() {
        baseline();
        now += GeofenceState.REFRESH_MS;
        state.periodicRefresh("monitor", true, now);
        GeofenceState.Attempt attempt = next();
        assertTrue(state.reserve(attempt, now));
        deliverAttempt(attempt, p -> new HomeyRestClient.Reply(200, "{}"));
        assertEquals(now, GeofenceState.number(state.diagnosticSnapshot(A), "attemptedAt"));
        assertEquals(now - GeofenceState.REFRESH_MS, GeofenceState.number(state.diagnosticSnapshot(A), "confirmedAt"));
        state.repaired();
        state.clearDiagnostics();
        assertTrue(state.diagnosticSnapshot(A).entrySet().isEmpty());
        assertFalse(next().event());
    }

    private void deliverAttempt(GeofenceState.Attempt attempt, GeofenceDelivery.Transport transport) {
        GeofenceDelivery.deliver(attempt, transport, (sent, outcome, delay) ->
                state.complete(sent, outcome, now, delay), () -> now, () -> 0);
    }

    /** Prepares identical local metadata for both generations. */
    private void configure(boolean sharing) {
        state.configure(binding, sharing, Arrays.asList(
                new GeofenceState.Fence(A, "A", true, "geometry-a"),
                new GeofenceState.Fence(B, "B", true, "geometry-b")), "monitor", now);
    }

    /** Establishes both known states without generating transitions. */
    private void baseline() {
        configure(true);
        observe(A, "inside"); observe(B, "inside");
        deliver(this::ack);
    }

    /** Applies a normalized observation using a one-minute event TTL. */
    private void observe(String id, String presence) {
        state.observe(id, presence, now, 60_000);
    }

    /** Selects the next durable attempt using the fake clock. */
    private GeofenceState.Attempt next() { return state.next(now); }

    /** Delivers one request, allowing the fake transport to change state before the reply. */
    private void deliver(GeofenceDelivery.Transport transport) {
        GeofenceDelivery.deliver(state.next(now), transport, (attempt, outcome, delay) ->
                state.complete(attempt, outcome, now, delay), () -> now, () -> 0);
    }

    /** Parses a fixture request into exact receipt fields. */
    private HomeyRestClient.Reply ack(GeofenceState.Attempt attempt) {
        JsonObject receipt = json(attempt);
        for (String key : Arrays.asList("geofences", "transition", "occurredAt", "expiresAt")) receipt.remove(key);
        receipt.addProperty("accepted", true);
        return new HomeyRestClient.Reply(200, receipt.toString());
    }

    /** Parses the generated wire payload. */
    private static JsonObject json(GeofenceState.Attempt attempt) {
        return JsonParser.parseString(attempt.body).getAsJsonObject();
    }
}
