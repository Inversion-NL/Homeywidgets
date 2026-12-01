package nl.inversion.homeywidgets.Utils;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;

import com.google.android.gms.maps.model.LatLng;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

public  class LocationUtil {

    public static Address getAddressFromLatLng(Context context, LatLng latLng) throws IOException {
        Geocoder geocoder;
        List<Address> addresses;
        geocoder = new Geocoder(context, Locale.getDefault());

        addresses = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1);
        if (addresses != null && !addresses.isEmpty()) return addresses.get(0);
        else throw new IOException();
    }

}