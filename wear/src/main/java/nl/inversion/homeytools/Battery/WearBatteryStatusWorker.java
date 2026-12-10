package nl.inversion.homeytools.Battery;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import nl.inversion.api.BatteryReading;
import nl.inversion.api.Constants;

/** Samples the watch battery and publishes the latest reading to the Wear OS Data Layer. */
public final class WearBatteryStatusWorker extends Worker {

    private static final String WORK_NAME = "wear_battery_status";
    private static final String FOREGROUND_WORK_NAME = "wear_battery_status_on_open";
    private static final String REPORT_PREFERENCE = "report_preference";
    private static final long INTERVAL_MINUTES = 15;
    private static final String PREFS = "wear_battery_status";
    private static final String ENABLED = "reporting_enabled";
    private static final String LEVEL_PERCENT = "level_percent";
    private static final String MEASURED_AT = "measured_at";

    /**
     * Creates a worker for a periodic or on-open battery report.
     * @param context application context supplied by WorkManager
     * @param parameters scheduling and input data supplied by WorkManager
     */
    public WearBatteryStatusWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    /** Returns whether the wearer has enabled battery reporting. */
    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, true);
    }

    /** Saves the preference and starts or cancels background battery work. */
    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(ENABLED, enabled)
                .apply();
        if (enabled) {
            ensureScheduled(context);
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
        }
        enqueueForegroundReport(context, ExistingWorkPolicy.REPLACE);
    }

    /**
     * Creates or updates the unique 15-minute battery job while preserving its existing schedule.
     * @param context context used to obtain WorkManager
     */
    public static void ensureScheduled(Context context) {
        if (!isEnabled(context)) return;

        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                WearBatteryStatusWorker.class, INTERVAL_MINUTES, TimeUnit.MINUTES).build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    /**
     * Queues the current battery reading or sharing status when the watch screen opens.
     * @param context context used to obtain WorkManager
     */
    public static void sendOnOpen(Context context) {
        enqueueForegroundReport(context, ExistingWorkPolicy.KEEP);
    }

    /** Enqueues a sync that reads the current sharing preference when it runs. */
    private static void enqueueForegroundReport(Context context, ExistingWorkPolicy policy) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(WearBatteryStatusWorker.class)
                .setInputData(new Data.Builder().putBoolean(REPORT_PREFERENCE, true).build())
                .build();
        WorkManager.getInstance(context).enqueueUniqueWork(FOREGROUND_WORK_NAME, policy, request);
    }

    /**
     * Samples and publishes the watch battery using the priority from the work request.
     * @return the result of the publish attempt, or a request to retry
     */
    @NonNull
    @Override
    public Result doWork() {
        return publishBatteryStatus(getApplicationContext(), getInputData().getBoolean(REPORT_PREFERENCE, false));
    }

    /**
     * Records the battery percentage locally and submits the latest reading to the Data Layer.
     * Serializes periodic and on-open reports to preserve publication order.
     * @param context application context for battery and Data Layer access
     * @param reportPreference whether to send a priority update, including when sharing is off
     * @return success when the Data Layer accepts the item, or a request to retry
     */
    private static synchronized Result publishBatteryStatus(Context context, boolean reportPreference) {
        if (!isEnabled(context)) {
            if (!reportPreference) return Result.success();

            PutDataMapRequest disabled = PutDataMapRequest
                    .create(Constants.WEAR.PATH.BATTERY_STATUS).setUrgent();
            disabled.getDataMap().putBoolean(Constants.WEAR.DATA.BATTERY_SHARING_ENABLED, false);
            disabled.getDataMap().putString(Constants.WEAR.DATA.BATTERY_DEVICE_NAME, Build.MODEL);
            return publish(context, disabled);
        }

        BatteryReading reading = BatteryReading.read(context);
        if (reading.timestamp <= 0L) return Result.retry();

        boolean saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(LEVEL_PERCENT, reading.level)
                .putLong(MEASURED_AT, reading.timestamp)
                .commit();
        if (!saved) return Result.retry();

        PutDataMapRequest request = PutDataMapRequest.create(Constants.WEAR.PATH.BATTERY_STATUS);
        DataMap data = request.getDataMap();
        data.putInt(Constants.WEAR.DATA.BATTERY_LEVEL_PERCENT, reading.level);
        data.putLong(Constants.WEAR.DATA.TIME, reading.timestamp);
        data.putString(Constants.WEAR.DATA.BATTERY_DEVICE_NAME, Build.MODEL);
        data.putFloat(Constants.WEAR.DATA.BATTERY_TEMPERATURE, reading.temperatureCelsius);
        data.putInt(Constants.WEAR.DATA.BATTERY_CHARGING_STATUS, reading.status);
        data.putInt(Constants.WEAR.DATA.BATTERY_PLUGGED, reading.plugged);
        data.putInt(Constants.WEAR.DATA.BATTERY_HEALTH, reading.health);
        data.putInt(Constants.WEAR.DATA.BATTERY_VOLTAGE, reading.voltageMillivolts);
        data.putString(Constants.WEAR.DATA.BATTERY_TECHNOLOGY, reading.technology);
        data.putInt(Constants.WEAR.DATA.BATTERY_CURRENT, reading.currentMicroAmps);
        data.putInt(Constants.WEAR.DATA.BATTERY_AVERAGE_CURRENT, reading.averageCurrentMicroAmps);
        data.putInt(Constants.WEAR.DATA.BATTERY_CHARGE_COUNTER, reading.chargeCounterMicroAmpHours);
        data.putLong(Constants.WEAR.DATA.BATTERY_ENERGY, reading.energyNanowattHours);
        data.putLong(Constants.WEAR.DATA.BATTERY_CHARGE_TIME, reading.chargeTimeMillis);
        if (!isEnabled(context)) return Result.success();
        if (reportPreference) request.setUrgent();
        return publish(context, request);
    }

    /** Stores the report in the Data Layer, which syncs it to the paired phone. */
    private static Result publish(Context context, PutDataMapRequest request) {
        try {
            Tasks.await(Wearable.getDataClient(context).putDataItem(request.asPutDataRequest()),
                    15, TimeUnit.SECONDS);
            return Result.success();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Result.retry();
        } catch (ExecutionException | TimeoutException exception) {
            return Result.retry();
        }
    }
}
