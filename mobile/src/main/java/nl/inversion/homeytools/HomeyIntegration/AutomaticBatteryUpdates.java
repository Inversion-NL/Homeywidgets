package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.util.AtomicFile;

import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.BatteryStatus.BatterySelection;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Owns opt-in, diagnostics and the single in-process automatic upload. */
final class AutomaticBatteryUpdates {
    static final String PERIODIC = "homey_poc_battery_periodic";
    static final String IMMEDIATE = "homey_poc_battery_immediate";
    private static AutomaticBatteryUpdates instance;

    static synchronized AutomaticBatteryUpdates get(Context context) {
        if (instance == null) instance = new AutomaticBatteryUpdates(context.getApplicationContext());
        return instance;
    }

    static final class Run {
        final Route route;
        final CountDownLatch cancelled = new CountDownLatch(1);
        boolean pending;
        boolean bindingChanged;

        Run(Route route) {
            this.route = route;
        }
    }

    private final Context context;
    private final AtomicFile file;
    private JSONObject state;
    private Run active;
    private boolean storageFailed;
    private boolean optOutPending;
    private long bindingRevision;

    AutomaticBatteryUpdates(Context context) {
        this.context = context;
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "homey_poc_automatic_battery.json"));
        try {
            state = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        } catch (FileNotFoundException absent) {
            state = new JSONObject();
        } catch (IOException | JSONException invalid) {
            state = new JSONObject();
            storageFailed = true;
        }
    }

    synchronized Route route() {
        return Route.valueOf(state.optString("route", Route.SIMULATION.name()));
    }

    synchronized int interval() {
        return state.optInt("interval", 15);
    }

    synchronized boolean enabled() {
        return !storageFailed && !optOutPending && state.optBoolean("enabled");
    }

    synchronized boolean authPaused() {
        return state.optBoolean(authKey(route()));
    }

    synchronized String status() {
        if (storageFailed) return "STORAGE_ERROR";
        if (!enabled()) return "OFF";
        if (authPaused()) return "AUTH_PAUSED";
        if (!collectionAllowed()) return "COLLECTION_BLOCKED";
        return active == null ? "SCHEDULED" : "RUNNING";
    }

    boolean collectionAllowed() {
        return BatteryStatusScheduler.isEnabled(context) && BatterySelection.isPhonePercentageSelected(context);
    }

    synchronized boolean configure(Route route, int minutes) {
        if (enabled()) return false;
        put("route", route.name());
        put("interval", minutes);
        return persist();
    }

    synchronized long bindingRevision() {
        return bindingRevision;
    }

    synchronized boolean enableFor(Route confirmedRoute, long confirmedRevision) {
        return route() == confirmedRoute && bindingRevision == confirmedRevision && setEnabled(true);
    }

    synchronized boolean setEnabled(boolean enabled) {
        if (enabled && (!collectionAllowed() || authPaused())) return false;
        put("enabled", enabled);
        if (!enabled) cancelActive();
        optOutPending = false;
        boolean saved = persist();
        if (enabled && saved) ensureScheduled();
        else {
            work().cancelUniqueWork(PERIODIC);
            work().cancelUniqueWork(IMMEDIATE);
        }
        return saved;
    }

    synchronized void suppressSending() {
        optOutPending = true;
        cancelActive();
    }

    synchronized void ensureScheduled() {
        if (!enabled()) return;
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                HomeyBatteryUploadWorker.class, interval(), TimeUnit.MINUTES)
                .setInitialDelay(interval(), TimeUnit.MINUTES).build();
        work().enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    synchronized void runNow() {
        if (!enabled() || authPaused() || !collectionAllowed() || active != null) return;
        work().enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.KEEP,
                new OneTimeWorkRequest.Builder(HomeyBatteryUploadWorker.class).build());
    }

    synchronized Run begin() {
        if (!enabled() || authPaused() || !collectionAllowed() || active != null) return null;
        active = new Run(route());
        return active;
    }

    synchronized boolean canSend(Run run) {
        return active == run && run.cancelled.getCount() != 0 && enabled()
                && !authPaused() && collectionAllowed();
    }

    synchronized boolean sampled(Run run, long when, int level) {
        if (!canSend(run)) return false;
        put(statistic("measurement"), when);
        put(statistic("level"), level);
        run.pending = true;
        return persist();
    }

    synchronized void finish(Run run, Code outcome, long duration) {
        if (active != run) return;
        boolean record = canSend(run) && outcome != Code.CANCELLED;
        active = null;
        boolean authFailure = !run.bindingChanged
                && (outcome == Code.AUTH_REQUIRED || outcome == Code.SCOPE_DENIED);
        if (authFailure) put(authKey(run.route), true);
        if (!record) {
            if (authFailure) persist();
            return;
        }
        put(statistic("outcome"), outcome.name());
        if (duration >= 0) {
            put(statistic("duration"), duration);
            if (outcome == Code.OK) {
                put(statistic("success"), number("success") + 1);
                put(statistic("lastSuccess"), System.currentTimeMillis());
            } else {
                put(statistic("failure"), number("failure") + 1);
            }
        }
        persist();
    }

    synchronized void saveBinding(Route route, Binding binding)
            throws IOException, GeneralSecurityException, JSONException {
        changeBinding(route);
        HomeyConnectionStore store = HomeyConnectionStore.get(context);
        if (binding == null) store.clear(route);
        else store.write(route, binding);
    }

    private void changeBinding(Route route) throws IOException {
        if (route == route() && (storageFailed || state.optBoolean("enabled")) && !setEnabled(false)) {
            throw new IOException("Automatic upload opt-out could not be saved");
        }
        bindingRevision++;
        if (active != null && active.route == route) active.bindingChanged = true;
    }

    synchronized void connectionVerified(Route route) {
        if (!state.optBoolean(authKey(route))) return;
        put(authKey(route), false);
        persist();
    }

    synchronized long number(String name) {
        long fallback = "success".equals(name) || "failure".equals(name) ? 0 : -1;
        return state.optLong(statistic(name), fallback);
    }

    synchronized int pending() {
        return active != null && active.pending && canSend(active) ? 1 : 0;
    }

    synchronized String outcome() {
        return state.optString(statistic("outcome"), "—");
    }

    synchronized boolean resetStatistics() {
        for (String name : new String[]{"measurement", "level", "duration", "success", "failure", "lastSuccess", "outcome"}) {
            state.remove(statistic(name));
        }
        return persist();
    }

    private String statistic(String name) {
        return route().name() + "_" + name;
    }

    private void cancelActive() {
        if (active != null) {
            active.pending = false;
            active.cancelled.countDown();
        }
    }

    private WorkManager work() {
        return WorkManager.getInstance(context);
    }

    private static String authKey(Route route) {
        return "auth_" + route.name();
    }

    private void put(String key, Object value) {
        try {
            state.put(key, value);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private boolean persist() {
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(state.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
            storageFailed = false;
            return true;
        } catch (IOException failure) {
            file.failWrite(stream);
            storageFailed = true;
            put("enabled", false);
            cancelActive();
            return false;
        }
    }
}
