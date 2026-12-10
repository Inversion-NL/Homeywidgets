package nl.inversion.homeytools.HomeyIntegration;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONException;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.concurrent.TimeUnit;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Executes one automatic sample and its bounded retries. WorkManager never replays the sample. */
public final class HomeyBatteryUploadWorker extends Worker {
    public HomeyBatteryUploadWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(context);
        if (!HomeyRestClient.claimBatteryUpload()) return Result.success();
        try {
            return upload(context, updates);
        } finally {
            HomeyRestClient.releaseBatteryUpload();
        }
    }

    private Result upload(Context context, AutomaticBatteryUpdates updates) {
        AutomaticBatteryUpdates.Run run = updates.begin();
        if (run == null) return Result.success();
        Code outcome = Code.CANCELLED;
        long duration = -1;
        try {
            boolean simulation = run.route == Route.SIMULATION;
            if (run.route == Route.LOCAL && Build.VERSION.SDK_INT >= 37
                    && context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    != PackageManager.PERMISSION_GRANTED) {
                outcome = Code.LOCAL_PERMISSION_REQUIRED;
                return Result.success();
            }
            Binding binding = simulation
                    ? new Binding(HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY,
                            HomeySimulationTransport.PHONE)
                    : HomeyConnectionStore.get(context).read(run.route);
            if (binding == null || !HomeyRestClient.phoneId(binding.phoneId)) {
                outcome = Code.PHONE_REQUIRED;
                return Result.success();
            }
            if (isStopped() || !updates.canSend(run)) return Result.success();

            BatteryReading reading = simulation ? new BatteryReading() : BatteryReading.read(context);
            int level = simulation ? 78 : reading.level;
            long measuredAt = simulation ? System.currentTimeMillis() : reading.timestamp;
            if (level < 0 || level > 100 || measuredAt <= 0) {
                outcome = Code.BATTERY_UNAVAILABLE;
                return Result.success();
            }

            HomeyRestClient.Sample sample = new HomeyRestClient.Sample(binding.phoneId, level, measuredAt);
            if (!updates.sampled(run, measuredAt, level)) return Result.success();
            HomeyRestClient client = new HomeyRestClient(
                    simulation ? new HomeySimulationTransport() : new HomeyHttpsTransport(),
                    System::currentTimeMillis, millis -> run.cancelled.await(millis, TimeUnit.MILLISECONDS));
            long started = SystemClock.elapsedRealtime();
            HomeyRestClient.Result response = client.upload(binding.origin, binding.key, sample,
                    () -> isStopped() || !updates.canSend(run));
            duration = SystemClock.elapsedRealtime() - started;
            if (!isStopped() || response.code == Code.AUTH_REQUIRED || response.code == Code.SCOPE_DENIED) {
                outcome = response.code;
            }
        } catch (IOException | GeneralSecurityException | JSONException | RuntimeException error) {
            outcome = Code.STORAGE_ERROR;
        } finally {
            updates.finish(run, outcome, duration);
        }
        return Result.success();
    }
}
