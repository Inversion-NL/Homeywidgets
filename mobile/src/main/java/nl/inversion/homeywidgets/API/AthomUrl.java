package nl.inversion.homeywidgets.API;

import nl.inversion.homeywidgets.Containers.WebhookEvent;
import timber.log.Timber;

@SuppressWarnings("HardCodedStringLiteral")
class AthomUrl {

    private static final String webhookUrl = "https://webhooks.athom.com/webhook/";
    private static final String urlParamToken = "/?token=";
    private static final String urlParamEvent = "&event=";
    private static final String urlParamData1 = "&data1=";
    private static final String urlParamData2 = "&data2=";
    private static final String urlParamData3 = "&data3=";

    static String constructWebhookUrl(WebhookEvent webhookEvent) {
        String webhookUrl
                = AthomUrl.webhookUrl
                + webhookEvent.getWebhookId()
                + urlParamToken + webhookEvent.getToken()
                + urlParamEvent +webhookEvent.getEvent();

        if (!webhookEvent.getData1().isEmpty()) {
            webhookUrl = webhookUrl
                    .concat(urlParamData1)
                    .concat(webhookEvent.getData1());
        } else Timber.d("Webhook event 1 is empty, ignoring");

        if (!webhookEvent.getData2().isEmpty()) {
            webhookUrl = webhookUrl
                    .concat(urlParamData2)
                    .concat(webhookEvent.getData2());
        } else Timber.d("Webhook event 2 is empty, ignoring");

        if (!webhookEvent.getData3().isEmpty()) {
            webhookUrl = webhookUrl
                .concat(urlParamData3)
                .concat(webhookEvent.getData3());
        } else Timber.d("Webhook event 3 is empty, ignoring");

        return webhookUrl;
    }
}