package inversion.nl.homeywidgets;

import android.annotation.SuppressLint;
import android.content.DialogInterface;
import android.content.Intent;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.support.annotation.NonNull;
import android.support.v7.app.AlertDialog;
import android.support.v7.app.AppCompatActivity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.fastaccess.permission.base.PermissionHelper;
import com.fastaccess.permission.base.callback.OnPermissionCallback;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import java.util.List;
import java.util.UUID;

import inversion.nl.homeywidgets.Containers.LocationInfo;
import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.UI.DialogUtil;
import inversion.nl.homeywidgets.UI.WebhookEventsPicker;
import inversion.nl.homeywidgets.Utils.PermissionUtil;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;

public class GeofenceEditor extends AppCompatActivity implements OnMapReadyCallback, OnPermissionCallback {

    private SharedPrefHelper sharedPrefHelper;
    private LocationInfo locationInfo;
    private int action;

    private static final String MAP_VIEW_BUNDLE_KEY = "MapViewBundleKey";
    private MapView mapView;
    private GoogleMap googleMap;

    @SuppressWarnings("FieldCanBeLocal")
    private final int maxRadius = 500;
    private final int minRadius = 100;
    private String locationInfoId;
    private MarkerOptions markerOptions;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_editor);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        sharedPrefHelper = new SharedPrefHelper(this);
        PermissionHelper permissionHelper = PermissionHelper.getInstance(this);

        Bundle mapViewBundle = null;
        if (savedInstanceState != null) {
            mapViewBundle = savedInstanceState.getBundle(MAP_VIEW_BUNDLE_KEY);
        }

        mapView = findViewById(R.id.mapView);
        mapView.onCreate(mapViewBundle);

        Button selectWebhooks = findViewById(R.id.selectWebhooks);
        selectWebhooks.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                getDataFromTextFields();
                showWebhookPickerDialog();
            }

        });

        if (savedInstanceState == null) {
            Bundle extras = getIntent().getExtras();
            if (extras != null) {
                action = extras.getInt("action", 1);
                String locationInfoId = extras.getString("locationInfoId");

                switch (action) {
                    case ACTION.EDIT:
                        this.locationInfoId = locationInfoId;
                        editGeofence();
                        break;

                    case ACTION.ADD:
                        this.setTitle(R.string.geofenceEditor_title_addLocation);
                        addGeofence();
                    default:
                }
            }
        }

        if (!PermissionUtil.canAccessLocation(this)) {
            // Request permission
            permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
            this.finish();
        }
    }

    private void showWebhookPickerDialog() {

        List<String> selectedWebhooksIds;
        List<WebhookEvent> webhookEvents = sharedPrefHelper.getWebhookEvents();

        selectedWebhooksIds = locationInfo.getWebhookEventIds();

        WebhookEventsPicker picker = new WebhookEventsPicker(this, webhookEvents, selectedWebhooksIds);
        picker.setOnDismissListener(new WebhookEventsPicker.DismissListener() {
            @Override
            public void onDismiss(List<String> selectedWebhookEventIds) {
                locationInfo.setWebhookEventIds(selectedWebhookEventIds);
            }
        });
        getDataFromTextFields();
        picker.show();
    }

    @SuppressLint("MissingPermission")
    @Override
    public void onMapReady(GoogleMap mGoogleMap) {
        this.googleMap = mGoogleMap;
        googleMap.setMyLocationEnabled(true);

        UiSettings uiSettings = googleMap.getUiSettings();
        uiSettings.setCompassEnabled(true);
        uiSettings.setAllGesturesEnabled(true);
        uiSettings.setMyLocationButtonEnabled(true);
        uiSettings.setZoomControlsEnabled(true);

        googleMap.setOnMapLongClickListener(new GoogleMap.OnMapLongClickListener() {
            @Override
            public void onMapLongClick(LatLng latLng) {
                markerOptions.position(latLng);
                googleMap.addMarker(markerOptions);
            }
        });

        googleMap.setOnMarkerDragListener(new GoogleMap.OnMarkerDragListener() {
            @Override
            public void onMarkerDragStart(Marker marker) {

            }

            @Override
            public void onMarkerDrag(Marker marker) {

            }

            @Override
            public void onMarkerDragEnd(Marker marker) {
                markerOptions.position(marker.getPosition());
            }
        });

        switch (action) {
            case ACTION.ADD:

                markerOptions = new MarkerOptions();
                markerOptions.draggable(true);

                getMyLocation();
                break;

            case ACTION.EDIT:
                LatLng latLng = locationInfo.getLatLng();
                googleMap.moveCamera(CameraUpdateFactory.newLatLng(latLng));

                markerOptions = new MarkerOptions();
                markerOptions.position(latLng);
                markerOptions.draggable(true);

                googleMap.addMarker(markerOptions);
                break;
        }
    }

    @SuppressLint("MissingPermission")
    private void getMyLocation() {
        googleMap.setMyLocationEnabled(true);
        LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        Criteria criteria = new Criteria();
        if(locationManager != null) {
            String provider = locationManager.getBestProvider(criteria, true);
            if (provider != null) {
                Location location = locationManager.getLastKnownLocation(provider);
                if (location != null) {
                    double latitude = location.getLatitude();
                    double longitude = location.getLongitude();

                    LatLng latLng = new LatLng(latitude, longitude);

                    markerOptions.position(latLng);

                    googleMap.addMarker(markerOptions);
                    googleMap.moveCamera(CameraUpdateFactory.newLatLng(latLng));
                }
            }
        }
    }

    private void editGeofence() {
        mapView.getMapAsync(this);
        locationInfo = sharedPrefHelper.getLocation(locationInfoId);
        if (locationInfo != null) setLocationTextFields();
    }

    private void addGeofence() {
        int radius = 150;
        final TextView radiusText = findViewById(R.id.geofence_radius_value);
        radiusText.setText(String.valueOf(radius + minRadius));

        SeekBar radiusSeekbar = findViewById(R.id.seekBar);
        radiusSeekbar.setMax(maxRadius - minRadius);
        radiusSeekbar.setProgress(radius);
        radiusSeekbar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int radius = progress + minRadius;
                if (fromUser) radiusText.setText(String.valueOf(radius));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        mapView.getMapAsync(this);
    }

    private void setLocationTextFields() {

        CheckBox enabled = findViewById(R.id.enabled);
        enabled.setChecked(locationInfo.isEnabled());

        int radius = locationInfo.getRadius();
        if (radius > maxRadius) radius = maxRadius;
        else if (radius < minRadius) radius = minRadius;
        radius-=minRadius;

        EditText geofenceName = findViewById(R.id.geofence_name_input);
        geofenceName.setText(locationInfo.getName());

        final TextView radiusText = findViewById(R.id.geofence_radius_value);
        radiusText.setText(String.valueOf(radius + minRadius));

        SeekBar radiusSeekbar = findViewById(R.id.seekBar);
        radiusSeekbar.setMax(maxRadius - minRadius);
        radiusSeekbar.setProgress(radius);
        radiusSeekbar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int radius = progress + minRadius;
                if (fromUser) radiusText.setText(String.valueOf(radius));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        triggerEnter.setChecked(locationInfo.isTriggerEnter());

        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);
        triggerExit.setChecked(locationInfo.isTriggerExit());
    }

    private void saveGeofence() {

        getDataFromTextFields();

        switch (action) {
            case ACTION.ADD:
                sharedPrefHelper.saveLocation(locationInfo);
                break;

            case ACTION.EDIT:
                sharedPrefHelper.changeLocation(locationInfo);
                break;
        }
    }

    private void getDataFromTextFields() {

        CheckBox enabled = findViewById(R.id.enabled);
        EditText geofenceName = findViewById(R.id.geofence_name_input);

        SeekBar radiusSeekbar = findViewById(R.id.seekBar);
        int radius = radiusSeekbar.getProgress();
        radius+= minRadius;
        if (radius > maxRadius) radius = maxRadius;
        else if (radius < minRadius) radius = minRadius;

        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);

        if (locationInfo == null)
            locationInfo = new LocationInfo(
                    UUID.randomUUID().toString(),
                    geofenceName.getText().toString(),
                    markerOptions.getPosition(), radius,
                    triggerEnter.isChecked(),
                    triggerExit.isChecked()
            );
        else {
            locationInfo.setEnabled(enabled.isChecked());
            locationInfo.setName(geofenceName.getText().toString().trim());
            locationInfo.setRadius(radius);
            locationInfo.setTriggerEnter(triggerEnter.isChecked());
            locationInfo.setTriggerExit(triggerExit.isChecked());
            locationInfo.setLatLng(markerOptions.getPosition());
        }
    }

    private boolean checkDataFields() {

        CheckBox enabled = findViewById(R.id.enabled);
        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);
        EditText geofenceName = findViewById(R.id.geofence_name_input);

        if (!triggerEnter.isChecked() && !triggerExit.isChecked() && enabled.isChecked()) {
            sendToast("At least one trigger should be enabled if the geofence is enabled");
            return false;
        }

        if (geofenceName.getText().toString().trim().isEmpty()) {
            sendToast("This geofence should have a name");
            return false;
        }

        List<String> webhookEventIds = locationInfo.getWebhookEventIds();
        if (webhookEventIds == null && enabled.isChecked()) {
            sendToast(getString(R.string.geofenceEditor_message_noWebhookEvents));
            return false;
        }
        if (webhookEventIds != null)
            if (webhookEventIds.size() < 1 && enabled.isChecked()) {
                sendToast(getString(R.string.geofenceEditor_message_noWebhookEvents));
                return false;
            }

        return true;
    }

    private void sendToast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void showDeleteDialog() {
        AlertDialog.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        } else {
            builder = new AlertDialog.Builder(this);
        }
        builder.setTitle("Delete location?")
                .setMessage("Are you sure you want to delete this location?")
                .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        sharedPrefHelper.removeLocation(locationInfo);
                        finish();
                    }
                })
                .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        // do nothing
                    }
                })
                .show();
    }

    public void showDiscardChangesDialog() {
        AlertDialog.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        } else {
            builder = new AlertDialog.Builder(this);
        }
        builder.setTitle("Discard changes?")
                .setMessage("Are you sure you'd like to discard the changes?")
                .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        finish();
                    }
                })
                .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        // do nothing
                    }
                })
                .show();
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
                }
            })
            .setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                }
            })
            .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.webhookeventeditoractivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        switch (item.getItemId()) {
            case android.R.id.home:
                super.onBackPressed();
                break;

            case R.id.action_delete:
                if (action == ACTION.ADD) showDiscardChangesDialog();
                else showDeleteDialog();
                break;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        // Data is saved in onStop()
        if (checkDataFields()) {
            saveGeofence();
            super.onBackPressed();
        }
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {
        mapView.getMapAsync(this);
    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {
        showNoLocationPermissionDialog();
    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {
        mapView.getMapAsync(this);
    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {
        DialogUtil.simpleAlertDialog(
                this,
                "Location access needed",
                "In order to te able to use geofences, this application needs access to your location");
    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {
        showNoLocationPermissionDialog();
}

    @Override
    public void onNoPermissionNeeded() {
        mapView.getMapAsync(this);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        Bundle mapViewBundle = outState.getBundle(MAP_VIEW_BUNDLE_KEY);
        if (mapViewBundle == null) {
            mapViewBundle = new Bundle();
            outState.putBundle(MAP_VIEW_BUNDLE_KEY, mapViewBundle);
        }

        mapView.onSaveInstanceState(mapViewBundle);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
    }

    @Override
    protected void onStart() {
        super.onStart();
        mapView.onStart();
    }

    @Override
    public void onPause() {
        mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        mapView.onStop();
    }

    @Override
    protected void onDestroy() {
        mapView.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        mapView.onLowMemory();
    }
}