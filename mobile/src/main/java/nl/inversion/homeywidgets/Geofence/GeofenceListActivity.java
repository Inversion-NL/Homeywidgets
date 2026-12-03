package nl.inversion.homeywidgets.Geofence;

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
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import nl.inversion.homeywidgets.Adapters.GeofenceLocationAdapter;
import nl.inversion.homeywidgets.BuildConfig;
import nl.inversion.homeywidgets.Purchase.PurchaseActivity;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.AnalyticsHelper;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.PurchaseUtil;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;
import nl.inversion.homeywidgets.containers.LocationInfo;
import timber.log.Timber;

public class GeofenceListActivity extends AppCompatActivity implements OnPermissionCallback {

    private interface TEST_DEVICES {
        String Pixel3XL = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Pixel3XL;
        String Fold7 = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Fold7;
    }

    private final int CONTEXT_MENU_ITEM_EDIT = 1;
    private final int CONTEXT_MENU_ITEM_COPY = 2;
    private final int CONTEXT_MENU_ITEM_DELETE = 3;

    private List<LocationInfo> locations;
    private GeofenceLocationAdapter adapter;
    @SuppressWarnings("FieldCanBeLocal")
    private final int PLAY_SERVICES_RESOLUTION_REQUEST = 12;
    private boolean googleApiAvailable;
    private GeoUtil geoUtil;
    private PurchaseUtil purchaseUtil;
    private final ActivityResultLauncher<Intent> geofenceEditorLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                locations = geoUtil.getLocations();
                adapter.notifyDataSetChanged();
                adapter.notifyDataSetInvalidated();
                createListView();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_list);
        WindowInsetsUtil.applySystemBarInsets(this);

        geoUtil = new GeoUtil(this);
        purchaseUtil = new PurchaseUtil(this);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });
        PermissionHelper permissionHelper = PermissionHelper.getInstance(this);

        GoogleApiAvailability googleApi = GoogleApiAvailability.getInstance();
        int result = googleApi.isGooglePlayServicesAvailable(this);

        if (result != ConnectionResult.SUCCESS) {
            googleApiAvailable = false;
            try {
                // .show() may cause NPE
                //noinspection ConstantConditions
                googleApi.getErrorDialog(this, result, PLAY_SERVICES_RESOLUTION_REQUEST).show();
            } catch (Exception ignored){}

            showNoGeofenceLayout(true);

            Button add = findViewById(R.id.button_addNewGeofence);
            add.setEnabled(false);
        } else {
            googleApiAvailable = true;
        }

        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.geofenceListActivity_title);
        }

        locations = geoUtil.getLocations();

        PermissionUtil permissionUtil = new PermissionUtil(this);
        permissionUtil.checkLocationPermissions(
                false,
                (dialog, which) -> {
                    // Positive button

                    permissionHelper.request(INITIAL_LOCATION_PERMS);
                },
                (dialog, which) -> {
                    // Negative button
                    geoUtil.setGeofenceEnabled(false);
                    geoUtil.RemoveGeofences();
                    permissionUtil.showNoLocationPermissionExplanationDialog();
                });

        createListView();
        checkIfShouldShowAd();
    }

    private void checkIfShouldShowAd() {
        List<String> ownedProducts = purchaseUtil.getListOfOwnedProducts();
        if (ownedProducts.isEmpty()) showAd();
    }

    private void showAd(){
        AdView mAdView = findViewById(R.id.adView);
        AdRequest.Builder builder = new AdRequest.Builder();
        if (BuildConfig.DEBUG) {
            setAdTestDevices();
        }
        mAdView.loadAd(builder.build());
    }

    private void setAdTestDevices() {
        List<String> testDevices = new ArrayList<>();
        testDevices.add(AdRequest.DEVICE_ID_EMULATOR);
        testDevices.add(GeofenceListActivity.TEST_DEVICES.Pixel3XL);
        testDevices.add(GeofenceListActivity.TEST_DEVICES.Fold7);

        RequestConfiguration requestConfiguration
                = new RequestConfiguration.Builder()
                .setTestDeviceIds(testDevices)
                .build();
        MobileAds.setRequestConfiguration(requestConfiguration);
    }

    private void showNoGeofenceLayout(boolean enabled) {
        LinearLayout listViewLayout = findViewById(R.id.geofenceListviewLayout);
        ConstraintLayout noWebhooksLayout = findViewById(R.id.noGeofencesLayout);

        if (enabled) {
            noWebhooksLayout.setVisibility(View.VISIBLE);
            listViewLayout.setVisibility(View.GONE);

            Button add = findViewById(R.id.button_addNewGeofence);
            add.setOnClickListener(v -> startGeofenceEditor(null, GeofenceEditor.ACTION.ADD));

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listViewLayout.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveGeofences();
    }

    @Override
    protected void onResume() {
        super.onResume();

        showNoGeofenceLayout(locations == null || locations.isEmpty());
    }

    private void handleBack() {
        if (geoUtil.getEnabledGeofences().isEmpty() && geoUtil.isGeofenceEnabled()) {

            // Geofencing enabled but no enabled geofences...
            geoUtil.setGeofenceEnabled(false);
            geoUtil.RemoveGeofences();
            Toast.makeText(this, R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
            finish();

        } else if (!geoUtil.getEnabledGeofences().isEmpty() && !geoUtil.isGeofenceEnabled()) {

            // 1 or more enabled geofences but geofencing isn't enabled...

            String message = getString(R.string.geofenceList_dialog_oneOrMoreEnabledGeofences_message1);
            String message2 = getString(R.string.geofenceList_dialog_oneOrMoreEnabledGeofences_message2);

            String text = message + "\n\n" + message2;

            DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.geofenceList_dialog_oneOrMoreEnabledGeofences_title),
                    text,
                    (dialog, which) -> {
                        // Ok
                        geoUtil.setGeofenceEnabled(true);
                        finish();
                    }, (dialog, which) -> {
                        // Cancel
                        finish();
                    }
            );
        } else finish();
    }

    private void createListView() {
        adapter = new GeofenceLocationAdapter(this, locations);
        ListView listView = findViewById(R.id.geofenceListView);
        listView.setAdapter(adapter);

        /*
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            removeGeofence(adapter.data.get(position));
            return true;
        });

        listView.setOnItemClickListener((parent, view, position, id) ->
                startGeofenceEditor(GeofenceEditor.ACTION.EDIT, adapter.data.get(position))
                );
         */

        listView.setOnCreateContextMenuListener((menu, v, menuInfo) -> {
            menu.setHeaderTitle(R.string.contextMenu_header);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_EDIT, 0, R.string.contextMenu_Edit);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_COPY, 1, R.string.contextMenu_Copy);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_DELETE, 2, R.string.contextMenu_Delete);
        });
    }

    @Override
    public boolean onContextItemSelected(@NonNull MenuItem item) {

        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();

        switch (item.getItemId()){
            case CONTEXT_MENU_ITEM_EDIT:
                startGeofenceEditor(adapter.data.get(info.position), GeofenceEditor.ACTION.EDIT);
                break;

            case CONTEXT_MENU_ITEM_COPY:
                copyGeofence(adapter.data.get(info.position));
                break;

            case CONTEXT_MENU_ITEM_DELETE:
                removeGeofence(adapter.data.get(info.position));
                break;
        }

        return super.onContextItemSelected(item);
    }

    private void startGeofenceEditor(LocationInfo locationInfo, int action) {
        Intent i = new Intent(this, GeofenceEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", action);
        if (locationInfo != null) //noinspection HardCodedStringLiteral
            i.putExtra("locationInfoId", locationInfo.getId());
        geofenceEditorLauncher.launch(i);
    }

    private void removeGeofence(final LocationInfo locationInfo) {

        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.mainActivity_dialog_deleteEntry_title),
                getString(R.string.mainActivity_dialog_deleteEntry_message),
                (dialog, which) -> {
            // Positive button
            for (LocationInfo l : locations) {
                if (l.getId().equals(locationInfo.getId())) {
                    adapter.data.remove(l);
                    adapter.notifyDataSetChanged();
                    geoUtil.saveLocations(adapter.data);
                    return;
                }
            }
        }, (dialog, which) -> {
            // Negative button
            // Do nothing
        });
    }

    private void copyGeofence(LocationInfo locationInfo) {

        // Create a new instance of LocationInfo because otherwise
        // Setting the new name and Id will also update the array
        // in the Listview adapter (bug in Android?)
        LocationInfo temp = new LocationInfo(
                locationInfo.getId(),
                locationInfo.getName(),
                locationInfo.getLatLng(),
                locationInfo.getRadius(),
                locationInfo.isTriggerEnter(),
                locationInfo.isTriggerExit()
        );


        // Add (copy) to name
        //noinspection HardCodedStringLiteral
        String name = temp.getName() + String.format(" (%s)", getString(R.string.copyWebhookEvent_copy_addendum).toLowerCase());
        temp.setName(name);

        // Generate new random ID
        String id = UUID.randomUUID().toString();
        temp.setId(id);

        // Clear the separately assigned webhook events.
        temp.setWebhookEventEnterIds(new ArrayList<>());
        temp.setWebhookEventExitIds(new ArrayList<>());

        // Disable the Geofence
        temp.setEnabled(false);

        // Disable the triggers
        temp.setTriggerEnter(false);
        temp.setTriggerExit(false);

        locations.add(temp);

        startGeofenceEditor(temp, GeofenceEditor.ACTION.COPY);
    }

    private void saveGeofences() {
        geoUtil.saveLocations(locations);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (!googleApiAvailable) return true;
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.geofencelistactivity_menu_toolbar, menu);

        MenuItem action_geofencesEnable_switch = menu.findItem(R.id.action_geofencesEnable_switch);
        View view = action_geofencesEnable_switch.getActionView();

        final SwitchCompat enableGeofences = view.findViewById(R.id.action_geofencesEnable_switch);
        enableGeofences.setChecked(geoUtil.isGeofenceEnabled());
        enableGeofences.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                if (adapter.data.isEmpty()) {
                    // When there are no geofences made
                    Toast.makeText(GeofenceListActivity.this, R.string.geofenceList_message_addGeofencesFirst, Toast.LENGTH_SHORT).show();
                    enableGeofences.setChecked(false);
                    geoUtil.RemoveGeofences();
                } else if (geoUtil.getEnabledGeofences().isEmpty()) {
                    // When there are geofences made but non enabled
                    Toast.makeText(GeofenceListActivity.this, R.string.geofenceList_message_enableGeofencesFirst, Toast.LENGTH_SHORT).show();
                    enableGeofences.setChecked(false);
                    geoUtil.RemoveGeofences();
                } else {
                    // At least one enabled geofence
                    geoUtil.setGeofenceEnabled(true);
                    geoUtil.startGeofences();
                }
            } else {
                geoUtil.setGeofenceEnabled(false);
                geoUtil.RemoveGeofences();
            }
        });

        return true;
    }

    @SuppressWarnings("unused")
    private void showAppUpSellDialog(int maxNumberOfGeofences) {

        String text1 = getString(R.string.dialog_limit_reached_geofences_message1, maxNumberOfGeofences);
        String text2 = getString(R.string.dialog_limit_reached_geofences_message2);
        String text3 = getString(R.string.dialog_limit_reached_geofences_message3);

        String text = text1 + "\n\n" + text2 + "\n" + text3;

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_limit_reached_geofences_title)
                .setMessage(text)
                .setPositiveButton(android.R.string.yes, (dialog, which) -> startActivity(new Intent(GeofenceListActivity.this, PurchaseActivity.class)))
                .setNegativeButton(android.R.string.no, null)
                //.setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    private boolean hitVersionLimits() {

        return false;

        /*
        List<String> ownedProducts = purchaseUtil.getListOfOwnedProducts();
        int numberOfGeofences = geoUtil.getNumberOfGeofences();

        if (
            ownedProducts.isEmpty() &&
            numberOfGeofences >= PurchaseUtil.PRODUCT_ADFREE_MAX_GEOFENCES) {
            showAppUpSellDialog(numberOfGeofences);
            return true;
        } else if (ownedProducts.contains(PurchaseUtil.PRODUCT_ID_FULL)) {
            return false;
        } else if (
            ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PRO) &&
            numberOfGeofences == PurchaseUtil.PRODUCT_PRO_MAX_GEOFENCES) {
                // Within the limits of pro
                showAppUpSellDialog(numberOfGeofences);
                return true;
        } else if (
            ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PLUS) &&
            numberOfGeofences == PurchaseUtil.PRODUCT_PLUS_MAX_GEOFENCES) {
                // Within the limits of pro
                showAppUpSellDialog(numberOfGeofences);
                return true;
        } else if (
            ownedProducts.contains(PurchaseUtil.PRODUCT_ID_AD_FREE) &&
            numberOfGeofences == PurchaseUtil.PRODUCT_ADFREE_MAX_GEOFENCES) {
                // Within the limits of pro
                showAppUpSellDialog(numberOfGeofences);
                return true;
        }
        return false;

         */
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (itemId == R.id.action_add_geofence) {
            if (!hitVersionLimits()) startGeofenceEditor(null, GeofenceEditor.ACTION.ADD);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {
        if (geoUtil.getNumberOfGeofences() > 0) {
            geoUtil.setGeofenceEnabled(true);
        }
    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {
        geoUtil.setGeofenceEnabled(false);
        geoUtil.RemoveGeofences();
    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {

    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {
        new PermissionUtil(this).showPermissionExplanationDialog(
                (dialog, which) -> {
                    // Positive button
                },
                (dialog, which) -> {
                    // Negative button
                }
        );
    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {
        Timber.d("Permission " + permissionName + " can only be granted from SettingsScreen");
        geoUtil.setGeofenceEnabled(false);
        geoUtil.RemoveGeofences();
        new PermissionUtil(this).showNoLocationPermissionExplanationDialog();
    }

    @Override
    public void onNoPermissionNeeded() {

    }
}