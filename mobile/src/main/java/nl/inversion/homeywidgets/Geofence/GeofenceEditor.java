package nl.inversion.homeywidgets.Geofence;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatImageView;

import com.google.android.gms.common.api.Status;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.libraries.places.api.Places;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.model.TypeFilter;
import com.google.android.libraries.places.widget.Autocomplete;
import com.google.android.libraries.places.widget.AutocompleteActivity;
import com.google.android.libraries.places.widget.model.AutocompleteActivityMode;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.UI.WebhookEventsPicker;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.containers.LocationInfo;
import timber.log.Timber;

public class GeofenceEditor extends AppCompatActivity
        implements OnMapReadyCallback {

    private LocationInfo locationInfo;
    private int action;

    @SuppressWarnings("HardCodedStringLiteral")
    private static final String MAP_VIEW_BUNDLE_KEY = "MapViewBundleKey";
    private MapView mapView;
    private GoogleMap googleMap;
    private Marker mMarker;
    private final int AUTOCOMPLETE_REQUEST_CODE = 1;

    private final int maxRadius = 500;
    private final int minRadius = 100;
    private String locationInfoId;
    private GeoUtil geoUtil;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
        int COPY = 2;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_editor);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        geoUtil = new GeoUtil(this);

        Bundle mapViewBundle = null;
        if (savedInstanceState != null) {
            mapViewBundle = savedInstanceState.getBundle(MAP_VIEW_BUNDLE_KEY);
        }

        mapView = findViewById(R.id.mapView);
        mapView.onCreate(mapViewBundle);

        if (!Places.isInitialized()) {
            Places.initialize(getApplicationContext(), getString(R.string.googleapikey), Locale.getDefault());
        }

        Button selectWebhooks = findViewById(R.id.selectWebhooks);
        selectWebhooks.setOnClickListener(v -> {
            getDataFromTextFields();
            showWebhookPickerDialog();
        });

        AppCompatImageView search = findViewById(R.id.search);
        search.setOnClickListener(view -> {

            // Set the fields to specify which types of place data to
            // return after the user has made a selection.
            List<Place.Field> fields = Arrays.asList(Place.Field.ID, Place.Field.NAME, Place.Field.LAT_LNG);

            Intent intent = new Autocomplete.IntentBuilder(
                    AutocompleteActivityMode.OVERLAY, fields)
                    .setTypeFilter(TypeFilter.GEOCODE)
                    .build(this);
            startActivityForResult(intent, AUTOCOMPLETE_REQUEST_CODE);
        });

        if (savedInstanceState == null) {
            Bundle extras = getIntent().getExtras();
            if (extras != null) {
                //noinspection HardCodedStringLiteral
                action = extras.getInt("action", ACTION.ADD);
                //noinspection HardCodedStringLiteral
                String locationInfoId = extras.getString("locationInfoId");

                switch (action) {

                    case ACTION.COPY:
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
    }

    private void showWebhookPickerDialog() {

        List<String> selectedWebhooksIds;
        List<WebhookEvent> webhookEvents = new WebhookUtil(this).getWebhookEvents();

        selectedWebhooksIds = locationInfo.getWebhookEventIds();

        WebhookEventsPicker picker = new WebhookEventsPicker(this, webhookEvents, selectedWebhooksIds);
        picker.setOnDismissListener(selectedWebhookEventIds -> locationInfo.setWebhookEventIds(selectedWebhookEventIds));
        getDataFromTextFields();
        picker.show();
    }

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("MissingPermission")
    @Override
    public void onMapReady(@NonNull GoogleMap mGoogleMap) {

        this.googleMap = mGoogleMap;
        googleMap.setMyLocationEnabled(true);

        UiSettings uiSettings = googleMap.getUiSettings();
        uiSettings.setCompassEnabled(true);
        uiSettings.setAllGesturesEnabled(true);
        uiSettings.setMyLocationButtonEnabled(true);
        uiSettings.setZoomControlsEnabled(true);

        googleMap.setOnMapLongClickListener(latLng -> {
            MarkerOptions markerOptions = new MarkerOptions();
            markerOptions.position(latLng);
            if (mMarker != null) mMarker.remove();
            mMarker = googleMap.addMarker(markerOptions);
        });

        googleMap.setOnMarkerDragListener(new GoogleMap.OnMarkerDragListener() {
            @Override
            public void onMarkerDragStart(@NonNull Marker marker) {}

            @Override
            public void onMarkerDrag(@NonNull Marker marker) {}

            @Override
            public void onMarkerDragEnd(@NonNull Marker marker) {
                mMarker = marker;
            }
        });

        switch (action) {
            case ACTION.ADD:
                getMyLocation();
                break;

            case ACTION.EDIT:
                LatLng latLng = locationInfo.getLatLng();
                googleMap.moveCamera(CameraUpdateFactory.newLatLng(latLng));

                MarkerOptions markerOptions = new MarkerOptions();
                markerOptions.position(latLng);
                markerOptions.draggable(true);

                mMarker = googleMap.addMarker(markerOptions);
                break;
        }
    }

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("MissingPermission")
    private void getMyLocation() {
        googleMap.setMyLocationEnabled(true);
        LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        Criteria criteria = new Criteria();
        if (locationManager != null) {
            String provider = locationManager.getBestProvider(criteria, true);
            if (provider != null) {
                Location location = locationManager.getLastKnownLocation(provider);
                if (location != null) {
                    double latitude = location.getLatitude();
                    double longitude = location.getLongitude();

                    LatLng latLng = new LatLng(latitude, longitude);

                    MarkerOptions markerOptions = new MarkerOptions();
                    markerOptions.position(latLng);

                    mMarker = googleMap.addMarker(markerOptions);
                    googleMap.moveCamera(CameraUpdateFactory.newLatLng(latLng));
                }
            }
        }
    }

    private void editGeofence() {
        mapView.getMapAsync(this);
        locationInfo = geoUtil.getLocation(locationInfoId);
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
                if (locationInfo != null) geoUtil.saveLocation(locationInfo);
                break;

            case ACTION.EDIT:
                if (locationInfo != null) geoUtil.changeLocation(locationInfo);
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

        if (mMarker != null ) {
            if (locationInfo == null)
                locationInfo = new LocationInfo(
                        UUID.randomUUID().toString(),
                        geofenceName.getText().toString(),
                        mMarker.getPosition(), radius,
                        triggerEnter.isChecked(),
                        triggerExit.isChecked()
                );
            else {
                locationInfo.setEnabled(enabled.isChecked());
                locationInfo.setName(geofenceName.getText().toString().trim());
                locationInfo.setRadius(radius);
                locationInfo.setTriggerEnter(triggerEnter.isChecked());
                locationInfo.setTriggerExit(triggerExit.isChecked());
                locationInfo.setLatLng(mMarker.getPosition());
            }
        }

    }

    private boolean checkDataFields() {

        getDataFromTextFields();

        CheckBox enabled = findViewById(R.id.enabled);
        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);
        EditText geofenceName = findViewById(R.id.geofence_name_input);

        if (!triggerEnter.isChecked() && !triggerExit.isChecked() && enabled.isChecked()) {
            sendToast(getString(R.string.geofenceEditor_message_geofence_noTrigger));
            return false;
        }

        if (geofenceName.getText().toString().trim().isEmpty()) {
            sendToast(getString(R.string.geofenceEditor_message_geofence_noName));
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

        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.geofenceEditor_dialog_deleteLocation_title),
                getString(R.string.geofenceEditor_dialog_deleteLocation_message),
                (dialog, which) -> {
                    geoUtil.removeLocation(locationInfo);
                    finish();
                },
                (dialog, which) -> {
                    // do nothing
                });
    }

    public void showDiscardChangesDialog() {

        DialogUtil.simpleAlertWithOkAndCancelDialog(
            this,
            getString(R.string.geofenceEditor_dialog_discard_title),
            getString(R.string.geofenceEditor_dialog_discard_message),
                (dialog, which) -> finish(),
                (dialog, which) -> {
                    // do nothing
                }
        );
    }

    private void showNoLocationPermissionDialog() {

        DialogUtil.simpleAlertWithOkAndCancelDialog(
            this,
            getString(R.string.permission_location_dialog_title),
            getString(R.string.permission_location_dialog_message),
                (dialog, which) -> {
                    @SuppressWarnings("HardCodedStringLiteral") Intent myAppSettings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                    myAppSettings.addCategory(Intent.CATEGORY_DEFAULT);
                    myAppSettings.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(myAppSettings);
                }, (dialog, which) -> {
                    // Do nothing
                });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {

        if (data == null) return;

        // Result of the Google Geo auto complete
        if (requestCode == AUTOCOMPLETE_REQUEST_CODE) {
            if (resultCode == RESULT_OK) {
                Place place = Autocomplete.getPlaceFromIntent(data);
                if (place.getLatLng() == null) return;

                MarkerOptions markerOptions = new MarkerOptions();
                markerOptions.position(place.getLatLng());
                if (mMarker != null) mMarker.remove();
                mMarker = googleMap.addMarker(markerOptions);
                googleMap.moveCamera(CameraUpdateFactory.newLatLng(place.getLatLng()));


            } else if (resultCode == AutocompleteActivity.RESULT_ERROR) {
                // TODO: Handle the error.
                Status status = Autocomplete.getStatusFromIntent(data);
                Timber.i(status.getStatusMessage());
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.webhookeventeditoractivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            if (checkDataFields()) {
                onBackPressed();
                return false;
            } else return true;
        } else if (itemId == R.id.action_delete) {
            if (action == ACTION.ADD) showDiscardChangesDialog();
            else showDeleteDialog();
            return false;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        if (checkDataFields()) {
            saveGeofence();
            super.onBackPressed();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        Bundle mapViewBundle = outState.getBundle(MAP_VIEW_BUNDLE_KEY);
        if (mapViewBundle == null) {
            mapViewBundle = new Bundle();
            outState.putBundle(MAP_VIEW_BUNDLE_KEY, mapViewBundle);
        }

        mapView.onSaveInstanceState(mapViewBundle);

        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        mapView.onResume();
        super.onResume();
    }

    @Override
    protected void onStart() {
        mapView.onStart();
        super.onStart();
    }

    @Override
    public void onPause() {
        mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        mapView.onStop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        mapView.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onLowMemory() {
        mapView.onLowMemory();
        super.onLowMemory();
    }
}