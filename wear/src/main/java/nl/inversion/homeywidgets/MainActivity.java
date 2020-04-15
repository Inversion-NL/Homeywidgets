package nl.inversion.homeywidgets;

import android.os.Bundle;
import android.support.wearable.activity.WearableActivity;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.Wearable;

import java.util.List;

import Utils.DigestUtil;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Utils.WebhookUtil;

public class MainActivity extends WearableActivity implements
        DataClient.OnDataChangedListener {

    private final String TEST_KEY = "nl.inversion.homeywidgets.sendwatchmessage";
    private final String WEBHOOK_KEY = "nl.inversion.homeywidgets.webhooks";

    private DataClient dataClient;
    private MessageClient messageClient;
    private CapabilityClient capabilityClient;
    private List<WebhookEvent> webhookEvents;
    private WebhookUtil webhookUtil;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Enables Always-on
        setAmbientEnabled();

        dataClient = Wearable.getDataClient(this);
        webhookUtil = new WebhookUtil(this);
    }

    private void getDataFromPhone() {

    }

    @Override
    protected void onResume() {
        super.onResume();

        dataClient.addListener(this);
    }

    @Override
    protected void onPause() {
        super.onPause();

        dataClient.removeListener(this);
    }

    private void calculateMD5forWebhooks(String webhooksString) {
        String md5ReceivedWebhooks = DigestUtil.calculateMD5(webhooksString);
        String md5StoredWebhooks = DigestUtil.calculateMD5(webhookUtil.getWebhookEventsAsString());
        if (!md5ReceivedWebhooks.equals(md5StoredWebhooks)) {

        }
    }

    @Override
    public void onDataChanged(@NonNull DataEventBuffer dataEvents) {

        for (DataEvent event : dataEvents) {
            if (event.getType() == DataEvent.TYPE_CHANGED) {
                // DataItem changed
                DataItem item = event.getDataItem();
                if (item.getUri().getPath().compareTo("/message") == 0) {
                    DataMap dataMap = DataMapItem.fromDataItem(item).getDataMap();
                    Toast.makeText(
                            this,
                            "onDataChanged " + dataMap.getInt(TEST_KEY),
                            Toast.LENGTH_LONG).show();

                    String webhooksString = dataMap.getString(WEBHOOK_KEY);
                    webhookEvents = webhookUtil.convertWebhookEventsFromSerial(webhooksString);
                }
            } else if (event.getType() == DataEvent.TYPE_DELETED) {
                // DataItem deleted
            }
        }
    }
}