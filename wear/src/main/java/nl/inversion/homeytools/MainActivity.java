package nl.inversion.homeytools;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.Nullable;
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
import nl.inversion.homeytools.Battery.WearBatteryStatusWorker;
import nl.inversion.homeytools.Utils.Confirmation_dialog;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.WebhookEvents.WearWebhookEventAdapter;

/**
 * Displays the watch's synced webhook events and sends selected events to the paired phone.
 */
public class MainActivity extends FragmentActivity implements
        WearWebhookEventAdapter.AdapterCallback {

    private static final String TAG = "WearMainActivity";
    private WebhookUtil webhookUtil;
    private boolean loadingWebhookEvents;
    private WearWebhookEventAdapter webhookAdapter;

    @SuppressWarnings("FieldCanBeLocal")
    private final int RESULT_CONFIRMATION_DIALOG = 1;

    /**
     * Inflates the webhook screen, initializes local storage, and schedules periodic battery reports.
     * @param savedInstanceState previously saved activity state, if available
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webhookUtil = new WebhookUtil(this);
        WearBatteryStatusWorker.ensureScheduled(this);
        setRecyclerView();
    }

    /** Queues a fresh battery report when the activity becomes visible. */
    @Override
    protected void onStart() {
        super.onStart();
        WearBatteryStatusWorker.sendOnOpen(this);
    }

    /** Listens for webhook updates and reloads the list when the activity resumes. */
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

    /** Attempts to restore a missing local webhook list from the latest Data Layer snapshot. */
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

    /** Requests a webhook snapshot from connected nodes if no valid local copy exists. */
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

    /**
     * Accepts a valid snapshot only while local webhook data is missing.
     * @param events serialized webhook list received from the Data Layer
     * @return whether the snapshot was saved
     */
    private boolean restoreSnapshot(String events) {
        if (!webhookUtil.saveSyncedWebhookEvents(events, true)) return false;
        finishWebhookLoading();
        return true;
    }

    /** Clears the loading state and refreshes the screen if the activity still exists. */
    private void finishWebhookLoading() {
        if (!loadingWebhookEvents) return;
        loadingWebhookEvents = false;
        if (!isDestroyed()) setItemsToTheAdapter();
    }

    /**
     * Unregisters the local webhook update receiver when the activity leaves the foreground.
     */
    @Override
    protected void onPause() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(messageReceiver);
        super.onPause();
    }

    /** Configures the scrolling list used for webhook actions. */
    private void setRecyclerView() {
        WearableRecyclerView wrv = findViewById(R.id.wrv);
        wrv.setLayoutManager(new LinearLayoutManager(this));
        // Improves performance because we know changes in content do not change the layout size of
        // the RecyclerView.
        wrv.setHasFixedSize(true);
        webhookAdapter = new WearWebhookEventAdapter(this, this,
                () -> startActivity(new Intent(this, WearSettingsActivity.class)));
        wrv.setAdapter(webhookAdapter);
    }

    /** Refreshes the webhook rows and updates the loading and empty states. */
    private void setItemsToTheAdapter() {
        webhookAdapter.setItems(webhookUtil.getWebhookEvents(), loadingWebhookEvents);
    }

    /**
     * Requests that the phone run the selected webhook event.
     * @param webhookEvent the selected event
     */
    @Override
    public void onItemClicked(WebhookEvent webhookEvent) {
        startWebhookOnPhone(webhookEvent.getId());
    }

    private final BroadcastReceiver messageReceiver = new BroadcastReceiver() {
        /**
         * Refreshes the visible list when a local broadcast reports updated webhook data.
         * @param context context in which the broadcast is received
         * @param intent broadcast containing the update code
         */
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

    /**
     * Posts an urgent Data Layer item requesting execution of a webhook on the phone.
     * @param id identifier of the webhook event to run
     */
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

    /**
     * Opens the watch dialog with the supplied message and question.
     * @param longText message displayed in the dialog
     * @param question prompt displayed below the message
     */
    @SuppressWarnings("HardCodedStringLiteral")
    private void startConfirmationDialogActivity(String longText, String question) {
        Intent intent = new Intent(getBaseContext(), Confirmation_dialog.class);
        intent.putExtra("longText", longText);
        intent.putExtra("question", question);
        startActivityForResult(intent, RESULT_CONFIRMATION_DIALOG);
    }

    /**
     * Forwards the result of a launched activity to the framework.
     * @param requestCode identifier of the original request
     * @param resultCode outcome supplied by the launched activity
     * @param data optional result intent
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }
}