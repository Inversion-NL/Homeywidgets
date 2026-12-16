package nl.inversion.homeytools;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

import nl.inversion.homeytools.Utils.SharedPrefHelper;

public class HomeyWidgetsApplication extends Application {

    public static final String PREF_THEME_MODE = SharedPrefHelper.PREF_THEME_MODE;
    public static final String THEME_MODE_LIGHT = SharedPrefHelper.THEME_MODE_LIGHT;
    public static final String THEME_MODE_DARK = SharedPrefHelper.THEME_MODE_DARK;
    public static final String THEME_MODE_SYSTEM = SharedPrefHelper.THEME_MODE_SYSTEM;

    /** Restores the app theme and applies the saved interval to authorized background jobs. */
    @Override
    public void onCreate() {
        super.onCreate();

        SharedPrefHelper sharedPrefHelper = new SharedPrefHelper(this);
        String themeMode = sharedPrefHelper.getThemeMode();
        AppCompatDelegate.setDefaultNightMode(getNightMode(themeMode));
        nl.inversion.homeytools.Utils.BatteryStatusScheduler.ensureScheduled(this);
        nl.inversion.homeytools.HomeyIntegration.AndroidAutoSync.get(this).restore();
        nl.inversion.homeytools.HomeyIntegration.EventsRepository.restorePending(this);
        nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates.onIntervalChanged(this);
        nl.inversion.homeytools.Utils.PermissionUtil.reconcileGeofencePermissionState(this);
    }

    public static int getNightMode(String themeMode) {
        if (THEME_MODE_LIGHT.equals(themeMode)) {
            return AppCompatDelegate.MODE_NIGHT_NO;
        }
        if (THEME_MODE_DARK.equals(themeMode)) {
            return AppCompatDelegate.MODE_NIGHT_YES;
        }
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }
}
