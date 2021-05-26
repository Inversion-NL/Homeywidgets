package nl.inversion.homeywidgets.Services;

import android.content.Intent;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

import java.util.List;

import nl.inversion.api.Constants;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Utils.WebhookUtil;

public class DataLayerListenerService extends WearableListenerService {


    @SuppressWarnings({"HardCodedStringLiteral", "FieldCanBeLocal"})
    private final String TAG = "DataLayerListenerSvc";

    @Override
    public void onDataChanged(DataEventBuffer dataEvents) {

        //noinspection HardCodedStringLiteral
        Log.d(TAG, "OnDataChanged");

        WebhookUtil webhookUtil = new WebhookUtil(this);

        for (DataEvent event : dataEvents) {
            if (event.getType() == DataEvent.TYPE_CHANGED) {
                // DataItem changed
                DataItem item = event.getDataItem();
                //noinspection HardCodedStringLiteral
                Log.d("Event path:  %s", item.getUri().getPath());
                if (item.getUri().getPath().compareTo(Constants.WEAR.PATH.WEBHOOK_EVENTS) == 0) {
                    DataMap dataMap = DataMapItem.fromDataItem(item).getDataMap();

                    String webhooksString = dataMap.getString(Constants.WEAR.DATA.WEBHOOK_LIST);
                    List<WebhookEvent> webhookEvents =
                            webhookUtil.convertWebhookEventsFromSerial(webhooksString);
                    webhookUtil.saveWebhookEvents(webhookEvents);

                    // Broadcast message to app there is new data
                    sendBroadcastMessage(Constants.BROADCAST.MESSAGE.DATA_UPDATED);
                }
            }
        }
    }

    @SuppressWarnings("SameParameterValue")
    private void sendBroadcastMessage(int message) {
        Intent intent = new Intent(Constants.WEAR.INTENT.DATA_UPDATED);
        intent.putExtra(Constants.BROADCAST.PATH.MESSAGE, message);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }
}