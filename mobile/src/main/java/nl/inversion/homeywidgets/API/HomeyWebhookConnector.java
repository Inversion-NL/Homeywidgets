package nl.inversion.homeywidgets.API;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import timber.log.Timber;

public class HomeyWebhookConnector {

    private static final int TIMEOUT_MS = 15_000;

    private static final ExecutorService NETWORK_EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static void sendTextWebhook(
            Context mContext,
            WebhookEvent webhookEvent,
            final SendTextWebhook mInterface) {

        if (mInterface == null) {
            throw new IllegalArgumentException("HomeyWebHook-sendTextWebhook contained empty interface");
        }

        String url = AthomUrl.constructWebhookUrl(webhookEvent);
        Timber.d("Url: %s", url);

        // Network call runs off the main thread; callbacks are delivered on the main thread
        NETWORK_EXECUTOR.execute(() -> {
            try {
                String result = postEmpty(url);
                MAIN_HANDLER.post(() -> mInterface.result(result));
            } catch (IOException e) {
                MAIN_HANDLER.post(() -> mInterface.error(e));
            }
        });
    }

    private static String postEmpty(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.getOutputStream().close();

            int code = connection.getResponseCode();
            Timber.d("Webhook response code: %d", code);

            InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) return "";
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining());
            }
        } finally {
            connection.disconnect();
        }
    }
}
