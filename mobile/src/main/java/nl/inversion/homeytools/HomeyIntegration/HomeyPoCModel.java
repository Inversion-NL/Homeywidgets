package nl.inversion.homeytools.HomeyIntegration;

import android.app.Application;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import org.json.JSONException;

import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Result;

/**
 * Holds PoC test state across Activity recreation and serializes explicit actions
 * on a worker thread. Live and simulation bindings are kept separate.
 */
public final class HomeyPoCModel extends AndroidViewModel {
    enum Auth { SAVED, MISSING, INVALID }

    private interface Work {
        String run() throws IOException, GeneralSecurityException, JSONException;
    }

    final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    final MutableLiveData<String> results = new MutableLiveData<>("");
    final MutableLiveData<String> configuredOrigin = new MutableLiveData<>("");
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile CountDownLatch cancelled = new CountDownLatch(1);
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final HomeyConnectionStore storage;
    private final HomeyRestClient live = client(new HomeyHttpsTransport());
    private final HomeyRestClient demo = client(new HomeySimulationTransport());
    private String demoPhone;

    public HomeyPoCModel(@NonNull Application application) {
        super(application);
        storage = HomeyConnectionStore.get(application);
    }

    boolean isBusy() {
        return Boolean.TRUE.equals(busy.getValue());
    }

    /** Loads the selected route's saved origin for display without connecting to Homey. */
    void select(Route route) {
        configuredOrigin.setValue("");
        if (route == Route.SIMULATION || isBusy()) return;
        run(route, R.string.homey_config, () -> {
            Binding binding = storage.read(route);
            configuredOrigin.postValue(binding == null ? "" : binding.origin.toString());
            return null;
        });
    }

    void save(Route route, URI origin, String key) {
        run(route, R.string.homey_save, () -> {
            AutomaticBatteryUpdates.get(getApplication()).saveBinding(route, new Binding(origin, key, null));
            configuredOrigin.postValue(origin.toString());
            return string(R.string.homey_saved);
        });
    }

    void clear(Route route) {
        run(route, R.string.homey_clear, () -> {
            AutomaticBatteryUpdates.get(getApplication()).saveBinding(route, null);
            configuredOrigin.postValue("");
            return string(R.string.homey_cleared);
        });
    }

    /** Runs a test with the selected authentication variant and records sanitized diagnostics. */
    void test(Route route, int label, Operation operation, Auth auth) {
        run(route, label, () -> {
            Binding binding = binding(route);
            if (binding == null) return string(R.string.homey_config_required);
            String key = auth == Auth.SAVED ? binding.key : auth == Auth.INVALID ? "invalid-poc-key" : null;
            long start = SystemClock.elapsedRealtime();
            Result result = client(route).test(binding.origin, key, operation);
            long elapsed = SystemClock.elapsedRealtime() - start;
            if (operation == Operation.PHONE && result.code == Code.OK) {
                if (route == Route.SIMULATION) demoPhone = result.detail;
                else {
                    AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(getApplication());
                    if (!result.detail.equals(binding.phoneId)) {
                        updates.saveBinding(route, new Binding(binding.origin, binding.key, result.detail));
                    }
                    updates.connectionVerified(route);
                }
            } else if (operation == Operation.PHONE && (result.code == Code.UNKNOWN_DEVICE
                    || result.code == Code.SINGLE_PHONE_REQUIRED) && route != Route.SIMULATION) {
                if (binding.phoneId != null) {
                    AutomaticBatteryUpdates.get(getApplication()).saveBinding(route,
                            new Binding(binding.origin, binding.key, null));
                }
            }
            boolean expected = auth != Auth.SAVED && result.status == 401
                    || operation == Operation.INVALID_ECHO && (result.status == 400 || result.status == 500);
            String diagnostic = diagnostics(result, elapsed, expected, binding.key);
            if (auth != Auth.SAVED && result.code == Code.OK) {
                return getApplication().getString(R.string.homey_diagnostic, string(R.string.homey_failed),
                        Integer.toString(result.status), elapsed, "UNEXPECTED_AUTH_ACCEPTANCE");
            }
            return diagnostic;
        });
    }

    /**
     * Uploads a fictional percentage or, after the Activity's consent check,
     * samples the current phone battery. A null synthetic value selects the live reading.
     */
    void upload(Route route, int label, Integer synthetic) {
        run(route, label, () -> {
            Binding binding = binding(route);
            if (binding == null) return string(R.string.homey_config_required);
            if (binding.phoneId == null) return string(R.string.homey_phone_required);
            int level;
            long measuredAt;
            if (synthetic != null) {
                level = synthetic;
                measuredAt = System.currentTimeMillis();
            } else {
                if (route == Route.SIMULATION || !BatteryStatusScheduler.isEnabled(getApplication())) {
                    return string(R.string.homey_battery_unavailable);
                }
                BatteryReading reading = BatteryReading.read(getApplication());
                level = reading.level;
                measuredAt = reading.timestamp;
                if (level < 0 || level > 100 || measuredAt <= 0) return string(R.string.homey_battery_unavailable);
            }
            if (!HomeyRestClient.claimBatteryUpload()) return diagnostics(Result.of(Code.BUSY, 0), 0, false, null);
            try {
                HomeyRestClient.Sample sample = new HomeyRestClient.Sample(binding.phoneId, level, measuredAt);
                long start = SystemClock.elapsedRealtime();
                Result result = client(route).upload(binding.origin, binding.key, sample,
                        () -> cancelled.getCount() == 0
                                || synthetic == null && !BatteryStatusScheduler.isEnabled(getApplication()));
                return diagnostics(result, SystemClock.elapsedRealtime() - start, false, binding.key);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
        });
    }

    void localPermissionRequired(int label) {
        run(Route.LOCAL, label, () -> string(R.string.homey_local_permission));
    }

    /** Clears the diagnostic history on the same worker that appends test results. */
    void clearResults(Route route) {
        run(route, R.string.homey_clear_results, () -> {
            history.clear();
            results.postValue("");
            return null;
        });
    }

    /** Wakes a pending retry delay. A request already in flight can still complete. */
    void cancel() {
        cancelled.countDown();
    }

    private Binding binding(Route route) throws IOException, GeneralSecurityException, JSONException {
        return route == Route.SIMULATION
                ? new Binding(HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY, demoPhone)
                : storage.read(route);
    }

    private HomeyRestClient client(Route route) {
        return route == Route.SIMULATION ? demo : live;
    }

    private HomeyRestClient client(HomeyRestClient.Transport transport) {
        return new HomeyRestClient(transport, System::currentTimeMillis,
                millis -> cancelled.await(millis, TimeUnit.MILLISECONDS));
    }

    private void run(Route route, int label, Work work) {
        if (isBusy()) return;
        busy.setValue(true);
        cancelled = new CountDownLatch(1);
        Date time = new Date();
        executor.execute(() -> {
            String message;
            try {
                message = work.run();
            } catch (IOException | GeneralSecurityException | JSONException | RuntimeException error) {
                message = string(R.string.homey_storage_error);
            }
            if (message != null) {
                history.addFirst(getApplication().getString(R.string.homey_log,
                        string(label), DateFormat.getDateTimeInstance().format(time), string(routeLabel(route)), message));
                if (history.size() > 20) history.removeLast();
                results.postValue(String.join("\n\n", history));
            }
            busy.postValue(false);
        });
    }

    private String diagnostics(Result result, long elapsed, boolean expected, String key) {
        int outcome = expected ? R.string.homey_expected
                : result.code == Code.OK ? R.string.homey_success : R.string.homey_failed;
        String line = getApplication().getString(R.string.homey_diagnostic, string(outcome),
                result.status == 0 ? "—" : Integer.toString(result.status), elapsed, result.code.name());
        if (result.duplicate != null) {
            line += "\n" + string(result.duplicate ? R.string.homey_duplicate : R.string.homey_new_sample);
        }
        if (result.detail != null) line += "\n" + HomeyRestClient.redact(result.detail, key);
        return line;
    }

    static int routeLabel(Route route) {
        switch (route) {
            case LOCAL: return R.string.homey_local;
            case RELAY: return R.string.homey_relay;
            default: return R.string.homey_simulation;
        }
    }

    private String string(int id) {
        return getApplication().getString(id);
    }

    @Override
    protected void onCleared() {
        cancel();
        executor.shutdownNow();
    }
}
