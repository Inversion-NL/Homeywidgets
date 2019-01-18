package inversion.nl.homeywidgets.API;

import android.content.Context;

import com.infideap.atomic.Atom;
import com.infideap.atomic.FutureCallback;

import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.Interfaces.SendTextWebhook;
import timber.log.Timber;

public class HomeyWebhookConnector {

    public static void sendTextWebhook(Context mContext, WebhookEvent webhookEvent, final SendTextWebhook mInterface) {
        if (mInterface == null) {
            throw new IllegalArgumentException("HomeyWebHook-sendTextWebhook contained empty interface");
        }

        String url = AthomUrl.constructWebhookUrl(webhookEvent);
        Timber.d("Url: %s", url);

        Atom.with(mContext)
            .load(url, Atom.POST_METHOD)
            .asString()
            .setCallback(new FutureCallback<String>() {
                @Override
                public void onCompleted(Exception e, String result) {

                    if (e != null) {
                        mInterface.error(e);
                    } else
                        mInterface.result(result);
                    }
            });
    }
}
