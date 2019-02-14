package nl.inversion.homeywidgets;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import com.crashlytics.android.Crashlytics;
import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import io.fabric.sdk.android.Fabric;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.API.HomeyWebhookErrorUtil;
import nl.inversion.homeywidgets.Containers.LocationInfo;
import nl.inversion.homeywidgets.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Geofence.GeofenceListActivity;
import nl.inversion.homeywidgets.Interfaces.SendTextWebhook;
import nl.inversion.homeywidgets.Interfaces.WebhookListClickListener;
import nl.inversion.homeywidgets.Preference.SettingsActivity;
import nl.inversion.homeywidgets.Purchase.PurchaseActivity;
import nl.inversion.homeywidgets.Report.ReportActivity;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.AnalyticsHelper;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import nl.inversion.homeywidgets.Webhook.WebhookEventAdapter;
import nl.inversion.homeywidgets.Webhook.WebhookEventEditor;
import timber.log.Timber;

public class MainActivity extends AppCompatActivity implements SendTextWebhook, OnPermissionCallback {

    private SharedPrefHelper sharedPrefHelper;
    private List<WebhookEvent> webhookEvents;

    private WebhookEventAdapter adapter;
    private final int webhookEventEditor_requestCode = 999;
    private final int SETTINGS_REQUEST_CODE = 888;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sharedPrefHelper = new SharedPrefHelper(MainActivity.this);
        webhookEvents = new ArrayList<>();
        webhookEvents = sharedPrefHelper.getWebhookEvents();

        AdView mAdView = findViewById(R.id.adView);
        AdRequest.Builder builder = new AdRequest.Builder();
        if (BuildConfig.DEBUG) {
            builder.addTestDevice(AdRequest.DEVICE_ID_EMULATOR);
            //noinspection HardCodedStringLiteral
            builder.addTestDevice("FBA2DC3F9FD5F7B5A90FE5DF52F23F14"); // Pixel 3XL
            Timber.plant(new Timber.DebugTree());
        }
        mAdView.loadAd(builder.build());

        Fabric.with(this, new Crashlytics());

        if (sharedPrefHelper.isGeofenceEnabled()){
          if (PermissionUtil.canAccessLocation(this)) new GeoUtil(this).AddGeofences();
          else showPermissionExplanationDialog();
        }

        createListView();
    }

    private void showPermissionExplanationDialog() {
        DialogUtil.simpleAlertWithOkAndCancelDialog(this, getString(R.string.permission_location_dialog_title), getString(R.string.permission_location_dialog_message), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Positive button
                PermissionHelper permissionHelper = PermissionHelper.getInstance(MainActivity.this);
                permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
            }
        }, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Negative button
                sharedPrefHelper.setGeofenceEnabled(false);
                new GeoUtil(MainActivity.this).RemoveGeofences();
            }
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
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startAddWebhookActivity();
                }
            });

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listviewLayout.setVisibility(View.VISIBLE);
        }
    }

    private void createListView() {
        adapter = new WebhookEventAdapter(this, webhookEvents, new WebhookListClickListener() {

            @Override
            public void onSendClick(final WebhookEvent webhookEvent) {
                HomeyWebhookConnector.sendTextWebhook(MainActivity.this, webhookEvent, MainActivity.this);
            }
        });

        ListView listView = findViewById(R.id.webhookListView);
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                removeWebhookEvent(adapter.data.get(position));
                return true;
            }
        });

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                changeWebhookEvent(adapter.data.get(position));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webhookEvents == null || webhookEvents.size() < 1) {
            showNoWebhooksLayout(true);
        }
    }

    private void removeWebhookEvent(final WebhookEvent webhookEvent) {

        List<LocationInfo> locations = sharedPrefHelper.getLocations();

        if (webhookEvents.size() == 1 && locations.size() > 0) showLastWebhookEventWarningDialog();
        else showDeleteWarningDialog(webhookEvent);
    }

    private void showDeleteWarningDialog(final WebhookEvent webhookEvent) {
        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.mainActivity_dialog_deleteEntry_title),
                getString(R.string.mainActivity_dialog_deleteEntry_message),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (WebhookEvent w : webhookEvents) {
                            if (w.getId().equals(webhookEvent.getId())) {
                                adapter.data.remove(w);
                                adapter.notifyDataSetChanged();
                                sharedPrefHelper.removeWebhookEvent(w);
                                if (webhookEvents.size() < 1) showNoWebhooksLayout(true);
                                return;
                            }
                        }
                    }
                },
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        // Do nothing
                    }
                });
    }

    private void showLastWebhookEventWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(
                this,
                getString(R.string.mainActivity_dialog_removeLastWebhook_title),
                getString(R.string.mainActivity_dialog_removeLastWebhook_message), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {

                    }
                });
    }

    private void changeWebhookEvent(WebhookEvent webhookEvent) {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", WebhookEventEditor.ACTION.EDIT);
        //noinspection HardCodedStringLiteral
        i.putExtra("webhookEventID", webhookEvent.getId());
        startActivityForResult(i, webhookEventEditor_requestCode);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (adapter.data != null)
            sharedPrefHelper.saveWebhookEvents(adapter.data);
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
                startActivityForResult(settings, SETTINGS_REQUEST_CODE);
                return true;

            case R.id.action_purchase:
                Intent purchase = new Intent(this, PurchaseActivity.class);
                startActivity(purchase);
                return true;

            case R.id.action_add:
                startAddWebhookActivity();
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

    private void showNoGeofencesWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(this, getString(R.string.mainActivity_dialog_noWebhooks_title), getString(R.string.mainActivity_dialog_noWebhooks_message), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {

            }
        });
    }

    private void startGeofenceActivity() {
        startActivity(new Intent(this, GeofenceListActivity.class));
    }

    private void startAddWebhookActivity() {
        Intent i = new Intent(this, WebhookEventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", WebhookEventEditor.ACTION.ADD);
        startActivityForResult(i, webhookEventEditor_requestCode);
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
        if (requestCode == webhookEventEditor_requestCode) {

            webhookEvents = sharedPrefHelper.getWebhookEvents();
            adapter.notifyDataSetChanged();
            adapter.notifyDataSetInvalidated();
            createListView();

        } else if (requestCode == SETTINGS_REQUEST_CODE) {

            if (sharedPrefHelper.isGeofenceEnabled())
                new GeoUtil(this).AddGeofences();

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
}