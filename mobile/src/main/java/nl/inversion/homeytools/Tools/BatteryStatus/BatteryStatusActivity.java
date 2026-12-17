package nl.inversion.homeytools.Tools.BatteryStatus;

import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;
import androidx.lifecycle.Lifecycle;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nl.inversion.api.BatteryReading;
import nl.inversion.api.Constants;
import nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.BatteryStatusUtil;
import nl.inversion.homeytools.Utils.UI.DialogUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import timber.log.Timber;

/** Displays current battery readings and saves the owner's per-device sharing selection. */
public class BatteryStatusActivity extends AppCompatActivity {

    private static final String STATE_SELECTED = "selected_battery_metrics";
    private TextView lastSync;
    private long lastSyncAt = -1;
    private final Runnable lastSyncTick = this::refreshLastSyncLabel;

    private Set<String> selected;
    private View phoneBatteryDisabled;
    private View phoneCard;
    private LinearLayout phoneRows;
    private SharedPreferences batteryPreferences;
    private final SharedPreferences.OnSharedPreferenceChangeListener phoneBatteryListener =
            (preferences, key) -> {
                if (BatteryStatusUtil.PREF_TIMESTAMP.equals(key)
                        || BatteryStatusUtil.PREF_ENABLED.equals(key)) showPhoneBattery();
            };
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
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.mainActivity_battery_status);
        }

        selected = savedInstanceState == null ? BatterySelection.selections(this) : new HashSet<>();
        if (savedInstanceState != null) {
            List<String> restored = savedInstanceState.getStringArrayList(STATE_SELECTED);
            if (restored != null) selected.addAll(restored);
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selected.equals(BatterySelection.selections(BatteryStatusActivity.this))) {
                    finish();
                    return;
                }
                DialogUtil.simpleAlertWithOkAndCancelDialog(
                        BatteryStatusActivity.this,
                        getString(R.string.editor_dialog_discard_title),
                        getString(R.string.editor_dialog_discard_message),
                        (dialog, which) -> finish(), null);
            }
        });

        TextView phoneModel = findViewById(R.id.battery_phone_model);
        phoneModel.setText(TextUtils.isEmpty(Build.MODEL)
                ? getString(R.string.batteryStatus_unknown) : Build.MODEL);
        phoneModel.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_dashboard_phone, 0, 0, 0);
        phoneBatteryDisabled = findViewById(R.id.battery_status_phone_disabled);
        phoneCard = findViewById(R.id.battery_phone_card);
        phoneRows = findViewById(R.id.battery_phone_rows);

        wearSection = findViewById(R.id.battery_wear_section);
        wearSection.setVisibility(View.GONE);
        wearBatteryRows = wearSection.findViewById(R.id.battery_status_wear_rows);
        wearBatteryEmpty = wearSection.findViewById(R.id.battery_status_wear_empty);
        wearDataClient = Wearable.getDataClient(this);
        batteryPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        lastSync = findViewById(R.id.battery_last_sync);
        AutomaticBatteryUpdates.observeLastLiveSuccess(this, this, this::updateLastSyncTime);
    }

    private static final int MENU_SAVE = 1;

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, MENU_SAVE, Menu.NONE, R.string.widget_editor_save)
                .setIcon(R.drawable.widget_editor_done)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    /** Commits the edited selection and schedules possible metric withdrawals after a phone selection change. */
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == MENU_SAVE) {
            Set<BatteryMetric> removed = BatterySelection.phoneMetrics(this);
            long revision = BatterySelection.phoneRevision();
            BatterySelection.save(this, selected);
            if (revision != BatterySelection.phoneRevision()) {
                removed.removeAll(BatterySelection.phoneMetrics(this));
                AutomaticBatteryUpdates.onPhoneSelectionSaved(this, removed);
            }
            Toast.makeText(this, R.string.tools_battery_saved, Toast.LENGTH_SHORT).show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onSupportNavigateUp() {
        getOnBackPressedDispatcher().onBackPressed();
        return true;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(STATE_SELECTED, new ArrayList<>(selected));
    }

    @Override
    protected void onStart() {
        super.onStart();
        AutomaticBatteryUpdates.readLastLiveSuccess(this, this::updateLastSyncTime);
        batteryPreferences.registerOnSharedPreferenceChangeListener(phoneBatteryListener);
        watchingWearBattery = true;
        wearDataClient.addListener(wearBatteryListener, WEAR_BATTERY_URI, DataClient.FILTER_LITERAL)
                .addOnCompleteListener(result -> refreshWearBattery());
    }

    @Override
    protected void onStop() {
        lastSync.removeCallbacks(lastSyncTick);
        batteryPreferences.unregisterOnSharedPreferenceChangeListener(phoneBatteryListener);
        watchingWearBattery = false;
        wearReadGeneration++;
        wearDataClient.removeListener(wearBatteryListener);
        super.onStop();
    }

    /** Shows the most recent successful live Homey battery upload, updated by the existing jobs. */
    private void updateLastSyncTime(long timestamp) {
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) return;
        lastSyncAt = timestamp;
        refreshLastSyncLabel();
    }

    /** Keeps relative wording current while the selection screen is visible. */
    private void refreshLastSyncLabel() {
        lastSync.removeCallbacks(lastSyncTick);
        if (lastSyncAt < 0) return;
        lastSync.setVisibility(View.VISIBLE);
        CharSequence relative = getText(R.string.mainActivity_last_sync_never);
        if (lastSyncAt > 0) {
            long now = System.currentTimeMillis();
            long timestamp = Math.min(lastSyncAt, now);
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
            LocalDate synced = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate();
            if (synced.equals(today.minusDays(1))) {
                relative = getString(R.string.mainActivity_last_sync_yesterday,
                        DateFormat.getTimeFormat(this).format(new Date(timestamp)));
            } else if (now - timestamp < DateUtils.MINUTE_IN_MILLIS) {
                relative = getText(R.string.mainActivity_last_sync_just_now);
            } else {
                relative = DateUtils.getRelativeTimeSpanString(timestamp, now,
                        DateUtils.MINUTE_IN_MILLIS, 0);
            }
            lastSync.postDelayed(lastSyncTick, DateUtils.MINUTE_IN_MILLIS);
        }
        lastSync.setText(getString(R.string.mainActivity_last_sync, relative));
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

                    readWearBatteryRows(nodes, generation);
                })
                .addOnFailureListener(error -> {
                    if (isCurrentWearRead(generation)) wearSection.setVisibility(View.GONE);
                    Timber.d(error, "Could not detect connected Wear devices");
                });
    }

    private boolean isCurrentWearRead(int generation) {
        return watchingWearBattery && generation == wearReadGeneration;
    }

    private void readWearBatteryRows(List<Node> nodes, int generation) {
        wearDataClient.getDataItems(WEAR_BATTERY_URI, DataClient.FILTER_LITERAL)
                .addOnSuccessListener(items -> {
                    try {
                        if (isCurrentWearRead(generation)) {
                            showWearBatteryRows(items, nodes);
                            wearSection.setVisibility(View.VISIBLE);
                        }
                    } finally {
                        items.release();
                    }
                })
                .addOnFailureListener(error -> {
                    if (isCurrentWearRead(generation)) {
                        showWearBatteryRows(null, nodes);
                        wearSection.setVisibility(View.VISIBLE);
                    }
                    Timber.d(error, "Could not read Wear battery status");
                });
    }

    private void showWearBatteryRows(DataItemBuffer items, List<Node> nodes) {
        Map<String, DataMap> readings = new HashMap<>();
        if (items != null) {
            for (DataItem item : items) {
                try {
                    DataMap data = DataMapItem.fromDataItem(item).getDataMap();
                    if (!data.getBoolean(Constants.WEAR.DATA.BATTERY_SHARING_ENABLED, true)
                            || data.getLong(Constants.WEAR.DATA.TIME, 0L) > 0L) {
                        readings.put(item.getUri().getHost(), data);
                    }
                } catch (IllegalArgumentException error) {
                    Timber.w(error, "Invalid Wear battery status");
                }
            }
        }

        wearBatteryRows.removeAllViews();
        boolean hasReport = false;
        for (Node node : nodes) {
            DataMap data = readings.get(node.getId());
            String name = node.getDisplayName();
            if (data != null) {
                hasReport = true;
                String model = data.getString(Constants.WEAR.DATA.BATTERY_DEVICE_NAME);
                if (!TextUtils.isEmpty(model)) name = model;
            }

            TextView heading = (TextView) getLayoutInflater().inflate(
                    R.layout.battery_status_device_pill, wearBatteryRows, false);
            heading.setText(name);
            heading.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_battery_watch, 0, 0, 0);
            wearBatteryRows.addView(heading);
            if (data != null && !data.getBoolean(Constants.WEAR.DATA.BATTERY_SHARING_ENABLED, true)) {
                getLayoutInflater().inflate(R.layout.battery_status_wear_disabled, wearBatteryRows, true);
                continue;
            }

            BatteryReading reading = data == null ? new BatteryReading() : readWearBattery(data);
            MaterialCardView card = new MaterialCardView(this);
            card.setCardBackgroundColor(getColor(R.color.card_surface));
            card.setRadius(dp(16));
            card.setCardElevation(dp(2));
            card.setStrokeWidth(0);
            LinearLayout rows = new LinearLayout(this);
            rows.setOrientation(LinearLayout.VERTICAL);
            card.addView(rows, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(12);
            wearBatteryRows.addView(card, params);
            showRows(rows, reading, BatterySelection.watchSource(node.getId()));
        }
        wearBatteryEmpty.setVisibility(hasReport ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showPhoneBattery();
    }

    private void showPhoneBattery() {
        boolean enabled = BatteryStatusScheduler.isEnabled(this);
        phoneBatteryDisabled.setVisibility(enabled ? View.GONE : View.VISIBLE);
        phoneCard.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (enabled) showRows(phoneRows, BatteryStatusUtil.readSaved(this), BatterySelection.PHONE);
    }

    private void showRows(LinearLayout rows, BatteryReading reading, String source) {
        rows.removeAllViews();
        BatteryStatusAdapter adapter = new BatteryStatusAdapter(this, reading);
        for (BatteryMetric metric : BatteryMetric.values()) {
            if (rows.getChildCount() > 0) rows.addView(new MaterialDivider(this),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT));
            rows.addView(adapter.createRow(metric, source, selected, rows));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static BatteryReading readWearBattery(DataMap data) {
        BatteryReading reading = new BatteryReading();
        reading.level = data.getInt(Constants.WEAR.DATA.BATTERY_LEVEL_PERCENT, reading.level);
        reading.timestamp = data.getLong(Constants.WEAR.DATA.TIME, reading.timestamp);
        reading.temperatureCelsius = data.getFloat(Constants.WEAR.DATA.BATTERY_TEMPERATURE, reading.temperatureCelsius);
        reading.status = data.getInt(Constants.WEAR.DATA.BATTERY_CHARGING_STATUS, reading.status);
        reading.plugged = data.getInt(Constants.WEAR.DATA.BATTERY_PLUGGED, reading.plugged);
        reading.health = data.getInt(Constants.WEAR.DATA.BATTERY_HEALTH, reading.health);
        reading.voltageMillivolts = data.getInt(Constants.WEAR.DATA.BATTERY_VOLTAGE, reading.voltageMillivolts);
        reading.technology = data.getString(Constants.WEAR.DATA.BATTERY_TECHNOLOGY);
        reading.currentMicroAmps = data.getInt(Constants.WEAR.DATA.BATTERY_CURRENT, reading.currentMicroAmps);
        reading.averageCurrentMicroAmps = data.getInt(Constants.WEAR.DATA.BATTERY_AVERAGE_CURRENT, reading.averageCurrentMicroAmps);
        reading.chargeCounterMicroAmpHours = data.getInt(Constants.WEAR.DATA.BATTERY_CHARGE_COUNTER, reading.chargeCounterMicroAmpHours);
        reading.energyNanowattHours = data.getLong(Constants.WEAR.DATA.BATTERY_ENERGY, reading.energyNanowattHours);
        reading.chargeTimeMillis = data.getLong(Constants.WEAR.DATA.BATTERY_CHARGE_TIME, reading.chargeTimeMillis);
        reading.updatePower();
        return reading;
    }
}
