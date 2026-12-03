package nl.inversion.homeywidgets;

import static nl.inversion.homeywidgets.Utils.PermissionUtil.INITIAL_LOCATION_PERMS;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.API.HomeyWebhookErrorUtil;
import nl.inversion.homeywidgets.Geofence.GeofenceListActivity;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import nl.inversion.homeywidgets.Preference.SettingsActivity;
import nl.inversion.homeywidgets.Purchase.PurchaseActivity;
import nl.inversion.homeywidgets.Report.ReportActivity;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.AnalyticsHelper;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.PurchaseUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import nl.inversion.homeywidgets.Utils.WearHelper;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Webhook.WebhookEventAdapter;
import nl.inversion.homeywidgets.Webhook.WebhookEventEditor;
import nl.inversion.homeywidgets.Welcome.WelcomeActivity;
import nl.inversion.homeywidgets.containers.LocationInfo;

public class MainActivity extends AppCompatActivity implements
        SendTextWebhook,
        OnPermissionCallback {

    private final int CONTEXT_MENU_ITEM_EDIT = 1;
    private final int CONTEXT_MENU_ITEM_COPY = 2;
    private final int CONTEXT_MENU_ITEM_DELETE = 3;

    private interface TEST_DEVICES {
        String Pixel3XL = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Pixel3XL;
        String Fold7 = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Fold7;
    }

    private SharedPrefHelper sharedPrefHelper;
    private List<WebhookEvent> webhookEvents;
    private WebhookEventAdapter adapter;

    private final int REQUEST_CODE_WEBHOOK_EDITOR = 999;
    private final int REQUEST_CODE_SETTINGS = 888;
    private final int REQUEST_CODE_WELCOME = 777;
    private WebhookUtil webhookUtil;
    private GeoUtil geoUtil;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WindowInsetsUtil.applySystemBarInsets(this);

        sharedPrefHelper = new SharedPrefHelper(MainActivity.this);
        webhookUtil = new WebhookUtil(this);
        webhookEvents = webhookUtil.getWebhookEvents();
        geoUtil = new GeoUtil(this);
        if (BuildConfig.DEBUG) setAdTestDevices();
        checkIfShouldShowAd();

        //Fabric.with(this, new Crashlytics());

        new PermissionUtil(this).checkLocationPermissions(
                false,
                (dialog, which) -> {
                    // Positive button
                    PermissionHelper permissionHelper = PermissionHelper.getInstance(this);
                    permissionHelper.request(INITIAL_LOCATION_PERMS);
                },
                (dialog, which) -> {
                    // Negative button
                    GeoUtil geoUtil = new GeoUtil(this);
                    geoUtil.setGeofenceEnabled(false);
                    geoUtil.RemoveGeofences();
                    new PermissionUtil(this).showNoLocationPermissionExplanationDialog();
                });

        if (sharedPrefHelper.isFirstStart()) {
            Intent i = new Intent(this, WelcomeActivity.class);
            startActivityForResult(i, REQUEST_CODE_WELCOME);
        } else {
            createListView();
        }
    }

    private void checkIfShouldShowAd() {
        List<String> ownedProducts = new PurchaseUtil(this).getListOfOwnedProducts();
        if (ownedProducts.isEmpty()) showAd();
    }

    private void showAd() {
        AdView mAdView = findViewById(R.id.adView);
        mAdView.loadAd(new AdRequest.Builder().build());
    }

    private void setAdTestDevices() {
        List<String> testDevices = new ArrayList<>();
        testDevices.add(AdRequest.DEVICE_ID_EMULATOR);
        testDevices.add(MainActivity.TEST_DEVICES.Pixel3XL);
        testDevices.add(TEST_DEVICES.Fold7);

        RequestConfiguration requestConfiguration
                = new RequestConfiguration.Builder()
                .setTestDeviceIds(testDevices)
                .build();
        MobileAds.setRequestConfiguration(requestConfiguration);
    }

    @SuppressWarnings("SameParameterValue")
    private void sendStatistics(String name, String data) {
        if (!sharedPrefHelper.isAnalyticsDisabled()) {
            AnalyticsHelper analyticsHelper = new AnalyticsHelper(this);
            analyticsHelper.sendStatistics(name, data);
        }
    }

    @SuppressWarnings("SameParameterValue")
    private void showNoWebhooksLayout(boolean enabled) {
        LinearLayout listviewLayout = findViewById(R.id.webhookListViewLayout);
        ConstraintLayout noWebhooksLayout = findViewById(R.id.noWebhooksLayout);

        if (enabled) {
            noWebhooksLayout.setVisibility(View.VISIBLE);
            listviewLayout.setVisibility(View.GONE);

            Button add = findViewById(R.id.button_addNewWebhook);
            add.setOnClickListener(v -> startAddWebhookActivity());

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listviewLayout.setVisibility(View.VISIBLE);
        }
    }

    private void createListView() {
        adapter = new WebhookEventAdapter(
                this,
                webhookEvents,
                webhookEvent -> HomeyWebhookConnector.sendTextWebhook(
                        MainActivity.this,
                        webhookEvent,
                        MainActivity.this));

        ListView webhookListView = findViewById(R.id.webhookListView);
        webhookListView.setAdapter(adapter);

        webhookListView.setOnCreateContextMenuListener((menu, v, menuInfo) -> {
            menu.setHeaderTitle(R.string.contextMenu_header);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_EDIT, 0, R.string.contextMenu_Edit);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_COPY, 1, R.string.contextMenu_Copy);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_DELETE, 2, R.string.contextMenu_Delete);
        });
    }

    @Override
    public boolean onContextItemSelected(@NonNull MenuItem item) {

        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        WebhookEvent webhookEvent = null;
        if (info != null) {
            webhookEvent = adapter.data.get(info.position);
        }
        if (webhookEvent != null){
            switch (item.getItemId()) {
                case CONTEXT_MENU_ITEM_EDIT:
                    startWebhookEventEditor(webhookEvent, WebhookEventEditor.ACTION.EDIT);
                    break;

                case CONTEXT_MENU_ITEM_COPY:
                    copyWebhookEvent(webhookEvent);
                    break;

                case CONTEXT_MENU_ITEM_DELETE:
                    removeWebhookEvent(webhookEvent);
                    break;
            }
            return super.onContextItemSelected(item);
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (adapter != null) {
            adapter.refreshGeofenceUsage();
            adapter.notifyDataSetChanged();
        }

        if (!sharedPrefHelper.isFirstStart()) {
            new WearHelper(this)
                    .sendWebhooksToWear(
                            true,
                            webhookUtil.getAllWebhookEventsAsSerial()
                    );
        }
        if (webhookEvents == null || webhookEvents.isEmpty()) {
            showNoWebhooksLayout(true);
        }
    }

    private void copyWebhookEvent(final WebhookEvent webhookEvent) {

        // Add (copy) to name
        String name = webhookEvent.getName();
        //noinspection HardCodedStringLiteral
        name = name + String.format(" (%s)", getString(R.string.copyWebhookEvent_copy_addendum).toLowerCase());
        webhookEvent.setName(name);

        // Generate new random ID
        String id = UUID.randomUUID().toString();
        webhookEvent.setId(id);

        // Save new webhook event
        webhookUtil.addWebhookEvent(webhookEvent);

        startWebhookEventEditor(webhookEvent, WebhookEventEditor.ACTION.COPY);
    }

    private void removeWebhookEvent(final WebhookEvent webhookEvent) {

        List<LocationInfo> locations = new GeoUtil(this).getLocations();

        if (webhookEvents.size() == 1 && !locations.isEmpty()) showLastWebhookEventWarningDialog();
        else showDeleteWarningDialog(webhookEvent);
    }

    private void showDeleteWarningDialog(final WebhookEvent webhookEvent) {
        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.mainActivity_dialog_deleteEntry_title),
                getString(R.string.mainActivity_dialog_deleteEntry_message),
                (dialog, which) -> {
                    for (WebhookEvent w : webhookEvents) {
                        if (w.getId().equals(webhookEvent.getId())) {
                            adapter.data.remove(w);
                            adapter.notifyDataSetChanged();
                            webhookUtil.removeWebhookEvent(w);
                            if (webhookEvents.isEmpty()) showNoWebhooksLayout(true);
                            return;
                        }
                    }
                },
                (dialog, which) -> {
                    // Do nothing
                });
    }

    private void showLastWebhookEventWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(
                this,
                getString(R.string.mainActivity_dialog_removeLastWebhook_title),
                getString(R.string.mainActivity_dialog_removeLastWebhook_message), (dialog, which) -> {

                });
    }

    private void startWebhookEventEditor(WebhookEvent webhookEvent, int action) {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", action);
        //noinspection HardCodedStringLiteral
        i.putExtra("webhookEventID", webhookEvent.getId());
        startActivityForResult(i, REQUEST_CODE_WEBHOOK_EDITOR);
    }

    private boolean hitVersionLimits() {

        return false;

        /*
        List<String> ownedProducts = new PurchaseUtil(this).getListOfOwnedProducts();
        int numberOfWebhooks = webhookUtil.getNumberOfWebhooks();

        if (
                ownedProducts.isEmpty() &&
                        numberOfWebhooks >= PurchaseUtil.PRODUCT_ADFREE_MAX_WEBHOOKS) {
            showAppUpSellDialog(PurchaseUtil.PRODUCT_ADFREE_MAX_WEBHOOKS);
            return true;
        } else if (ownedProducts.contains(PurchaseUtil.PRODUCT_ID_FULL)) {
            return false;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PRO) &&
                        numberOfWebhooks == PurchaseUtil.PRODUCT_PRO_MAX_WEBHOOKS) {
            // Within the limits of pro
            showAppUpSellDialog(PurchaseUtil.PRODUCT_PRO_MAX_WEBHOOKS);
            return true;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PLUS) &&
                        numberOfWebhooks == PurchaseUtil.PRODUCT_PLUS_MAX_WEBHOOKS) {
            // Within the limits of pro
            showAppUpSellDialog(PurchaseUtil.PRODUCT_PLUS_MAX_WEBHOOKS);
            return true;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_AD_FREE) &&
                        numberOfWebhooks == PurchaseUtil.PRODUCT_ADFREE_MAX_WEBHOOKS) {
            // Within the limits of pro
            showAppUpSellDialog(PurchaseUtil.PRODUCT_ADFREE_MAX_WEBHOOKS);
            return true;
        }

        return false;
         */
    }

    @SuppressWarnings({"unused", "RedundantSuppression"})
    private void showAppUpSellDialog(int maxNumberOfWebhooks) {

        String text1 = getString(R.string.dialog_limit_reached_webhooks_message1, maxNumberOfWebhooks);
        String text2 = getString(R.string.dialog_limit_reached_webhooks_message2);
        String text3 = getString(R.string.dialog_limit_reached_webhooks_message3);

        String text = text1 + "\n\n" + text2 + "\n" + text3;

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_limit_reached_webhooks_title)
                .setMessage(text)
                .setPositiveButton(R.string.yes, (dialog, which) -> startActivity(new Intent(MainActivity.this, PurchaseActivity.class)))
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void showNoGeofencesWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(
                this,
                getString(R.string.mainActivity_dialog_noWebhooks_title),
                getString(R.string.mainActivity_dialog_noWebhooks_message),
                (dialog, which) -> {}
        );
    }

    private void startGeofenceListActivity() {
        startActivity(new Intent(this, GeofenceListActivity.class));
    }

    private void startAddWebhookActivity() {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", WebhookEventEditor.ACTION.ADD);
        startActivityForResult(i, REQUEST_CODE_WEBHOOK_EDITOR);
    }


    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.mainactivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_settings) {
            Intent settings = new Intent(this, SettingsActivity.class);
            startActivityForResult(settings, REQUEST_CODE_SETTINGS);
            return true;
        } else if (itemId == R.id.action_purchase) {
            Intent purchase = new Intent(this, PurchaseActivity.class);
            startActivity(purchase);
            return true;
        } else if (itemId == R.id.action_sendToWear) {
            new WearHelper(this)
                    .sendWebhooksToWear(
                            true,
                            webhookUtil.getAllWebhookEventsAsSerial()
                    );
            return true;
        } else if (itemId == R.id.action_add_geofence) {
            if (!hitVersionLimits()) startAddWebhookActivity();
            return true;
        } else if (itemId == R.id.action_report) {
            Intent report = new Intent(this, ReportActivity.class);
            startActivity(report);
            return true;
        } else if (itemId == R.id.action_geofences) {
            if (webhookEvents != null)
                if (!webhookEvents.isEmpty()) startGeofenceListActivity();
                else showNoGeofencesWarningDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void result(String result) {
        String message = HomeyWebhookErrorUtil.getHumanReadableResult(this, result);

        //noinspection HardCodedStringLiteral
        if (!message.equals("ok")) {
            DialogUtil.simpleAlertDialog(
                    this,
                    getString(R.string.mainActivity_dialog_webhookError_title),
                    String.format(getString(R.string.mainActivity_dialog_webhookError_message), message));
        }
    }

    @Override
    public void error(Exception e) {
        String message = HomeyWebhookErrorUtil.getHumanReadableError(e);
        sendStatistics(AnalyticsHelper.SEND.WEBHOOK_FAILED, e.getLocalizedMessage());
        DialogUtil.simpleAlertDialog(
                this,
                getString(R.string.mainActivity_dialog_webhookError_title),
                String.format(getString(R.string.mainActivity_dialog_webhookError_message), message));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {

        switch (requestCode) {
            case REQUEST_CODE_WEBHOOK_EDITOR:
                boolean hadWebhookEvents = webhookEvents != null && !webhookEvents.isEmpty();
                webhookEvents = webhookUtil.getWebhookEvents();
                if (!webhookEvents.isEmpty()) {
                    showNoWebhooksLayout(false);
                    adapter.notifyDataSetChanged();
                    adapter.notifyDataSetInvalidated();
                    createListView();

                    if (!hadWebhookEvents
                            && !sharedPrefHelper.isWebhookEventGeofenceNoticeShown()) {
                        sharedPrefHelper.setWebhookEventGeofenceNoticeShown(true);
                        DialogUtil.simpleAlertWithOkDialog(
                                this,
                                getString(R.string.mainActivity_dialog_firstWebhookEvent_title),
                                getString(R.string.mainActivity_dialog_firstWebhookEvent_message),
                                (dialog, which) -> {
                                    // Informational message only.
                                }
                        );
                    }
                } else {
                    showNoWebhooksLayout(true);
                }
                break;

            case REQUEST_CODE_SETTINGS:
                if (geoUtil.isGeofenceEnabled())
                    new GeoUtil(this).startGeofences();
                break;

            case REQUEST_CODE_WELCOME:
                sharedPrefHelper.setFirstStart(false);
                // After first start, start add web hook activity
                DialogUtil.simpleAlertWithOkAndCancelDialog(
                        this,
                        getString(R.string.notification_webhook_welcome_title),
                        getString(R.string.notification_webhook_welcome_message1) + "\n\n" +
                                getString(R.string.notification_webhook_welcome_message2),
                        (dialog, which) -> {
                            // Positive button
                            startAddWebhookActivity();
                        },
                        (dialog, which) -> {
                            // Negative button
                        });
                break;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {
        //Timber.d("onPermissionGranted");
        geoUtil.setGeofenceEnabled(true);
    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {
        //Timber.d("onPermissionDeclined");
        geoUtil.setGeofenceEnabled(false);
    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {
        //Timber.d("onPermissionPreGranted");
    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {
        //Timber.d("onPermissionNeedExplanation");
    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {
        //Timber.d("onPermissionReallyDeclined");
        geoUtil.setGeofenceEnabled(false);
    }

    @Override
    public void onNoPermissionNeeded() {
        //Timber.d("onNoPermissionNeeded");
        geoUtil.setGeofenceEnabled(true);
    }
}