package nl.inversion.homeywidgets;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.fragment.app.FragmentActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.wear.widget.WearableLinearLayoutManager;
import androidx.wear.widget.WearableRecyclerView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.Random;

import nl.inversion.api.Constants;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Utils.Confirmation_dialog;
import nl.inversion.homeywidgets.Utils.WebhookUtil;

public class MainActivity extends FragmentActivity implements
        WearWebhookEventAdapter.AdapterCallback {

    private WebhookUtil webhookUtil;
    private WearWebhookEventAdapter webhookListAdapter;

    @SuppressWarnings("FieldCanBeLocal")
    private final int RESULT_CONFIRMATION_DIALOG = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webhookUtil = new WebhookUtil(this);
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

        setItemsToTheAdapter();
    }

    @Override
    protected void onPause() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(messageReceiver);
        super.onPause();
    }

    private void setRecyclerView() {
        WearableRecyclerView wrv = findViewById(R.id.wrv);
        wrv.setLayoutManager(new WearableLinearLayoutManager(this));
        // Aligns the first and last items on the list vertically centered on the screen.
        wrv.setEdgeItemsCenteringEnabled(true);
        // Improves performance because we know changes in content do not change the layout size of
        // the RecyclerView.
        wrv.setHasFixedSize(true);
    }

    private void setItemsToTheAdapter() {

        AppCompatTextView tv_noWebhooksCreated = findViewById(R.id.tv_noWebhooksCreated);
        WearableRecyclerView wrv = findViewById(R.id.wrv);

        if (webhookUtil.getNumberOfWebhooks() > 0) {

            wrv.setVisibility(View.VISIBLE);
            tv_noWebhooksCreated.setVisibility(View.GONE);

            if (webhookListAdapter != null) webhookListAdapter.notifyDataSetChanged();
            webhookListAdapter = new WearWebhookEventAdapter(
                    this,
                    webhookUtil.getWebhookEvents(),
                    this
            );
            //noinspection ConstantConditions
            if (wrv != null) wrv.setAdapter(webhookListAdapter);
        } else {
            wrv.setVisibility(View.GONE);
            tv_noWebhooksCreated.setVisibility(View.VISIBLE);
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
                    // The data layer service has received new webhooks and has
                    // saved them to shared preferences.
                    // If the app is running it should refresh it's data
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