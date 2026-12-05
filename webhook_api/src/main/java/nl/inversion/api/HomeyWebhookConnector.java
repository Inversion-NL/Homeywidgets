package nl.inversion.api;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;

public final class HomeyWebhookConnector {

    private static final int TIMEOUT_MS = 15_000;
    private static final ExecutorService NETWORK_EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private HomeyWebhookConnector() {
    }

    public interface Callback {
        void result(String result);
        void error(Exception exception);
    }

    public interface TestWebhookCallback {
        void result(int statusCode);
        void error(Exception exception);
    }

    public static void sendTextWebhook(
            Webhook webhook,
            WebhookEvent webhookEvent,
            Callback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("Webhook callback cannot be null");
        }
        if (webhook == null || webhookEvent == null) {
            MAIN_HANDLER.post(() -> callback.error(
                    new IllegalStateException("Webhook or webhook event not found")));
            return;
        }

        String url = AthomUrl.constructWebhookUrl(webhook, webhookEvent);
        NETWORK_EXECUTOR.execute(() -> {
            try {
                String result = postEmpty(url);
                MAIN_HANDLER.post(() -> callback.result(result));
            } catch (IOException exception) {
                MAIN_HANDLER.post(() -> callback.error(exception));
            }
        });
    }

    public static void testWebhook(Webhook webhook, TestWebhookCallback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("TestWebhook callback cannot be null");
        }
        if (webhook == null) {
            MAIN_HANDLER.post(() -> callback.error(
                    new IllegalArgumentException("Webhook cannot be null")));
            return;
        }

        String url = AthomUrl.constructTestWebhookUrl(webhook);
        NETWORK_EXECUTOR.execute(() -> {
            try {
                int statusCode = postStatus(url);
                MAIN_HANDLER.post(() -> callback.result(statusCode));
            } catch (IOException exception) {
                MAIN_HANDLER.post(() -> callback.error(exception));
            }
        });
    }

    private static int postStatus(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.getOutputStream().close();
            return connection.getResponseCode();
        } finally {
            connection.disconnect();
        }
    }

    private static String postEmpty(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.getOutputStream().close();

            int statusCode = connection.getResponseCode();
            InputStream stream = statusCode >= 400
                    ? connection.getErrorStream()
                    : connection.getInputStream();
            if (stream == null) return "";

            StringBuilder result = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) result.append(line);
            }
            return result.toString();
        } finally {
            connection.disconnect();
        }
    }
}
