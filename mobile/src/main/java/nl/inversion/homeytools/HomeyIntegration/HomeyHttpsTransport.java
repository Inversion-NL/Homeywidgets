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

    /**
     * Executes one protected HTTPS attempt without redirects or custom certificate trust.
     * The reply preserves a 429 Retry-After header and the number of JSON body bytes
     * accepted by the HTTP output stream, including when a later read fails.
     */
    @Override
    public HomeyRestClient.Reply send(URI origin, String key, HomeyRestClient.Operation operation,
                                      String body, int deadlineMs) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) HomeyRestClient.origin(origin.toString())
                .resolve(HomeyRestClient.PREFIX + operation.path).toURL().openConnection();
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
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                    written = bytes.length;
                }
            }
            status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                return new HomeyRestClient.Reply(status, "", null,
                        status == 429 ? connection.getHeaderField("Retry-After") : null, written);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream response = new ByteArrayOutputStream();
                byte[] buffer = new byte[2048];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (response.size() + count > MAX_RESPONSE_BYTES) {
                        return new HomeyRestClient.Reply(status, "", null, null, written);
                    }
                    response.write(buffer, 0, count);
                }
                return new HomeyRestClient.Reply(status, response.toString("UTF-8"), null, null, written);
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
}
