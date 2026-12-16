package nl.inversion.homeytools.HomeyIntegration;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/**
 * Sends requests using Android's default TLS and hostname validation.
 * Redirects are disabled, and each response read is bounded by size and time.
 */
final class HomeyHttpsTransport implements HomeyRestClient.Transport {
    private static final int MAX_RESPONSE_BYTES = 16_384;
    private static final ScheduledExecutorService DEADLINES = Executors.newSingleThreadScheduledExecutor();

    /** Checks whether a guarded operation can proceed at the network boundary. */
    interface Gate {
        HomeyRestClient.Reply reject(HomeyRestClient.Operation operation, boolean writingBody);

        default int budget(int requested) { return requested; }
    }

    interface ConnectionFactory {
        HttpsURLConnection open(URI uri) throws IOException;
    }

    private final Gate gate;
    private final ConnectionFactory connections;

    HomeyHttpsTransport() {
        this(null);
    }

    HomeyHttpsTransport(Gate gate) {
        this(gate, uri -> (HttpsURLConnection) uri.toURL().openConnection());
    }

    HomeyHttpsTransport(Gate gate, ConnectionFactory connections) {
        this.gate = gate;
        this.connections = connections;
    }

    /**
     * Executes one protected HTTPS attempt without redirects or custom certificate trust.
     * Preserves Retry-After for rate limits and retryable Events replies, including
     * protocol errors in a successful HTTP envelope, and counts written body bytes.
     */
    @Override
    public HomeyRestClient.Reply send(URI origin, String key, HomeyRestClient.Operation operation,
                                      String body, int deadlineMs) throws IOException {
        HomeyRestClient.Reply stopped = reject(operation, false);
        if (stopped != null) return stopped;
        if (gate != null) deadlineMs = gate.budget(deadlineMs);
        if (deadlineMs <= 0) return new HomeyRestClient.Reply(0, "", Code.EXPIRED);
        URI target = HomeyRestClient.origin(origin.toString()).resolve(HomeyRestClient.PREFIX + operation.path);
        HttpsURLConnection connection = connections.open(target);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(Math.min(5000, deadlineMs));
        connection.setReadTimeout(deadlineMs);
        connection.setRequestMethod(operation.method);
        connection.setRequestProperty("Content-Type", "application/json");
        if (key != null) connection.setRequestProperty("Authorization", "Bearer " + key);

        AtomicBoolean expired = new AtomicBoolean();
        ScheduledFuture<?> deadline = DEADLINES.schedule(() -> {
            expired.set(true);
            connection.disconnect();
        }, deadlineMs, TimeUnit.MILLISECONDS);
        int status = 0;
        int written = 0;
        try {
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                stopped = reject(operation, false);
                if (stopped != null) return stopped;
                OutputStream stream = connection.getOutputStream();
                stopped = reject(operation, true);
                if (stopped != null) return stopped;
                try (OutputStream output = stream) {
                    output.write(bytes);
                    written = bytes.length;
                }
            }
            status = connection.getResponseCode();
            boolean events = gate != null || operation == HomeyRestClient.Operation.EVENTS
                    || operation == HomeyRestClient.Operation.EVENTS_TRIGGER;
            if (status < 200 || status >= 300) {
                return new HomeyRestClient.Reply(status, "", null,
                        status == 429 || events && status >= 500 && status < 600
                                ? connection.getHeaderField("Retry-After") : null, written);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream response = new ByteArrayOutputStream();
                byte[] buffer = new byte[2048];
                int count;
                int responseLimit = operation == HomeyRestClient.Operation.EVENTS
                        ? EventsProtocol.CATALOG_BYTES : MAX_RESPONSE_BYTES;
                while ((count = input.read(buffer)) != -1) {
                    if (response.size() + count > responseLimit) {
                        return new HomeyRestClient.Reply(status, "", null, null, written);
                    }
                    response.write(buffer, 0, count);
                }
                String bodyText;
                if (operation == HomeyRestClient.Operation.EVENTS
                        || operation == HomeyRestClient.Operation.EVENTS_TRIGGER) {
                    try {
                        bodyText = StandardCharsets.UTF_8.newDecoder()
                                .decode(java.nio.ByteBuffer.wrap(response.toByteArray())).toString();
                    } catch (java.nio.charset.CharacterCodingException invalid) {
                        return new HomeyRestClient.Reply(status, "", Code.INVALID_RESPONSE, null, written);
                    }
                } else {
                    bodyText = response.toString("UTF-8");
                }
                return new HomeyRestClient.Reply(status, bodyText, null,
                        events ? connection.getHeaderField("Retry-After") : null, written);
            }
        } catch (IOException error) {
            if (status != 0) {
                Code failure = expired.get() || error instanceof SocketTimeoutException
                        ? Code.TIMEOUT : Code.TRANSPORT_LOSS;
                return new HomeyRestClient.Reply(status, "", failure, null, written);
            }
            if (written > 0) {
                Code failure = expired.get() || error instanceof SocketTimeoutException
                        ? Code.TIMEOUT : Code.TRANSPORT_LOSS;
                return new HomeyRestClient.Reply(0, "", failure, null, written);
            }
            if (expired.get()) throw new SocketTimeoutException();
            throw error;
        } finally {
            deadline.cancel(false);
            connection.disconnect();
        }
    }

    private HomeyRestClient.Reply reject(HomeyRestClient.Operation operation, boolean writingBody) {
        return gate == null ? null : gate.reject(operation, writingBody);
    }
}
