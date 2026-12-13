package nl.inversion.homeytools;

import android.preference.PreferenceManager;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.multidex.MultiDexApplication;

public class HomeyWidgetsApplication extends MultiDexApplication {

    public static final String PREF_THEME_MODE = "pref_themeMode";
    public static final String THEME_MODE_LIGHT = "light";
    public static final String THEME_MODE_DARK = "dark";
    public static final String THEME_MODE_SYSTEM = "system";

    /** Restores the app theme and applies the saved interval to authorized background jobs. */
    @Override
    public void onCreate() {
        super.onCreate();

        String themeMode = PreferenceManager
                .getDefaultSharedPreferences(this)
                .getString(PREF_THEME_MODE, THEME_MODE_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(getNightMode(themeMode));
        nl.inversion.homeytools.Utils.BatteryStatusScheduler.ensureScheduled(this);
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
