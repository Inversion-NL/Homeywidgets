package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.preference.PreferenceManager;

import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.Services.BatteryStatusWorker;

public final class BatteryStatusScheduler {

    public static final String WORK_NAME = "battery_status_periodic_work";
    public static final int DEFAULT_INTERVAL_MINUTES = 15;

    private BatteryStatusScheduler() {
    }

    public static int getIntervalMinutes(Context context) {
        String value = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(BatteryStatusUtil.PREF_INTERVAL_MINUTES,
                        String.valueOf(DEFAULT_INTERVAL_MINUTES));
        try {
            return Math.max(DEFAULT_INTERVAL_MINUTES, Integer.parseInt(value));
        } catch (NumberFormatException ignored) {
            return DEFAULT_INTERVAL_MINUTES;
        }
    }

    public static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                BatteryStatusWorker.class,
                getIntervalMinutes(context),
                TimeUnit.MINUTES)
                .build();

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request);
    }

    public static void cancel(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
    }

    public static void setEnabled(Context context, boolean enabled) {
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putBoolean(BatteryStatusUtil.PREF_ENABLED, enabled)
                .apply();
        if (enabled) schedule(context);
        else cancel(context);
    }

    public static boolean isEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(BatteryStatusUtil.PREF_ENABLED, true);
    }

    public static void ensureScheduled(Context context) {
        if (isEnabled(context)) schedule(context);
    }
}
