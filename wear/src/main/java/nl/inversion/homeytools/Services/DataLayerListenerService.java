package nl.inversion.homeytools.Services;

import android.content.Intent;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

import nl.inversion.api.Constants;
import nl.inversion.homeytools.Utils.WebhookUtil;

/**
 * Stores webhook lists received from the phone and notifies the watch UI when the local copy
 * changes.
 */
public class DataLayerListenerService extends WearableListenerService {

    /**
     * Processes changed webhook-list items and sends a local broadcast after saving new data.
     * @param dataEvents Data Layer events delivered to the service
     */
    @Override
    public void onDataChanged(DataEventBuffer dataEvents) {
        WebhookUtil webhookUtil = new WebhookUtil(this);
        for (DataEvent event : dataEvents) {
            if (event.getType() != DataEvent.TYPE_CHANGED) continue;
            DataItem item = event.getDataItem();
            if (!Constants.WEAR.PATH.WEBHOOK_EVENTS.equals(item.getUri().getPath())) continue;

            String serializedEvents = DataMapItem.fromDataItem(item).getDataMap()
                    .getString(Constants.WEAR.DATA.WEBHOOK_LIST);
            if (webhookUtil.saveSyncedWebhookEvents(serializedEvents, false)) {
                Intent intent = new Intent(Constants.WEAR.INTENT.DATA_UPDATED);
                intent.putExtra(Constants.BROADCAST.PATH.MESSAGE, Constants.BROADCAST.MESSAGE.DATA_UPDATED);
                LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
            }
        }
    }
}
