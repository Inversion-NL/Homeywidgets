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
import java.util.function.BooleanSupplier;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Executes one automatic sample and its bounded retries. WorkManager never replays the sample. */
public final class HomeyBatteryUploadWorker extends Worker {
    /** Constructs the shared WorkManager worker for bound battery snapshots. */
    public HomeyBatteryUploadWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    /** Runs a single configured battery job under the same send slot as the manual tests. */
    @NonNull
    @Override
    public Result doWork() {
        if (!getInputData().getBoolean("boundV1", false)) return Result.success();
        Context context = getApplicationContext();
        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(context);
        updates.recordTask();
        if (!HomeyRestClient.claimBatteryUpload()) {
            return getInputData().getBoolean("selection", false) && getRunAttemptCount() < 3
                    ? Result.retry() : Result.success();
        }
        try {
            return upload(context, updates);
        } finally {
            HomeyRestClient.releaseBatteryUpload();
        }
    }

    /** Checks binding and permission, and stores the result without retrying old WorkManager input. */
    private Result upload(Context context, AutomaticBatteryUpdates updates) {
        AutomaticBatteryUpdates.Run run = updates.begin();
        if (run == null) return Result.success();
        Code outcome = Code.CANCELLED;
        long duration = -1;
        try {
            boolean simulation = run.route == Route.SIMULATION;
            if (run.route == Route.LOCAL && !HomeyConnectionStore.get(context).installation().optBoolean("automaticRoute")
                    && Build.VERSION.SDK_INT >= 37
                    && context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    != PackageManager.PERMISSION_GRANTED) {
                outcome = Code.LOCAL_PERMISSION_REQUIRED;
                return Result.success();
            }
            Binding binding = HomeyConnectionStore.forRoute(context, run.route).read(run.route);
            if (binding == null || !HomeyRestClient.phoneId(binding.phoneId)) {
                outcome = Code.PHONE_REQUIRED;
                return Result.success();
            }
            if (isStopped() || !updates.canSend(run)) return Result.success();

            HomeyRestClient client = new HomeyRestClient(
                    simulation ? new HomeySimulationTransport()
                            : new HomeyRoutingTransport(context, HomeyConnectionStore.get(context)),
                    System::currentTimeMillis, millis -> run.cancelled.await(millis, TimeUnit.MILLISECONDS));
            BooleanSupplier cancelled = () -> isStopped() || !updates.canSend(run);
            UploadAttempts attempts = new UploadAttempts();
            {
                SnapshotPublisher publisher = new SnapshotPublisher(context);
                BatterySnapshot sample = publisher.prepare(run.route, binding);
                if (sample == null) {
                    outcome = Code.NOTHING_SELECTED;
                    return Result.success();
                }
                if (!updates.sampled(run, sample.measuredAt, sample.percentage,
                        sample.touched.equals(sample.disabled))) return Result.success();
                long started = SystemClock.elapsedRealtime();
                HomeyRestClient.Result response = publisher.upload(run.route, binding, sample, client, cancelled, attempts);
                duration = attempts.count > 0 ? SystemClock.elapsedRealtime() - started : -1;
                outcome = response.code;
                updates.recordAttempts(run, response, attempts);
                return Result.success();
            }

        } catch (IOException | GeneralSecurityException | JSONException | RuntimeException error) {
            outcome = Code.STORAGE_ERROR;
        } finally {
            updates.finish(run, outcome, duration);
        }
        return Result.success();
    }
}
