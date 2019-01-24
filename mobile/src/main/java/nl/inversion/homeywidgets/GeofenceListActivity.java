package nl.inversion.homeywidgets;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import nl.inversion.homeywidgets.Adapters.GeofenceLocationAdapter;
import nl.inversion.homeywidgets.Containers.LocationInfo;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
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

        if (!PermissionUtil.canAccessLocation(this)) showNoLocationPermissionDialog();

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
        //noinspection HardCodedStringLiteral
        i.putExtra("action", action);
        if (locationInfo != null) //noinspection HardCodedStringLiteral
            i.putExtra("locationInfoId", locationInfo.getId());
        startActivityForResult(i, geofenceEditor_requestCode);
    }

    private void saveGeofences() {
        sharedPrefs.saveLocations(locations);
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
                        sharedPrefs.saveLocations(adapter.data);
                        //TODO Create layout for when there are no Geofences
                        //if (webhookEvents.size() < 1) enableNoWebhooksLayout(true);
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

        DialogUtil.simpleAlertWithOkAndCancelDialog(this, getString(R.string.permission_location_dialogTitle), getString(R.string.permission_location_dialogMessage), new DialogInterface.OnClickListener() {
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