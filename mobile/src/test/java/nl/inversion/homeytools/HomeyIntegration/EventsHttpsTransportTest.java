package nl.inversion.homeytools.HomeyIntegration;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

import org.junit.Test;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;

import static org.junit.Assert.*;

public class EventsHttpsTransportTest {
    private static final URI ORIGIN = URI.create("https://homey.example");

    @Test
    public void expirationDuringConnectionPreventsAnyTriggerBody() throws Exception {
        AtomicBoolean expired = new AtomicBoolean();
        FakeConnection connection = new FakeConnection(200, new byte[0]) {
            @Override public OutputStream getOutputStream() {
                expired.set(true);
                return super.getOutputStream();
            }
        };
        HomeyHttpsTransport transport = new HomeyHttpsTransport((op, writing) ->
                expired.get() ? new HomeyRestClient.Reply(0, "", Code.EXPIRED) : null, uri -> connection);

        HomeyRestClient.Reply result = transport.send(ORIGIN, "fixture", Operation.EVENTS_TRIGGER, "{}", 200);
        assertEquals(Code.EXPIRED, result.transportFailure);
        assertEquals(0, connection.output.size());
        assertTrue(connection.disconnected);
    }

    @Test
    public void everyDiscoveryRequestChecksDeadlineBeforeOpeningItsRoute() throws Exception {
        AtomicBoolean expired = new AtomicBoolean();
        HomeyHttpsTransport transport = new HomeyHttpsTransport((op, writing) ->
                expired.get() ? new HomeyRestClient.Reply(0, "", Code.EXPIRED) : null, uri -> {
            assertEquals(ORIGIN.getHost(), uri.getHost());
            return new FakeConnection(200, "{}".getBytes(StandardCharsets.UTF_8));
        });

        assertEquals(200, transport.send(ORIGIN, "fixture", Operation.INFO, null, 200).status);
        expired.set(true);
        assertEquals(Code.EXPIRED, transport.send(URI.create("https://relay.example"), "fixture",
                Operation.INFO, null, 200).transportFailure);
    }

    @Test
    public void onlyCatalogGetsLargerLimitAndEventFailuresPreserveRetryAfter() throws Exception {
        byte[] catalogue = new byte[64 * 1024];
        java.util.Arrays.fill(catalogue, (byte) 'a');
        HomeyHttpsTransport large = new HomeyHttpsTransport(null, uri -> new FakeConnection(200, catalogue));
        assertEquals(catalogue.length, large.send(ORIGIN, "fixture", Operation.EVENTS, "{}", 200).body.length());
        assertEquals("", large.send(ORIGIN, "fixture", Operation.EVENTS_TRIGGER, "{}", 200).body);
        assertEquals("", large.send(ORIGIN, "fixture", Operation.STATUS, "{}", 200).body);

        HomeyHttpsTransport busy = new HomeyHttpsTransport(null, uri -> new FakeConnection(503, new byte[0]));
        assertEquals("12", busy.send(ORIGIN, "fixture", Operation.EVENTS_TRIGGER, "{}", 200).retryAfter);
        assertNull(busy.send(ORIGIN, "fixture", Operation.STATUS, "{}", 200).retryAfter);
    }

    @Test
    public void successfulHttpEnvelopeCanDeferRetryPastOriginalDeadline() throws Exception {
        for (String code : new String[]{"BUSY", "CAPACITY"}) {
            String body = "{\"protocolVersion\":1,\"accepted\":false,\"error\":{\"code\":\"" + code + "\"}}";
            HomeyHttpsTransport transport = new HomeyHttpsTransport(null,
                    uri -> new FakeConnection(200, body.getBytes(StandardCharsets.UTF_8)) {
                        @Override public String getHeaderField(String name) {
                            return "Retry-After".equals(name) ? "31" : null;
                        }
                    });
            HomeyRestClient.Reply reply = transport.send(ORIGIN, "fixture", Operation.EVENTS_TRIGGER, "{}", 200);
            assertTrue(EventsProtocol.acknowledgement(reply, null, null).retryable());
            assertEquals(31_000, EventsQueue.retryDelay(1, SnapshotDelivery.retryAfter(reply.retryAfter, 1), 0));
            assertNull(transport.send(ORIGIN, "fixture", Operation.STATUS, "{}", 200).retryAfter);
        }
    }

    private static class FakeConnection extends HttpsURLConnection {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        private final byte[] response;
        private final int status;
        boolean disconnected;

        FakeConnection(int status, byte[] response) throws java.net.MalformedURLException {
            super(new URL("https://homey.example"));
            this.status = status;
            this.response = response;
        }

        @Override public OutputStream getOutputStream() { return output; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(response); }
        @Override public int getResponseCode() { return status; }
        @Override public String getHeaderField(String name) { return "Retry-After".equals(name) ? "12" : null; }
        @Override public void connect() { }
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }
}
