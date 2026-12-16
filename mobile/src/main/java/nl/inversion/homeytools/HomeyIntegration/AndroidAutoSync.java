package nl.inversion.homeytools.HomeyIntegration;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.preference.PreferenceManager;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.Operation;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONObject;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.HomeyIntegration.AndroidAutoState.Attempt;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;
import nl.inversion.homeytools.R;

/** Process-wide projection monitor and independent, binding-scoped sharing consent. */
public final class AndroidAutoSync {
    private static final String ENABLED = "tools_android_auto_enabled";
    private static final String REFRESH = "android-auto-refresh";
    private static final String SEND = "android-auto-delivery";
    private static final Object DELIVERY = new Object();
    private static AndroidAutoSync instance;

    private static volatile boolean instrumentation;

    /** Set before Application.onCreate by the instrumented runner, never by a production Activity. */
    static void disableForInstrumentation() { instrumentation = true; }

    private final Application app;
    private final SharedPreferences preferences;
    private final HomeyConnectionStore store;
    private final ExecutorService changes = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final MutableLiveData<Integer> connection = new MutableLiveData<>();
    private final AndroidAutoMonitor monitor;
    private volatile boolean stopping;
    private String scheduled;
    private Boolean periodic;
    private CountDownLatch query;

    /** Returns the sole owner of the application-context observer. */
    public static synchronized AndroidAutoSync get(Context context) {
        if (instance == null) instance = new AndroidAutoSync((Application) context.getApplicationContext());
        return instance;
    }

    private AndroidAutoSync(Application context) {
        app = context;
        preferences = PreferenceManager.getDefaultSharedPreferences(app);
        store = HomeyConnectionStore.get(app);
        monitor = new AndroidAutoMonitor(app, this::observed);
    }

    /** Public UI data excludes bindings, keys and wire images. */
    public static final class Status {
        public final boolean enabled, paired, pending;
        public final long lastSuccess;
        public final String error;
        private final String generation;

        Status(AndroidAutoState state, String failure) {
            paired = state != null;
            enabled = paired && state.enabled();
            pending = paired && state.pending();
            lastSuccess = paired ? state.number("success") : 0;
            generation = paired ? state.string("generation") + "/" + state.string("token") : "";
            error = paired && failure.isEmpty() ? state.string("error") : failure;
        }
    }

    /** Observes committed consent and synchronization results. */
    public LiveData<Status> status() { return status; }

    /** Observes the same source used by the outbox, including the native local label. */
    public LiveData<Integer> connection() { return connection; }

    /** Reconcile startup, binding changes and key repair without deriving consent from a legacy switch. */
    public void restore() {
        changes.execute(() -> {
            try {
                transact((state, binding, now) -> null, true);
            } catch (Exception failure) {
                storageFailure();
            }
        });
    }

    /** Confirmation belongs to the binding shown when the owner opened the dialog. */
    @androidx.annotation.MainThread
    public void consent(Status shown, boolean enabled) {
        if (instrumentation) return;
        if (!enabled) {
            stopping = true;
            monitor.update(null, false);
        }
        changes.execute(() -> {
            try {
                // Persist a veto first. If interrupted before the encrypted write, restore() completes it.
                boolean vetoSaved = enabled || preferences.edit().putBoolean(ENABLED, false).commit();
                Boolean saved = transact((state, binding, now) -> {
                    if (enabled && !stopping && shown.generation.equals(
                            state.string("generation") + "/" + state.string("token"))) {
                        if (!preferences.edit().putBoolean(ENABLED, true).commit()) {
                            throw new IllegalStateException("Cannot save sharing preference");
                        }
                        state.consent(true, now);
                    }
                    return true;
                }, true);
                if (!vetoSaved && saved == null) storageFailure();
            } catch (Exception failure) {
                storageFailure();
            } finally {
                if (!enabled) stopping = false;
            }
        });
    }

    private void storageFailure() {
        status.postValue(new Status(null, Code.STORAGE_ERROR.name()));
        main.post(() -> monitor.update(null, false));
    }

    /** Never import simulator records, credentials or fixtures into a live request. */
    static boolean live(String route, String homey, Binding binding) {
        return (Route.LOCAL.name().equals(route) || Route.RELAY.name().equals(route))
                && !homey.isEmpty() && !"simulation".equals(homey) && binding != null && binding.tuple != null
                && !HomeySimulationTransport.ORIGIN.equals(binding.origin)
                && !HomeySimulationTransport.KEY.equals(binding.key);
    }

    private interface Change<T> {
        T apply(AndroidAutoState state, Binding binding, long now);
    }

    /** Reads connection and encrypted queue under the same lock. HTTP never holds this lock. */
    private <T> T transact(Change<T> change, boolean publish) throws Exception {
        if (instrumentation) {
            if (publish) status.postValue(new Status(null, ""));
            return null;
        }
        synchronized (store) {
            JSONObject installation = store.installation();
            String route = installation.optString("route");
            String homey = installation.optString("homeyId");
            Binding binding = store.read(Route.LOCAL.name().equals(route) ? Route.LOCAL : Route.RELAY);
            if (!live(route, homey, binding)) {
                if (publish) publish(null, 0);
                return null;
            }
            String generation = homey + "/" + binding.tuple.deviceId + "/" + binding.tuple.installationId
                    + "/" + binding.tuple.bindingVersion + "/" + installation.optString("geofenceBindingEpoch");
            JsonObject saved = JsonParser.parseString(store.androidAuto().toString()).getAsJsonObject();
            String before = saved.toString();
            AndroidAutoState state = new AndroidAutoState(saved, binding.tuple, generation,
                    installation.optString("geofenceCredentialEpoch"));
            long now = System.currentTimeMillis();
            // The old plaintext flag can veto sharing but can never confer it.
            state.reconcile(stopping, preferences.getBoolean(ENABLED, false), now);
            T value = change.apply(state, binding, now);
            state.advance(now);
            if (!before.equals(state.data.toString())) store.saveAndroidAuto(new JSONObject(state.data.toString()));
            if (publish) publish(state, now);
            return value;
        }
    }

    /** Called under the store lock, in commit order. A timer never carries a payload or credential. */
    private void publish(AndroidAutoState state, long now) {
        Status view = new Status(state, "");
        if (stopping && view.enabled) return;
        boolean enabled = view.enabled;
        if (state != null && !enabled && preferences.getBoolean(ENABLED, false)) {
            preferences.edit().putBoolean(ENABLED, false).apply();
        }
        status.postValue(view);
        String token = enabled ? state.string("token") : null;
        main.post(() -> observe(token, false));
        WorkManager work = WorkManager.getInstance(app);
        if (enabled && !Boolean.TRUE.equals(periodic)) {
            work.enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP,
                    new PeriodicWorkRequest.Builder(RefreshWorker.class, 15, TimeUnit.MINUTES)
                            .setInitialDelay(15, TimeUnit.MINUTES).build());
            periodic = true;
        }
        long wait = state == null ? -1 : state.delay(now);
        if (wait < 0) {
            scheduled = null;
            if (!enabled && !Boolean.FALSE.equals(periodic)) {
                work.cancelUniqueWork(REFRESH);
                periodic = false;
            }
            return;
        }
        String key = state.string("token") + "/" + state.string("credential") + "/"
                + (state.head() == null ? "fresh" : state.head().id) + "/" + state.number("due");
        if (state.head() == null && state.enabled() && wait == 0) {
            // Give the observer installed after the barrier the first chance to persist a sample.
            wait = 10_000;
        }
        if (key.equals(scheduled)) return;
        Operation enqueue = work.enqueueUniqueWork(SEND, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(DeliveryWorker.class)
                        .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .setInitialDelay(wait, TimeUnit.MILLISECONDS).build());
        scheduled = key;
        // A crash between cancellation and insertion must not strand an offline withdrawal.
        // Leave the old refresh as a recovery wake-up until WorkManager commits the new job.
        enqueue.getResult().addListener(() -> {
            try {
                enqueue.getResult().get();
                synchronized (store) {
                    if (!enabled && key.equals(scheduled) && !Boolean.FALSE.equals(periodic)) {
                        work.cancelUniqueWork(REFRESH);
                        periodic = false;
                    }
                }
            } catch (Exception failed) {
                synchronized (store) {
                    if (key.equals(scheduled)) {
                        scheduled = null;
                        status.postValue(new Status(state, Code.STORAGE_ERROR.name()));
                    }
                }
            }
        }, changes);
    }

    private void observe(String token, boolean force) {
        if (stopping || !preferences.getBoolean(ENABLED, false)) token = null;
        long before = monitor.revision();
        monitor.update(token, force);
        long revision = monitor.revision();
        if (token == null) connection.setValue(R.string.tools_android_auto_disabled);
        else if (before != revision) {
            main.postDelayed(() -> monitor.timeout(revision), 8000);
        }
    }

    private void observed(String token, AndroidAutoMonitor.Status value, long measured) {
        if (stopping) return;
        switch (value) {
            case CONNECTED: connection.setValue(R.string.tools_android_auto_connected); break;
            case DISCONNECTED: connection.setValue(R.string.tools_android_auto_disconnected); break;
            case NATIVE: connection.setValue(R.string.tools_android_auto_native); break;
            default: connection.setValue(R.string.tools_android_auto_unknown);
        }
        CountDownLatch waiting = query;
        query = null;
        changes.execute(() -> {
            try {
                transact((state, binding, now) -> {
                    state.sample(token, value.wire, measured, now);
                    return null;
                }, true);
                if (waiting != null) waiting.countDown();
            } catch (Exception failure) {
                storageFailure();
            }
        });
    }

    /** Wait off main until the new query's callback has been persisted, including a timeout as unknown. */
    private boolean refresh() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Boolean started = transact((state, binding, now) -> {
            if (!state.enabled() || state.paused()) return false;
            String token = state.string("token");
            main.post(() -> {
                query = done;
                observe(token, true);
            });
            return true;
        }, false);
        if (!Boolean.TRUE.equals(started)) {
            // Recover an interrupted handoff to the withdrawal job without starting a query.
            transact((state, binding, now) -> null, true);
            return true;
        }
        return done.await(12, TimeUnit.SECONDS);
    }

    /** A delivery carries no mutable reference to consent or outbox data. */
    private static final class Delivery {
        final Binding binding;
        final Attempt attempt;
        Delivery(Binding binding, Attempt attempt) {
            this.binding = binding;
            this.attempt = attempt;
        }
    }

    /** Guard both discovery and the actual POST, since permission may change during route verification. */
    private Reply send(Delivery delivery, Worker worker) {
        Attempt sent = delivery.attempt;
        HomeyHttpsTransport https = new HomeyHttpsTransport();
        HomeyRestClient.Transport checked = (origin, key, operation, body, budget) -> {
            try {
                Boolean allowed = transact((state, binding, now) -> sent.current(state)
                        && Objects.equals(key, binding.key) && now >= sent.measured && now < sent.expires, false);
                if (instrumentation || !Boolean.TRUE.equals(allowed) || worker.isStopped() || sent.sharing && (stopping
                        || !preferences.getBoolean(ENABLED, false))) return new Reply(0, "", Code.CANCELLED);
            } catch (Exception failure) {
                return new Reply(0, "", Code.STORAGE_ERROR);
            }
            int remaining = (int) Math.min(budget, sent.expires - System.currentTimeMillis());
            if (remaining <= 0) return new Reply(0, "", Code.EXPIRED);
            return https.send(origin, key, operation, body, remaining);
        };
        HomeyRestClient client = new HomeyRestClient(new HomeyRoutingTransport(app, store, checked),
                System::currentTimeMillis, Thread::sleep);
        return client.exchange(delivery.binding.origin, delivery.binding.key,
                HomeyRestClient.Operation.ANDROID_AUTO, sent.body, 15_000);
    }

    /** Serialize across WorkManager replacements, without delaying a user's local revocation. */
    private boolean deliver(Worker worker) throws Exception {
        synchronized (DELIVERY) {
            if (worker.isStopped()) return true;
            Delivery delivery = transact((state, binding, now) -> {
                state.advance(now);
                if (state.delay(now) != 0) {
                    scheduled = null;
                    return null;
                }
                return new Delivery(binding, state.head());
            }, false);
            if (delivery == null) {
                transact((state, binding, now) -> null, true);
                return true;
            }
            if (delivery.attempt == null) {
                synchronized (store) { scheduled = null; }
                return refresh();
            }
            Reply reply = send(delivery, worker);
            transact((state, binding, now) -> {
                if (delivery.attempt.current(state) && Objects.equals(binding.key, delivery.binding.key)) {
                    scheduled = null;
                    state.complete(delivery.attempt, reply, now, ThreadLocalRandom.current().nextLong(1000));
                }
                return null;
            }, true);
            return true;
        }
    }

    /** Independent 15-minute best-effort refresh, with no battery consent dependency. */
    public static final class RefreshWorker extends Worker {
        public RefreshWorker(Context context, WorkerParameters params) { super(context, params); }
        @Override public Result doWork() {
            try {
                synchronized (DELIVERY) {
                    return isStopped() || get(getApplicationContext()).refresh() ? Result.success() : Result.retry();
                }
            } catch (Exception failure) { return Result.retry(); }
        }
    }

    /** Retries the current durable head, never a payload copied into WorkManager input. */
    public static final class DeliveryWorker extends Worker {
        public DeliveryWorker(Context context, WorkerParameters params) { super(context, params); }
        @Override
        public Result doWork() {
            try {
                return get(getApplicationContext()).deliver(this) ? Result.success() : Result.retry();
            } catch (Exception failure) { return Result.retry(); }
        }
    }
}
