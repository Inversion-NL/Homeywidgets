package nl.inversion.homeytools;

import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.Event;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.api.HomeyWebhookErrorUtil;
import nl.inversion.homeytools.Geofence.GeofenceListActivity;
import nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates;
import nl.inversion.homeytools.Tools.ToolsOverviewActivity;
import nl.inversion.homeytools.Preference.SettingsActivity;
import nl.inversion.homeytools.Report.ReportActivity;
import nl.inversion.homeytools.Utils.UI.DialogUtil;
import nl.inversion.homeytools.Utils.UI.FavoriteActionsDialog;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.DashboardTips;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WearHelper;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Events.EventEditor;
import nl.inversion.homeytools.Events.EventList;
import nl.inversion.homeytools.Welcome.WelcomeActivity;
import nl.inversion.homeytools.Favorites.DashboardFavorite;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_WELCOME = 777;
    private static final int REQUEST_CODE_EVENT_EDITOR = 999;
    private static final int REQUEST_CODE_SETTINGS = 888;
    private DashboardTips.Tip currentTip;

    private SharedPrefHelper sharedPrefHelper;
    private WebhookUtil webhookUtil;
    private PermissionUtil permissionUtil;
    private WearHelper wearHelper;
    private String offeredWatchId;
    private long lastSyncAt = -1;
    private final Runnable lastSyncTick = this::refreshLastSyncLabel;
    private static final String STATE_OFFERED_WATCH = "offeredWatchId";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WindowInsetsUtil.applySystemBarInsets(this);
        AutomaticBatteryUpdates.observeLastLiveSuccess(this, this, this::updateLastSyncTime);

        sharedPrefHelper = new SharedPrefHelper(this);
        webhookUtil = new WebhookUtil(this);
        wearHelper = new WearHelper(this);
        wearHelper.syncEvents(webhookUtil.getAllEventsAsSerial());
        if (savedInstanceState != null) offeredWatchId = savedInstanceState.getString(STATE_OFFERED_WATCH);
        permissionUtil = new PermissionUtil(this, this);
        findViewById(R.id.dashboard_permission_chip).setOnClickListener(v -> {
            GeoUtil geoUtil = new GeoUtil(this);
            List<com.google.android.gms.location.Geofence> enabled = geoUtil.getEnabledGeofences();
            if (geoUtil.isGeofenceEnabled() && enabled != null && !enabled.isEmpty()) {
                permissionUtil.requestGeofencePermissions(granted -> updatePermissionChip());
            } else {
                Toast.makeText(this, R.string.mainActivity_permissions_all_granted,
                        Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.card_geofences).setOnClickListener(v ->
                startActivity(new Intent(this, GeofenceListActivity.class)));
        findViewById(R.id.card_events).setOnClickListener(v ->
                startActivity(new Intent(this, EventList.class)));
        findViewById(R.id.card_widgets).setOnClickListener(v ->
                startActivity(new Intent(this, nl.inversion.homeytools.Widgets.WidgetListActivity.class)));
        findViewById(R.id.card_tools).setOnClickListener(v ->
                startActivity(new Intent(this, ToolsOverviewActivity.class)));
        findViewById(R.id.button_manage_favorites).setOnClickListener(v -> chooseFavoriteEvents());
        findViewById(R.id.button_dashboard_tip_action).setOnClickListener(v -> {
            if (offeredWatchId != null) wearHelper.openWatchPlayStore(offeredWatchId);
        });
        findViewById(R.id.button_dismiss_tip).setOnClickListener(v -> {
            if (offeredWatchId != null) {
                offeredWatchId = null;
                updateTipVisibility();
                checkWearRecommendation();
            } else if (currentTip != null) {
                sharedPrefHelper.dismissDashboardTip(currentTip.getId());
                updateTipVisibility();
            }
        });

        if (savedInstanceState == null && sharedPrefHelper.isFirstStart()) {
            startActivityForResult(new Intent(this, WelcomeActivity.class), REQUEST_CODE_WELCOME);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        BatteryStatusScheduler.requestRefresh(this);
        AutomaticBatteryUpdates.readLastLiveSuccess(this, this::updateLastSyncTime);
    }

    @Override
    protected void onStop() {
        findViewById(R.id.dashboard_last_sync).removeCallbacks(lastSyncTick);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateDashboard();
        checkWearRecommendation();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_OFFERED_WATCH, offeredWatchId);
    }

    private void checkWearRecommendation() {
        String currentOffer = offeredWatchId;
        wearHelper.findWatchToRecommend(currentOffer).addOnSuccessListener(this, watchId -> {
            if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                    || !Objects.equals(currentOffer, offeredWatchId)) return;

            if (watchId == null || watchId.equals(currentOffer) || wearHelper.markWatchSeen(watchId)) {
                offeredWatchId = watchId;
                updateTipVisibility();
            }
        });
    }

    /** Refreshes dashboard counts and displays the persisted battery sync interval. */
    private void updateDashboard() {
        ((TextView) findViewById(R.id.dashboard_update_status)).setText(
                getString(R.string.mainActivity_update_interval,
                        formatUpdateInterval(BatteryStatusScheduler.getIntervalMinutes(this))));

        GeoUtil geoUtil = new GeoUtil(this);
        TextView geofenceStatus = findViewById(R.id.dashboard_geofence_count);
        if (!geoUtil.isGeofenceEnabled()) {
            geofenceStatus.setText(R.string.geofenceList_disabled);
        } else {
            List<com.google.android.gms.location.Geofence> enabled = geoUtil.getEnabledGeofences();
            int activeGeofences = enabled == null ? 0 : enabled.size();
            geofenceStatus.setText(getResources().getQuantityString(
                    R.plurals.mainActivity_geofence_count, activeGeofences, activeGeofences));
        }

        int events = webhookUtil.getEvents().size();
        ((TextView) findViewById(R.id.dashboard_webhook_count)).setText(
                getResources().getQuantityString(
                        R.plurals.mainActivity_event_count, events, events));

        int widgets = new WidgetUtil(this).getNumberOfWidgets();
        ((TextView) findViewById(R.id.dashboard_widget_count)).setText(
                getResources().getQuantityString(
                        R.plurals.mainActivity_widget_count, widgets, widgets));

        updatePermissionChip();
        updateFavoriteActions();
        updateTipVisibility();
    }

    /** Formats a supported interval in the compact dashboard wording. */
    private void updateLastSyncTime(long timestamp) {
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) return;
        lastSyncAt = timestamp;
        refreshLastSyncLabel();
    }

    /** Updates relative text while the dashboard is visible, using the last stored success. */
    private void refreshLastSyncLabel() {
        TextView label = findViewById(R.id.dashboard_last_sync);
        label.removeCallbacks(lastSyncTick);
        CharSequence time = getText(R.string.mainActivity_last_sync_never);
        if (lastSyncAt > 0) {
            time = formatLastSyncTime(lastSyncAt, System.currentTimeMillis());
            label.postDelayed(lastSyncTick, DateUtils.MINUTE_IN_MILLIS);
        }
        label.setText(getString(R.string.mainActivity_last_sync, time));
    }

    /** Uses relative text except for yesterday, where the clock time is more useful. */
    private CharSequence formatLastSyncTime(long timestamp, long now) {
        timestamp = Math.min(timestamp, now);
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        LocalDate synced = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate();
        if (synced.equals(today.minusDays(1))) {
            return getString(R.string.mainActivity_last_sync_yesterday,
                    DateFormat.getTimeFormat(this).format(new Date(timestamp)));
        }
        if (now - timestamp < DateUtils.MINUTE_IN_MILLIS) {
            return getText(R.string.mainActivity_last_sync_just_now);
        }
        return DateUtils.getRelativeTimeSpanString(timestamp, now, DateUtils.MINUTE_IN_MILLIS, 0);
    }

    private String formatUpdateInterval(int minutes) {
        if (minutes % 60 == 0) {
            int hours = minutes / 60;
            return getResources().getQuantityString(
                    R.plurals.mainActivity_update_hours, hours, hours);
        }
        return getResources().getQuantityString(
                R.plurals.mainActivity_update_minutes, minutes, minutes);
    }

    /** Updates the permission chip without prompting when no geofence needs access. */
    private void updatePermissionChip() {
        GeoUtil geoUtil = new GeoUtil(this);
        List<com.google.android.gms.location.Geofence> enabled = geoUtil.getEnabledGeofences();
        boolean permissionCheckRequired = geoUtil.isGeofenceEnabled()
                && enabled != null && !enabled.isEmpty();
        boolean permissionsGranted = !permissionCheckRequired
                || permissionUtil.canAccessAllGeofenceLocations();
        View chip = findViewById(R.id.dashboard_permission_chip);
        chip.setClickable(!permissionsGranted);
        chip.setFocusable(!permissionsGranted);
        chip.setBackgroundResource(
                permissionsGranted
                        ? R.drawable.dashboard_status_background
                        : R.drawable.dashboard_status_warning);
        ((TextView) findViewById(R.id.dashboard_permission_title)).setText(
                permissionsGranted
                        ? R.string.mainActivity_permissions_ok
                        : R.string.mainActivity_permissions_missing);
        ((TextView) findViewById(R.id.dashboard_permission_subtitle)).setText(
                permissionsGranted
                        ? R.string.mainActivity_permissions_granted
                        : R.string.mainActivity_permissions_required);
    }

    private void updateTipVisibility() {
        View tipCard = findViewById(R.id.dashboard_tip);
        View tipAction = findViewById(R.id.button_dashboard_tip_action);
        if (offeredWatchId != null) {
            ((TextView) findViewById(R.id.dashboard_tip_title)).setText(R.string.wear_install_tip_title);
            ((TextView) findViewById(R.id.dashboard_tip_message)).setText(R.string.wear_install_tip_message);
            tipAction.setVisibility(View.VISIBLE);
            tipCard.setVisibility(View.VISIBLE);
            return;
        }
        tipAction.setVisibility(View.GONE);
        List<DashboardTips.Tip> availableTips =
                DashboardTips.getNotDismissedTips(sharedPrefHelper);
        currentTip = availableTips.isEmpty() ? null : availableTips.get(0);

        if (currentTip == null) {
            tipCard.setVisibility(View.GONE);
            return;
        }

        ((TextView) findViewById(R.id.dashboard_tip_title)).setText(R.string.mainActivity_tip_title);
        ((TextView) findViewById(R.id.dashboard_tip_message)).setText(currentTip.getMessageResource());
        tipCard.setVisibility(View.VISIBLE);
    }

    private void chooseFavoriteEvents() {
        List<DashboardFavorite> actions = new ArrayList<>();
        for (Event event : webhookUtil.getEvents()) {
            if (event.getId() != null) addWebhookFavorite(actions, event);
        }
        addRefreshFavorite(actions);

        FavoriteActionsDialog.show(this, actions, sharedPrefHelper.getDashboardFavorites(), favorites -> {
            sharedPrefHelper.setDashboardFavorites(favorites);
            updateFavoriteActions();
        });
    }

    private void addWebhookFavorite(
            List<DashboardFavorite> favorites, Event event) {
        favorites.add(new DashboardFavorite(
                favorites.size() + 1,
                DashboardFavorite.TYPE_EVENT,
                event.getName(),
                event.getId()));
    }

    private void addRefreshFavorite(List<DashboardFavorite> favorites) {
        favorites.add(new DashboardFavorite(
                favorites.size() + 1,
                DashboardFavorite.TYPE_REFRESH,
                getString(R.string.mainActivity_refresh_now),
                null));
    }

    private void updateFavoriteActions() {
        GridLayout container = findViewById(R.id.dashboard_favorites_container);
        container.removeAllViews();

        List<Event> events = webhookUtil.getEvents();
        Map<String, Event> eventsById = new HashMap<>();
        for (Event event : events) {
            if (event.getId() != null) eventsById.put(event.getId(), event);
        }

        List<DashboardFavorite> favorites = new ArrayList<>();
        Set<String> addedEventIds = new HashSet<>();

        for (DashboardFavorite favorite : sharedPrefHelper.getDashboardFavorites()) {
            if (DashboardFavorite.TYPE_EVENT.equals(favorite.getType())) {
                // The quick action is a webhook
                Event event = eventsById.get(favorite.getEventId());
                if (event != null && addedEventIds.add(event.getId())) {
                    addWebhookFavorite(favorites, event);
                }
            } else if (DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())) {
                // The quick action is a refresh button
                addRefreshFavorite(favorites);
            }
        }
        sharedPrefHelper.setDashboardFavorites(favorites);
        FavoriteWebhookShortcutActivity.publish(this, favorites);

        for (DashboardFavorite favorite : favorites) {
            Event event = eventsById.get(favorite.getEventId());
            addFavoriteAction(container, favorite, event);
        }

        // Make sure if there is only one card it doesn't take up the whole horizontal space
        if (favorites.size() == 1) {
            View spacer = new View(this);
            spacer.setVisibility(View.INVISIBLE);
            addActionCardToGrid(container, spacer);
        }

        // Alternative textview with explanation
        if (favorites.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.mainActivity_no_favorites_selected);
            empty.setTextColor(ContextCompat.getColor(this, R.color.color_on_surface_variant));
            empty.setTextSize(14);
            empty.setPadding(dp(8), dp(8), dp(8), dp(8));
            GridLayout.LayoutParams emptyParams = new GridLayout.LayoutParams();
            emptyParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            emptyParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            emptyParams.columnSpec = GridLayout.spec(0, 2);
            container.addView(empty, emptyParams);
        }
    }

    private void addFavoriteAction(
            GridLayout container,
            DashboardFavorite favorite,
            Event event) {
        View card = LayoutInflater.from(this).inflate(
                R.layout.row_dashboard_favorite, container, false);
        TextView title = card.findViewById(R.id.quick_action_title);
        android.widget.ImageView icon = card.findViewById(R.id.quick_action_icon);
        title.setText(favorite.getText());

        if (DashboardFavorite.TYPE_EVENT.equals(favorite.getType())
                && event != null) {
            icon.setImageResource(R.drawable.ic_dashboard_play);
            card.setOnClickListener(v -> sendFavoriteEvent(event));
        } else if (DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())) {
            icon.setImageResource(R.drawable.ic_dashboard_refresh);
            card.setFocusable(true);
            card.setOnClickListener(v -> requestFavoriteSync());
        }
        addActionCardToGrid(container, card);
    }

    /** Requests the existing phone and opted-in Homey battery updates without waiting for delivery. */
    private void requestFavoriteSync() {
        if (!BatteryStatusScheduler.requestRefresh(this)) {
            Toast.makeText(this, R.string.mainActivity_refresh_disabled, Toast.LENGTH_SHORT).show();
            return;
        }
        AutomaticBatteryUpdates.requestRunNow(this);
        Toast.makeText(this, R.string.mainActivity_refresh_requested, Toast.LENGTH_SHORT).show();
    }

    private void addActionCardToGrid(GridLayout container, View card) {
        ViewGroup.LayoutParams cardLayoutParams = card.getLayoutParams();
        GridLayout.LayoutParams cardParams = new GridLayout.LayoutParams();
        cardParams.width = 0;
        cardParams.height = cardLayoutParams == null
                ? ViewGroup.LayoutParams.WRAP_CONTENT
                : cardLayoutParams.height;
        int position = container.getChildCount();
        int column = position % 2;
        cardParams.columnSpec = GridLayout.spec(column, 1f);
        int row = position / 2;
        cardParams.rowSpec = GridLayout.spec(row);
        int marginStart = column == 0 ? dp(4) : dp(8);
        int marginEnd = column == 0 ? dp(8) : dp(4);
        int marginTop = row == 0 ? dp(4) : dp(8);
        cardParams.setMargins(marginStart, marginTop, marginEnd, dp(4));
        container.addView(card, cardParams);
    }

    final void sendFavoriteEvent(Event event) {
        Webhook webhook = webhookUtil.getWebhookById(event.getWebhookId());
        if (webhook == null) {
            DialogUtil.simpleAlertDialog(
                    this,
                    getString(R.string.mainActivity_send_favorite),
                    getString(R.string.mainActivity_favorite_webhook_missing));
            return;
        }

        Toast.makeText(this, R.string.mainActivity_webhook_sending, Toast.LENGTH_SHORT).show();
        HomeyWebhookConnector.sendTextWebhook(webhook, event, new HomeyWebhookConnector.Callback() {
            @Override
            public void result(String result) {
                String message = HomeyWebhookErrorUtil.getHumanReadableResult(MainActivity.this, result);
                if ("ok".equals(message)) {
                    Toast.makeText(MainActivity.this,
                            getString(R.string.mainActivity_favorite_sent, event.getName()),
                            Toast.LENGTH_SHORT).show();
                } else {
                    DialogUtil.simpleAlertDialog(
                            MainActivity.this,
                            getString(R.string.mainActivity_send_favorite),
                            getString(R.string.mainActivity_favorite_send_failed, message));
                }
            }

            @Override
            public void error(Exception exception) {
                String message = HomeyWebhookErrorUtil.getHumanReadableError(exception);
                DialogUtil.simpleAlertDialog(
                        MainActivity.this,
                        getString(R.string.mainActivity_send_favorite),
                        getString(R.string.mainActivity_favorite_send_failed, message));
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openEventEditor() {
        Intent intent = new Intent(this, EventEditor.class);
        intent.putExtra("action", EventEditor.ACTION.ADD);
        startActivityForResult(intent, REQUEST_CODE_EVENT_EDITOR);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.mainactivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_settings) {
            startActivityForResult(new Intent(this, SettingsActivity.class), REQUEST_CODE_SETTINGS);
            return true;
        } else if (itemId == R.id.action_add_event) {
            openEventEditor();
            return true;
        } else if (itemId == R.id.action_report) {
            startActivity(new Intent(this, ReportActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** Handles successful onboarding and existing child-activity results. */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_WELCOME) {
            if (resultCode != RESULT_OK) finish();
        } else if (requestCode == REQUEST_CODE_SETTINGS && new GeoUtil(this).isGeofenceEnabled()) {
            new GeoUtil(this).startGeofences();
        }
    }
}
