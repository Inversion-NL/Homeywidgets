package nl.inversion.homeywidgets;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.List;
import java.util.Random;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.API.HomeyWebhookErrorUtil;
import nl.inversion.homeywidgets.Containers.LocationInfo;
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
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Webhook.WebhookEventAdapter;
import nl.inversion.homeywidgets.Webhook.WebhookEventEditor;
import nl.inversion.homeywidgets.Welcome.WelcomeActivity;
import timber.log.Timber;

public class MainActivity extends AppCompatActivity implements SendTextWebhook, OnPermissionCallback, DataClient.OnDataChangedListener {

    private SharedPrefHelper sharedPrefHelper;
    private List<WebhookEvent> webhookEvents;
    private WebhookEventAdapter adapter;

    private final int REQUEST_CODE_WEBHOOK_EDITOR = 999;
    private final int REQUEST_CODE_SETTINGS = 888;
    private final int REQUEST_CODE_WELCOME = 777;
    private WebhookUtil webhookUtil;
    private GeoUtil geoUtil;
    private final String TEST_KEY = "nl.inversion.homeywidgets.sendwatchmessage";
    private final String WEBHOOK_KEY = "nl.inversion.homeywidgets.webhooks";
    private DataClient dataClient;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        sharedPrefHelper = new SharedPrefHelper(MainActivity.this);
        webhookUtil = new WebhookUtil(this);
        webhookEvents = webhookUtil.getWebhookEvents();

        geoUtil = new GeoUtil(this);

        checkIfShouldShowAd();

        dataClient = Wearable.getDataClient(this);
        sendWebhooksToWear();

        //Fabric.with(this, new Crashlytics());

        if (geoUtil.isGeofenceEnabled()){
          if (PermissionUtil.canAccessLocation(this)) new GeoUtil(this).AddGeofences();
          else showPermissionExplanationDialog();
        }

        // TODO move to the else of the isFirstStart?
        createListView();

        /*
        String username = "roady1979@gmail.com";
        String password = "Vortex1279";
        String clientId = "5cbb504da1fc782009f52e46";
        String clientSecret = "e3ace394af9f615857ceaa61b053f966ddcfb12a";
        String site = "http://localhost/oauth2/callback";

        AthomOauth2Connector connector = new AthomOauth2Connector(username, password, clientId, clientSecret, site);
        connector.getAccessToken();
        */

        if (sharedPrefHelper.isFirstStart()) {
            Intent i = new Intent(this, WelcomeActivity.class);
            startActivityForResult(i, REQUEST_CODE_WELCOME);
        }
    }

    private void sendWebhooksToWear() {

        PutDataMapRequest putDataMapReq = PutDataMapRequest.create("/message").setUrgent();

        //webhookEvents

        putDataMapReq.getDataMap().putInt(TEST_KEY, new Random().nextInt(1200));
        putDataMapReq.getDataMap().putString(WEBHOOK_KEY, webhookUtil.getAllWebhookEventsAsSerial());

        PutDataRequest putDataReq = putDataMapReq.asPutDataRequest().setUrgent();
        Task<DataItem> putDataTask = dataClient.putDataItem(putDataReq);

        putDataTask.addOnSuccessListener(new OnSuccessListener<DataItem>() {
            @Override
            public void onSuccess(DataItem dataItem) {
                Toast.makeText(getApplicationContext(), "sending :)", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void checkIfShouldShowAd() {
        List<String> ownedProducts = new PurchaseUtil(this).getListOfOwnedProducts();
        if (ownedProducts.isEmpty()) showAd();
    }

    private void showAd() {
        AdView mAdView = findViewById(R.id.adView);
        AdRequest.Builder builder = new AdRequest.Builder();

        if (BuildConfig.DEBUG) {
            builder.addTestDevice(AdRequest.DEVICE_ID_EMULATOR);
            //noinspection HardCodedStringLiteral
            builder.addTestDevice("FBA2DC3F9FD5F7B5A90FE5DF52F23F14"); // Pixel 3XL
            Timber.plant(new Timber.DebugTree());
        }
        mAdView.loadAd(builder.build());
    }

    private void showPermissionExplanationDialog() {
        DialogUtil.simpleAlertWithOkAndCancelDialog(this, getString(R.string.permission_location_dialog_title), getString(R.string.permission_location_dialog_message), (dialog, which) -> {
            // Positive button
            PermissionHelper permissionHelper = PermissionHelper.getInstance(MainActivity.this);
            permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
        }, (dialog, which) -> {
            // Negative button
            geoUtil.setGeofenceEnabled(false);
            new GeoUtil(MainActivity.this).RemoveGeofences();
        });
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
        adapter = new WebhookEventAdapter(this, webhookEvents, webhookEvent -> HomeyWebhookConnector.sendTextWebhook(MainActivity.this, webhookEvent, MainActivity.this));

        ListView listView = findViewById(R.id.webhookListView);
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            removeWebhookEvent(adapter.data.get(position));
            return true;
        });

        listView.setOnItemClickListener((parent, view, position, id) -> changeWebhookEvent(adapter.data.get(position)));
    }

    @Override
    protected void onResume() {
        super.onResume();

        dataClient.addListener(this);

        if (webhookEvents == null || webhookEvents.size() < 1) {
            showNoWebhooksLayout(true);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        dataClient.removeListener(this);

        if (adapter.data != null)
            webhookUtil.saveWebhookEvents(adapter.data);
    }

    private void removeWebhookEvent(final WebhookEvent webhookEvent) {

        List<LocationInfo> locations = new GeoUtil(this).getLocations();

        if (webhookEvents.size() == 1 && locations.size() > 0) showLastWebhookEventWarningDialog();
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
                            if (webhookEvents.size() < 1) showNoWebhooksLayout(true);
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

    private void changeWebhookEvent(WebhookEvent webhookEvent) {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", WebhookEventEditor.ACTION.EDIT);
        //noinspection HardCodedStringLiteral
        i.putExtra("webhookEventID", webhookEvent.getId());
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
        switch (item.getItemId()) {
            case R.id.action_settings:
                Intent settings = new Intent(this, SettingsActivity.class);
                startActivityForResult(settings, REQUEST_CODE_SETTINGS);
                return true;

            case R.id.action_purchase:
                Intent purchase = new Intent(this, PurchaseActivity.class);
                startActivity(purchase);
                return true;

            case R.id.action_add_geofence:
                if (!hitVersionLimits()) startAddWebhookActivity();
                return true;

            case R.id.action_report:
                Intent report = new Intent(this, ReportActivity.class);
                startActivity(report);
                return true;

            case R.id.action_geofences:
                if (webhookEvents != null)
                    if (webhookEvents.size() > 0) startGeofenceActivity();
                    else showNoGeofencesWarningDialog();
                return true;

            default:
                return super.onOptionsItemSelected(item);

        }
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

    private void showAppUpSellDialog(int maxNumberOfWebhooks) {

        String text1 = getString(R.string.dialog_limit_reached_webhooks_message1, maxNumberOfWebhooks);
        String text2 = getString(R.string.dialog_limit_reached_webhooks_message2);
        String text3 = getString(R.string.dialog_limit_reached_webhooks_message3);

        String text = text1 + "\n\n" + text2 + "\n" + text3;

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_limit_reached_webhooks_title)
                .setMessage(text)
                .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startActivity(new Intent(MainActivity.this, PurchaseActivity.class));
                    }
                })
                .setNegativeButton(android.R.string.no, null)
                //.setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    private void showNoGeofencesWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(this, getString(R.string.mainActivity_dialog_noWebhooks_title), getString(R.string.mainActivity_dialog_noWebhooks_message), (dialog, which) -> {

        });
    }

    private void startGeofenceActivity() {
        startActivity(new Intent(this, GeofenceListActivity.class));
    }

    private void startAddWebhookActivity() {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", WebhookEventEditor.ACTION.ADD);
        startActivityForResult(i, REQUEST_CODE_WEBHOOK_EDITOR);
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
                webhookEvents = webhookUtil.getWebhookEvents();
                adapter.notifyDataSetChanged();
                adapter.notifyDataSetInvalidated();
                createListView();
                break;

            case REQUEST_CODE_SETTINGS:
                if (geoUtil.isGeofenceEnabled())
                    new GeoUtil(this).AddGeofences();
                break;

            case REQUEST_CODE_WELCOME:
                sharedPrefHelper.setFirstStart(false);
                startAddWebhookActivity();
                break;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {

    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {

    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {

    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {

    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {

    }

    @Override
    public void onNoPermissionNeeded() {

    }

    @Override
    public void onDataChanged(@NonNull DataEventBuffer dataEventBuffer) {

    }
}