package nl.inversion.homeytools.Geofence;

import android.content.res.ColorStateList;
import android.location.Address;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.material.color.MaterialColors;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.LocationUtil;
import nl.inversion.homeytools.containers.LocationInfo;

final class GeofenceLocationAdapter extends BaseAdapter {
    private final GeofenceListActivity activity;
    private final ExecutorService geocoder = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<LatLng, String> addresses = new HashMap<>();
    private final Set<LatLng> pendingAddresses = new HashSet<>();
    private List<LocationInfo> locations = Collections.emptyList();
    private Map<String, String> presence = Collections.emptyMap();
    private boolean searching;
    private boolean closed;

    GeofenceLocationAdapter(GeofenceListActivity activity) {
        this.activity = activity;
    }

    void setLocations(List<LocationInfo> locations) {
        this.locations = locations;
        presence = Collections.emptyMap();
        notifyDataSetChanged();
    }

    void setPresence(Map<String, String> presence, boolean searching) {
        if (this.presence.equals(presence) && this.searching == searching) return;
        this.presence = presence;
        this.searching = searching;
        notifyDataSetChanged();
    }

    void close() {
        closed = true;
        geocoder.shutdownNow();
    }

    @Override public int getCount() { return locations.size(); }
    @Override public LocationInfo getItem(int position) { return locations.get(position); }
    @Override public long getItemId(int position) { return position; }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View row = convertView == null
                ? activity.getLayoutInflater().inflate(R.layout.row_location_info, parent, false)
                : convertView;
        LocationInfo location = getItem(position);

        TextView name = row.findViewById(R.id.geofenceName);
        name.setText(location.getName());
        TextView address = row.findViewById(R.id.geofenceAddress);
        String line = addresses.get(location.getLatLng());
        address.setText(line);
        address.setVisibility(line == null ? View.GONE : View.VISIBLE);
        loadAddress(location.getLatLng());

        SwitchCompat enable = row.findViewById(R.id.enableGeofence);
        enable.setOnCheckedChangeListener(null);
        enable.setContentDescription(location.getName());
        enable.setChecked(location.isEnabled());
        enable.setOnCheckedChangeListener((button, checked) -> activity.setGeofenceEnabled(location, checked));

        ImageButton overflow = row.findViewById(R.id.geofenceOverflow);
        overflow.setContentDescription(activity.getString(R.string.geofenceList_rowActions, location.getName()));
        overflow.setOnClickListener(v -> showActions(v, location));

        TextView radius = row.findViewById(R.id.geofenceRadius);
        radius.setText(activity.getString(R.string.geofenceList_radius, location.getRadius()));
        boolean enabled = location.isEnabled();
        String state = enabled ? presence.get(location.getId()) : null;
        TextView status = row.findViewById(R.id.geofencePresence);
        ColorStateList backgroundTint = null;
        int textColor;
        int label;
        if (!enabled) {
            backgroundTint = ColorStateList.valueOf(
                    MaterialColors.getColor(status, com.google.android.material.R.attr.colorErrorContainer));
            textColor = MaterialColors.getColor(status, com.google.android.material.R.attr.colorOnErrorContainer);
            label = R.string.geofenceList_disabled;
        } else if ("inside".equals(state)) {
            backgroundTint = ColorStateList.valueOf(activity.getColor(R.color.geofence_presence_inside_container));
            textColor = activity.getColor(R.color.geofence_presence_inside_text);
            label = R.string.geofenceList_inside;
        } else {
            textColor = MaterialColors.getColor(status, com.google.android.material.R.attr.colorOnSecondaryContainer);
            if ("outside".equals(state)) {
                label = R.string.geofenceList_outside;
            } else {
                label = searching ? R.string.geofenceList_searching : R.string.geofenceList_unknown;
            }
        }
        status.setBackgroundTintList(backgroundTint);
        status.setTextColor(textColor);
        status.setText(label);
        return row;
    }

    private void showActions(View anchor, LocationInfo location) {
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenu().add(R.string.contextMenu_Edit).setOnMenuItemClickListener(item -> {
            activity.editGeofence(location);
            return true;
        });
        popup.getMenu().add(R.string.contextMenu_Copy).setOnMenuItemClickListener(item -> {
            activity.copyGeofenceFromRow(location);
            return true;
        });
        popup.getMenu().add(R.string.contextMenu_Delete).setOnMenuItemClickListener(item -> {
            activity.removeGeofenceFromRow(location);
            return true;
        });
        popup.show();
    }

    /** Resolves each visible center off the UI thread and rebinds rows from the cache. */
    private void loadAddress(LatLng center) {
        if (closed || center == null || addresses.containsKey(center) || !pendingAddresses.add(center)) return;
        geocoder.execute(() -> {
            String line = null;
            try {
                Address address = LocationUtil.getAddressFromLatLng(activity.getApplicationContext(), center);
                if (address != null) line = address.getAddressLine(0);
            } catch (IOException ignored) {
                // A fence remains usable when its address cannot be resolved.
            }
            String result = line;
            main.post(() -> {
                if (closed) return;
                pendingAddresses.remove(center);
                addresses.put(center, result);
                if (result != null) notifyDataSetChanged();
            });
        });
    }
}
