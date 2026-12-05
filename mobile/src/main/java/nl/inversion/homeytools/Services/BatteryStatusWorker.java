package nl.inversion.homeytools.Services;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import nl.inversion.homeytools.Utils.BatteryStatusUtil;

public class BatteryStatusWorker extends Worker {

    public BatteryStatusWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            BatteryStatusUtil.readAndSave(getApplicationContext());
            return Result.success();
        } catch (Exception exception) {
            return Result.retry();
        }
    }
}
