package nl.inversion.homeytools.HomeyIntegration;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Sample;

/** Exercises Homey v1 response validation and battery retries with offline transports. */
public class HomeyRestClientTest {
    private static final URI ORIGIN = URI.create("https://simulation.invalid");
    private static final String PHONE = "11111111-1111-4111-8111-111111111111";
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void simulationUsesEachContractShapeAndRejectsBadAuthentication() throws Exception {
        HomeyRestClient client = client(new HomeySimulationTransport());
        String key = HomeySimulationTransport.KEY;
        assertEquals(Code.OK, client.test(ORIGIN, key, Operation.INFO).code);
        assertEquals(Code.OK, client.test(ORIGIN, key, Operation.ECHO).code);
        assertEquals(PHONE, client.test(ORIGIN, key, Operation.PHONE).detail);
        assertEquals(401, client.test(ORIGIN, null, Operation.INFO).status);
        assertEquals(401, client.test(ORIGIN, "invalid", Operation.INFO).status);
        assertEquals(400, client.test(ORIGIN, key, Operation.INVALID_ECHO).status);
        assertEquals(Boolean.FALSE, client.upload(ORIGIN, key, new Sample(PHONE, 0, NOW), () -> false).duplicate);
    }

    @Test
    public void sampleHasExactlySixFieldsAndRetriesIdenticalBodyUntilDuplicateReceipt() throws Exception {
        Sample sample = new Sample(PHONE, 100, NOW);
        JSONObject json = new JSONObject(sample.body);
        assertEquals(6, json.length());
        assertEquals(1, json.getInt("protocolVersion"));
        assertEquals(PHONE, json.getString("deviceId"));
        assertEquals(100, json.getInt("battery"));
        assertEquals(NOW, json.getLong("measuredAt"));
        assertEquals(NOW + HomeyRestClient.TTL_MS, json.getLong("expiresAt"));
        assertTrue(HomeyRestClient.phoneId(sample.messageId));

        List<String> bodies = new ArrayList<>();
        List<Long> pauses = new ArrayList<>();
        HomeyRestClient client = new HomeyRestClient((origin, key, op, body, deadline) -> {
            assertEquals(ORIGIN, origin);
            assertEquals("key", key);
            assertEquals(Operation.BATTERY, op);
            bodies.add(body);
            if (bodies.size() == 1) return new Reply(200, "", Code.TIMEOUT);
            if (bodies.size() == 2) throw new UnknownHostException();
            if (bodies.size() == 3) return reject("BUSY");
            return success(sample, true);
        }, () -> NOW, pauses::add);
        assertEquals(Boolean.TRUE, client.upload(ORIGIN, "key", sample, () -> false).duplicate);
        assertEquals(Arrays.asList(1000L, 2000L, 4000L), pauses);
        assertEquals(Arrays.asList(sample.body, sample.body, sample.body, sample.body), bodies);
    }

    @Test
    public void rejectsWrongVersionIdTypesAndMalformedResponses() throws Exception {
        Sample sample = new Sample(PHONE, 78, NOW);
        for (String invalid : Arrays.asList("html", "{}", "{\"protocolVersion\":\"1\"}", "{protocolVersion:1}",
                "{\"protocolVersion\":1,\"accepted\":true,\"messageId\":\"wrong\",\"duplicate\":false}",
                "{\"protocolVersion\":1,\"accepted\":\"true\",\"messageId\":\"" + sample.messageId + "\"}",
                "{\"protocolVersion\":1,\"accepted\":true,\"messageId\":\"" + sample.messageId + "\"}")) {
            assertEquals(Code.INVALID_RESPONSE, client((o, k, op, b, d) -> new Reply(200, invalid))
                    .upload(ORIGIN, "key", sample, () -> false).code);
        }
    }

    @Test
    public void stopsOnUncertainUpdatesPlatformErrorsAuthAndRouteErrors() throws Exception {
        Sample sample = new Sample(PHONE, 78, NOW);
        for (Reply reply : Arrays.asList(reject("UPDATE_UNCERTAIN"), reject("STALE_SAMPLE"),
                new Reply(500, ""), new Reply(401, ""), new Reply(403, ""),
                new Reply(404, ""), new Reply(307, ""))) {
            AtomicLong calls = new AtomicLong();
            HomeyRestClient client = client((o, k, op, b, d) -> {
                calls.incrementAndGet();
                return reply;
            });
            assertNotEquals(Code.OK, client.upload(ORIGIN, "key", sample, () -> false).code);
            assertEquals(1, calls.get());
        }
    }

    @Test
    public void expiryAndCancellationPreventFurtherSends() throws Exception {
        Sample sample = new Sample(PHONE, 78, NOW);
        AtomicLong clock = new AtomicLong(NOW);
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicLong calls = new AtomicLong();
        HomeyRestClient client = new HomeyRestClient((o, k, op, b, d) -> {
            calls.incrementAndGet();
            return reject("CAPACITY");
        }, clock::get, ms -> cancelled.set(true));
        assertEquals(Code.CANCELLED, client.upload(ORIGIN, "key", sample, cancelled::get).code);
        assertEquals(1, calls.get());
        clock.set(sample.expiresAt);
        assertEquals(Code.EXPIRED, client.upload(ORIGIN, "key", sample, () -> false).code);
        assertEquals(1, calls.get());
    }

    private static HomeyRestClient client(HomeyRestClient.Transport transport) {
        return new HomeyRestClient(transport, () -> NOW, ms -> fail("Unexpected retry"));
    }

    private static Reply reject(String code) {
        return new Reply(200, "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"" + code + "\"}}");
    }

    private static Reply success(Sample sample, boolean duplicate) {
        return new Reply(200, "{\"protocolVersion\":1,\"accepted\":true,\"messageId\":\""
                + sample.messageId + "\",\"duplicate\":" + duplicate + "}");
    }
}
