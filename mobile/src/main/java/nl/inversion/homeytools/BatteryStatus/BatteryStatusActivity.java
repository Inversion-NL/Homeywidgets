package nl.inversion.homeytools.BatteryStatus;

import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.text.DateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import nl.inversion.api.Constants;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import timber.log.Timber;

public class BatteryStatusActivity extends AppCompatActivity {

    private BatteryStatusAdapter adapter;
    private SwitchCompat enabledSwitch;
    private static final Uri WEAR_BATTERY_URI = Uri.parse("wear://*" + Constants.WEAR.PATH.BATTERY_STATUS);
    private final DataClient.OnDataChangedListener wearBatteryListener = events -> refreshWearBattery();
    private DataClient wearDataClient;
    private View wearSection;
    private LinearLayout wearBatteryRows;
    private View wearBatteryEmpty;
    private boolean watchingWearBattery;
    private int wearReadGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_battery_status);
        WindowInsetsUtil.applySystemBarInsets(this);
        BatteryStatusScheduler.ensureScheduled(this);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.batteryStatusActivity_title);
        }

        ListView list = findViewById(R.id.battery_status_list);
        View phoneHeader = getLayoutInflater().inflate(R.layout.battery_status_phone_header, list, false);
        list.addHeaderView(phoneHeader, null, false);
        wearSection = getLayoutInflater().inflate(R.layout.battery_status_wear_section, list, false);
        wearSection.setVisibility(View.GONE);
        list.addFooterView(wearSection, null, false);
        wearBatteryRows = wearSection.findViewById(R.id.battery_status_wear_rows);
        wearBatteryEmpty = wearSection.findViewById(R.id.battery_status_wear_empty);
        wearDataClient = Wearable.getDataClient(this);
        adapter = new BatteryStatusAdapter(this);
        list.setAdapter(adapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        watchingWearBattery = true;
        wearDataClient.addListener(wearBatteryListener, WEAR_BATTERY_URI, DataClient.FILTER_LITERAL)
                .addOnCompleteListener(result -> refreshWearBattery());
    }

    @Override
    protected void onStop() {
        watchingWearBattery = false;
        wearReadGeneration++;
        wearDataClient.removeListener(wearBatteryListener);
        super.onStop();
    }

    private void refreshWearBattery() {
        if (!watchingWearBattery) return;
        int generation = ++wearReadGeneration;
        Wearable.getNodeClient(this).getConnectedNodes()
                .addOnSuccessListener(nodes -> {
                    if (!isCurrentWearRead(generation)) return;
                    if (nodes.isEmpty()) {
                        wearSection.setVisibility(View.GONE);
                        return;
                    }

                    Set<String> watchIds = new HashSet<>();
                    for (Node node : nodes) watchIds.add(node.getId());
                    readWearBatteryRows(watchIds, generation);
                })
                .addOnFailureListener(error -> {
                    if (isCurrentWearRead(generation)) wearSection.setVisibility(View.GONE);
                    Timber.d(error, "Could not detect connected Wear devices");
                });
    }

    private boolean isCurrentWearRead(int generation) {
        return watchingWearBattery && generation == wearReadGeneration;
    }

    private void readWearBatteryRows(Set<String> watchIds, int generation) {
        wearDataClient.getDataItems(WEAR_BATTERY_URI, DataClient.FILTER_LITERAL)
                .addOnSuccessListener(items -> {
                    try {
                        if (isCurrentWearRead(generation)) {
                            showWearBatteryRows(items, watchIds);
                            wearSection.setVisibility(View.VISIBLE);
                        }
                    } finally {
                        items.release();
                    }
                })
                .addOnFailureListener(error -> {
                    if (isCurrentWearRead(generation)) {
                        wearBatteryRows.removeAllViews();
                        wearBatteryEmpty.setVisibility(View.VISIBLE);
                        wearSection.setVisibility(View.VISIBLE);
                    }
                    Timber.d(error, "Could not read Wear battery status");
                });
    }

    private void showWearBatteryRows(DataItemBuffer items, Set<String> watchIds) {
        wearBatteryRows.removeAllViews();
        DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        for (DataItem item : items) {
            if (!watchIds.contains(item.getUri().getHost())) continue;

            DataMap data;
            try {
                data = DataMapItem.fromDataItem(item).getDataMap();
            } catch (IllegalArgumentException error) {
                Timber.w(error, "Invalid Wear battery status");
                continue;
            }

            int percentage = data.getInt(Constants.WEAR.DATA.BATTERY_LEVEL_PERCENT, -1);
            long measuredAt = data.getLong(Constants.WEAR.DATA.TIME, 0L);
            if (percentage < 0 || percentage > 100 || measuredAt <= 0L) continue;

            String deviceName = data.getString(Constants.WEAR.DATA.BATTERY_DEVICE_NAME);
            View row = getLayoutInflater().inflate(R.layout.row_battery_status, wearBatteryRows, false);
            ((TextView) row.findViewById(R.id.battery_item)).setText(
                    TextUtils.isEmpty(deviceName) ? "Wear OS" : deviceName);
            ((TextView) row.findViewById(R.id.battery_value)).setText(
                    getString(R.string.batteryStatus_percentage, percentage));
            ((TextView) row.findViewById(R.id.battery_time)).setText(dateFormat.format(new Date(measuredAt)));
            wearBatteryRows.addView(row);
        }
        wearBatteryEmpty.setVisibility(wearBatteryRows.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter != null) adapter.reload();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.battery_status_menu, menu);
        MenuItem item = menu.findItem(R.id.action_battery_status_enabled);
        if (item == null) return true;

        View actionView = item.getActionView();
        if (actionView instanceof SwitchCompat) {
            enabledSwitch = (SwitchCompat) actionView;
        } else if (actionView != null) {
            enabledSwitch = actionView.findViewById(R.id.enableBatteryStatus);
        }
        if (enabledSwitch == null) return true;

        enabledSwitch.setChecked(BatteryStatusScheduler.isEnabled(this));
        enabledSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                BatteryStatusScheduler.setEnabled(this, isChecked));
        return true;
    }
}
