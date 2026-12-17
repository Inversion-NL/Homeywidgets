package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.containers.LocationInfo;

/** Bridges Android monitoring, encrypted transactions, and best-effort WorkManager delivery. */
public final class GeofenceRestIntegration {
    private static final String DELIVERY = "homey_geofence_delivery";
    private static final String REFRESH = "homey_geofence_refresh";
    private static final String WAKE = "homey_geofence_retry";
    /** Preference key for the configurable event TTL in minutes. */
    public static final String PREF_TTL = "pref_geofenceRestTtlMinutes";
    private static final ExecutorService LOCAL = Executors.newSingleThreadExecutor();
    private static final Object DELIVERY_LOCK = new Object();
    // Accessed only by the serialized delivery path, never by a UI or storage transaction.
    private static String supportedGeneration;
    private static String supportedCredential;
    private static String supportedHomey;

    /** Utility class. */
    private GeofenceRestIntegration() { }

    /** Reconciles local intent off the caller thread and schedules only pending work. */
    public static void schedule(Context context) {
        Context app = context.getApplicationContext();
        LOCAL.execute(() -> reconcileAndSchedule(app));
    }

    /** Processes explicit consent transitions in order, even during an older in-flight sync. */
    public static void onConsentChanged(Context context, boolean enabled) {
        Context app = context.getApplicationContext();
        LOCAL.execute(() -> {
            try {
                transact(app, enabled, (geo, live, state, now) -> state.next(now));
            } catch (Exception storageFailure) {
                enqueueDelivery(app);
            }
            reconcileAndSchedule(app);
        });
    }

    /** Observes WorkManager state to refresh the settings summary without polling Homey. */
    public static void observeDelivery(Context context, androidx.lifecycle.LifecycleOwner owner, Runnable changed) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(DELIVERY)
                .observe(owner, work -> changed.run());
    }

    /** Persists a callback for the current monitoring session before completing the service start. */
    public static void reportTransitions(Context context, List<String> requestIds, String presence,
                                         long receivedAt, Runnable finished) {
        Context app = context.getApplicationContext();
        LOCAL.execute(() -> {
            try {
                transact(app, (geo, live, state, now) -> {
                    String token = geo.monitorToken();
                    if (token != null) {
                        String prefix = token + "/";
                        for (String requestId : requestIds) {
                            if (requestId.startsWith(prefix)) {
                                state.observe(requestId.substring(prefix.length()), presence, receivedAt, geo.eventTtlMs());
                            }
                        }
                    }
                    return null;
                });
                reconcileAndSchedule(app);
            } catch (Exception storageFailure) {
                enqueueDelivery(app);
            } finally {
                finished.run();
            }
        });
    }

    /** Publishes a localized UI status token asynchronously without making a network request. */
    public static void readStatus(Context context, java.util.function.Consumer<String> consumer) {
        Context app = context.getApplicationContext();
        LOCAL.execute(() -> {
            String result;
            try {
                result = transact(app, (geo, live, state, now) -> state.status(now));
                if (result == null) result = "unpaired";
            } catch (HomeyConnectionStore.GeofenceHistoryLost lost) {
                result = "repair";
            } catch (Exception error) {
                result = "error";
            }
            String status = result;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> consumer.accept(status));
        });
    }

    /** Read-only snapshot for the existing Settings diagnostics entry. */
    public static void readDiagnostics(Context context, java.util.function.Consumer<Diagnostics> consumer) {
        Context app = context.getApplicationContext();
        com.google.common.util.concurrent.ListenableFuture<List<androidx.work.WorkInfo>> work =
                WorkManager.getInstance(app).getWorkInfosForUniqueWork(REFRESH);
        work.addListener(() -> {
            long next = 0;
            try {
                for (androidx.work.WorkInfo item : work.get()) {
                    long earliest = item.getNextScheduleTimeMillis();
                    if (earliest != Long.MAX_VALUE && earliest > 0) next = earliest;
                }
            } catch (Exception unavailable) {
                // A missing schedule estimate does not hide local diagnostics.
            }
            final long estimated = next;
            HomeyConnectionStore storage = HomeyConnectionStore.get(app);
            Diagnostics snapshot;
            long revision;
            synchronized (storage) {
                snapshot = diagnosticsSnapshot(app, estimated);
                revision = storage.installationRevision();
            }
            androidx.core.content.ContextCompat.getMainExecutor(app).execute(() -> {
                if (revision == storage.installationRevision()) consumer.accept(snapshot);
            });
        }, LOCAL);
    }

    private static Diagnostics diagnosticsSnapshot(Context app, long estimated) {
        try {
            Diagnostics result = transact(app, null, false, (geo, live, state, now) -> {
                GeoUtil.Monitoring monitor = geo.monitoring();
                List<FenceDiagnostics> rows = new ArrayList<>();
                for (LocationInfo fence : geo.getLocations()) {
                    rows.add(new FenceDiagnostics(fence, monitor, state, now));
                }
                return new Diagnostics(state.status(now), state.lastRefresh(), estimated, rows);
            });
            return result == null ? Diagnostics.unavailable("unpaired") : result;
        } catch (HomeyConnectionStore.GeofenceHistoryLost lost) {
            return Diagnostics.unavailable("repair");
        } catch (Exception unavailable) {
            return Diagnostics.unavailable("error");
        }
    }

    /** Local diagnostic values for one bound installation, with no wire payload or credentials. */
    public static final class Diagnostics {
        public final String syncStatus;
        public final long lastRefresh, nextRefresh;
        public final List<FenceDiagnostics> fences;

        private Diagnostics(String syncStatus, long lastRefresh, long nextRefresh, List<FenceDiagnostics> fences) {
            this.syncStatus = syncStatus;
            this.lastRefresh = lastRefresh;
            this.nextRefresh = nextRefresh;
            this.fences = java.util.Collections.unmodifiableList(fences);
        }

        private static Diagnostics unavailable(String status) {
            return new Diagnostics(status, 0, 0, java.util.Collections.emptyList());
        }
    }

    /** Reported values are historical snapshots, with separate timestamps for send and acknowledgement. */
    public static final class FenceDiagnostics {
        public final String name, local, desired, attempted, confirmed, unknownReason, syncStatus;
        public final boolean monitoring;
        public final long callbackAt, attemptedAt, confirmedAt, confirmedReportedAt;

        private FenceDiagnostics(LocationInfo fence, GeoUtil.Monitoring monitor, GeofenceState state, long now) {
            name = fence.getName();
            monitoring = fence.isEnabled() && monitor.ready;
            JsonObject history = state.diagnosticSnapshot(fence.getId());
            JsonObject report = state.desiredReport(fence.getId());
            JsonObject sent = GeofenceState.object(history, "attempted");
            JsonObject receipt = GeofenceState.object(history, "confirmed");
            local = GeofenceState.string(history, "observed");
            desired = GeofenceState.string(report, "state");
            attempted = GeofenceState.string(sent, "state");
            confirmed = GeofenceState.string(receipt, "state");
            callbackAt = GeofenceState.number(history, "callbackAt");
            attemptedAt = GeofenceState.number(history, "attemptedAt");
            confirmedAt = GeofenceState.number(history, "confirmedAt");
            confirmedReportedAt = GeofenceState.number(receipt, "reportedAt");
            syncStatus = state.fenceSyncStatus(fence.getId(), now);
            if (!fence.isEnabled()) unknownReason = "disabled";
            else if (!monitoring) unknownReason = monitor.token == null ? "inactive" : "registering";
            else if (now - GeofenceState.number(report, "reportedAt") >= GeofenceState.FRESH_MS
                    || GeofenceState.number(report, "reportedAt") > now + 30_000) unknownReason = "stale";
            else if ("unknown".equals(desired)) {
                unknownReason = "stale".equals(GeofenceState.string(history, "unknownReason")) ? "stale" : "baseline";
            } else unknownReason = "";
        }
    }

    /** Returns fresh, trusted observations from the local bound snapshot without writing or sending. */
    public static void readPresence(Context context, java.util.function.Consumer<java.util.Map<String, String>> consumer) {
        Context app = context.getApplicationContext();
        LOCAL.execute(() -> {
            java.util.Map<String, String> presence = java.util.Collections.emptyMap();
            try {
                java.util.Map<String, String> snapshot = transact(app, null, false,
                        (geo, live, state, now) -> state.knownPresence(
                                geo.isMonitoringContinuous() ? geo.monitorToken() : null, now));
                if (snapshot != null) presence = snapshot;
            } catch (Exception unavailable) {
                // A missing or unreadable local snapshot leaves presence unknown.
            }
            java.util.Map<String, String> result = presence;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> consumer.accept(result));
        });
    }

    /** Reconciles opt-out and schedules one delivery chain plus an independent freshness job. */
    private static void reconcileAndSchedule(Context context) {
        try {
            Boolean pending = transact(context, (geo, live, state, now) -> {
                GeofenceState.Attempt attempt = state.next(now);
                setWake(context, state.wakeAt(now), now);
                return attempt != null;
            });
            // Freshness work is meaningful only for an active bound installation. Avoid waking
            // an unpaired or repaired installation every 15 minutes.
            Boolean bound = transact(context, (geo, live, state, now) -> true);
            if (Boolean.TRUE.equals(bound)) {
                ensureRefresh(context);
            } else {
                WorkManager.getInstance(context).cancelUniqueWork(REFRESH);
            }
            if (Boolean.TRUE.equals(pending)) enqueueDelivery(context);
        } catch (HomeyConnectionStore.GeofenceHistoryLost lost) {
            // Recover only with an explicitly confirmed new binding.
        } catch (Exception error) {
            enqueueDelivery(context);
        }
    }

    /** Coalesces delivery signals into a single network-constrained task. */
    private static void enqueueDelivery(Context context) {
        WorkManager.getInstance(context).enqueueUniqueWork(DELIVERY, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(DeliveryWorker.class)
                        .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build());
    }

    /** Schedules a single replaceable retry/expiry wakeup at the persisted deadline. */
    private static void setWake(Context context, long at, long now) {
        if (at <= now) return;
        WorkManager.getInstance(context).enqueueUniqueWork(WAKE, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(WakeWorker.class)
                        .setInitialDelay(at - now, TimeUnit.MILLISECONDS).build());
    }

    /** Refreshes monitored presence even when battery uploads are disabled. */
    private static void ensureRefresh(Context context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(RefreshWorker.class, 15, TimeUnit.MINUTES).build());
    }

    /** Runs a small transaction against current binding and local configuration. Never performs HTTP. */
    private static <T> T transact(Context context, Transaction<T> change) throws Exception {
        return transact(context, null, change);
    }

    /** Applies a captured consent transition or the current persisted preference. */
    private static <T> T transact(Context context, Boolean consent, Transaction<T> change) throws Exception {
        return transact(context, consent, true, change);
    }

    /** Prepares a reconciled snapshot and optionally persists it under the storage lock. */
    private static <T> T transact(Context context, Boolean consent, boolean persist, Transaction<T> change)
            throws Exception {
        HomeyConnectionStore storage = HomeyConnectionStore.get(context);
        synchronized (storage) {
            JSONObject installation = storage.installation();
            if (HomeyConnectionStore.Route.SIMULATION.name().equals(installation.opt("route"))) return null;
            HomeyConnectionStore.Route route = HomeyConnectionStore.Route.LOCAL.name().equals(installation.opt("route"))
                    ? HomeyConnectionStore.Route.LOCAL : HomeyConnectionStore.Route.RELAY;
            HomeyConnectionStore.Binding binding = storage.read(route);
            if (binding == null || binding.tuple == null) return null;
            Live live = new Live(binding, installation);
            JSONObject previous = storage.geofences(live.generation.identity());
            JsonObject data = JsonParser.parseString(previous.toString()).getAsJsonObject();
            String before = data.toString();
            GeofenceState state = new GeofenceState(data);
            GeoUtil geo = new GeoUtil(context);
            long now = System.currentTimeMillis();
            // Geofence REST synchronization is mandatory; consent is no longer user-configurable.
            boolean sharing = true;
            List<GeofenceState.Fence> fences = new ArrayList<>();
            List<LocationInfo> locations = geo.getLocations();
            for (LocationInfo fence : locations) {
                String name = fence.getName() == null ? "" : fence.getName().trim();
                fences.add(new GeofenceState.Fence(fence.getId(), name, fence.isEnabled(),
                        fence.getLatLng().latitude + "/" + fence.getLatLng().longitude + "/" + fence.getRadius()));
            }
            state.configure(live.generation, sharing, fences, geo.monitorToken(locations), now);
            boolean credentialChanged = !live.credential.equals(GeofenceState.string(data, "credentialEpoch"));
            if (credentialChanged) {
                state.repaired();
                data.addProperty("credentialEpoch", live.credential);
            }
            if (credentialChanged || !live.homey.equals(GeofenceState.string(data, "diagnosticHomey"))) {
                state.clearDiagnostics();
                data.addProperty("diagnosticHomey", live.homey);
            }
            T result = change.run(geo, live, state, now);
            if (persist && !before.equals(data.toString())) storage.saveGeofences(new JSONObject(data.toString()));
            return result;
        }
    }

    /** A local transaction callback. */
    private interface Transaction<T> {
        /** Reads or mutates the current state without network access. */
        T run(GeoUtil geo, Live live, GeofenceState state, long now);
    }

    /** Captures the current binding and authentication generation. */
    private static final class Live {
        final HomeyConnectionStore.Binding binding;
        final GeofenceState.Generation generation;
        final String homey, credential;

        /** Reads the binding and credential epoch from the same locked installation. */
        Live(HomeyConnectionStore.Binding binding, JSONObject installation) {
            this.binding = binding;
            this.generation = new GeofenceState.Generation(binding.tuple.deviceId, binding.tuple.installationId,
                    binding.tuple.bindingVersion, installation.optString("geofenceBindingEpoch"));
            this.homey = installation.optString("homeyId");
            this.credential = installation.optString("geofenceCredentialEpoch");
        }
    }

    /** Contains only the request and current transport identity for one attempt. */
    private static final class Delivery {
        final GeofenceState.Attempt attempt;
        final Live live;

        /** Detaches the request and destination from mutable storage. */
        Delivery(GeofenceState.Attempt attempt, Live live) {
            this.attempt = attempt;
            this.live = live;
        }
    }

    /** Uses current verified routing and confirms advertised protocol support before sharing names. */
    private static HomeyRestClient.Reply send(Context context, Delivery delivery) {
        Live live = delivery.live;
        HomeyRestClient client = new HomeyRestClient(new HomeyRoutingTransport(context,
                HomeyConnectionStore.get(context)), System::currentTimeMillis, Thread::sleep);
        if (!live.generation.identity().equals(supportedGeneration)
                || !live.credential.equals(supportedCredential) || !live.homey.equals(supportedHomey)) {
            HomeyRestClient.Reply info = client.exchange(live.binding.origin, live.binding.key,
                    HomeyRestClient.Operation.INFO, null, 8_000);
            if (info.status != 200 || info.transportFailure != null) return info;
            try {
                JSONObject body = HomeyRestClient.strictObject(info.body);
                if (!Integer.valueOf(1).equals(body.opt("protocolVersion"))
                        || !HomeyRestClient.APP_ID.equals(body.opt("appId"))
                        || !live.homey.equals(body.opt("homeyId"))) {
                    return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.ROUTE_ERROR);
                }
                JSONArray features = body.optJSONArray("features");
                boolean supported = false;
                for (int i = 0; features != null && i < features.length(); i++) {
                    supported |= "geofences.v1".equals(features.opt(i));
                }
                if (!supported) return new HomeyRestClient.Reply(503, null, null, "900", 0);
                supportedGeneration = live.generation.identity();
                supportedCredential = live.credential;
                supportedHomey = live.homey;
            } catch (Exception invalidInfo) {
                return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.INVALID_RESPONSE);
            }
        }
        if (GeofenceDelivery.deadlineMs(delivery.attempt, System.currentTimeMillis()) == 0) {
            return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.EXPIRED);
        }
        try {
            Boolean current = transact(context, (geo, actual, state, now) ->
                    sameConnection(live, actual) && state.reserve(delivery.attempt, now));
            if (!Boolean.TRUE.equals(current)) {
                return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.CANCELLED);
            }
        } catch (Exception storageError) {
            return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.CANCELLED);
        }
        int deadline = GeofenceDelivery.deadlineMs(delivery.attempt, System.currentTimeMillis());
        if (deadline == 0) return new HomeyRestClient.Reply(0, null, HomeyRestClient.Code.EXPIRED);
        return client.exchange(live.binding.origin, live.binding.key,
                delivery.attempt.event() ? HomeyRestClient.Operation.GEOFENCE_EVENT
                        : HomeyRestClient.Operation.GEOFENCE_SYNC, delivery.attempt.body, deadline);
    }

    /** Rejects a response from an old binding or credential before committing any changes. */
    private static boolean sameConnection(Live sent, Live current) {
        return sent.generation.identity().equals(current.generation.identity())
                && sent.homey.equals(current.homey)
                && sent.credential.equals(current.credential)
                && Objects.equals(sent.binding.key, current.binding.key);
    }

    /** Drains available work serially without holding the installation monitor while HTTP runs. */
    public static final class DeliveryWorker extends Worker {
        /** Created by WorkManager for the protected REST outbox. */
        public DeliveryWorker(Context context, WorkerParameters parameters) { super(context, parameters); }

        /** Sends bounded batches; expired and delayed entries never block other eligible fences. */
        @Override public Result doWork() {
            Context context = getApplicationContext();
            synchronized (DELIVERY_LOCK) {
                try {
                    for (int i = 0; i < 16 && !isStopped(); i++) {
                        Delivery delivery = transact(context, (geo, live, state, now) -> {
                            GeofenceState.Attempt attempt = state.next(now);
                            setWake(context, state.wakeAt(now), now);
                            return attempt == null ? null : new Delivery(attempt, live);
                        });
                        if (delivery == null) return Result.success();
                        GeofenceDelivery.deliver(delivery.attempt, attempt -> send(context, delivery),
                                (attempt, outcome, delay) -> {
                                    try {
                                        transact(context, (geo, actual, state, now) -> {
                                            if (sameConnection(delivery.live, actual)) {
                                                state.complete(attempt, outcome, now, delay);
                                            }
                                            return null;
                                        });
                                    } catch (Exception failure) {
                                        throw new IllegalStateException("Geofence receipt storage failed", failure);
                                    }
                                }, System::currentTimeMillis,
                                () -> ThreadLocalRandom.current().nextLong(250));
                    }
                    if (!isStopped()) reconcileAndSchedule(context);
                    return Result.success();
                } catch (HomeyConnectionStore.GeofenceHistoryLost lost) {
                    return Result.success();
                } catch (Exception storageFailure) {
                    return Result.retry();
                }
            }
        }
    }

    /** Rechecks durable retry/expiry state without itself needing a network constraint. */
    public static final class WakeWorker extends Worker {
        /** Created by WorkManager for a persisted backoff deadline. */
        public WakeWorker(Context context, WorkerParameters parameters) { super(context, parameters); }

        /** Signals the protected delivery worker when a request becomes eligible. */
        @Override public Result doWork() {
            reconcileAndSchedule(getApplicationContext());
            return Result.success();
        }
    }

    /** Refreshes only trustworthy last-known presence without querying location. */
    public static final class RefreshWorker extends Worker {
        /** Created by WorkManager for the best-effort presence interval. */
        public RefreshWorker(Context context, WorkerParameters parameters) { super(context, parameters); }

        /** Persists silent reports and keeps retry scheduling alive across reboot. */
        @Override public Result doWork() {
            Context context = getApplicationContext();
            try {
                new android.os.Handler(android.os.Looper.getMainLooper())
                        .post(() -> new GeoUtil(context).startGeofences());
                transact(context, (geo, live, state, now) -> {
                    GeoUtil.Monitoring monitor = geo.monitoring();
                    state.periodicRefresh(monitor.token, monitor.ready, now);
                    return null;
                });
                reconcileAndSchedule(context);

                return Result.success();
            } catch (HomeyConnectionStore.GeofenceHistoryLost lost) {
                WorkManager.getInstance(context).cancelUniqueWork(REFRESH);
                return Result.success();
            } catch (Exception failure) {
                return Result.retry();
            }
        }
    }
}
