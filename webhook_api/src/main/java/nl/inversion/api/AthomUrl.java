package nl.inversion.api;

import java.util.UUID;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;

@SuppressWarnings("HardCodedStringLiteral")
public final class AthomUrl {

    private static final String WEBHOOK_URL = "https://webhooks.athom.com/webhook/";
    private static final String TOKEN = "/?token=";
    private static final String EVENT = "&event=";
    private static final String DATA1 = "&data1=";
    private static final String DATA2 = "&data2=";
    private static final String DATA3 = "&data3=";

    private AthomUrl() {
    }

    public static String constructWebhookUrl(Webhook webhook, WebhookEvent event) {
        StringBuilder url = new StringBuilder(WEBHOOK_URL)
                .append(webhook.getWebhookId())
                .append(TOKEN).append(webhook.getToken())
                .append(EVENT).append(event.getEvent());

        if (!event.getData1().isEmpty()) url.append(DATA1).append(event.getData1());
        if (!event.getData2().isEmpty()) url.append(DATA2).append(event.getData2());
        if (!event.getData3().isEmpty()) url.append(DATA3).append(event.getData3());

        return url.toString();
    }

    public static String constructTestWebhookUrl(Webhook webhook) {
        return WEBHOOK_URL + webhook.getWebhookId()
                + TOKEN + webhook.getToken()
                + EVENT + UUID.randomUUID()
                + DATA1 + UUID.randomUUID()
                + DATA2 + UUID.randomUUID()
                + DATA3 + UUID.randomUUID();
    }
}
