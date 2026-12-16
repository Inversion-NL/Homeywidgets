package nl.inversion.homeytools.Geofence;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.location.Location;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.view.ViewCompat;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.color.MaterialColors;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import nl.inversion.homeytools.HomeyIntegration.GeofenceRestIntegration;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.UI.DialogUtil;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.containers.LocationInfo;

public class GeofenceListActivity extends AppCompatActivity {
    private static final int PLAY_SERVICES_RESOLUTION_REQUEST = 12;
    private static final double EARTH_RADIUS_METRES = 6_371_009;
    private static final String MAP_STATE = "geofence_map_state";

    private List<LocationInfo> locations;
    private GeofenceLocationAdapter adapter;
    private GeoUtil geoUtil;
    private PermissionUtil permissionUtil;
    private SharedPrefHelper sharedPrefHelper;
    private boolean googleApiAvailable;
    private boolean bindingSwitch;
    private int presenceRequest;
    private boolean overviewResumed;
    private CancellationTokenSource overviewLocationRequest;
    private boolean overviewLocationSearching;
    private final Map<String, String> presenceSnapshot = new HashMap<>();
    private View header;
    private SwitchCompat monitoringSwitch;
    private MapView mapView;
    private GoogleMap map;
    private LatLngBounds mapBounds;

    private final ActivityResultLauncher<Intent> geofenceEditorLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                reloadLocations();
                reconcileMonitoring();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_geofence_list);
        WindowInsetsUtil.applySystemBarInsets(this);
        geoUtil = new GeoUtil(this);
        permissionUtil = new PermissionUtil(this, this);
        sharedPrefHelper = new SharedPrefHelper(this);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        GoogleApiAvailability googleApi = GoogleApiAvailability.getInstance();
        int result = googleApi.isGooglePlayServicesAvailable(this);
        googleApiAvailable = result == ConnectionResult.SUCCESS;
        if (!googleApiAvailable) {
            android.app.Dialog dialog =
                    googleApi.getErrorDialog(this, result, PLAY_SERVICES_RESOLUTION_REQUEST);
            if (dialog != null) dialog.show();
        }

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.geofenceListActivity_title);
        }

        ListView list = findViewById(R.id.geofenceListView);
        header = getLayoutInflater().inflate(R.layout.geofence_list_header, list, false);
        list.addHeaderView(header, null, false);
        adapter = new GeofenceLocationAdapter(this);
        list.setAdapter(adapter);

        monitoringSwitch = header.findViewById(R.id.geofenceMonitoringSwitch);
        monitoringSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!bindingSwitch) changeMonitoring(checked);
        });
        View fab = findViewById(R.id.geofenceFab);
        fab.setEnabled(googleApiAvailable);
        fab.setOnClickListener(v -> startGeofenceEditor(null, GeofenceEditor.ACTION.ADD));

        View mapHeader = header.findViewById(R.id.mapOverviewHeader);
        mapHeader.setOnClickListener(v -> {
            sharedPrefHelper.setGeofenceMapOverviewExpanded(!sharedPrefHelper.isGeofenceMapOverviewExpanded());
            updateMapOverview();
        });
        if (googleApiAvailable) {
            mapView = header.findViewById(R.id.geofenceMap);
            mapView.setClipToOutline(true);
            mapView.onCreate(savedInstanceState == null ? null : savedInstanceState.getBundle(MAP_STATE));
            mapView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) fitMap();
            });
            mapView.getMapAsync(googleMap -> {
                if (isDestroyed()) return;
                map = googleMap;
                map.getUiSettings().setMapToolbarEnabled(false);
                // Lite mode uses JSON styling for its dark basemap.
                int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                if (nightMode == Configuration.UI_MODE_NIGHT_YES) {
                    map.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.geofence_map_dark));
                }
                renderMap();
            });
            if (permissionUtil.canAccessAllGeofenceLocations()) geoUtil.startGeofences();
        }
        reloadLocations();
        GeofenceRestIntegration.observeDelivery(this, this, this::refreshPresence);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mapView != null) mapView.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) {
            mapView.onResume();
            mapView.post(this::fitMap);
        }
        overviewResumed = true;
        refreshPresence();
    }

    @Override
    protected void onPause() {
        overviewResumed = false;
        presenceRequest++;
        clearOverviewLocation();
        if (mapView != null) mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (mapView != null) mapView.onStop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (mapView != null) mapView.onDestroy();
        adapter.close();
        super.onDestroy();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapView != null) mapView.onLowMemory();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mapView != null) {
            Bundle mapState = new Bundle();
            mapView.onSaveInstanceState(mapState);
            outState.putBundle(MAP_STATE, mapState);
        }
    }

    private void reloadLocations() {
        locations = geoUtil.getLocations();
        adapter.setLocations(locations);
        header.findViewById(R.id.noGeofencesText).setVisibility(locations.isEmpty() ? View.VISIBLE : View.GONE);
        updateMonitoringCard();
        updateMapOverview();
        renderMap();
        refreshPresence();
    }

    private void updateMonitoringCard() {
        boolean enabled = geoUtil.isGeofenceEnabled();
        bindingSwitch = true;
        monitoringSwitch.setChecked(enabled);
        monitoringSwitch.setEnabled(googleApiAvailable);
        bindingSwitch = false;

        int active = enabled ? enabledCount() : 0;
        TextView count = header.findViewById(R.id.geofenceActiveCount);
        count.setText(getResources().getQuantityString(R.plurals.geofenceList_activeCount, active, active));
    }

    private int enabledCount() {
        int count = 0;
        for (LocationInfo location : locations) {
            if (location.isEnabled()) count++;
        }
        return count;
    }

    /** Reuses the existing geofence permission and registration flow for the card switch. */
    private void changeMonitoring(boolean enabled) {
        if (!enabled) {
            geoUtil.setGeofenceEnabled(false);
            geoUtil.RemoveGeofences();
        } else if (enabledCount() == 0) {
            Toast.makeText(this, locations.isEmpty() ? R.string.geofenceList_message_addGeofencesFirst
                    : R.string.geofenceList_message_enableGeofencesFirst, Toast.LENGTH_SHORT).show();
        } else if (!permissionUtil.canAccessAllGeofenceLocations()) {
            updateMonitoringCard();
            permissionUtil.requestGeofencePermissions(granted -> {
                if (granted && !isFinishing() && !isDestroyed() && enabledCount() > 0) changeMonitoring(true);
            });
            return;
        } else {
            geoUtil.setGeofenceEnabled(true);
            geoUtil.startGeofences();
        }
        updateMonitoringCard();
        if (!enabled) clearOverviewLocation();
        refreshPresence();
    }

    /** Saves the row toggle and refreshes the badges for the new monitoring registration. */
    void setGeofenceEnabled(LocationInfo location, boolean enabled) {
        if (location.isEnabled() == enabled) return;
        location.setEnabled(enabled);
        geoUtil.saveLocations(locations);
        // Re-registration can invalidate observations for every fence. Allow a new one-shot fix.
        clearOverviewLocation();
        reconcileMonitoring();
        reloadLocations();
    }

    private void reconcileMonitoring() {
        if (!geoUtil.isGeofenceEnabled()) return;
        if (enabledCount() == 0) changeMonitoring(false);
        else if (googleApiAvailable) geoUtil.startGeofences();
    }

    /** Fills missing badges from monitoring or a one-shot location estimate. */
    private void refreshPresence() {
        int request = ++presenceRequest;
        if (!canEstimatePresence()) {
            clearOverviewLocation();
            return;
        }
        GeofenceRestIntegration.readPresence(this, presence -> {
            if (request != presenceRequest || !overviewResumed || isDestroyed()) return;
            if (!canEstimatePresence()) {
                clearOverviewLocation();
                return;
            }
            fillPresenceSnapshot(presence);
            for (LocationInfo fence : locations) {
                if (fence.isEnabled() && !presenceSnapshot.containsKey(fence.getId())) {
                    requestOverviewLocation();
                    break;
                }
            }
        });
    }

    private boolean canEstimatePresence() {
        return overviewResumed && googleApiAvailable && geoUtil.isGeofenceEnabled()
                && enabledCount() > 0 && permissionUtil.canAccessAllGeofenceLocations();
    }

    /** Requests one fix for missing badges until the screen pauses or the monitoring selection changes. */
    @SuppressLint("MissingPermission")
    private void requestOverviewLocation() {
        if (overviewLocationRequest != null || !canEstimatePresence()) return;
        CancellationTokenSource request = new CancellationTokenSource();
        overviewLocationRequest = request;
        CurrentLocationRequest options = new CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setDurationMillis(10_000)
                .setMaxUpdateAgeMillis(10_000)
                .build();
        try {
            overviewLocationSearching = true;
            showPresenceSnapshot();
            LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(options, request.getToken())
                    .addOnCompleteListener(this, task -> {
                        if (overviewLocationRequest != request) return;
                        overviewLocationSearching = false;
                        if (!canEstimatePresence()) {
                            clearOverviewLocation();
                            return;
                        }
                        fillPresenceSnapshot(task.isSuccessful()
                                ? estimatePresence(task.getResult()) : Collections.emptyMap());
                    });
        } catch (SecurityException permissionRevoked) {
            // Access can be revoked between checking permission and issuing the request.
            clearOverviewLocation();
        }
    }

    /** Leaves fences unknown when the reported accuracy overlaps their boundary. */
    private Map<String, String> estimatePresence(Location location) {
        if (location == null || !location.hasAccuracy()) return Collections.emptyMap();
        Map<String, String> result = new HashMap<>();
        float[] distance = new float[1];
        for (LocationInfo fence : locations) {
            if (!fence.isEnabled()) continue;
            LatLng center = fence.getLatLng();
            if (center == null) continue;
            Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                    center.latitude, center.longitude, distance);
            String state = GeofenceOverviewPresence.classify(distance[0], location.getAccuracy(), fence.getRadius());
            if (state != null) result.put(fence.getId(), state);
        }
        return result;
    }

    /** Keeps the first known status for each fence until the overview is reset. */
    private void fillPresenceSnapshot(Map<String, String> observations) {
        observations.forEach(presenceSnapshot::putIfAbsent);
        showPresenceSnapshot();
    }

    private void showPresenceSnapshot() {
        adapter.setPresence(new HashMap<>(presenceSnapshot), overviewLocationSearching);
    }

    private void clearOverviewLocation() {
        if (overviewLocationRequest != null) {
            overviewLocationRequest.cancel();
            overviewLocationRequest = null;
        }
        overviewLocationSearching = false;
        presenceSnapshot.clear();
        showPresenceSnapshot();
    }

    private void updateMapOverview() {
        boolean available = googleApiAvailable && !locations.isEmpty();
        header.findViewById(R.id.mapOverviewCard).setVisibility(available ? View.VISIBLE : View.GONE);
        boolean expanded = sharedPrefHelper.isGeofenceMapOverviewExpanded();
        header.findViewById(R.id.geofenceMap).setVisibility(expanded ? View.VISIBLE : View.GONE);
        header.findViewById(R.id.mapOverviewChevron).setRotation(expanded ? 0f : 180f);
        ViewCompat.setStateDescription(header.findViewById(R.id.mapOverviewHeader), getString(
                expanded ? R.string.geofenceList_expanded : R.string.geofenceList_collapsed));
        if (available && expanded) mapView.post(this::fitMap);
    }

    /** Draws the locally stored geometry and fits both centers and radius extents. */
    private void renderMap() {
        if (map == null || locations == null) return;
        map.clear();
        mapBounds = null;
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        int color = MaterialColors.getColor(mapView, androidx.appcompat.R.attr.colorPrimary);
        boolean hasGeometry = false;
        for (LocationInfo location : locations) {
            LatLng center = location.getLatLng();
            if (center == null) continue;
            map.addMarker(new MarkerOptions().position(center).title(location.getName()));
            map.addCircle(new CircleOptions().center(center).radius(location.getRadius())
                    .strokeColor(color).strokeWidth(3f).fillColor((color & 0x00ffffff) | 0x33000000));
            includeCircle(bounds, center, location.getRadius());
            hasGeometry = true;
        }
        if (hasGeometry) mapBounds = bounds.build();
        fitMap();
    }

    /** Bounds a spherical circle, including the case where its radius reaches a pole. */
    private static void includeCircle(LatLngBounds.Builder bounds, LatLng center, int radius) {
        double angle = radius / EARTH_RADIUS_METRES;
        double latitude = Math.toRadians(center.latitude);
        double south = Math.max(-90, center.latitude - Math.toDegrees(angle));
        double north = Math.min(90, center.latitude + Math.toDegrees(angle));
        if (south <= -90 || north >= 90) {
            bounds.include(new LatLng(south, -180));
            bounds.include(new LatLng(north, 179.999999));
            for (int longitude = -90; longitude <= 90; longitude += 90) {
                bounds.include(new LatLng(center.latitude, longitude));
            }
        } else {
            double span = Math.toDegrees(Math.asin(Math.sin(angle) / Math.cos(latitude)));
            bounds.include(new LatLng(south, center.longitude - span));
            bounds.include(new LatLng(north, center.longitude + span));
        }
    }

    /** The map-ready callback can arrive before the list header has a measured size. */
    private void fitMap() {
        if (map == null || mapBounds == null || mapView.getVisibility() != View.VISIBLE) return;
        int width = mapView.getWidth();
        int height = mapView.getHeight();
        if (width <= 0 || height <= 0) return;
        int padding = Math.min(getResources().getDimensionPixelSize(R.dimen.geofence_map_padding),
                Math.min(width, height) / 4);
        float density = mapView.getResources().getDisplayMetrics().density;
        GeofenceMapViewport viewport = GeofenceMapViewport.fit(
                mapBounds.southwest.latitude, mapBounds.southwest.longitude,
                mapBounds.northeast.latitude, mapBounds.northeast.longitude,
                (width - 2 * padding) / density, (height - 2 * padding) / density);
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(
                new LatLng(viewport.latitude, viewport.longitude), viewport.zoom));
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
                        permissionUtil.requestGeofencePermissions(granted -> {
                            if (granted) {
                                geoUtil.setGeofenceEnabled(true);
                                geoUtil.startGeofences();
                            }
                            finish();
                        });
                    }, (dialog, which) -> {
                        // Cancel
                        finish();
                    }
            );
        } else finish();
    }

    private void startGeofenceEditor(LocationInfo location, int action) {
        Intent intent = new Intent(this, GeofenceEditor.class);
        intent.putExtra("action", action);
        if (location != null) intent.putExtra("locationInfoId", location.getId());
        geofenceEditorLauncher.launch(intent);
    }

    void editGeofence(LocationInfo location) {
        startGeofenceEditor(location, GeofenceEditor.ACTION.EDIT);
    }

    /** Saves the disabled copy with a new stable ID so the existing editor can load it. */
    void copyGeofenceFromRow(LocationInfo location) {
        String suffix = getString(R.string.copyEvent_copy_addendum)
                .toLowerCase(java.util.Locale.getDefault());
        LocationInfo copy = new LocationInfo(UUID.randomUUID().toString(),
                location.getName() + " (" + suffix + ")", location.getLatLng(), location.getRadius());
        geoUtil.saveLocation(copy);
        startGeofenceEditor(copy, GeofenceEditor.ACTION.COPY);
    }

    void removeGeofenceFromRow(LocationInfo location) {
        DialogUtil.simpleAlertWithOkAndCancelDialog(this,
                getString(R.string.mainActivity_dialog_deleteEntry_title),
                getString(R.string.mainActivity_dialog_deleteEntry_message),
                (dialog, which) -> {
                    geoUtil.removeLocation(location);
                    locations = geoUtil.getLocations();
                    reconcileMonitoring();
                    reloadLocations();
                }, (dialog, which) -> { });
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
