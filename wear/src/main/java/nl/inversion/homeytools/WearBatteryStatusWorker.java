package nl.inversion.homeytools;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import nl.inversion.api.Constants;

public final class WearBatteryStatusWorker extends Worker {

    private static final String WORK_NAME = "wear_battery_status";
    private static final long INTERVAL_MINUTES = 15;
    private static final String PREFS = "wear_battery_status";
    private static final String LEVEL_PERCENT = "level_percent";
    private static final String MEASURED_AT = "measured_at";

    public WearBatteryStatusWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    public static void ensureScheduled(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                WearBatteryStatusWorker.class, INTERVAL_MINUTES, TimeUnit.MINUTES).build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery == null) return Result.retry();

        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        if (scale <= 0 || level < 0 || level > scale) return Result.retry();

        int percentage = Math.round(level * 100f / scale);
        long measuredAt = System.currentTimeMillis();
        boolean saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(LEVEL_PERCENT, percentage)
                .putLong(MEASURED_AT, measuredAt)
                .commit();
        if (!saved) return Result.retry();

        PutDataMapRequest request = PutDataMapRequest.create(Constants.WEAR.PATH.BATTERY_STATUS);
        request.getDataMap().putInt(Constants.WEAR.DATA.BATTERY_LEVEL_PERCENT, percentage);
        request.getDataMap().putLong(Constants.WEAR.DATA.TIME, measuredAt);
        request.getDataMap().putString(Constants.WEAR.DATA.BATTERY_DEVICE_NAME, Build.MODEL);
        try {
            // Periodic battery reports can use the default batching of the Data Layer.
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
