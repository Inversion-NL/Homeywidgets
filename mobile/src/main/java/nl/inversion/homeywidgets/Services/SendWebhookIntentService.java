package nl.inversion.homeywidgets.Services;

import android.app.IntentService;
import android.content.Intent;

import androidx.core.app.NotificationCompat;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.NotificationUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class SendWebhookIntentService extends IntentService {

    @SuppressWarnings("HardCodedStringLiteral")
    public static final String ACTION_SEND_WEBHOOK = "nl.inversion.homeywidgets.sendWebhook";

    @SuppressWarnings("HardCodedStringLiteral")
    public static final String PARAM_WEBHOOK_ID = "webhookId";

    public SendWebhookIntentService() {
        //noinspection HardCodedStringLiteral
        super("SendWebhookIntentService");
    }

    @Override
    protected void onHandleIntent(Intent intent) {

        final String action = intent.getAction();
        if (ACTION_SEND_WEBHOOK.equals(action)) {

            NotificationCompat.Builder builder = NotificationUtil.sendSimplePermanentNotification(
                    getString(R.string.notification_geofence_waitWhileSending_title),
                    getString(R.string.notification_geofence_waitWhileSending_message),
                    getApplicationContext());

            startForeground(2, builder.build());

            String webhookId = intent.getStringExtra(PARAM_WEBHOOK_ID);
            if (!webhookId.isEmpty()) {
                Timber.d("Send webhook request for webhook: %s", webhookId);
                sendWebhookRequest(webhookId);
            }

        }
    }

    protected void sendWebhookRequest(String webhookId) {

        WebhookEvent webhookEvent =
                new SharedPrefHelper(getApplicationContext()).getWebhookEventById(webhookId);

        HomeyWebhookConnector.sendTextWebhook(getApplicationContext(), webhookEvent, new SendTextWebhook() {
            @Override
            public void result(String result) {
                // TODO Do something with result
                stopForeground(true);
            }

            @Override
            public void error(Exception e) {
                // TODO Do something with result
                stopForeground(true);
            }
        });
    }

}