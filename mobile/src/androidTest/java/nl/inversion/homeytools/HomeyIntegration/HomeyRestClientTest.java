package nl.inversion.homeytools.HomeyIntegration;

import static org.junit.Assert.*;

import org.junit.Test;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

/** Exercises protected identity and echo responses. Bound snapshot retries have dedicated tests. */
public class HomeyRestClientTest {
    private static final URI ORIGIN = HomeySimulationTransport.ORIGIN;

    /** Checks protocol identity, echo and simulated authorization gating. */
    @Test
    public void simulationUsesContractShapesAndRejectsBadAuthentication() {
        HomeyRestClient client = client(new HomeySimulationTransport());
        String key = HomeySimulationTransport.KEY;
        assertEquals(Code.OK, client.test(ORIGIN, key, Operation.INFO).code);
        assertEquals(Code.OK, client.test(ORIGIN, key, Operation.ECHO).code);
        assertEquals(401, client.test(ORIGIN, null, Operation.INFO).status);
        assertEquals(401, client.test(ORIGIN, "invalid", Operation.INFO).status);
        assertEquals(400, client.test(ORIGIN, key, Operation.INVALID_ECHO).status);
    }

    /** Rejects wrong versions, coercion and malformed JSON for the fixed echo. */
    @Test
    public void rejectsWrongVersionIdTypesAndMalformedResponses() {
        for (String invalid : Arrays.asList("html", "{}", "{\"protocolVersion\":\"1\"}",
                "{protocolVersion:1}", "{\"protocolVersion\":1,\"echo\":{\"message\":\"hello\",\"battery\":\"67\"}}")) {
            assertEquals(Code.INVALID_RESPONSE, client((o, k, op, b, d) -> new Reply(200, invalid))
                    .test(ORIGIN, "test-key", Operation.ECHO).code);
        }
    }

    /** Keeps offline, authorization, route and redirect errors distinguishable. */
    @Test
    public void diagnosesTransportAndPlatformErrors() {
        assertEquals(Code.OFFLINE, client((o, k, op, b, d) -> { throw new UnknownHostException(); })
                .test(ORIGIN, "test-key", Operation.INFO).code);
        assertEquals(Code.AUTH_REQUIRED, client((o, k, op, b, d) -> new Reply(401, "")).test(ORIGIN, null, Operation.INFO).code);
        assertEquals(Code.SCOPE_DENIED, client((o, k, op, b, d) -> new Reply(403, "")).test(ORIGIN, null, Operation.INFO).code);
        assertEquals(Code.ROUTE_ERROR, client((o, k, op, b, d) -> new Reply(404, "")).test(ORIGIN, null, Operation.INFO).code);
        assertEquals(Code.REDIRECT, client((o, k, op, b, d) -> new Reply(307, "")).test(ORIGIN, null, Operation.INFO).code);
    }

    /** Creates a client whose transport cannot contact a real Homey. */
    private static HomeyRestClient client(HomeyRestClient.Transport transport) {
        return new HomeyRestClient(transport, System::currentTimeMillis, ms -> fail("Unexpected retry"));
    }
}
