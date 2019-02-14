package nl.inversion.homeywidgets.Geofence;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.constraintlayout.widget.ConstraintLayout;
import nl.inversion.homeywidgets.Adapters.GeofenceLocationAdapter;
import nl.inversion.homeywidgets.BuildConfig;
import nl.inversion.homeywidgets.Containers.LocationInfo;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class GeofenceListActivity extends AppCompatActivity implements OnPermissionCallback {

    private SharedPrefHelper sharedPrefHelper;
    private List<LocationInfo> locations;
    private GeofenceLocationAdapter adapter;
    private int geofenceEditor_requestCode = 777;
    @SuppressWarnings("FieldCanBeLocal")
    private int PLAY_SERVICES_RESOLUTION_REQUEST = 12;
    private Menu menu;
    private boolean googleApiAvailable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_list);

        GoogleApiAvailability googleApi = GoogleApiAvailability.getInstance();
        int result = googleApi.isGooglePlayServicesAvailable(this);

        if (result != ConnectionResult.SUCCESS) {
            googleApiAvailable = false;
            googleApi.getErrorDialog(this, result, PLAY_SERVICES_RESOLUTION_REQUEST).show();

            showNoGeofenceLayout(true);

            Button add = findViewById(R.id.button_addNewGeofence);
            add.setEnabled(false);
        }

        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.geofenceListActivity_title);
        }

        sharedPrefHelper = new SharedPrefHelper(this);
        locations = sharedPrefHelper.getLocations();

        AdView mAdView = findViewById(R.id.adView);
        AdRequest.Builder builder = new AdRequest.Builder();
        if (BuildConfig.DEBUG) {
            builder.addTestDevice(AdRequest.DEVICE_ID_EMULATOR);
            //noinspection HardCodedStringLiteral
            builder.addTestDevice("FBA2DC3F9FD5F7B5A90FE5DF52F23F14"); // Pixel 3XL
        }
        mAdView.loadAd(builder.build());

        if (!PermissionUtil.canAccessLocation(this)) showNoLocationPermissionDialog();

        createListView();
    }

    private void showNoGeofenceLayout(boolean enabled) {
        LinearLayout listViewLayout = findViewById(R.id.geofenceListviewLayout);
        ConstraintLayout noWebhooksLayout = findViewById(R.id.noGeofencesLayout);

        if (enabled) {
            noWebhooksLayout.setVisibility(View.VISIBLE);
            listViewLayout.setVisibility(View.GONE);

            Button add = findViewById(R.id.button_addNewGeofence);
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startGeofenceEditor(GeofenceEditor.ACTION.ADD, null);
                }
            });

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listViewLayout.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Timber.d("OnPause called, saving geofences");
        saveGeofences();
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (locations == null || locations.size() < 1)
            showNoGeofenceLayout(true);
        else
            showNoGeofenceLayout(false);
    }

    @Override
    public void onBackPressed() {
        if (sharedPrefHelper.getEnabledGeofences().size() < 1 && sharedPrefHelper.isGeofenceEnabled()) {
            sharedPrefHelper.setGeofenceEnabled(false);
            new GeoUtil(this).RemoveGeofences();
            Toast.makeText(this, R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
        }
        super.onBackPressed();
    }

    private void createListView() {
        adapter = new GeofenceLocationAdapter(this, locations);
        ListView listView = findViewById(R.id.geofenceListView);
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                removeGeofence(adapter.data.get(position));
                return true;
            }
        });

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                startGeofenceEditor(GeofenceEditor.ACTION.EDIT, adapter.data.get(position));
            }
        });
    }

    private void startGeofenceEditor(int action, LocationInfo locationInfo) {
        Intent i = new Intent(this, GeofenceEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", action);
        if (locationInfo != null) //noinspection HardCodedStringLiteral
            i.putExtra("locationInfoId", locationInfo.getId());
        startActivityForResult(i, geofenceEditor_requestCode);
    }

    private void saveGeofences() {
        sharedPrefHelper.saveLocations(locations);
    }

    private void removeGeofence(final LocationInfo locationInfo) {

        DialogUtil.simpleAlertWithOkAndCancelDialog(this, getString(R.string.mainActivity_dialog_deleteEntry_title), getString(R.string.mainActivity_dialog_deleteEntry_message), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Positive button
                for (LocationInfo l : locations) {
                    if (l.getId().equals(locationInfo.getId())) {
                        adapter.data.remove(l);
                        adapter.notifyDataSetChanged();
                        sharedPrefHelper.saveLocations(adapter.data);
                        return;
                    }
                }
            }
        }, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Negative button
                // Do nothing
            }
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (!googleApiAvailable) return true;
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.geofencelistactivity_menu_toolbar, menu);

        this.menu = menu;

        MenuItem action_geofencesEnable_switch = menu.findItem(R.id.action_geofencesEnable_switch);
        View view = action_geofencesEnable_switch.getActionView();

        final SwitchCompat enableGeofences = view.findViewById(R.id.action_geofencesEnable_switch);
        enableGeofences.setChecked(sharedPrefHelper.isGeofenceEnabled());
        enableGeofences.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (isChecked) {
                    if (adapter.data.size() < 1) {
                        // When there are no geofences made
                        Toast.makeText(GeofenceListActivity.this, R.string.geofenceList_message_addGeofencesFirst, Toast.LENGTH_SHORT).show();
                        enableGeofences.setChecked(false);
                        new GeoUtil(GeofenceListActivity.this).RemoveGeofences();
                    } else if (sharedPrefHelper.getEnabledGeofences().size() < 1) {
                        // When there are geofences made but non enabled
                        Toast.makeText(GeofenceListActivity.this, R.string.geofenceList_message_enableGeofencesFirst, Toast.LENGTH_SHORT).show();
                        enableGeofences.setChecked(false);
                        new GeoUtil(GeofenceListActivity.this).RemoveGeofences();
                    } else {
                        // At least one enabled geofence
                        sharedPrefHelper.setGeofenceEnabled(true);
                        new GeoUtil(GeofenceListActivity.this).AddGeofences();
                    }
                } else {
                    sharedPrefHelper.setGeofenceEnabled(false);
                    new GeoUtil(GeofenceListActivity.this).RemoveGeofences();
                }
            }
        });

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {

            case android.R.id.home:
                onBackPressed();
                break;

            case R.id.action_add:
                startGeofenceEditor(GeofenceEditor.ACTION.ADD, null);
                return true;

        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == geofenceEditor_requestCode) {
            locations = sharedPrefHelper.getLocations();
            adapter.notifyDataSetChanged();
            adapter.notifyDataSetInvalidated();
            createListView();
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void showNoLocationPermissionDialog() {

        DialogUtil.simpleAlertWithOkAndCancelDialog(this, getString(R.string.permission_location_dialog_title), getString(R.string.permission_location_dialog_message), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Positive button
                PermissionHelper permissionHelper = PermissionHelper.getInstance(GeofenceListActivity.this);
                permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
            }
        }, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // Negative button
                GeofenceListActivity.this.finish();
            }
        });
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {
        sharedPrefHelper.setGeofenceEnabled(true);
    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {
        sharedPrefHelper.setGeofenceEnabled(false);
    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {

    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {

    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {
        sharedPrefHelper.setGeofenceEnabled(false);
    }

    @Override
    public void onNoPermissionNeeded() {
        sharedPrefHelper.setGeofenceEnabled(true);
    }
}