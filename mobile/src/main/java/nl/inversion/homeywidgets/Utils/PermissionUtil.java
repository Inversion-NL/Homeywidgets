package nl.inversion.homeywidgets.Utils;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.core.content.ContextCompat;

public class PermissionUtil {

    //These permissions are needed for Geofences
    public static final String[] INITIAL_LOCATION_PERMS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
    };

    public static boolean canAccessLocation(Context context) {
        return (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION, context));
    }

    @SuppressWarnings("SameParameterValue")
    private static boolean hasPermission(String permission, Context context) {
        // Using ContextCompat.checkSelfPermission will work on all API versions
        return (PackageManager.PERMISSION_GRANTED
                == ContextCompat.checkSelfPermission(context, permission));
    }

    //This range is from 0 to 255!!
    @SuppressWarnings("unused")
    public static final int INITIAL_LOCATION_REQUEST = 111;

}