package nl.inversion.homeywidgets.Adapters;

import android.app.Activity;
import android.content.Context;
import android.location.Address;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

import androidx.appcompat.widget.AppCompatCheckBox;
import androidx.appcompat.widget.AppCompatTextView;

import java.io.IOException;
import java.util.List;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.LocationUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import nl.inversion.homeywidgets.containers.LocationInfo;

public class GeofenceLocationAdapter extends BaseAdapter {

    public final List<LocationInfo> data;
    private final Context context;
    private final SharedPrefHelper mSharedPrefs;

    public GeofenceLocationAdapter(Context context, List<LocationInfo> data) {

        super();

        this.context = context;
        mSharedPrefs = new SharedPrefHelper(context);
        this.data = data;
    }

    @Override
    public int getCount() {
        if (data == null) return 0;
        return data.size();
    }

    @Override
    public Object getItem(int position) {
        return data.get(position);
    }

    @Override
    public long getItemId(int position) {
        return 0;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        final ViewHolder holder;
        int layoutResourceId;

        final LocationInfo locationInfo = data.get(position);
        holder = new ViewHolder();

        layoutResourceId = R.layout.row_location_info;
        LayoutInflater inflater = ((Activity) context).getLayoutInflater();
        convertView = inflater.inflate(layoutResourceId, parent, false);

        //noinspection StatementWithEmptyBody
        if (mSharedPrefs.isDarkThemeEnabled()) {
            //TODO Create drawables for dark theme
            /*
            (convertView.findViewById(R.id.row_wrapper)).setBackground(ContextCompat.getDrawable(context, R.drawable.bordershadowdark));
            (convertView.findViewById(R.id.row_global_wrapper)).setBackgroundColor(ContextCompat.getColor(context, R.color.background_dark));

            if ((convertView.findViewById(R.id.remove_button)) != null)
                (convertView.findViewById(R.id.remove_button)).setBackground(ContextCompat.getDrawable(context, R.drawable.button_status_dark));
        */
        }

        holder.enable = convertView.findViewById(R.id.enableGeofence);
        holder.geofenceName = convertView.findViewById(R.id.geofenceName);
        holder.geofenceAddress = convertView.findViewById(R.id.geofenceAddress);
        holder.enter = convertView.findViewById(R.id.enableTriggerEnter);
        holder.exit = convertView.findViewById(R.id.enableTriggerExit);

        holder.geofenceName.setText(locationInfo.getName());

        if (locationInfo.getLatLng() != null) {
            try {
                Address address = LocationUtil.getAddressFromLatLng(context, locationInfo.getLatLng());
                if (address != null) holder.geofenceAddress.setText(address.getAddressLine(0));
            } catch (IOException ignored) {
            }
        }

        holder.enter.setId(position);
        holder.enter.setChecked(locationInfo.isTriggerEnter());

        holder.exit.setId(position);
        holder.exit.setChecked(locationInfo.isTriggerExit());

        holder.enable.setId(position);
        holder.enable.setChecked(locationInfo.isEnabled());

        convertView.setTag(holder);
        return convertView;
    }

    static class ViewHolder {
        AppCompatTextView geofenceName;
        AppCompatTextView geofenceAddress;
        AppCompatCheckBox enable;
        AppCompatCheckBox enter;
        AppCompatCheckBox exit;
    }
}