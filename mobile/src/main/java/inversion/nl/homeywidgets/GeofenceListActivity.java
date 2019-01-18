package inversion.nl.homeywidgets;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.support.annotation.NonNull;
import android.support.annotation.Nullable;
import android.support.v7.app.AlertDialog;
import android.support.v7.app.AppCompatActivity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;

import java.util.List;

import inversion.nl.homeywidgets.Adapters.GeofenceLocationAdapter;
import inversion.nl.homeywidgets.Containers.LocationInfo;
import inversion.nl.homeywidgets.Utils.PermissionUtil;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class GeofenceListActivity extends AppCompatActivity implements OnPermissionCallback {

    private SharedPrefHelper sharedPrefs;
    private List<LocationInfo> locations;
    private GeofenceLocationAdapter adapter;
    private int geofenceEditor_requestCode = 777;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_list);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.geofenceListActivity_title);
        }

        sharedPrefs = new SharedPrefHelper(this);
        locations = sharedPrefs.getLocations();

        PermissionHelper permissionHelper = PermissionHelper.getInstance(this);
        if (!PermissionUtil.canAccessLocation(this)) {
            // Request permission
            permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
            this.finish();
        }

        createListView();

    }

    @Override
    protected void onPause() {
        super.onPause();
        Timber.d("OnPause called, saving geofences");
        saveGeofences();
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
        i.putExtra("action", action);
        if (locationInfo != null) i.putExtra("locationInfoId", locationInfo.getId());
        startActivityForResult(i, geofenceEditor_requestCode);
    }

    private void saveGeofences() {
        sharedPrefs.saveLocations(locations);
    }

    private void removeGeofence(final LocationInfo locationInfo) {
        AlertDialog.Builder builder;
        builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.dialog_deleteEntry_title)
            .setMessage(R.string.dialog_deleteEntry_message)
            .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    for (LocationInfo l : locations) {
                        if (l.getId().equals(locationInfo.getId())) {
                            adapter.data.remove(l);
                            adapter.notifyDataSetChanged();
                            sharedPrefs.saveLocations(adapter.data);
                            //TODO Create layout for when there are no Geofences
                            //if (webhookEvents.size() < 1) enableNoWebhooksLayout(true);
                            return;
                        }
                    }
                }
            })
            .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    // do nothing
                }
            })
            .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.geofencelistactivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {

            case android.R.id.home:
                finish();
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
            locations = sharedPrefs.getLocations();
            adapter.notifyDataSetChanged();
            adapter.notifyDataSetInvalidated();
            createListView();
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void showNoLocationPermissionDialog() {
        AlertDialog.Builder builder;
        builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.permission_location_dialogTitle)
                .setMessage(R.string.permission_location_dialogMessage)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        Intent myAppSettings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                        myAppSettings.addCategory(Intent.CATEGORY_DEFAULT);
                        myAppSettings.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(myAppSettings);
                        GeofenceListActivity.this.finish();
                    }
                })
                .setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        GeofenceListActivity.this.finish();
                    }
                })
                .show();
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