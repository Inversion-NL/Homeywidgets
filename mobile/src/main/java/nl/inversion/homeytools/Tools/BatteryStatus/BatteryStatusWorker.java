package nl.inversion.homeytools.Tools.BatteryStatus;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.BatteryStatusUtil;

public class BatteryStatusWorker extends Worker {

    public BatteryStatusWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            Context context = getApplicationContext();
            if (!BatteryStatusScheduler.isEnabled(context)) return Result.success();
            BatteryReading reading = BatteryReading.read(context);
            if (!BatteryStatusScheduler.isEnabled(context) || isStopped()) return Result.success();
            BatteryStatusUtil.save(context, reading);
            return Result.success();
        } catch (Exception exception) {
            return Result.retry();
        }
    }
}
