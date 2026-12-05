package nl.inversion.homeytools.Geofence;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.CheckBox;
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
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.net.PlacesClient;
import com.google.android.libraries.places.widget.PlaceAutocomplete;
import com.google.android.libraries.places.widget.PlaceAutocompleteActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.UI.DialogUtil;
import nl.inversion.homeytools.UI.WebhookEventsPicker;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.containers.LocationInfo;
import timber.log.Timber;

public class GeofenceEditor extends AppCompatActivity
        implements OnMapReadyCallback {

    private LocationInfo locationInfo;
    private int action;

    private static final String MAP_VIEW_BUNDLE_KEY = "MapViewBundleKey";
    private static final String ENTER_WEBHOOK_IDS_KEY = "EnterWebhookIds";
    private static final String EXIT_WEBHOOK_IDS_KEY = "ExitWebhookIds";
    private static final String ENABLE_AFTER_PERMISSION_KEY = "EnableAfterPermission";
    private boolean enableGeofencingAfterPermission;
    private ArrayList<String> restoredEnterWebhookIds;
    private ArrayList<String> restoredExitWebhookIds;
    private MapView mapView;
    private GoogleMap googleMap;
    private Marker mMarker;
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

        Button selectEnterWebhooks = findViewById(R.id.selectEnterWebhooks);
        selectEnterWebhooks.setOnClickListener(v -> {
            getDataFromTextFields();
            showWebhookPickerDialog(true);
        });

        Button selectExitWebhooks = findViewById(R.id.selectExitWebhooks);
        selectExitWebhooks.setOnClickListener(v -> {
            getDataFromTextFields();
            showWebhookPickerDialog(false);
        });

        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);
        triggerEnter.setOnCheckedChangeListener((buttonView, isChecked) ->
                selectEnterWebhooks.setEnabled(isChecked));
        triggerExit.setOnCheckedChangeListener((buttonView, isChecked) ->
                selectExitWebhooks.setEnabled(isChecked));
        selectEnterWebhooks.setEnabled(triggerEnter.isChecked());
        selectExitWebhooks.setEnabled(triggerExit.isChecked());

        AppCompatImageView search = findViewById(R.id.search);
        search.setOnClickListener(view -> {

            Intent intent = new PlaceAutocomplete.IntentBuilder()
                    //noinspection HardCodedStringLiteral
                    .setTypesFilter(Collections.singletonList("geocode"))
                    .build(this);
            autocompleteLauncher.launch(intent);
        });

        if (savedInstanceState != null) {
            restoredEnterWebhookIds = savedInstanceState.getStringArrayList(ENTER_WEBHOOK_IDS_KEY);
            restoredExitWebhookIds = savedInstanceState.getStringArrayList(EXIT_WEBHOOK_IDS_KEY);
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

    private void showWebhookPickerDialog(boolean entering) {
        List<WebhookEvent> webhookEvents = new WebhookUtil(this).getWebhookEvents();
        List<String> selectedWebhookIds = entering
                ? locationInfo.getWebhookEventEnterIds()
                : locationInfo.getWebhookEventExitIds();
        int titleResource = entering
                ? R.string.geofenceEditor_enterWebhookPicker_title
                : R.string.geofenceEditor_exitWebhookPicker_title;

        WebhookEventsPicker picker = new WebhookEventsPicker(
                this, webhookEvents, selectedWebhookIds, titleResource);
        picker.setOnDismissListener(ids -> {
            if (entering) locationInfo.setWebhookEventEnterIds(ids);
            else locationInfo.setWebhookEventExitIds(ids);
            updateWebhookSelectionSummaries();
        });
        picker.show();
    }

    private void updateWebhookSelectionSummaries() {
        if (locationInfo == null) return;

        WebhookUtil webhookUtil = new WebhookUtil(this);
        List<WebhookEvent> webhookEvents = webhookUtil.getWebhookEvents();
        setWebhookSelectionSummary(
                R.id.enterWebhookSelectionSummary,
                locationInfo.getWebhookEventEnterIds(),
                webhookEvents);
        setWebhookSelectionSummary(
                R.id.exitWebhookSelectionSummary,
                locationInfo.getWebhookEventExitIds(),
                webhookEvents);
    }

    private void setWebhookSelectionSummary(
            int viewId,
            List<String> selectedIds,
            List<WebhookEvent> webhookEvents
    ) {
        TextView summary = findViewById(viewId);
        if (selectedIds.isEmpty()) {
            summary.setText(null);
        } else if (selectedIds.size() > 1) {
            summary.setText(R.string.geofenceEditor_multipleWebhooks);
        } else {
            String selectedId = selectedIds.get(0);
            String selectedName = null;
            for (WebhookEvent webhookEvent : webhookEvents) {
                if (webhookEvent.getId().equals(selectedId)) {
                    selectedName = webhookEvent.getName();
                    break;
                }
            }
            summary.setText(selectedName);
        }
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
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, GEOFENCE_MAP_ZOOM));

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
        if (locationManager != null) {
            Location location = getMostAccurateLastKnownLocation(locationManager);
            if (location != null) {
                LatLng latLng = new LatLng(location.getLatitude(), location.getLongitude());

                MarkerOptions markerOptions = new MarkerOptions();
                markerOptions.position(latLng);

                mMarker = googleMap.addMarker(markerOptions);
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, GEOFENCE_MAP_ZOOM));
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
            applyRestoredWebhookSelections();
            setLocationTextFields();
        }
    }

    /**
     * Method to add a new geofence
     */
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

        // Default set enabled
        CheckBox enabled = findViewById(R.id.enabled);
        enabled.setChecked(true);

    }

    private void setLocationTextFields() {

        CheckBox enabled = findViewById(R.id.enabled);
        enabled.setChecked(locationInfo.isEnabled());

        int clampedRadius = Math.max(minRadius, Math.min(maxRadius, locationInfo.getRadius()));

        EditText geofenceName = findViewById(R.id.geofence_name_input);
        geofenceName.setText(locationInfo.getName());

        final TextView radiusText = findViewById(R.id.geofence_radius_value);
        radiusText.setText(String.valueOf(clampedRadius));

        SeekBar radiusSeekbar = findViewById(R.id.seekBar);
        radiusSeekbar.setMax(maxRadius - minRadius);
        radiusSeekbar.setProgress(clampedRadius - minRadius);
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

        updateWebhookSelectionSummaries();
    }

    private void applyRestoredWebhookSelections() {
        if (locationInfo == null) return;

        if (restoredEnterWebhookIds != null) {
            locationInfo.setWebhookEventEnterIds(restoredEnterWebhookIds);
            restoredEnterWebhookIds = null;
        }
        if (restoredExitWebhookIds != null) {
            locationInfo.setWebhookEventExitIds(restoredExitWebhookIds);
            restoredExitWebhookIds = null;
        }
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
        int radius = Math.max(minRadius, Math.min(maxRadius, radiusSeekbar.getProgress() + minRadius));

        CheckBox triggerEnter = findViewById(R.id.geofence_triggerEnter_checkbox);
        CheckBox triggerExit = findViewById(R.id.geofence_triggerExit_checkbox);

        if (mMarker != null ) {
            if (locationInfo == null) {
                locationInfo = new LocationInfo(
                        UUID.randomUUID().toString(),
                        geofenceName.getText().toString(),
                        mMarker.getPosition(), radius,
                        triggerEnter.isChecked(),
                        triggerExit.isChecked()
                );
                locationInfo.setEnabled(enabled.isChecked());
                applyRestoredWebhookSelections();
            } else {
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

        if (enabled.isChecked()) {
            boolean missingEnterWebhook = triggerEnter.isChecked()
                    && locationInfo.getWebhookEventEnterIds().isEmpty();
            boolean missingExitWebhook = triggerExit.isChecked()
                    && locationInfo.getWebhookEventExitIds().isEmpty();
            if (missingEnterWebhook || missingExitWebhook) {
                sendToast(getString(R.string.geofenceEditor_message_noWebhookEvents));
                return false;
            }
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

                        MarkerOptions markerOptions = new MarkerOptions();
                        markerOptions.position(latLng);
                        if (mMarker != null) mMarker.remove();
                        mMarker = googleMap.addMarker(markerOptions);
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
        getMenuInflater().inflate(R.menu.webhookeventeditoractivity_menu_toolbar, menu);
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

        if (locationInfo != null) {
            outState.putStringArrayList(
                    ENTER_WEBHOOK_IDS_KEY,
                    new ArrayList<>(locationInfo.getWebhookEventEnterIds()));
            outState.putStringArrayList(
                    EXIT_WEBHOOK_IDS_KEY,
                    new ArrayList<>(locationInfo.getWebhookEventExitIds()));
        }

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