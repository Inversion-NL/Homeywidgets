package nl.inversion.homeywidgets.Utils;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import nl.inversion.homeywidgets.Geofence.GeofenceListActivity;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.UI.DialogUtil;

public class PermissionUtil {

    public PermissionUtil(Context context) {
        this.context = context;
    }

    private final Context context;

    //This range is from 0 to 255!!
    @SuppressWarnings({"unused", "RedundantSuppression"})
    public final int INITIAL_LOCATION_REQUEST = 111;

    //These permissions are needed for Geofences
    public static final String[] INITIAL_LOCATION_PERMS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
    };

    public void checkLocationPermissions(
            boolean shouldCloseActivity,
            DialogInterface.OnClickListener okListener,
            DialogInterface.OnClickListener cancelListener) {

        GeoUtil geoUtil = new GeoUtil(context);
        Activity requestingActivity = (Activity) context;

        if (requestingActivity.getClass() == GeofenceListActivity.class) {
            // When adding a new Geofence (GeofenceEditor.activity) the Google map is used
            // and will crash when no permission.
            // Since it's possible to have no geofences we need to check separate for this activity
            if (canAccessLocation()) {
                if (canAccessBackgroundLocation()) {
                    geoUtil.startGeofences();
                } else {
                    showBackgroundPermissionExplanationDialog();
                }
            } else showPermissionExplanationDialog(okListener, cancelListener);
            return;
        }

        if (geoUtil.isGeofenceEnabled()) {
            if (canAccessLocation()) {
                if (canAccessBackgroundLocation()) {
                    geoUtil.startGeofences();
                } else {
                    showBackgroundPermissionExplanationDialog();
                }
            } else showPermissionExplanationDialog(okListener, cancelListener);
        }

        if (shouldCloseActivity) {
            try {
                requestingActivity.finish();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public void showPermissionExplanationDialog(
            DialogInterface.OnClickListener okListener,
            DialogInterface.OnClickListener cancelListener) {

        DialogUtil.simpleAlertWithOkAndCancelDialog(
                context,
                context.getString(R.string.permission_location_dialog_title),
                context.getString(R.string.permission_location_dialog_message),
                okListener,
                cancelListener);
        /*
        (dialog, which) -> {

                    // Negative button
                    GeoUtil geoUtil = new GeoUtil(context);
                    geoUtil.setGeofenceEnabled(false);
                    geoUtil.RemoveGeofences();
                    showNoLocationPermissionExplanationDialog();

                }
         */
    }

    public void showNoLocationPermissionExplanationDialog() {
        DialogUtil.simpleAlertDialog(
                context,
                context.getString(R.string.notification_permission_locationPermisionDenied_title),
                context.getString(R.string.notification_permission_locationPermisionDenied_message1) + "\n\n" +
                        context.getString(R.string.notification_permission_locationPermisionDenied_message2) + "\n\n" +
                        context.getString(R.string.notification_permission_locationPermisionDenied_message3));
    }

    private void showBackgroundPermissionExplanationDialog() {

        String permissionText = context.getString(R.string.notification_permission_backgroundLocationPermisionDenied_permissionText);
        if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Gets the localized label that corresponds to the option in settings
            // for granting background access.
            permissionText = context.getPackageManager().getBackgroundPermissionOptionLabel().toString();
        }

        String title = context.getString(R.string.permission_location_dialog_title);
        String message1 = context.getString(R.string.notification_permission_backgroundLocationPermisionDenied_message1) + "\n\n";
        String message2 = String.format(context.getString(R.string.notification_permission_backgroundLocationPermisionDenied_message2), permissionText);

        DialogUtil.simpleAlertWithOkAndCancelDialog(
                context,
                title,
                message1 + message2,
                (dialog, which) -> {

                    // Positive button
                    showAlwaysAllowBackgroundPermissionSetting();

                }, (dialog, which) -> {

                    // Negative button
                    GeoUtil geoUtil = new GeoUtil(context);
                    geoUtil.setGeofenceEnabled(false);
                    geoUtil.RemoveGeofences();
                });
    }

    public boolean canAccessLocation() {
        return hasPermission(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private boolean canAccessBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        } else return true;
    }

    @SuppressWarnings("SameParameterValue")
    private boolean hasPermission(String permission) {
        // Using ContextCompat.checkSelfPermission will work on all API versions
        return (PackageManager.PERMISSION_GRANTED
                == ContextCompat.checkSelfPermission(context, permission));
    }

    private void showAlwaysAllowBackgroundPermissionSetting() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        @SuppressWarnings("HardCodedStringLiteral")
        Uri uri = Uri.fromParts("package", context.getPackageName(), null);
        intent.setData(uri);
        context.startActivity(intent);
    }
}