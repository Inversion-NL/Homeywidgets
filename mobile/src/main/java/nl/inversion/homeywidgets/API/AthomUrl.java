package nl.inversion.homeywidgets.API;

import java.util.UUID;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import timber.log.Timber;

@SuppressWarnings("HardCodedStringLiteral")
class AthomUrl {

    private static final String WEBHOOK_URL = "https://webhooks.athom.com/webhook/";
    private static final String TOKEN = "/?token=";
    private static final String EVENT = "&event=";
    private static final String DATA1 = "&data1=";
    private static final String DATA2 = "&data2=";
    private static final String DATA3 = "&data3=";

    static String constructWebhookUrl(Webhook webhook, WebhookEvent event) {
        String url = WEBHOOK_URL + webhook.getWebhookId()
                + TOKEN + webhook.getToken()
                + EVENT + event.getEvent();

        if (!event.getData1().isEmpty()) url += DATA1 + event.getData1();
        else Timber.d("Webhook data1 is empty, ignoring");

        if (!event.getData2().isEmpty()) url += DATA2 + event.getData2();
        else Timber.d("Webhook data2 is empty, ignoring");

        if (!event.getData3().isEmpty()) url += DATA3 + event.getData3();
        else Timber.d("Webhook data3 is empty, ignoring");

        return url;
    }

    static String constructTestWebhookUrl(Webhook webhook) {
        String event = UUID.randomUUID().toString();
        String data1 = UUID.randomUUID().toString();
        String data2 = UUID.randomUUID().toString();
        String data3 = UUID.randomUUID().toString();

        return WEBHOOK_URL + webhook.getWebhookId()
                + TOKEN + webhook.getToken()
                + EVENT + event
                + DATA1 + data1
                + DATA2 + data2
                + DATA3 + data3;
    }
}
