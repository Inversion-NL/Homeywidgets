package nl.inversion.homeytools.Utils;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.UI.DialogUtil;

public class PermissionUtil {
    public interface PermissionCallback {
        void onResult(boolean granted);
    }

    private final Context context;
    private PermissionCallback activeCallback;
    private boolean requestNeedsBackground;
    private boolean recoveringForegroundInSettings;

    private final ActivityResultLauncher<String[]> foregroundLocationLauncher;
    private final ActivityResultLauncher<String> backgroundLocationLauncher;
    private final ActivityResultLauncher<Intent> appSettingsLauncher;

    public PermissionUtil(ActivityResultCaller caller, Context context) {
        this.context = context;
        foregroundLocationLauncher = caller.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    if (hasRequestedForegroundAccess()) {
                        if (requestNeedsBackground) requestBackgroundLocation();
                        else finishPermissionRequest(true);
                    } else handleForegroundDenied();
                });
        backgroundLocationLauncher = caller.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                ignored -> finishPermissionRequest(canAccessAllGeofenceLocations()));
        appSettingsLauncher = caller.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (activeCallback == null) return;
                    if (recoveringForegroundInSettings && requestNeedsBackground
                            && hasRequestedForegroundAccess()) {
                        requestBackgroundLocation();
                    } else {
                        finishPermissionRequest(requestNeedsBackground
                                ? canAccessAllGeofenceLocations() : canAccessLocation());
                    }
                });
    }

    public static final String[] INITIAL_LOCATION_PERMS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
    };

    public boolean canAccessLocation() {
        return hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    public boolean canAccessAllGeofenceLocations() {
        return hasPreciseLocation(context) && canAccessBackgroundLocation();
    }

    public void requestForegroundLocation(PermissionCallback callback) {
        requestNeedsBackground = false;
        activeCallback = callback;
        if (canAccessLocation()) {
            finishPermissionRequest(true);
        } else if (shouldShowRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                || shouldShowRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            showForegroundRationale();
        } else {
            launchForegroundRequest();
        }
    }

    public void requestGeofencePermissions(PermissionCallback callback) {
        requestNeedsBackground = true;
        activeCallback = callback;
        if (hasRequestedForegroundAccess()) {
            requestBackgroundLocation();
        } else if (canAccessLocation()
                || shouldShowRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                || shouldShowRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            showForegroundRationale();
        } else {
            launchForegroundRequest();
        }
    }

    private boolean hasRequestedForegroundAccess() {
        return requestNeedsBackground ? hasPreciseLocation(context) : canAccessLocation();
    }

    private void launchForegroundRequest() {
        foregroundLocationLauncher.launch(INITIAL_LOCATION_PERMS);
    }

    private void showForegroundRationale() {
        new AlertDialog.Builder(context)
                .setTitle(R.string.permission_location_dialog_title)
                .setMessage(foregroundRationaleMessage())
                .setPositiveButton(android.R.string.ok, (dialog, which) -> launchForegroundRequest())
                .setOnCancelListener(dialog -> finishPermissionRequest(false))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> finishPermissionRequest(false))
                .show();
    }

    private void handleForegroundDenied() {
        if (!shouldShowRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                && !shouldShowRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            showOpenSettingsDialog(context.getString(R.string.permission_location_dialog_title),
                    context.getString(foregroundRationaleMessage()),
                    () -> openAppSettings(true));
        } else finishPermissionRequest(false);
    }

    private int foregroundRationaleMessage() {
        return requestNeedsBackground ? R.string.permission_geofence_precise_location
                : R.string.permission_location_dialog_message;
    }

    private void requestBackgroundLocation() {
        if (canAccessBackgroundLocation()) {
            finishPermissionRequest(true);
            return;
        }

        boolean opensLocationSettings = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
        CharSequence permissionLabel = opensLocationSettings
                ? context.getPackageManager().getBackgroundPermissionOptionLabel()
                : context.getString(R.string.notification_permission_backgroundLocationPermisionDenied_permissionText);
        String message = context.getString(
                R.string.notification_permission_backgroundLocationPermisionDenied_message1)
                + "\n\n" + context.getString(R.string.permission_background_location_select, permissionLabel);

        AlertDialog.Builder dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.permission_location_dialog_title)
                .setMessage(message)
                .setPositiveButton(R.string.permission_location_continue, (ignored, which) ->
                        backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                .setNegativeButton(android.R.string.cancel, (ignored, which) -> finishPermissionRequest(false))
                .setOnCancelListener(ignored -> finishPermissionRequest(false));
        if (opensLocationSettings) {
            dialog.setNeutralButton(R.string.permission_location_app_info,
                    (ignored, which) -> showBackgroundSettingsFallback(permissionLabel));
        }
        dialog.show();
    }

    private void showBackgroundSettingsFallback(CharSequence permissionLabel) {
        showOpenSettingsDialog(context.getString(R.string.permission_location_dialog_title),
                context.getString(R.string.notification_permission_backgroundLocationPermisionDenied_message2,
                        permissionLabel), () -> openAppSettings(false));
    }

    private void openAppSettings(boolean recoverForeground) {
        recoveringForegroundInSettings = recoverForeground;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.getPackageName(), null));
        appSettingsLauncher.launch(intent);
    }

    public void openApplicationSettings() {
        requestNeedsBackground = false;
        activeCallback = null;
        openAppSettings(false);
    }

    private void showOpenSettingsDialog(String title, String message, Runnable openSettings) {
        new AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.permission_location_app_info, (dialog, which) -> openSettings.run())
                .setOnCancelListener(dialog -> finishPermissionRequest(false))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> finishPermissionRequest(false))
                .show();
    }

    private boolean shouldShowRationale(String permission) {
        return context instanceof Activity
                && ((Activity) context).shouldShowRequestPermissionRationale(permission);
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean canAccessBackgroundLocation() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
    }

    private void finishPermissionRequest(boolean granted) {
        PermissionCallback callback = activeCallback;
        activeCallback = null;
        if (callback != null) callback.onResult(granted);
    }

    public void checkLocationPermissions(
            boolean shouldCloseActivity,
            DialogInterface.OnClickListener okListener,
            DialogInterface.OnClickListener cancelListener) {
        if (canAccessAllGeofenceLocations()) {
            new GeoUtil(context).startGeofences();
            return;
        }
        DialogUtil.simpleAlertWithOkAndCancelDialog(
                context,
                context.getString(R.string.permission_location_dialog_title),
                context.getString(R.string.permission_location_dialog_message),
                okListener,
                cancelListener);
        if (shouldCloseActivity && context instanceof Activity) ((Activity) context).finish();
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
    }

    public void showNoLocationPermissionExplanationDialog() {
        DialogUtil.simpleAlertDialog(
                context,
                context.getString(R.string.notification_permission_locationPermisionDenied_title),
                context.getString(R.string.notification_permission_locationPermisionDenied_message1) + "\n\n"
                        + context.getString(R.string.notification_permission_locationPermisionDenied_message2) + "\n\n"
                        + context.getString(R.string.notification_permission_locationPermisionDenied_message3));
    }

    private static boolean hasPreciseLocation(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void reconcileGeofencePermissionState(Context context) {
        boolean hasBackground = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        GeoUtil geoUtil = new GeoUtil(context);
        if (geoUtil.isGeofenceEnabled() && (!hasPreciseLocation(context) || !hasBackground)) {
            geoUtil.setGeofenceEnabled(false);
            geoUtil.RemoveGeofences();
        }
    }
}
