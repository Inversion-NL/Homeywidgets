package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.util.AtomicFile;

import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;

import nl.inversion.homeytools.Tools.BatteryStatus.BatteryMetric;
import nl.inversion.homeytools.Tools.BatteryStatus.BatterySelection;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Owns opt-in, diagnostics and the single in-process automatic upload. */
public final class AutomaticBatteryUpdates {
    static final String PERIODIC = "homey_bound_battery_v1_periodic";
    static final String IMMEDIATE = "homey_bound_battery_v1_immediate";
    static final String SELECTION = "homey_bound_battery_v1_selection";
    private static final Executor CONSENT_WRITES = Executors.newSingleThreadExecutor();
    private static AutomaticBatteryUpdates instance;

    /** Schedules a fresh run to process consent changes. No sample is queued in WorkManager. */
    public static void onPhoneSelectionSaved(Context context, Set<BatteryMetric> removed) {
        AutomaticBatteryUpdates updates = get(context);
        Route route = updates.route();
        long revision = updates.bindingRevision();
        Set<String> names = new LinkedHashSet<>();
        for (BatteryMetric metric : removed) names.add(metric.key);
        CONSENT_WRITES.execute(() -> updates.selectionSaved(route, revision, names));
    }

    /** Returns the process-wide coordinator backed by the application context. */
    static synchronized AutomaticBatteryUpdates get(Context context) {
        if (instance == null) instance = new AutomaticBatteryUpdates(context.getApplicationContext());
        return instance;
    }

    /** Captures the route, protocol and selection revision for a single background job. */
    static final class Run {
        final Route route;
        final long selectionRevision;
        final CountDownLatch cancelled = new CountDownLatch(1);
        boolean pending;
        /** True when the sample carries only withdrawals and can run with collection paused. */
        boolean withdrawalOnly;
        boolean bindingChanged;

        /** Starts a run using the current phone-selection revision. */
        Run(Route route) {
            this.route = route;
            selectionRevision = BatterySelection.phoneRevision();
        }
    }

    private final Context context;
    private final AtomicFile file;
    private JSONObject state;
    private Run active;
    private boolean storageFailed;
    private boolean optOutPending;
    private long bindingRevision;

    /** Loads bounded settings, metric names and counters from the no-backup directory. */
    AutomaticBatteryUpdates(Context context) {
        this.context = context;
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "homey_automatic_battery_v1.json"));
        try {
            state = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        } catch (FileNotFoundException absent) {
            state = new JSONObject();
        } catch (IOException | JSONException invalid) {
            state = new JSONObject();
            storageFailed = true;
        }
    }

    /** Returns the explicitly selected automatic route. */
    synchronized Route route() {
        return Route.valueOf(state.optString("route", Route.SIMULATION.name()));
    }

    /** Returns the periodic scheduling interval in minutes. */
    synchronized int interval() {
        return BatteryStatusScheduler.getIntervalMinutes(context);
    }

    /** Returns effective opt-in, including a pending stop or storage failure. */
    synchronized boolean enabled() {
        return !storageFailed && !optOutPending && state.optBoolean("enabled");
    }

    /** Refreshes the dashboard timestamp when one of the existing upload jobs changes state. */
    public static void observeLastLiveSuccess(Context context, LifecycleOwner owner, LongConsumer result) {
        Context app = context.getApplicationContext();
        WorkManager.getInstance(app).getWorkInfosByTagLiveData(HomeyBatteryUploadWorker.class.getName())
                .observe(owner, work -> readLastLiveSuccess(app, result));
    }

    /** Reads the latest successful real Homey upload off the main thread and returns it on main. */
    public static void readLastLiveSuccess(Context context, LongConsumer result) {
        Context app = context.getApplicationContext();
        CONSENT_WRITES.execute(() -> {
            AutomaticBatteryUpdates updates = get(app);
            long lastSuccess;
            synchronized (updates) {
                lastSuccess = Math.max(updates.number(Route.LOCAL, "lastSuccess"),
                        updates.number(Route.RELAY, "lastSuccess"));
            }
            ContextCompat.getMainExecutor(app).execute(() -> result.accept(lastSuccess));
        });
    }

    /** Resolves the Tools switch off-thread, reflecting Homey consent once the phone is paired. */
    public static void readBatteryToolState(Context context, java.util.function.Consumer<Boolean> result) {
        AutomaticBatteryUpdates updates = get(context);
        CONSENT_WRITES.execute(() -> {
            boolean checked = BatteryStatusScheduler.isEnabled(updates.context);
            try {
                Binding binding = HomeyConnectionStore.get(updates.context).read(Route.RELAY);
                if (binding != null && binding.tuple != null) checked &= updates.enabled() && updates.route() != Route.SIMULATION;
            } catch (IOException | GeneralSecurityException | JSONException unavailable) {
                checked = false;
            }
            result.accept(checked);
        });
    }

    /** Captures the binding generation of the Tools consent prompt. */
    public static long batteryToolRevision(Context context) {
        return get(context).bindingRevision();
    }

    /** Reads whether the server flagged this connection for device repair. */
    synchronized boolean bindingNeedsRepair(Route route) {
        return state.optBoolean(route.name() + "_bindingRepair");
    }

    /** Moves user-authorized Homey sending to the Battery switch in Tools. */
    public static void onBatteryToolChanged(Context context, boolean enabled, long confirmedRevision, Runnable completed) {
        AutomaticBatteryUpdates updates = get(context);
        if (!enabled) updates.suppressSending();
        CONSENT_WRITES.execute(() -> {
            try {
                updates.setFromBatteryTool(enabled, confirmedRevision);
            } finally {
                completed.run();
            }
        });
    }

    /** Saves the Tools choice and keeps the automatic route designated for live pairing. */
    private synchronized void setFromBatteryTool(boolean enabled, long confirmedRevision) {
        if (!enabled || !BatteryStatusScheduler.isEnabled(context)) {
            setEnabled(false);
            return;
        }
        if (bindingRevision != confirmedRevision) return;
        if (route() != Route.RELAY) {
            if (!setEnabled(false) || !configure(Route.RELAY)) return;
        }
        if (setEnabled(true)) {
            scheduleFirstUpload();
        } else if (!sendPaused(Route.RELAY)) {
            // Preserve explicit Tools consent while the user is still selecting battery metrics.
            try {
                Binding binding = HomeyConnectionStore.get(context).read(Route.RELAY);
                if (binding != null && binding.tuple != null && !collectionAllowed()) {
                    put("enabled", true);
                    if (persist()) ensureScheduled();
                }
            } catch (IOException | GeneralSecurityException | JSONException unavailable) {
                // Storage faults leave delivery off.
            }
        }
    }

    /** Reads whether credentials are paused for the displayed live connection. */
    synchronized boolean authFailed(Route route) { return state.optBoolean(authKey(route)); }

    /** Applies the saved Settings interval to already authorized Homey synchronization. */
    public static void onIntervalChanged(Context context) {
        Context app = context.getApplicationContext();
        CONSENT_WRITES.execute(() -> get(app).ensureScheduled());
    }

    /** Reports whether the selected route needs a successful binding repair. */
    synchronized boolean authPaused() {
        return state.optBoolean(authKey(route()));
    }

    /** Returns the selected route's scheduler state or pause reason. */
    synchronized String status() {
        if (storageFailed) return "STORAGE_ERROR";
        if (!enabled()) return "OFF";
        if (authPaused()) return "AUTH_PAUSED";
        if (state.optBoolean(route().name() + "_bindingRepair")) return "BINDING_REQUIRED";
        if (compatibilityPaused()) return "SNAPSHOT_UNSUPPORTED";
        if (active != null) return "RUNNING";
        return collectionAllowed() ? "SCHEDULED" : "COLLECTION_BLOCKED";
    }

    /** Checks local collection and, in legacy mode, the saved phone percentage selection. */
    synchronized boolean collectionAllowed() {
        return BatteryStatusScheduler.isEnabled(context) && !BatterySelection.phoneMetrics(context).isEmpty();
    }

    /** Checks the selected route's saved snapshot 404 pause. */
    synchronized boolean compatibilityPaused() {
        return state.optBoolean(route().name() + "_snapshotUnsupported")
                || state.optBoolean(route().name() + "_bindingRepair");
    }

    /** Stops further sends for the route and persists the need for binding repair. */
    synchronized void pauseAuth(Route route) {
        put(authKey(route), true);
        if (active != null && active.route == route) cancelActive();
        persist();
    }

    /** Checks whether the route has paused due to authentication or binding failures. */
    synchronized boolean sendPaused(Route route) {
        return storageFailed || state.optBoolean(authKey(route)) || state.optBoolean(route.name() + "_bindingRepair")
                || state.optBoolean(route.name() + "_snapshotUnsupported");
    }

    /** Persists a binding-specific pause without clearing credentials or sensor selections. */
    synchronized void observeBindingResult(Route route, Code outcome) {
        if (outcome != Code.UNKNOWN_DEVICE && outcome != Code.BINDING_REQUIRED && outcome != Code.BINDING_MISMATCH) return;
        put(route.name() + "_bindingRepair", true);
        if (active != null && active.route == route) cancelActive();
        persist();
    }

    /** Persists a snapshot compatibility pause for the specified route. */
    synchronized void pauseSnapshot(Route route) {
        put(route.name() + "_snapshotUnsupported", true);
        persist();
    }

    /** Records removed metric names under a still-current binding and schedules a fresh declaration. */
    private synchronized void selectionSaved(Route confirmedRoute, long revision, Set<String> removed) {
        if (route() != confirmedRoute || bindingRevision != revision) return;
        if (!removed.isEmpty()) {
            try {
                Binding binding = HomeyConnectionStore.forRoute(context, confirmedRoute).read(confirmedRoute);
                if (binding != null && HomeyRestClient.phoneId(binding.phoneId)
                        && !remember(confirmedRoute, binding, removed, java.util.Collections.emptySet())) return;
            } catch (IOException | GeneralSecurityException | JSONException error) {
                put(statistic("outcome"), Code.STORAGE_ERROR.name());
                persist();
                return;
            }
        }
        if (!enabled() || authPaused() || compatibilityPaused()) return;
        enqueueSelectionWork(ExistingWorkPolicy.REPLACE);
    }

    /** Starts a fresh upload on opt-in without waiting for the periodic interval. */
    synchronized void scheduleFirstUpload() {
        if (!enabled() || !collectionAllowed() || sendPaused(route())) return;
        enqueueSelectionWork(ExistingWorkPolicy.KEEP);
    }

    /** Reuses the unique selection job and its bounded worker contention retry. */
    private void enqueueSelectionWork(ExistingWorkPolicy policy) {
        work().enqueueUniqueWork(SELECTION, policy,
                new OneTimeWorkRequest.Builder(HomeyBatteryUploadWorker.class)
                        .setInputData(new androidx.work.Data.Builder().putBoolean("selection", true).putBoolean("boundV1", true).build())
                        .build());
    }

    /** Saves the explicit route while automatic sharing is off. */
    synchronized boolean configure(Route route) {
        if (enabled()) return false;
        put("route", route.name());
        return persist();
    }

    /** Returns the token that invalidates consent after a binding change. */
    synchronized long bindingRevision() {
        return bindingRevision;
    }

    /** Enables sharing only for the route and binding revision confirmed by the user. */
    synchronized boolean enableFor(Route confirmedRoute, long confirmedRevision) {
        return route() == confirmedRoute && bindingRevision == confirmedRevision && setEnabled(true);
    }

    /**
     * Persists opt-in or opt-out and starts or cancels WorkManager jobs.
     *
     * @param enabled user-authorized automatic sharing state
     * @return whether the requested state was stored
     */
    synchronized boolean setEnabled(boolean enabled) {
        if (enabled && (!collectionAllowed() || authPaused() || state.optBoolean(route().name() + "_bindingRepair"))) return false;
        if (enabled) {
            try {
                Binding binding = HomeyConnectionStore.forRoute(context, route()).read(route());
                if (binding == null || binding.tuple == null) return false;
            } catch (IOException | GeneralSecurityException | JSONException invalid) {
                return false;
            }
        }
        boolean previouslyEnabled = state.optBoolean("enabled");
        put("enabled", enabled);
        if (enabled) {
            put(route().name() + "_snapshotUnsupported", false);
            if (number("started") < 0) put(statistic("started"), System.currentTimeMillis());
            state.remove(statistic("ended"));
        } else {
            if (previouslyEnabled) put(statistic("ended"), System.currentTimeMillis());
            cancelActive();
        }
        optOutPending = false;
        boolean saved = persist();
        if (enabled && saved) ensureScheduled();
        else {
            work().cancelUniqueWork(PERIODIC);
            work().cancelUniqueWork(IMMEDIATE);
            work().cancelUniqueWork(SELECTION);
        }
        return saved;
    }

    /** Stops new attempts immediately while the opt-out is being stored. */
    synchronized void suppressSending() {
        optOutPending = true;
        cancelActive();
    }

    /** Keeps one unique periodic WorkManager job with the selected interval. */
    synchronized void ensureScheduled() {
        if (!enabled()) return;
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                HomeyBatteryUploadWorker.class, interval(), TimeUnit.MINUTES)
                .setInputData(new androidx.work.Data.Builder().putBoolean("boundV1", true).build())
                .setInitialDelay(interval(), TimeUnit.MINUTES).build();
        work().enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    /** Requests an upload from the dashboard through the existing automatic-sharing consent. */
    public static void requestRunNow(Context context) {
        Context app = context.getApplicationContext();
        CONSENT_WRITES.execute(() -> get(app).runNow());
    }

    /** Requests at most one immediate background run under the current consent. */
    synchronized void runNow() {
        if (!enabled() || authPaused() || compatibilityPaused()
                 || active != null) return;
        work().enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.KEEP,
                new OneTimeWorkRequest.Builder(HomeyBatteryUploadWorker.class)
                        .setInputData(new androidx.work.Data.Builder().putBoolean("boundV1", true).build())
                        .build());
    }

    /** Reserves the active job or returns null when uploads are paused or already running. */
    synchronized Run begin() {
        if (!enabled() || authPaused() || compatibilityPaused()
                 || active != null) return null;
        active = new Run(route());
        return active;
    }

    /** Rechecks age-independent eligibility, including opt-in, collection and selection revision. */
    synchronized boolean canSend(Run run) {
        return active == run && run.cancelled.getCount() != 0 && enabled()
                && !authPaused() && !compatibilityPaused()
                && (collectionAllowed() || !run.pending || run.withdrawalOnly)
                && run.selectionRevision == BatterySelection.phoneRevision();
    }

    /**
     * Records an epoch-millisecond measurement and marks the active job pending.
     * Withdrawals may continue without collection because they contain no readings.
     */
    synchronized boolean sampled(Run run, long when, int level) {
        return sampled(run, when, level, false);
    }

    /**
     * Records an epoch-millisecond measurement and marks the active job pending.
     * Withdrawals may continue without collection because they contain no readings.
     */
    synchronized boolean sampled(Run run, long when, int level, boolean withdrawalOnly) {
        if (!canSend(run) || (!withdrawalOnly && !collectionAllowed())) return false;
        run.withdrawalOnly = withdrawalOnly;
        put(statistic("measurement"), when);
        put(statistic("level"), level);
        run.pending = true;
        return persist();
    }

    /** Counts a WorkManager invocation independently of uploads or HTTP attempts. */
    synchronized void recordTask() {
        if (!enabled()) return;
        Route route = route();
        add(route, "tasks", 1);
        if (number(route, "started") < 0) put(statistic(route, "started"), System.currentTimeMillis());
        persist();
    }

    /** Accumulates HTTP attempts, body bytes and validated outcomes for the original route. */
    synchronized void recordAttempts(Run run, HomeyRestClient.Result response, UploadAttempts attempts) {
        Route route = run.route;
        add(route, "attempts", attempts.count);
        if (attempts.count > 0) {
            if (number(route, "logical") < 0) {
                put(statistic(route, "logical"), number(route, "success") + number(route, "failure"));
            }
            add(route, "logical", 1);
            if (!canSend(run) || response.code == Code.REVOKED_IN_FLIGHT) {
                put(statistic(route, "outcome"), Code.REVOKED_IN_FLIGHT.name());
            }
        }
        add(route, "retries", Math.max(0, attempts.count - 1));
        add(route, "throttled", attempts.throttled);
        add(route, "payloadBytes", attempts.payloadBytes);
        add(route, "metricsSent", attempts.metricsSent);
        if (response.code == Code.EXPIRED) add(route, "expired", 1);
        if (response.code == Code.PARTIAL_UPDATE) add(route, "partial", 1);
        if (response.code == Code.UPDATE_UNCERTAIN || response.code == Code.REVOKED_IN_FLIGHT
                || (attempts.count > 0 && !canSend(run))) add(route, "uncertain", 1);
        if (Boolean.TRUE.equals(response.duplicate)) add(route, "duplicates", 1);
        if (response.code == Code.SNAPSHOT_UNSUPPORTED && !run.bindingChanged) {
            put(route.name() + "_snapshotUnsupported", true);
        }
        persist();
    }

    /** Clears the active sample and persists the final logical outcome and elapsed milliseconds. */
    synchronized void finish(Run run, Code outcome, long duration) {
        if (active != run) return;
        boolean compatibilityResult = outcome == Code.SNAPSHOT_UNSUPPORTED && enabled()
                && run.route == route() && run.cancelled.getCount() != 0 && !run.bindingChanged;
        boolean record = (canSend(run) || compatibilityResult) && outcome != Code.CANCELLED;
        active = null;
        boolean authFailure = !run.bindingChanged
                && (outcome == Code.AUTH_REQUIRED || outcome == Code.SCOPE_DENIED);
        if (authFailure) put(authKey(run.route), true);
        if (!run.bindingChanged && (outcome == Code.UNKNOWN_DEVICE || outcome == Code.BINDING_REQUIRED
                || outcome == Code.BINDING_MISMATCH)) put(run.route.name() + "_bindingRepair", true);
        if (!record) {
            if (authFailure) persist();
            return;
        }
        put(statistic("outcome"), outcome.name());
        if (duration >= 0) {
            put(statistic("duration"), duration);
            add(run.route, "durationTotal", duration);
            add(run.route, "durationCount", 1);
            long minimum = number("durationMin");
            put(statistic("durationMin"), minimum < 0 ? duration : Math.min(minimum, duration));
            put(statistic("durationMax"), Math.max(number("durationMax"), duration));
            if (outcome == Code.OK) {
                long now = System.currentTimeMillis();
                long previous = number("lastSuccess");
                if (previous > 0 && now >= previous) {
                    long gap = now - previous;
                    add(run.route, "gapTotal", gap);
                    add(run.route, "gapCount", 1);
                    put(statistic("gapMax"), Math.max(number("gapMax"), gap));
                }
                put(statistic("success"), number("success") + 1);
                put(statistic("lastSuccess"), now);
            } else {
                put(statistic("failure"), number("failure") + 1);
            }
        }
        persist();
    }

    /** Invalidates upload consent before an owner claim can replace a device binding. */
    synchronized void beforePairing(Route route) throws IOException {
        boolean sameInstallation = (route == Route.SIMULATION) == (route() == Route.SIMULATION);
        if (sameInstallation && (storageFailed || state.optBoolean("enabled")) && !setEnabled(false)) {
            throw new IOException("Automatic upload opt-out could not be saved");
        }
        bindingRevision++;
        if (active != null && active.route == route) active.bindingChanged = true;
    }

    /** Invalidates consent captured during a pending pairing before reopening the route. */
    synchronized void bindingConfirmed(Route route) throws IOException {
        beforePairing(route);
        connectionVerified(route);
    }

    /** Clears repair pauses after a confirmed binding or validated replacement key. */
    synchronized void connectionVerified(Route route) {
        put(authKey(route), false);
        put(route.name() + "_bindingRepair", false);
        put(route.name() + "_snapshotUnsupported", false);
        if (persist() && enabled() && route() == route) ensureScheduled();
    }

    /** Reads a persisted per-route statistic, using zero for outcome counts or minus one when absent. */
    synchronized long number(String name) {
        return number(route(), name);
    }

    /** Reads a persisted per-route statistic, using zero for outcome counts or minus one when absent. */
    synchronized long number(Route route, String name) {
        long fallback = "success".equals(name) || "failure".equals(name) ? 0 : -1;
        return state.optLong(statistic(route, name), fallback);
    }

    /** Increments a bounded per-route aggregate without retaining sample history. */
    private void add(Route route, String name, long delta) {
        put(statistic(route, name), Math.max(0, number(route, name)) + delta);
    }

    /** Returns one only while an eligible automatic sample is pending. */
    synchronized int pending() {
        return active != null && active.pending && canSend(active) ? 1 : 0;
    }

    /** Returns the selected route's last sanitized result code. */
    synchronized String outcome() {
        return state.optString(statistic("outcome"), "—");
    }

    /** Resets counters for the selected route and preserves configuration and withdrawal names. */
    synchronized boolean resetStatistics() {
        for (String name : new String[]{"measurement", "level", "duration", "success", "failure",
                "lastSuccess", "outcome", "tasks", "started", "ended", "attempts", "logical", "retries", "throttled",
                "payloadBytes", "metricsSent", "expired", "partial", "uncertain", "duplicates",
                "gapTotal", "gapCount", "gapMax", "durationTotal", "durationCount", "durationMin", "durationMax"}) {
            state.remove(statistic(name));
        }
        if (enabled()) put(statistic("started"), System.currentTimeMillis());
        return persist();
    }

    /** Builds the storage key that scopes a statistic to one route. */
    private String statistic(String name) {
        return statistic(route(), name);
    }

    /** Builds the storage key that scopes a statistic to one route. */
    private static String statistic(Route route, String name) {
        return route.name() + "_" + name;
    }

    /** Returns metric names that may have reached the same verified origin and phone. */
    synchronized Set<String> exposed(Route route, Binding binding) {
        Set<String> names = new LinkedHashSet<>();
        JSONObject entry = state.optJSONObject("exposure_" + route.name());
        if (entry == null || !scope(binding).equals(entry.optString("binding"))) return names;
        JSONArray stored = entry.optJSONArray("metrics");
        if (stored != null) {
            for (int i = 0; i < stored.length(); i++) {
                String name = stored.optString(i);
                if (BatterySnapshot.NAMES.contains(name)) names.add(name);
            }
        }
        return names;
    }

    /**
     * Durably updates metric names before sending or after a validated withdrawal receipt.
     * No sensor values or request bodies are stored.
     */
    synchronized boolean remember(Route route, Binding binding, Set<String> submitted, Set<String> withdrawn)
            throws JSONException {
        Set<String> names = exposed(route, binding);
        names.addAll(submitted);
        names.removeAll(withdrawn);
        put("exposure_" + route.name(), new JSONObject().put("binding", scope(binding))
                .put("metrics", new JSONArray(names)));
        return persist();
    }

    /** Hashes the origin and paired phone ID to keep withdrawals bound to their destination. */
    private static String scope(Binding binding) {
        try {
            byte[] fingerprint = MessageDigest.getInstance("SHA-256")
                    .digest((binding.origin + "|" + binding.phoneId + "|" + binding.tuple.installationId
                            + "|" + binding.tuple.bindingVersion).getBytes(StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(fingerprint, android.util.Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Drops pending state and wakes the active run's backoff. */
    private void cancelActive() {
        if (active != null) {
            active.pending = false;
            active.cancelled.countDown();
        }
    }

    /** Returns the application's existing WorkManager instance. */
    private WorkManager work() {
        return WorkManager.getInstance(context);
    }

    /** Builds the route-scoped authentication pause key. */
    private static String authKey(Route route) {
        return "auth_" + route.name();
    }

    /** Updates the in-memory state before an atomic persistence operation. */
    private void put(String key, Object value) {
        try {
            state.put(key, value);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Atomically writes the no-backup state. A write failure suppresses subsequent sends. */
    private boolean persist() {
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            byte[] expected = state.toString().getBytes(StandardCharsets.UTF_8);
            stream.write(expected);
            stream.getFD().sync();
            file.finishWrite(stream);
            stream = null;
            if (!java.util.Arrays.equals(expected, file.readFully())) {
                throw new IOException("Automatic delivery settings were not committed");
            }
            storageFailed = false;
            return true;
        } catch (IOException failure) {
            if (stream != null) file.failWrite(stream);
            storageFailed = true;
            put("enabled", false);
            cancelActive();
            return false;
        }
    }
}
