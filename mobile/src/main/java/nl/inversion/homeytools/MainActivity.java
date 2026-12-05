package nl.inversion.homeytools;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.api.HomeyWebhookErrorUtil;
import nl.inversion.homeytools.Geofence.GeofenceListActivity;
import nl.inversion.homeytools.BatteryStatus.BatteryStatusActivity;
import nl.inversion.homeytools.Preference.SettingsActivity;
import nl.inversion.homeytools.Purchase.PurchaseActivity;
import nl.inversion.homeytools.Report.ReportActivity;
import nl.inversion.homeytools.UI.DialogUtil;
import nl.inversion.homeytools.Utils.DashboardTips;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WearHelper;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.WebhookEvent.WebhookEventEditor;
import nl.inversion.homeytools.WebhookEvent.WebhookEventList;
import nl.inversion.homeytools.Welcome.WelcomeActivity;
import nl.inversion.homeytools.containers.DashboardFavorite;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_WELCOME = 777;
    private static final int REQUEST_CODE_WEBHOOK_EVENT_EDITOR = 999;
    private static final int REQUEST_CODE_SETTINGS = 888;
    private DashboardTips.Tip currentTip;

    private SharedPrefHelper sharedPrefHelper;
    private WebhookUtil webhookUtil;
    private PermissionUtil permissionUtil;
    private WearHelper wearHelper;
    private String offeredWatchId;
    private static final String STATE_OFFERED_WATCH = "offeredWatchId";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WindowInsetsUtil.applySystemBarInsets(this);

        sharedPrefHelper = new SharedPrefHelper(this);
        webhookUtil = new WebhookUtil(this);
        wearHelper = new WearHelper(this);
        wearHelper.syncWebhookEvents(webhookUtil.getAllWebhookEventsAsSerial());
        if (savedInstanceState != null) offeredWatchId = savedInstanceState.getString(STATE_OFFERED_WATCH);
        permissionUtil = new PermissionUtil(this, this);
        findViewById(R.id.dashboard_permission_chip).setOnClickListener(v ->
                permissionUtil.requestGeofencePermissions(granted -> updatePermissionChip()));

        findViewById(R.id.card_geofences).setOnClickListener(v ->
                startActivity(new Intent(this, GeofenceListActivity.class)));
        findViewById(R.id.card_webhook_events).setOnClickListener(v ->
                startActivity(new Intent(this, WebhookEventList.class)));
        findViewById(R.id.card_widgets).setOnClickListener(v ->
                startActivity(new Intent(this, nl.inversion.homeytools.Widgets.WidgetListActivity.class)));
        findViewById(R.id.card_battery_status).setOnClickListener(v ->
                startActivity(new Intent(this, BatteryStatusActivity.class)));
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

        if (sharedPrefHelper.isFirstStart()) {
            startActivityForResult(new Intent(this, WelcomeActivity.class), REQUEST_CODE_WELCOME);
        }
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

    private void updateDashboard() {
        GeoUtil geoUtil = new GeoUtil(this);
        List<com.google.android.gms.location.Geofence> enabled = geoUtil.getEnabledGeofences();
        int activeGeofences = enabled == null ? 0 : enabled.size();
        ((TextView) findViewById(R.id.dashboard_geofence_count)).setText(
                getResources().getQuantityString(
                        R.plurals.mainActivity_geofence_count, activeGeofences, activeGeofences));

        int events = webhookUtil.getWebhookEvents().size();
        ((TextView) findViewById(R.id.dashboard_webhook_count)).setText(
                getResources().getQuantityString(
                        R.plurals.mainActivity_webhook_event_count, events, events));

        int widgets = new WidgetUtil(this).getNumberOfWidgets();
        ((TextView) findViewById(R.id.dashboard_widget_count)).setText(
                getResources().getQuantityString(
                        R.plurals.mainActivity_widget_count, widgets, widgets));

        updatePermissionChip();
        updateFavoriteActions();
        updateTipVisibility();
    }

    private void updatePermissionChip() {
        boolean permissionsGranted = permissionUtil.canAccessAllGeofenceLocations();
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
        List<WebhookEvent> events = webhookUtil.getWebhookEvents();
        List<DashboardFavorite> currentFavorites =
                sharedPrefHelper.getDashboardFavorites();
        Set<String> selectedEventIds = new HashSet<>();
        boolean refreshSelected = false;
        for (DashboardFavorite favorite : currentFavorites) {
            if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())
                    && favorite.getEventId() != null) {
                selectedEventIds.add(favorite.getEventId());
            } else if (DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())) {
                refreshSelected = true;
            }
        }

        String[] labels = new String[events.size() + 1];
        boolean[] checked = new boolean[events.size() + 1];
        for (int i = 0; i < events.size(); i++) {
            WebhookEvent event = events.get(i);
            labels[i] = event.getName();
            checked[i] = selectedEventIds.contains(event.getId());
        }
        int refreshActionIndex = events.size();
        labels[refreshActionIndex] = getString(R.string.mainActivity_refresh_now);
        checked[refreshActionIndex] = refreshSelected;

        new AlertDialog.Builder(this)
                .setTitle(R.string.mainActivity_dialog_select_favorites)
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) ->
                        checked[which] = isChecked)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    List<DashboardFavorite> favorites = new ArrayList<>();
                    Set<String> addedEventIds = new HashSet<>();
                    boolean addedRefresh = false;

                    for (DashboardFavorite favorite : currentFavorites) {
                        if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())) {
                            int eventIndex = findEventIndex(events, favorite.getEventId());
                            if (eventIndex >= 0 && checked[eventIndex]
                                    && addedEventIds.add(favorite.getEventId())) {
                                addWebhookFavorite(favorites, events.get(eventIndex));
                            }
                        } else if (DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())
                                && checked[refreshActionIndex] && !addedRefresh) {
                            addRefreshFavorite(favorites);
                            addedRefresh = true;
                        }
                    }

                    for (int i = 0; i < events.size(); i++) {
                        WebhookEvent event = events.get(i);
                        if (checked[i] && event.getId() != null && addedEventIds.add(event.getId())) {
                            addWebhookFavorite(favorites, event);
                        }
                    }
                    if (checked[refreshActionIndex] && !addedRefresh) {
                        addRefreshFavorite(favorites);
                    }

                    sharedPrefHelper.setDashboardFavorites(favorites);
                    updateFavoriteActions();
                })
                .show();
    }

    private int findEventIndex(List<WebhookEvent> events, String eventId) {
        if (eventId == null) return -1;
        for (int i = 0; i < events.size(); i++) {
            if (eventId.equals(events.get(i).getId())) return i;
        }
        return -1;
    }

    private void addWebhookFavorite(
            List<DashboardFavorite> favorites, WebhookEvent event) {
        favorites.add(new DashboardFavorite(
                favorites.size() + 1,
                DashboardFavorite.TYPE_WEBHOOK_EVENT,
                event.getName(),
                event.getId()));
    }

    private void addRefreshFavorite(List<DashboardFavorite> favorites) {
        favorites.add(new DashboardFavorite(
                favorites.size() + 1,
                DashboardFavorite.TYPE_REFRESH,
                getString(R.string.mainActivity_refresh_now) + "\n"
                        + getString(R.string.mainActivity_refresh_coming_soon),
                null));
    }

    private void updateFavoriteActions() {
        GridLayout container = findViewById(R.id.dashboard_favorites_container);
        container.removeAllViews();

        List<WebhookEvent> events = webhookUtil.getWebhookEvents();
        Map<String, WebhookEvent> eventsById = new HashMap<>();
        for (WebhookEvent event : events) {
            if (event.getId() != null) eventsById.put(event.getId(), event);
        }

        List<DashboardFavorite> favorites = new ArrayList<>();
        Set<String> addedEventIds = new HashSet<>();

        for (DashboardFavorite favorite : sharedPrefHelper.getDashboardFavorites()) {
            if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())) {
                // The quick action is a webhook
                WebhookEvent event = eventsById.get(favorite.getEventId());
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
            WebhookEvent event = eventsById.get(favorite.getEventId());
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
            WebhookEvent event) {
        View card = LayoutInflater.from(this).inflate(
                R.layout.row_dashboard_favorite, container, false);
        TextView title = card.findViewById(R.id.quick_action_title);
        android.widget.ImageView icon = card.findViewById(R.id.quick_action_icon);
        title.setText(favorite.getText());

        if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())
                && event != null) {
            icon.setImageResource(R.drawable.ic_dashboard_play);
            card.setOnClickListener(v -> sendFavoriteEvent(event));
        } else {
            icon.setImageResource(R.drawable.ic_dashboard_refresh);
            card.setClickable(false);
            card.setFocusable(false);
            card.setForeground(null);
        }
        addActionCardToGrid(container, card);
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
        cardParams.rowSpec = GridLayout.spec(position / 2);
        int marginStart = column == 0 ? dp(4) : dp(8);
        int marginEnd = column == 0 ? dp(8) : dp(4);
        cardParams.setMargins(marginStart, dp(4), marginEnd, dp(4));
        container.addView(card, cardParams);
    }

    final void sendFavoriteEvent(WebhookEvent event) {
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

    private void openWebhookEventEditor() {
        Intent intent = new Intent(this, WebhookEventEditor.class);
        intent.putExtra("action", WebhookEventEditor.ACTION.ADD);
        startActivityForResult(intent, REQUEST_CODE_WEBHOOK_EVENT_EDITOR);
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
        } else if (itemId == R.id.action_add_webhook_event) {
            openWebhookEventEditor();
            return true;
        } else if (itemId == R.id.action_purchase) {
            startActivity(new Intent(this, PurchaseActivity.class));
            return true;
        } else if (itemId == R.id.action_report) {
            startActivity(new Intent(this, ReportActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_WELCOME) {
            sharedPrefHelper.setFirstStart(false);
            DialogUtil.simpleAlertWithOkAndCancelDialog(
                    this,
                    getString(R.string.notification_webhook_welcome_title),
                    getString(R.string.notification_webhook_welcome_message1) + "\n\n"
                            + getString(R.string.notification_webhook_welcome_message2),
                    (dialog, which) -> openWebhookEventEditor(),
                    (dialog, which) -> { });
        } else if (requestCode == REQUEST_CODE_SETTINGS && new GeoUtil(this).isGeofenceEnabled()) {
            new GeoUtil(this).startGeofences();
        } else if (requestCode == REQUEST_CODE_WEBHOOK_EVENT_EDITOR
                && !webhookUtil.getWebhookEvents().isEmpty()
                && !sharedPrefHelper.isWebhookEventGeofenceNoticeShown()) {
            sharedPrefHelper.setWebhookEventGeofenceNoticeShown(true);
            DialogUtil.simpleAlertWithOkDialog(
                    this,
                    getString(R.string.mainActivity_dialog_firstWebhookEvent_title),
                    getString(R.string.mainActivity_dialog_firstWebhookEvent_message),
                    (dialog, which) -> { });
        }
    }
}