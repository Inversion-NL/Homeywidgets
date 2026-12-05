package nl.inversion.homeytools.API;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;

/** @deprecated Use {@link nl.inversion.api.AthomUrl}. */
@Deprecated
final class AthomUrl {

    private AthomUrl() {
    }

    static String constructWebhookUrl(Webhook webhook, WebhookEvent event) {
        return nl.inversion.api.AthomUrl.constructWebhookUrl(webhook, event);
    }

    static String constructTestWebhookUrl(Webhook webhook) {
        return nl.inversion.api.AthomUrl.constructTestWebhookUrl(webhook);
    }
}
