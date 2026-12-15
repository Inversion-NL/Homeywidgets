package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.net.URI;
import java.util.Arrays;

import nl.inversion.homeytools.HomeyIntegration.AndroidAutoState.Attempt;
import nl.inversion.homeytools.HomeyIntegration.AndroidAutoState.Phase;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

import static org.junit.Assert.*;

/** Exercises the persisted state machine without a phone, a network or an Android clock. */
public class AndroidAutoStateTest {
    private final PhoneBindingProtocol.Binding tuple = new PhoneBindingProtocol.Binding(
            "11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222", 1);
    private long now = 1_800_000_000_000L;
    private AndroidAutoState state = new AndroidAutoState(new JsonObject(), tuple, "one", "key");

    private void reopen(String generation, String credential) {
        state = new AndroidAutoState(JsonParser.parseString(state.data.toString()).getAsJsonObject(),
                tuple, generation, credential);
    }

    private Reply ack(Attempt sent, boolean duplicate) {
        JsonObject body = new JsonObject();
        body.addProperty("protocolVersion", 1);
        body.addProperty("accepted", true);
        body.addProperty("messageId", sent.id);
        body.addProperty("receivedAt", sent.measured + 1);
        body.addProperty("duplicate", duplicate);
        return new Reply(200, body.toString());
    }

    private Reply error(String code) {
        return new Reply(200, "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"" + code + "\"}}");
    }

    private void accept() {
        Attempt sent = state.head();
        state.complete(sent, ack(sent, false), ++now, 0);
    }

    private void sample(String value) {
        state.sample(state.string("token"), value, ++now, now);
    }

    private void active() {
        state.consent(true, now);
        accept();
        sample("connected");
    }

    @Test public void pairedOrLegacyFlagAloneCannotCreateConsent() {
        reopen("one", "key");
        state.reconcile(false, true, now);
        sample("connected");
        assertFalse(state.enabled());
        assertFalse(state.pending());
        assertNull(state.head());
        assertEquals(-1, state.delay(now));
    }

    @Test public void interruptionAfterVetoBeforeEncryptedCommitRecoversOnlyWithdrawal() {
        active();
        Attempt live = state.head();
        reopen("one", "key");
        state.reconcile(false, false, ++now);
        assertFalse(state.head().sharing);
        assertEquals(Phase.DISABLE, state.phase());
        state.complete(live, ack(live, true), now, 0);
        String withdrawal = state.head().body;
        reopen("one", "key");
        state.reconcile(false, false, ++now);
        assertEquals(withdrawal, state.head().body);
        state.reconcile(false, true, ++now);
        assertFalse(state.enabled());
    }

    @Test public void reconnectAfterTransportFailureRequestsFreshObservation() {
        active();
        Attempt old = state.head();
        state.complete(old, new Reply(0, "", Code.TRANSPORT_LOSS), now, 50);
        now += state.delay(now);
        accept();
        assertNull(state.head());
        assertTrue(state.pending());
        state.sample(old.token, "connected", now, now);
        assertNull(state.head());
        sample("disconnected");
        assertNotEquals(old.id, state.head().id);
        assertEquals(now, state.head().measured);
    }

    @Test public void baselineLostAckRestartDuplicateAndFreshBarrier() {
        state.consent(true, now);
        Attempt first = state.head();
        JsonObject wire = JsonParser.parseString(first.body).getAsJsonObject();
        assertEquals(9, wire.size());
        assertEquals("unknown", wire.get("state").getAsString());
        assertEquals(tuple.installationId, wire.get("installationId").getAsString());
        assertTrue(first.sharing);
        assertEquals(300_000, first.expires - first.measured);
        sample("connected");
        state.complete(first, new Reply(0, "", Code.TIMEOUT), now, 123);
        reopen("one", "key");
        assertEquals(1123, state.delay(now));
        assertEquals(first.body, state.head().body);
        now += 1123;
        state.complete(first, ack(first, true), now, 0);
        assertEquals(Phase.ACTIVE, state.phase());
        assertNull(state.head());
        state.sample(first.token, "connected", now, now);
        assertNull(state.head());
        state.sample(state.string("token"), "connected", first.measured, now);
        assertNull(state.head());
        sample("connected");
        assertNotEquals(first.id, state.head().id);
        assertTrue(state.head().measured > first.measured);
        state.complete(first, ack(first, true), now, 0);
        assertTrue(state.head().body.contains("connected"));
    }

    @Test public void optOutDuringHttpSurvivesOfflineRestartAndExpiresIntoNewDeclaration() {
        active();
        Attempt sent = state.head();
        sample("disconnected");
        state.consent(false, ++now);
        Attempt off = state.head();
        assertFalse(off.sharing);
        assertTrue(off.body.contains("unknown"));
        assertFalse(state.data.has("latest"));
        state.complete(sent, ack(sent, false), ++now, 0);
        state.complete(off, new Reply(0, "", Code.OFFLINE), ++now, 250);
        reopen("one", "key");
        assertEquals(off.body, state.head().body);
        assertFalse(state.enabled());
        now = off.expires;
        state.advance(now);
        assertFalse(state.head().sharing);
        assertNotEquals(off.id, state.head().id);
        assertEquals(now, state.head().measured);
        accept();
        assertEquals(Phase.OFF, state.phase());
        assertFalse(state.pending());
    }

    @Test public void reenableAndSecondRevocationOvertakeEveryOldAttempt() {
        active();
        state.consent(false, ++now);
        Attempt oldOff = state.head();
        state.consent(true, ++now);
        Attempt barrier = state.head();
        state.complete(oldOff, ack(oldOff, true), ++now, 0);
        sample("connected");
        assertEquals(Phase.BASELINE, state.phase());
        assertEquals(barrier.body, state.head().body);
        state.consent(false, ++now);
        state.complete(barrier, ack(barrier, false), ++now, 0);
        assertEquals(Phase.DISABLE, state.phase());
        assertFalse(state.head().sharing);
    }

    @Test public void immutableHeadAndOnlyLatestPendingSampleAreRetained() {
        active();
        Attempt first = state.head();
        for (int i = 0; i < 80; i++) sample(i % 2 == 0 ? "connected" : "disconnected");
        long latest = now;
        assertEquals(first.body, state.head().body);
        accept();
        assertEquals(latest, state.head().measured);
        accept();
        assertNull(state.head());
    }

    @Test public void reservedSlotIncludesPreviousOptOutsAndBlocksKnownAfterBaseline() {
        for (int i = 0; i < 31; i++) {
            state.consent(true, ++now);
            accept();
            state.consent(false, ++now);
            accept();
        }
        active();
        assertTrue(state.delay(now) > 0);
        state.consent(false, ++now);
        assertEquals(0, state.delay(now));
        accept();
        assertEquals(64, state.data.getAsJsonArray("receipts").size());
        state.consent(true, ++now);
        assertTrue(state.delay(now) > 0);
        state.consent(false, ++now);
        assertTrue(state.delay(now) > 0);
        now += 300_001;
        state.advance(now);
        assertEquals(0, state.delay(now));
        assertFalse(state.head().sharing);
    }

    @Test public void capacityAndTransientFailuresNeverReleaseBarrier() {
        state.consent(true, now);
        Attempt sent = state.head();
        for (Reply reply : Arrays.asList(error("CAPACITY"), error("BUSY"), error("DEVICE_UNAVAILABLE"),
                new Reply(503, ""), new Reply(0, "", Code.TRANSPORT_LOSS), new Reply(200, "{}"))) {
            state.complete(sent, reply, now, 200);
            assertEquals(Phase.BASELINE, state.phase());
            assertEquals(sent.body, state.head().body);
            assertTrue(state.delay(now) > 0 && state.delay(now) <= 61_000);
            now += state.delay(now);
        }
        state.advance(now = sent.expires);
        assertNotEquals(sent.id, state.head().id);
        assertEquals(Phase.BASELINE, state.phase());
    }

    @Test public void clockRollbackAndExpiryNeverRetimeCachedValues() {
        active();
        Attempt old = state.head();
        state.advance(now = old.expires);
        assertNull(state.head());
        assertTrue(state.pending());
        state.sample(old.token, "connected", old.measured, now);
        assertNull(state.head());
        state.consent(false, old.measured - 1000);
        assertNull(state.head());
        state.advance(old.measured);
        assertNull(state.head());
        state.advance(old.measured + 1);
        assertFalse(state.head().sharing);
    }

    @Test public void terminalIdsAreRetiredWithoutBypassingBarrier() {
        state.consent(true, now);
        for (String code : Arrays.asList("STALE_SAMPLE", "CLOCK_SKEW", "MESSAGE_CONFLICT", "EXPIRED")) {
            Attempt old = state.head();
            state.complete(old, error(code), now, 0);
            assertNull(state.head());
            now += state.delay(now);
            state.advance(now);
            assertNotEquals(old.id, state.head().id);
            assertEquals(Phase.BASELINE, state.phase());
        }
    }

    @Test public void strictReceiptRejectsWrongTypesDuplicateKeysAndInvalidTimes() {
        state.consent(true, now);
        Attempt sent = state.head();
        String body = ack(sent, false).body;
        String t = Long.toString(now + 1);
        for (String malformed : Arrays.asList("{}", body + "{}", body.replace("true", "\"true\""),
                body.replace(sent.id, "wrong"), body.replace("false", "0"), body.replace(",\"duplicate\":false", ""),
                body.replace("Version\":1", "Version\":\"1\""), body.replace("Version\":1", "Version\":2"),
                body.replace(t, "\"1\""), body.replace(t, Long.toString(now - 30_001)),
                body.replace(t, Long.toString(sent.expires)), body.replace(t, "1.5"),
                body.replace("{", "{\"accepted\":true,"), body.replace("{", "{\"extra\":1,"))) {
            assertEquals(malformed, Code.INVALID_RESPONSE,
                    AndroidAutoReceipt.decode(new Reply(200, malformed), sent.id, now, sent.expires).code);
        }
        assertEquals(Code.HTTP_ERROR, AndroidAutoReceipt.decode(new Reply(201, body), sent.id, now, sent.expires).code);
        assertEquals(Code.INVALID_RESPONSE, AndroidAutoReceipt.decode(error("OK"), sent.id, now, sent.expires).code);
    }

    @Test public void credentialRepairRetainsExactHeadButReplacementRequiresConsent() {
        active();
        Attempt old = state.head();
        state.complete(old, new Reply(401, ""), now, 0);
        assertTrue(state.paused());
        reopen("one", "repaired");
        assertFalse(state.paused());
        state.complete(old, ack(old, true), now, 0);
        assertEquals(old.body, state.head().body);
        Attempt repaired = state.head();
        reopen("two", "repaired");
        state.complete(repaired, ack(repaired, false), ++now, 0);
        assertFalse(state.enabled());
        assertNull(state.head());
        assertEquals(0, state.number("success"));
    }

    @Test public void uncertaintyAndBindingErrorsStopBlindRetries() {
        for (String code : Arrays.asList("STATE_UNAVAILABLE", "UPDATE_UNCERTAIN", "BINDING_MISMATCH",
                "BINDING_REQUIRED", "UNKNOWN_DEVICE", "INVALID_REQUEST", "PAYLOAD_TOO_LARGE")) {
            state = new AndroidAutoState(new JsonObject(), tuple, "one", "key");
            active();
            state.complete(state.head(), error(code), now, 0);
            reopen("one", "new-key");
            assertEquals(-1, state.delay(now));
            state.consent(false, ++now);
            assertFalse(state.enabled());
            assertTrue(state.paused());
        }
    }

    @Test public void simulationCannotEnterLiveTransport() {
        HomeyConnectionStore.Binding live = new HomeyConnectionStore.Binding(URI.create("https://fixture.invalid"), "fixture", tuple);
        assertFalse(AndroidAutoSync.live("SIMULATION", "fixture", live));
        assertFalse(AndroidAutoSync.live("RELAY", "simulation", live));
        assertFalse(AndroidAutoSync.live("LOCAL", "fixture", new HomeyConnectionStore.Binding(
                HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY, tuple)));
        assertTrue(AndroidAutoSync.live("RELAY", "fixture", live));
        assertEquals("/v1/android-auto", HomeyRestClient.Operation.ANDROID_AUTO.path);
    }
}
