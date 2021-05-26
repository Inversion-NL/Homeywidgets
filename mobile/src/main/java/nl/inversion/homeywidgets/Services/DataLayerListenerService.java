package nl.inversion.homeywidgets.Services;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

import nl.inversion.api.Constants;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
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

    private void sendMessage(String id) {
        WebhookEvent event = new WebhookUtil(this).getWebhookEventById(id);
        HomeyWebhookConnector.sendTextWebhook(this, event, new SendTextWebhook() {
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