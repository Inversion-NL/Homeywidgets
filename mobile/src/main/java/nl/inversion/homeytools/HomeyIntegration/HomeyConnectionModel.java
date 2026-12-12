package nl.inversion.homeytools.HomeyIntegration;

import android.app.Application;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.BatteryStatus.BatterySelection;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Result;

/**
 * Holds Homey connection and diagnostics state across Activity recreation and serializes explicit actions
 * on a worker thread. Live and simulation bindings are kept separate.
 */
public final class HomeyConnectionModel extends AndroidViewModel {
    enum Auth { SAVED, MISSING, INVALID }

    private interface Work {
        String run() throws IOException, GeneralSecurityException, JSONException;
    }

    final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    final MutableLiveData<String> results = new MutableLiveData<>("");
    final MutableLiveData<String> configuredOrigin = new MutableLiveData<>("");
    final MutableLiveData<String> snapshotPreview = new MutableLiveData<>("");
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile CountDownLatch cancelled = new CountDownLatch(1);
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final HomeyRestClient live;
    private final HomeyRestClient demo = client(new HomeySimulationTransport());
    final MutableLiveData<String> pairingStatus = new MutableLiveData<>("");

    private final MutableLiveData<Boolean> welcomeReady = new MutableLiveData<>(false);

    /** Keeps route selection separate so discovery can supply a verified route later. */
    private static Route welcomeRoute() {
        return Route.RELAY;
    }

    /** Observes the explicitly verified onboarding completion state. */
    public androidx.lifecycle.LiveData<Boolean> welcomeReady() { return welcomeReady; }

    /** Observes whether the onboarding executor is currently handling an action. */
    public androidx.lifecycle.LiveData<Boolean> welcomeBusy() { return busy; }

    /** Observes whether the selected onboarding route already has a verified origin. */
    public androidx.lifecycle.LiveData<String> welcomeOrigin() { return configuredOrigin; }

    /** Observes localized action results that exclude credentials and QR content. */
    public androidx.lifecycle.LiveData<String> welcomeResults() { return results; }

    /** Reads the secure relay record without contacting Homey. */
    public void loadWelcomeConnection() { select(welcomeRoute()); }

    /** Tests the saved relay identity and validates an existing binding when present. */
    public void testWelcomeConnection() {
        Route route = welcomeRoute();
        welcomeReady.setValue(false);
        run(route, R.string.homey_info, () -> {
            Binding connection = binding(route);
            if (connection == null) return string(R.string.homey_config_required);
            boolean paired = pairing(route).verifyConfiguredConnection();
            welcomeReady.postValue(paired);
            return string(paired ? R.string.homey_pair_bound : R.string.welcome_relay_verified);
        });
    }

    /** Resumes pairing with the original persisted request. */
    public void resumeWelcomePairing() {
        welcomeReady.setValue(false);
        recover(welcomeRoute());
    }

    /** Cancels a pending local claim using the existing repair rules. */
    public void cancelWelcomePairing() {
        welcomeReady.setValue(false);
        clear(welcomeRoute());
    }

    /** Creates the Activity-owned model without starting a request. */
    public HomeyConnectionModel(@NonNull Application application) {
        super(application);
        live = client(new HomeyRoutingTransport(application, HomeyConnectionStore.get(application)));
    }

    boolean isBusy() {
        return Boolean.TRUE.equals(busy.getValue());
    }

    /** Loads local route status without sending requests. */
    void select(Route route) {
        configuredOrigin.setValue("");
        snapshotPreview.setValue("");
        if (!isBusy()) run(route, R.string.homey_config, () -> {
            refreshConnection(route);
            return null;
        });
    }

    /** Verifies the independently entered key against vetted QR hints and claims the same owner code. */
    public void pairLive(String code, String key) {
        Route route = Route.RELAY;
        welcomeReady.setValue(false);
        run(route, R.string.homey_phone, () -> {
            PhoneBindingProtocol.PairingCode parsed = PhoneBindingProtocol.scan(code, System.currentTimeMillis());
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            PhonePairing service = pairing(route);
            try {
                boolean localAllowed = android.os.Build.VERSION.SDK_INT < 37
                        || getApplication().checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
                service.stageAutomatic(parsed, key, localAllowed);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
            return finishPairing(route, service);
        });
    }

    /** Pairs the isolated offline fixture with the same claim codec and validator. */
    void pairSimulation() {
        Route route = Route.SIMULATION;
        run(route, R.string.homey_phone, () -> {
            PhonePairing pairing = pairing(route);
            long now = System.currentTimeMillis();
            if (binding(route) == null) {
                pairing.configure(route, HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY);
            }
            pairing.stage(PhoneBindingProtocol.scan(HomeySimulationTransport.ownerCode(now), now), now);
            return finishPairing(route, pairing);
        });
    }

    /** Retries the persisted claim without rescanning or rebuilding its payload. */
    void recover(Route route) {
        run(route, R.string.homey_phone, () -> finishPairing(route, pairing(route)));
    }

    /** Cancels the local pending transaction and directs ambiguous cases to owner repair. */
    void clear(Route route) {
        run(route, R.string.homey_phone, () -> {
            if (binding(route) == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            boolean attempted;
            try {
                attempted = pairing(route).cancelClaim();
                if (attempted) AutomaticBatteryUpdates.get(getApplication()).observeBindingResult(route, Code.BINDING_REQUIRED);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
            refreshConnection(route);
            return string(attempted ? R.string.homey_pair_owner_repair : R.string.homey_pair_cancelled);
        });
    }

    /** Validates and replaces a key without replacing a binding or changing consent. */
    void repairKey(Route route, String candidate) {
        run(route, R.string.homey_config, () -> {
            AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(getApplication());
            if (binding(route) == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            try {
                Boolean available = pairing(route).repairKey(candidate);
                updates.connectionVerified(route);
                refreshConnection(route);
                return string(Boolean.FALSE.equals(available)
                        ? R.string.homey_pair_unavailable : R.string.homey_pair_key_fixed);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
        });
    }

    /** Stops previous consent before any owner claim, then refreshes the confirmed routing state. */
    private String finishPairing(Route route, PhonePairing pairing)
            throws IOException, GeneralSecurityException, JSONException {
        if (binding(route) == null) return string(R.string.homey_config_required);
        if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
        try {
            AutomaticBatteryUpdates.get(getApplication()).beforePairing(route);
            pairing.claim(System.currentTimeMillis());
            AutomaticBatteryUpdates.get(getApplication()).bindingConfirmed(route);
            if (route == welcomeRoute()) welcomeReady.postValue(true);
            return string(R.string.homey_pair_bound);
        } finally {
            HomeyRestClient.releaseBatteryUpload();
            refreshConnection(route);
        }
    }

    /** Returns the pairing transaction service for the explicitly selected transport and record. */
    private PhonePairing pairing(Route route) {
        return new PhonePairing(HomeyConnectionStore.forRoute(getApplication(), route),
                route == Route.SIMULATION ? new HomeySimulationTransport()
                        : new HomeyRoutingTransport(getApplication(), HomeyConnectionStore.get(getApplication())));
    }

    /** Posts only displayable origin and binding state, never keys or QR contents. */
    private void refreshConnection(Route route) throws IOException, GeneralSecurityException, JSONException {
        Binding current = binding(route);
        configuredOrigin.postValue(current == null ? "" : current.origin.toString());
        JSONObject state = HomeyConnectionStore.forRoute(getApplication(), route).installation();
        int label = current == null ? R.string.homey_pair_not_bound
                : state.has("claim") ? R.string.homey_pair_pending
                : current.tuple != null ? R.string.homey_pair_bound : R.string.homey_pair_not_bound;
        String status = string(label);
        if (current != null) {
            String id = HomeyRestClient.redact(state.optString("homeyId"), current.key);
            status = getApplication().getString(R.string.homey_pair_identity_status, id, status);
            if (AutomaticBatteryUpdates.get(getApplication()).sendPaused(route)) {
                status += "\n" + string(R.string.homey_pair_send_paused);
            }
        }
        if (state.optBoolean("automaticRoute") && route != Route.SIMULATION) {
            status += "\n" + HomeyRoutingTransport.status();
        }
        pairingStatus.postValue(status);
    }

    /** Runs a test with the selected authentication variant and records sanitized diagnostics. */
    void test(Route route, int label, Operation operation, Auth auth) {
        run(route, label, () -> {
            Binding binding = binding(route);
            if (binding == null) return string(R.string.homey_config_required);
            String key = auth == Auth.SAVED ? binding.key : auth == Auth.INVALID ? "invalid-test-key" : null;
            long start = SystemClock.elapsedRealtime();
            Result result = client(route).test(binding.origin, key, operation);
            long elapsed = SystemClock.elapsedRealtime() - start;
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

    /** Builds a sanitized preview on the test executor without sending a request. */
    void previewSnapshot(Route route) {
        run(route, R.string.homey_snapshot_preview, () -> {
            Binding binding = snapshotBinding(route);
            if (binding == null || !HomeyRestClient.phoneId(binding.phoneId)) {
                showPreview(null);
                return null;
            }
            showPreview(new SnapshotPublisher(getApplication()).prepare(route, binding));
            return null;
        });
    }

    /** Runs one explicitly requested snapshot under the shared slot and current consent checks. */
    void uploadSnapshot(Route route) {
        run(route, R.string.homey_snapshot_send, () -> {
            Binding binding = snapshotBinding(route);
            if (binding == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.phoneId(binding.phoneId)) return string(R.string.homey_phone_required);
            if (AutomaticBatteryUpdates.get(getApplication()).sendPaused(route)) {
                return string(R.string.homey_pair_send_paused);
            }
            if (!HomeyRestClient.claimBatteryUpload()) return diagnostics(Result.of(Code.BUSY, 0), 0, false, null);
            try {
                if (!stillCurrent(route, binding) || AutomaticBatteryUpdates.get(getApplication()).sendPaused(route)) {
                    return string(R.string.homey_pair_send_paused);
                }
                long revision = BatterySelection.phoneRevision();
                SnapshotPublisher publisher = new SnapshotPublisher(getApplication());
                BatterySnapshot sample = publisher.prepare(route, binding);
                showPreview(sample);
                if (sample == null) return string(R.string.homey_snapshot_empty);
                UploadAttempts attempts = new UploadAttempts();
                long start = SystemClock.elapsedRealtime();
                Result result = publisher.upload(route, binding, sample, client(route),
                        () -> cancelled.getCount() == 0 || revision != BatterySelection.phoneRevision()
                                || (!sample.touched.equals(sample.disabled)
                                    && !BatteryStatusScheduler.isEnabled(getApplication())), attempts);
                AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(getApplication());
                if (result.code == Code.SNAPSHOT_UNSUPPORTED) updates.pauseSnapshot(route);
                updates.observeBindingResult(route, result.code);
                if (result.code == Code.AUTH_REQUIRED || result.code == Code.SCOPE_DENIED) updates.pauseAuth(route);
                String detail = diagnostics(result, SystemClock.elapsedRealtime() - start, false, binding.key);
                if (result.code == Code.SNAPSHOT_UNSUPPORTED) return detail + "\n" + string(R.string.homey_snapshot_unsupported);
                if (result.code == Code.REVOKED_IN_FLIGHT) return detail + "\n" + string(R.string.homey_snapshot_revoked);
                return detail;
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
        });
    }

    /** Performs one explicit protected status read and translates the returned metric states. */
    void readSnapshotStatus(Route route) {
        run(route, R.string.homey_snapshot_status, () -> {
            Binding binding = snapshotBinding(route);
            if (binding == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.phoneId(binding.phoneId)) return string(R.string.homey_phone_required);
            long start = SystemClock.elapsedRealtime();
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            Result result;
            try {
                if (!stillCurrent(route, binding)) return string(R.string.homey_pair_send_paused);
                result = new SnapshotDelivery(client(route), System::currentTimeMillis, Thread::sleep).status(binding);
                if (result.code == Code.AUTH_REQUIRED || result.code == Code.SCOPE_DENIED) {
                    AutomaticBatteryUpdates.get(getApplication()).pauseAuth(route);
                }
                AutomaticBatteryUpdates.get(getApplication()).observeBindingResult(route, result.code);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
            if (result.detail != null) {
                StringBuilder translated = new StringBuilder();
                for (String line : result.detail.split("\n")) {
                    String[] parts = line.split(": ", 2);
                    translated.append(parts[0]).append(": ").append(string(metricState(parts[1]))).append('\n');
                }
                result = new Result(result.code, result.status, result.duplicate, translated.toString().trim());
            }
            return diagnostics(result, SystemClock.elapsedRealtime() - start, false, binding.key);
        });
    }

    /** Maps a validated Homey status ID to its localized label. */
    private static int metricState(String state) {
        switch (state) {
            case "available": return R.string.homey_snapshot_available;
            case "unavailable": return R.string.homey_snapshot_unavailable;
            case "not_shared": return R.string.homey_snapshot_not_shared;
            case "uncertain": return R.string.homey_snapshot_uncertain;
            case "stale": return R.string.homey_snapshot_stale;
            default: return R.string.homey_snapshot_unknown;
        }
    }

    /** Uses a fictional unpaired binding for simulation or the selected saved live binding. */
    private Binding snapshotBinding(Route route) throws IOException, GeneralSecurityException, JSONException {
        return binding(route);
    }

    /** Posts counts, UTF-8 byte size and redacted JSON without adding raw values to diagnostic history. */
    private void showPreview(BatterySnapshot sample) throws JSONException {
        int selected = BatterySelection.phoneMetrics(getApplication()).size();
        if (sample == null) {
            snapshotPreview.postValue(getApplication().getString(R.string.homey_snapshot_counts,
                    selected, 0, selected, 0, 0, 0) + "\n" + string(R.string.homey_snapshot_empty));
            return;
        }
        int included = sample.touched.size() - sample.disabled.size();
        snapshotPreview.postValue(getApplication().getString(R.string.homey_snapshot_counts,
                selected, sample.available, selected - sample.available, included,
                sample.disabled.size(), sample.bytes) + "\n\n" + sample.preview());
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

    /** Checks that a read made before acquiring the send slot still matches the delivery configuration. */
    private boolean stillCurrent(Route route, Binding previous)
            throws IOException, GeneralSecurityException, JSONException {
        Binding current = binding(route);
        return current != null && current.tuple != null && previous.tuple != null
                && current.origin.equals(previous.origin) && current.key.equals(previous.key)
                && current.tuple.deviceId.equals(previous.tuple.deviceId)
                && current.tuple.installationId.equals(previous.tuple.installationId)
                && current.tuple.bindingVersion == previous.tuple.bindingVersion;
    }

    /** Loads the pairing owned by the selected transport. */
    private Binding binding(Route route) throws IOException, GeneralSecurityException, JSONException {
        return HomeyConnectionStore.forRoute(getApplication(), route).read(route);
    }

    private HomeyRestClient client(Route route) {
        return route == Route.SIMULATION ? demo : live;
    }

    private HomeyRestClient client(HomeyRestClient.Transport transport) {
        return new HomeyRestClient(transport, System::currentTimeMillis,
                millis -> cancelled.await(millis, TimeUnit.MILLISECONDS));
    }

    /** Serializes explicit UI operations and publishes only safe localized errors. */
    private void run(Route route, int label, Work work) {
        if (isBusy()) return;
        busy.setValue(true);
        cancelled = new CountDownLatch(1);
        Date time = new Date();
        executor.execute(() -> {
            String message;
            try {
                message = work.run();
            } catch (PhonePairing.Rejected rejection) {
                message = pairingError(rejection);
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

    /** Presents safe actionable pairing and repair categories in the UI language. */
    private String pairingError(PhonePairing.Rejected rejection) {
        switch (rejection.getMessage()) {
            case "LOCAL_PERMISSION_REQUIRED": return string(R.string.homey_local_permission);
            case "HTTP_401": case "HTTP_403": return string(R.string.homey_auto_auth);
            case "PAIRING_EXPIRED": case "PAIRING_CONSUMED": case "PAIRING_MISMATCH":
            case "BINDING_REQUIRED": case "BINDING_MISMATCH": case "UNKNOWN_DEVICE":
            case "CLAIM_RETRY_EXHAUSTED": return string(R.string.homey_pair_owner_repair);
            case "HTTP_429": case "RETRY_WAIT":
                return string(R.string.homey_pair_wait);
            default: return string(R.string.homey_failed) + " · " + rejection.getMessage();
        }
    }

    /** Formats a validated protocol outcome using safe diagnostic values. */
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
