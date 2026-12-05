package nl.inversion.homeytools.Services;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

import nl.inversion.api.Constants;
import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.homeytools.Utils.WebhookUtil;
import timber.log.Timber;

public class DataLayerListenerService extends WearableListenerService {

    @Override
    public void onDataChanged(@NonNull DataEventBuffer dataEvents) {
        Timber.d("onDataChanged");

        for (DataEvent event : dataEvents) {
            if (event.getType() == DataEvent.TYPE_CHANGED) {
                // DataItem changed
                DataItem item = event.getDataItem();
                Timber.d("Event path:  %s", item.getUri().getPath());
                if (item.getUri().getPath().compareTo(Constants.WEAR.PATH.WEBHOOK_START) == 0) {
                    DataMap dataMap = DataMapItem.fromDataItem(item).getDataMap();
                    String id = dataMap.getString(Constants.WEAR.DATA.WEBHOOK_ID);
                    sendMessage(id);
                }
            }
        }
    }

    @Override
    public Task<byte[]> onRequest(@NonNull String nodeId, @NonNull String path, @NonNull byte[] request) {
        if (!Constants.WEAR.PATH.WEBHOOK_EVENTS_REQUEST.equals(path)) {
            return super.onRequest(nodeId, path, request);
        }
        String events = new WebhookUtil(this).getAllWebhookEventsAsSerial();
        return Tasks.forResult(events.getBytes(StandardCharsets.UTF_8));
    }

    private void sendMessage(String id) {
        WebhookUtil webhookUtil = new WebhookUtil(this);
        WebhookEvent event = webhookUtil.getWebhookEventById(id);
        Webhook webhook = event == null ? null : webhookUtil.getWebhookById(event.getWebhookId());
        HomeyWebhookConnector.sendTextWebhook(webhook, event, new HomeyWebhookConnector.Callback() {
            @Override
            public void result(String result) {
                //TODO check result
            }

            @Override
            public void error(Exception e) {
                //TODO check result
            }
        });
    }
}