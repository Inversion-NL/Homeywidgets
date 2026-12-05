package nl.inversion.homeytools.API;

import android.content.Context;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.Interfaces.SendTextWebhook;
import nl.inversion.homeytools.Utils.WebhookUtil;

/** @deprecated Use {@link nl.inversion.api.HomeyWebhookConnector}. */
@Deprecated
public final class HomeyWebhookConnector {

    private HomeyWebhookConnector() {
    }

    public interface TestWebhookCallback {
        void result(int statusCode);
        void error(Exception exception);
    }

    public static void sendTextWebhook(
            Context context,
            WebhookEvent event,
            SendTextWebhook callback) {
        WebhookUtil webhookUtil = new WebhookUtil(context);
        Webhook webhook = event == null ? null : webhookUtil.getWebhookById(event.getWebhookId());
        nl.inversion.api.HomeyWebhookConnector.sendTextWebhook(
                webhook,
                event,
                callback == null ? null : new nl.inversion.api.HomeyWebhookConnector.Callback() {
                    @Override
                    public void result(String result) {
                        callback.result(result);
                    }

                    @Override
                    public void error(Exception exception) {
                        callback.error(exception);
                    }
                });
    }

    public static void testWebhook(Webhook webhook, TestWebhookCallback callback) {
        nl.inversion.api.HomeyWebhookConnector.testWebhook(
                webhook,
                callback == null ? null : new nl.inversion.api.HomeyWebhookConnector.TestWebhookCallback() {
                    @Override
                    public void result(int statusCode) {
                        callback.result(statusCode);
                    }

                    @Override
                    public void error(Exception exception) {
                        callback.error(exception);
                    }
                });
    }
}
