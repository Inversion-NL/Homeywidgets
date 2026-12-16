package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Gives an existing live Events action a best-effort recovery opportunity. */
public final class EventRetryWorker extends Worker {
    static final String TOKEN = "token";
    static final String ATTEMPTS = "attempts";

    public EventRetryWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override public Result doWork() {
        if (!isStopped()) {
            EventsRepository.get(getApplicationContext()).dispatcher.attempt(
                    getInputData().getString(TOKEN), getInputData().getInt(ATTEMPTS, -1), this::isStopped);
        }
        return Result.success();
    }
}
