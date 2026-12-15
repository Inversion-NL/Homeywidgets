package nl.inversion.homeytools.Geofence;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.gms.common.api.Status;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.Circle;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.libraries.places.api.Places;
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.net.PlacesClient;
import com.google.android.libraries.places.widget.PlaceAutocomplete;
import com.google.android.libraries.places.widget.PlaceAutocompleteActivity;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.UI.DialogUtil;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.containers.LocationInfo;
import timber.log.Timber;

public class GeofenceEditor extends AppCompatActivity
        implements OnMapReadyCallback {

    private LocationInfo locationInfo;
    private int action;

    private static final String MAP_VIEW_BUNDLE_KEY = "MapViewBundleKey";
    private static final String ENABLE_AFTER_PERMISSION_KEY = "EnableAfterPermission";
    private boolean enableGeofencingAfterPermission;
    private MapView mapView;
    private GoogleMap googleMap;
    private Marker mMarker;
    private Circle radiusCircle;
    private final ActivityResultLauncher<Intent> autocompleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onAutocompleteResult);

    private final int maxRadius = 500;
    private final int minRadius = 100;
    private static final float GEOFENCE_MAP_ZOOM = 15f;
    private String locationInfoId;
    private GeoUtil geoUtil;
    private PlacesClient placesClient;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
        int COPY = 2;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_editor);
        WindowInsetsUtil.applySystemBarInsets(this);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.geofenceListActivity_title);
        }

        geoUtil = new GeoUtil(this);
        PermissionUtil permissionUtil = new PermissionUtil(this, this);
        enableGeofencingAfterPermission = savedInstanceState == null
                ? !permissionUtil.canAccessAllGeofenceLocations()
                : savedInstanceState.getBoolean(ENABLE_AFTER_PERMISSION_KEY);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (checkDataFields()) {
                    saveGeofence();
                    enableGeofencingIfReady(permissionUtil);
                    geoUtil.startGeofences();
                    finish();
                }
            }
        });

        Bundle mapViewBundle = savedInstanceState != null
                ? savedInstanceState.getBundle(MAP_VIEW_BUNDLE_KEY)
                : null;

        mapView = findViewById(R.id.mapView);
        mapView.onCreate(mapViewBundle);

        if (!Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(getApplicationContext(), getString(R.string.googleapikey), Locale.getDefault());
        }
        placesClient = Places.createClient(this);

        AppCompatImageView search = findViewById(R.id.search);
        search.setOnClickListener(view -> {

            Intent intent = new PlaceAutocomplete.IntentBuilder()
                    //noinspection HardCodedStringLiteral
                    .setTypesFilter(Collections.singletonList("geocode"))
                    .build(this);
            autocompleteLauncher.launch(intent);
        });

        if (savedInstanceState != null) {
        }

        Bundle extras = getIntent().getExtras();
        if (extras != null) {
            //noinspection HardCodedStringLiteral
            action = extras.getInt("action", ACTION.ADD);
            locationInfoId = extras.getString("locationInfoId");

            switch (action) {

                case ACTION.COPY:
                case ACTION.EDIT:
                    editGeofence();
                    break;

                case ACTION.ADD:
                    setTitle(R.string.geofenceEditor_title_addLocation);
                    addGeofence();
                    break;
                default:
            }
        }

        if (permissionUtil.canAccessAllGeofenceLocations()) {
            if (enableGeofencingIfReady(permissionUtil)) geoUtil.startGeofences();
            mapView.getMapAsync(this);
        } else {
            permissionUtil.requestGeofencePermissions(granted -> {
                if (granted && enableGeofencingIfReady(permissionUtil)) geoUtil.startGeofences();
                if (permissionUtil.canAccessLocation()) mapView.getMapAsync(this);
                else finish();
            });
        }
    }

    private boolean enableGeofencingIfReady(PermissionUtil permissionUtil) {
        if (!enableGeofencingAfterPermission || !permissionUtil.canAccessAllGeofenceLocations()
                || geoUtil.getEnabledGeofences().isEmpty()) return false;

        geoUtil.setGeofenceEnabled(true);
        enableGeofencingAfterPermission = false;
        return true;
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

        googleMap.setOnMapLongClickListener(center -> placeMarker(center, false));

        googleMap.setOnMarkerDragListener(new GoogleMap.OnMarkerDragListener() {
            @Override
            public void onMarkerDragStart(@NonNull Marker marker) {}

            @Override
            public void onMarkerDrag(@NonNull Marker marker) {
                if (radiusCircle != null) radiusCircle.setCenter(marker.getPosition());
            }

            @Override
            public void onMarkerDragEnd(@NonNull Marker marker) {
                mMarker = marker;
                if (radiusCircle != null) radiusCircle.setCenter(marker.getPosition());
            }
        });

        switch (action) {
            case ACTION.ADD:
                getMyLocation();
                break;

            case ACTION.COPY:
            case ACTION.EDIT:
                if (locationInfo != null && locationInfo.getLatLng() != null) {
                    LatLng center = locationInfo.getLatLng();
                    placeMarker(center, true);
                    googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(center, GEOFENCE_MAP_ZOOM));
                }
                break;
        }
    }

    /** Places the editor marker and keeps a single radius overlay on its center. */
    private void placeMarker(LatLng center, boolean draggable) {
        if (mMarker != null) mMarker.remove();
        mMarker = googleMap.addMarker(new MarkerOptions().position(center).draggable(draggable));
        if (mMarker == null) return;

        int radius = selectedRadius();
        if (radiusCircle == null) {
            int color = MaterialColors.getColor(mapView, androidx.appcompat.R.attr.colorPrimary);
            radiusCircle = googleMap.addCircle(new CircleOptions()
                    .center(center)
                    .radius(radius)
                    .strokeColor(color)
                    .strokeWidth(2f * getResources().getDisplayMetrics().density)
                    .fillColor(ColorUtils.setAlphaComponent(color, 51)));
        } else {
            radiusCircle.setCenter(center);
            radiusCircle.setRadius(radius);
        }
    }

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("MissingPermission")
    private void getMyLocation() {
        googleMap.setMyLocationEnabled(true);
        LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager != null) {
            Location location = getMostAccurateLastKnownLocation(locationManager);
            if (location != null) {
                LatLng center = new LatLng(location.getLatitude(), location.getLongitude());
                placeMarker(center, false);
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(center, GEOFENCE_MAP_ZOOM));
            }
        }
    }

    // Returns the most accurate last known location from all enabled providers, or null
    @Nullable
    @SuppressLint("MissingPermission")
    private Location getMostAccurateLastKnownLocation(LocationManager locationManager) {
        return locationManager.getProviders(true).stream()
                .map(locationManager::getLastKnownLocation)
                .filter(Objects::nonNull)
                .min(Comparator.comparingDouble(Location::getAccuracy))
                .orElse(null);
    }

    private void editGeofence() {
        locationInfo = geoUtil.getLocation(locationInfoId);
        if (locationInfo != null) {
            setLocationTextFields();
        }
    }

    private void addGeofence() {
        configureRadius(250);
        SwitchCompat enabled = findViewById(R.id.enabled);
        enabled.setChecked(true);
    }

    private void setLocationTextFields() {
        SwitchCompat enabled = findViewById(R.id.enabled);
        enabled.setChecked(locationInfo.isEnabled());

        EditText geofenceName = findViewById(R.id.geofence_name_input);
        geofenceName.setText(locationInfo.getName());
        configureRadius(locationInfo.getRadius());
    }

    /** Updates the label and map overlay for touch, accessibility and restored slider progress. */
    private void configureRadius(int radius) {
        SeekBar seekBar = findViewById(R.id.seekBar);
        TextView radiusText = findViewById(R.id.geofence_radius_value);
        seekBar.setMax(maxRadius - minRadius);
        seekBar.setProgress(Math.max(minRadius, Math.min(maxRadius, radius)) - minRadius);
        radiusText.setText(getString(R.string.geofenceEditor_radiusValue, selectedRadius()));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int radiusMetres = progress + minRadius;
                radiusText.setText(getString(R.string.geofenceEditor_radiusValue, radiusMetres));
                if (radiusCircle != null) radiusCircle.setRadius(radiusMetres);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private int selectedRadius() {
        SeekBar seekBar = findViewById(R.id.seekBar);
        return Math.max(minRadius, Math.min(maxRadius, seekBar.getProgress() + minRadius));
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

        SwitchCompat enabled = findViewById(R.id.enabled);
        EditText geofenceName = findViewById(R.id.geofence_name_input);
        int radius = selectedRadius();


        if (mMarker != null ) {
            if (locationInfo == null) {
                locationInfo = new LocationInfo(
                        UUID.randomUUID().toString(),
                        geofenceName.getText().toString(),
                        mMarker.getPosition(), radius
                );
                locationInfo.setEnabled(enabled.isChecked());
            } else {
                locationInfo.setEnabled(enabled.isChecked());
                locationInfo.setName(geofenceName.getText().toString().trim());
                locationInfo.setRadius(radius);
                locationInfo.setLatLng(mMarker.getPosition());
            }
        }

    }

    /** Validates local metadata before it can enter the REST catalog. */
    private boolean checkDataFields() {
        getDataFromTextFields();
        EditText input = findViewById(R.id.geofence_name_input);
        String name = input.getText().toString().trim();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 100
                || name.codePoints().anyMatch(Character::isISOControl)) {
            sendToast(getString(R.string.geofence_rest_invalid_name));
            return false;
        }
        return locationInfo != null;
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

    // Result of the Google Places autocomplete. The widget returns a prediction only,
    // so the place location is fetched with the PlacesClient.
    private void onAutocompleteResult(ActivityResult result) {
        Intent data = result.getData();
        if (data == null) return;

        if (result.getResultCode() == RESULT_OK) {
            AutocompletePrediction prediction = PlaceAutocomplete.getPredictionFromIntent(data);
            if (prediction == null) return;

            List<Place.Field> fields = Arrays.asList(Place.Field.ID, Place.Field.DISPLAY_NAME, Place.Field.LOCATION);
            placesClient.fetchPlace(FetchPlaceRequest.newInstance(prediction.getPlaceId(), fields))
                    .addOnSuccessListener(response -> {
                        LatLng latLng = response.getPlace().getLocation();
                        if (latLng == null) return;

                        placeMarker(latLng, false);
                        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, GEOFENCE_MAP_ZOOM));
                    })
                    .addOnFailureListener(e -> Timber.w(e, "Could not fetch place details"));
        } else if (result.getResultCode() == PlaceAutocompleteActivity.RESULT_ERROR) {
            Status status = PlaceAutocomplete.getResultStatusFromIntent(data);
            if (status != null) Timber.i(status.getStatusMessage());
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.eventeditoractivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            if (checkDataFields()) {
                getOnBackPressedDispatcher().onBackPressed();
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
    public void onSaveInstanceState(@NonNull Bundle outState) {
        Bundle existingBundle = outState.getBundle(MAP_VIEW_BUNDLE_KEY);
        Bundle mapViewBundle = existingBundle != null ? existingBundle : new Bundle();
        outState.putBundle(MAP_VIEW_BUNDLE_KEY, mapViewBundle);
        outState.putBoolean(ENABLE_AFTER_PERMISSION_KEY, enableGeofencingAfterPermission);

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