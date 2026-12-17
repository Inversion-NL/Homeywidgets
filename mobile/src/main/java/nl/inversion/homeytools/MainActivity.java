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
import java.util.List;
import java.util.Objects;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import nl.inversion.homeytools.HomeyIntegration.EventDispatcher;
import nl.inversion.homeytools.HomeyIntegration.EventsProtocol.Event;

import nl.inversion.homeytools.Geofence.GeofenceListActivity;
import nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates;
import nl.inversion.homeytools.HomeyIntegration.EventsRepository;
import nl.inversion.homeytools.Tools.ToolsOverviewActivity;
import nl.inversion.homeytools.Preference.SettingsActivity;
import nl.inversion.homeytools.Report.ReportActivity;
import nl.inversion.homeytools.Utils.UI.FavoriteActionsDialog;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.DashboardTips;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WearHelper;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Events.EventList;
import nl.inversion.homeytools.Welcome.WelcomeActivity;
import nl.inversion.homeytools.Favorites.DashboardFavorite;
import nl.inversion.homeytools.Favorites.DashboardQuickActions;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_WELCOME = 777;
    private static final int REQUEST_CODE_SETTINGS = 888;
    private DashboardTips.Tip currentTip;

    private SharedPrefHelper sharedPrefHelper;
    private PermissionUtil permissionUtil;
    private WearHelper wearHelper;
    private String offeredWatchId;
    private long lastSyncAt = -1;
    private final Runnable lastSyncTick = this::refreshLastSyncLabel;
    private static final String STATE_OFFERED_WATCH = "offeredWatchId";
    private String favoriteSignature;
    private final java.util.Map<String, View> eventCards = new java.util.HashMap<>();
    private final Set<String> quickActionSends = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WindowInsetsUtil.applySystemBarInsets(this);
        AutomaticBatteryUpdates.observeLastLiveSuccess(this, this, this::updateLastSyncTime);
        EventsRepository.get(this).catalog().observe(this, view -> {
            updateEventCount(view);
            if (sharedPrefHelper != null) updateFavoriteActions();
        });
        EventsRepository.get(this).outcomes().observe(this, this::updateFavoriteOutcomes);

        sharedPrefHelper = new SharedPrefHelper(this);
        wearHelper = new WearHelper(this);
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
        EventsRepository.get(this).open();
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

        updateEventCount(EventsRepository.get(this).current());
        ((TextView) findViewById(R.id.dashboard_widget_count)).setText(R.string.events_legacy_paused);
        updatePermissionChip();
        updateFavoriteActions();
        updateTipVisibility();
    }

    /** Updates the dashboard event count from the cached or refreshed Events catalog. */
    private void updateEventCount(EventsRepository.View view) {
        TextView eventStatus = findViewById(R.id.dashboard_event_count);
        if (view != null && EventsRepository.get(this).isCurrent(view) && view.events != null) {
            int count = view.events.size();
            eventStatus.setText(getResources().getQuantityString(
                    R.plurals.mainActivity_event_count, count, count));
        } else {
            eventStatus.setText(R.string.events_dashboard_hint);
        }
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
        List<DashboardFavorite> actions = assignedFavoriteActions();
        List<DashboardFavorite> available = new ArrayList<>();
        addRefreshFavorite(available);
        available.addAll(actions);
        FavoriteActionsDialog.show(this, available, sharedPrefHelper.getDashboardFavorites(), favorites -> {
            sharedPrefHelper.setDashboardFavorites(DashboardQuickActions.save(
                    sharedPrefHelper.getDashboardFavorites(), favorites));
            favoriteSignature = null;
            updateFavoriteActions();
        });
    }

    private List<DashboardFavorite> assignedFavoriteActions() {
        EventsRepository repository = EventsRepository.get(this);
        EventsRepository.View view = repository.current();
        String scope = repository.currentScope(view);
        List<DashboardFavorite> actions = new ArrayList<>();
        if (scope != null) {
            for (Event event : view.events) actions.add(new DashboardFavorite(scope,
                    actions.size() + 1, DashboardFavorite.TYPE_REST_EVENT, event.name(), event.id()));
        }
        return actions;
    }

    private void addRefreshFavorite(List<DashboardFavorite> favorites) {
        favorites.add(new DashboardFavorite(
                favorites.size() + 1,
                DashboardFavorite.TYPE_REFRESH,
                getString(R.string.mainActivity_refresh_now),
                null));
    }

    /** Renders only selections present in the current verified catalog. */
    private void updateFavoriteActions() {
        List<DashboardFavorite> favorites = DashboardQuickActions.visible(
                sharedPrefHelper.getDashboardFavorites(), assignedFavoriteActions());
        StringBuilder signature = new StringBuilder();
        for (DashboardFavorite favorite : favorites) signature.append(favorite.getType()).append(':')
                .append(favorite.getScope()).append(':').append(favorite.getEventId()).append(':')
                .append(favorite.getText()).append(';');
        if (signature.toString().equals(favoriteSignature)) return;
        favoriteSignature = signature.toString();
        GridLayout container = findViewById(R.id.dashboard_favorites_container);
        container.removeAllViews();
        eventCards.clear();
        FavoriteWebhookShortcutActivity.retire(this);
        for (DashboardFavorite favorite : favorites) addFavoriteAction(container, favorite);
        if (favorites.size() == 1) {
            View spacer = new View(this);
            spacer.setVisibility(View.INVISIBLE);
            addActionCardToGrid(container, spacer);
        }
        if (favorites.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.mainActivity_no_favorites_selected);
            empty.setTextColor(ContextCompat.getColor(this, R.color.color_on_surface_variant));
            empty.setTextSize(14);
            empty.setPadding(dp(8), dp(8), dp(8), dp(8));
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            params.columnSpec = GridLayout.spec(0, 2);
            container.addView(empty, params);
        }
        updateFavoriteOutcomes(EventsRepository.get(this).outcomes().getValue());
    }

    private void addFavoriteAction(GridLayout container, DashboardFavorite favorite) {
        View card = LayoutInflater.from(this).inflate(R.layout.row_dashboard_favorite, container, false);
        TextView title = card.findViewById(R.id.quick_action_title);
        android.widget.ImageView icon = card.findViewById(R.id.quick_action_icon);
        title.setText(DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())
                ? getString(R.string.mainActivity_refresh_now) : favorite.getText());
        card.setFocusable(true);
        if (DashboardFavorite.TYPE_REST_EVENT.equals(favorite.getType())) {
            icon.setImageResource(R.drawable.ic_dashboard_play);
            eventCards.put(favorite.getEventId(), card);
            card.setOnClickListener(v -> {
                EventsRepository repository = EventsRepository.get(this);
                EventsRepository.View current = repository.current();
                if (!Objects.equals(favorite.getScope(), repository.currentScope(current))) return;
                for (Event event : current.events) {
                    if (event.id().equals(favorite.getEventId())) {
                        if (repository.send(event)) {
                            quickActionSends.add(event.id());
                            card.setEnabled(false);
                            Toast.makeText(this, R.string.events_sending, Toast.LENGTH_SHORT).show();
                        }
                        return;
                    }
                }
            });
        } else {
            icon.setImageResource(R.drawable.ic_dashboard_refresh);
            card.setOnClickListener(v -> requestFavoriteSync());
        }
        addActionCardToGrid(container, card);
    }

    /** Updates card admission and compact feedback from the shared dispatcher. */
    private void updateFavoriteOutcomes(Map<String, EventDispatcher.Outcome> outcomes) {
        if (outcomes == null) return;
        for (Map.Entry<String, View> card : eventCards.entrySet()) {
            EventDispatcher.Outcome outcome = outcomes.get(card.getKey());
            boolean active = outcome != null && (outcome.status == EventDispatcher.Status.SENDING
                    || outcome.status == EventDispatcher.Status.QUEUED);
            card.getValue().setEnabled(!active);
            if (outcome != null && quickActionSends.contains(card.getKey())
                    && outcome.status != EventDispatcher.Status.SENDING
                    && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                if (!active) quickActionSends.remove(card.getKey());
                int message;
                switch (outcome.status) {
                    case SENDING: message = R.string.events_sending; break;
                    case QUEUED: message = R.string.events_queued; break;
                    case ACCEPTED: message = R.string.events_accepted; break;
                    case EXPIRED: message = R.string.events_expired; break;
                    case PARTIAL: message = R.string.events_partial; break;
                    case UNKNOWN: message = R.string.events_unknown; break;
                    default: message = "QUEUE_FULL".equals(outcome.reason)
                            ? R.string.events_queue_full : R.string.events_failed;
                }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            }
        }
        for (String id : new HashSet<>(quickActionSends)) {
            if (eventCards.containsKey(id)) continue;
            EventDispatcher.Outcome outcome = outcomes.get(id);
            if (outcome != null && outcome.status != EventDispatcher.Status.SENDING
                    && outcome.status != EventDispatcher.Status.QUEUED) {
                quickActionSends.remove(id);
                if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                    int message = outcome.status == EventDispatcher.Status.UNKNOWN
                            ? R.string.events_unknown : outcome.status == EventDispatcher.Status.PARTIAL
                            ? R.string.events_partial : R.string.events_no_longer_assigned;
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    /** Requests a fresh Events catalog and the existing opted-in battery updates. */
    private void requestFavoriteSync() {
        EventsRepository.get(this).refresh();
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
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
