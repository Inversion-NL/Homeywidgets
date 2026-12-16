package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;

import androidx.annotation.NonNull;

import com.google.android.gms.maps.model.LatLng;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

public class LocationUtil {

    public static Address getAddressFromLatLng(Context context, LatLng latLng) throws IOException {
        Geocoder geocoder = new Geocoder(context, Locale.getDefault());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            final Address[] result = new Address[1];
            final Exception[] error = new Exception[1];
            CountDownLatch latch = new CountDownLatch(1);

            geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1, new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(@NonNull List<Address> addresses) {
                    if (!addresses.isEmpty()) {
                        result[0] = addresses.get(0);
                    }
                    latch.countDown();
                }

                @Override
                public void onError(String errorMessage) {
                    error[0] = new IOException(errorMessage);
                    latch.countDown();
                }
            });

            try {
                latch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Geocoding interrupted", e);
            }

            if (error[0] != null) {
                if (error[0] instanceof IOException) {
                    throw (IOException) error[0];
                }
                throw new IOException(error[0]);
            }
            if (result[0] != null) {
                return result[0];
            }
            throw new IOException();
        } else {
            @SuppressWarnings("deprecation")
            List<Address> addresses = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1);
            if (addresses != null && !addresses.isEmpty()) {
                return addresses.get(0);
            } else {
                throw new IOException();
            }
        }
    }
}