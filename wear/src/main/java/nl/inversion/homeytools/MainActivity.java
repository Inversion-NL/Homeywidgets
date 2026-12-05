package nl.inversion.homeytools;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.fragment.app.FragmentActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.wear.widget.WearableRecyclerView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import nl.inversion.api.Constants;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.Utils.Confirmation_dialog;
import nl.inversion.homeytools.Utils.WebhookUtil;

public class MainActivity extends FragmentActivity implements
        WearWebhookEventAdapter.AdapterCallback {

    private static final String TAG = "WearMainActivity";
    private WebhookUtil webhookUtil;
    private boolean loadingWebhookEvents;

    @SuppressWarnings("FieldCanBeLocal")
    private final int RESULT_CONFIRMATION_DIALOG = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webhookUtil = new WebhookUtil(this);
        WearBatteryStatusWorker.ensureScheduled(this);
        setRecyclerView();
    }

    @Override
    protected void onResume() {
        super.onResume();

        LocalBroadcastManager.getInstance(this)
                .registerReceiver(
                        messageReceiver,
                        new IntentFilter(Constants.WEAR.INTENT.DATA_UPDATED)
                );

        restoreWebhookEventsIfMissing();
        setItemsToTheAdapter();
    }

    private void restoreWebhookEventsIfMissing() {
        if (loadingWebhookEvents || webhookUtil.hasSyncedWebhookEvents()) return;
        loadingWebhookEvents = true;

        Uri webhookEventsUri = Uri.parse("wear://*" + Constants.WEAR.PATH.WEBHOOK_EVENTS);
        Wearable.getDataClient(this).getDataItems(webhookEventsUri, DataClient.FILTER_LITERAL)
                .addOnSuccessListener(items -> {
                    try {
                        for (DataItem item : items) {
                            String events = DataMapItem.fromDataItem(item).getDataMap()
                                    .getString(Constants.WEAR.DATA.WEBHOOK_LIST);
                            if (restoreSnapshot(events)) return;
                        }
                    } finally {
                        items.release();
                    }
                    requestWebhookEventsFromPhone();
                })
                .addOnFailureListener(error -> requestWebhookEventsFromPhone());
    }

    private void requestWebhookEventsFromPhone() {
        if (isDestroyed() || webhookUtil.hasSyncedWebhookEvents()) {
            finishWebhookLoading();
            return;
        }
        Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener(nodes -> {
            if (isDestroyed() || webhookUtil.hasSyncedWebhookEvents() || nodes.isEmpty()) {
                finishWebhookLoading();
                return;
            }

            List<Task<byte[]>> requests = new ArrayList<>();
            for (Node node : nodes) {
                Task<byte[]> request = Wearable.getMessageClient(this)
                        .sendRequest(node.getId(), Constants.WEAR.PATH.WEBHOOK_EVENTS_REQUEST, new byte[0]);
                request.addOnSuccessListener(response ->
                                restoreSnapshot(new String(response, StandardCharsets.UTF_8)))
                        .addOnFailureListener(error -> Log.d(TAG, "Could not request the webhook list", error));
                requests.add(request);
            }
            Tasks.whenAllComplete(requests).addOnCompleteListener(result -> finishWebhookLoading());
        }).addOnFailureListener(error -> finishWebhookLoading());
    }

    private boolean restoreSnapshot(String events) {
        if (!webhookUtil.saveSyncedWebhookEvents(events, true)) return false;
        finishWebhookLoading();
        return true;
    }

    private void finishWebhookLoading() {
        if (!loadingWebhookEvents) return;
        loadingWebhookEvents = false;
        if (!isDestroyed()) setItemsToTheAdapter();
    }

    @Override
    protected void onPause() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(messageReceiver);
        super.onPause();
    }

    private void setRecyclerView() {
        WearableRecyclerView wrv = findViewById(R.id.wrv);
        wrv.setLayoutManager(new LinearLayoutManager(this));
        // Improves performance because we know changes in content do not change the layout size of
        // the RecyclerView.
        wrv.setHasFixedSize(true);
    }

    private void setItemsToTheAdapter() {

        AppCompatTextView tv_noWebhooksCreated = findViewById(R.id.tv_noWebhooksCreated);
        WearableRecyclerView wrv = findViewById(R.id.wrv);

        List<WebhookEvent> events = webhookUtil.getWebhookEvents();
        boolean showLoading = loadingWebhookEvents && events.isEmpty();
        findViewById(R.id.webhook_sync_progress).setVisibility(showLoading ? View.VISIBLE : View.GONE);
        tv_noWebhooksCreated.setVisibility(!showLoading && events.isEmpty() ? View.VISIBLE : View.GONE);
        wrv.setVisibility(events.isEmpty() ? View.GONE : View.VISIBLE);
        if (!events.isEmpty()) {
            wrv.setAdapter(new WearWebhookEventAdapter(this, events, this));
        }
    }

    @Override
    public void onItemClicked(WebhookEvent webhookEvent) {
        startWebhookOnPhone(webhookEvent.getId());
    }

    private final BroadcastReceiver messageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Extract data included in the Intent
            int message = intent.getIntExtra(Constants.BROADCAST.PATH.MESSAGE, -1);

            //noinspection SwitchStatementWithTooFewBranches
            switch (message) {
                case Constants.BROADCAST.MESSAGE.DATA_UPDATED:
                    loadingWebhookEvents = false;
                    setItemsToTheAdapter();
                    break;
            }
        }
    };

    private void startWebhookOnPhone(String id) {

        PutDataMapRequest putDataMapReq =
                PutDataMapRequest.create(Constants.WEAR.PATH.WEBHOOK_START).setUrgent();
        putDataMapReq
                .getDataMap()
                .putInt(Constants.WEAR.DATA.ID, new Random().nextInt(1200));
        putDataMapReq
                .getDataMap()
                .putLong(Constants.WEAR.DATA.TIME, System.currentTimeMillis());
        putDataMapReq
                .getDataMap()
                .putString(Constants.WEAR.DATA.WEBHOOK_ID, id);

        PutDataRequest request = putDataMapReq.asPutDataRequest().setUrgent();
        Task<DataItem> dataItemTask = Wearable.getDataClient(this).putDataItem(request);

        dataItemTask.addOnFailureListener(
                dataItem -> startConfirmationDialogActivity(
                        getString(R.string.failed_starting_webhook_on_phone),
                        getString(R.string.please_try_again_later)
                )
        );
    }

    @SuppressWarnings("HardCodedStringLiteral")
    private void startConfirmationDialogActivity(String longText, String question) {
        Intent intent = new Intent(getBaseContext(), Confirmation_dialog.class);
        intent.putExtra("longText", longText);
        intent.putExtra("question", question);
        startActivityForResult(intent, RESULT_CONFIRMATION_DIALOG);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }
}