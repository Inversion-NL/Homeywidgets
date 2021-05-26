package nl.inversion.homeywidgets.API;

import android.content.Context;

import com.infideap.atomic.Atom;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import timber.log.Timber;

public class HomeyWebhookConnector {

    public static void sendTextWebhook(
            Context mContext,
            WebhookEvent webhookEvent,
            final SendTextWebhook mInterface) {
        if (mInterface == null) {
            throw new IllegalArgumentException("HomeyWebHook-sendTextWebhook contained empty interface");
        }

        String url = AthomUrl.constructWebhookUrl(webhookEvent);
        Timber.d("Url: %s", url);

        Atom.with(mContext)
            .load(url, Atom.POST_METHOD)
            .asString()
            .setCallback((e, result) -> {

                if (e != null) {
                    mInterface.error(e);
                } else
                    mInterface.result(result);
                });
    }
}