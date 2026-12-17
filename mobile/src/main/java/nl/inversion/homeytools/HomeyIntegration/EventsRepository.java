package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.os.SystemClock;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.gson.JsonObject;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import nl.inversion.homeytools.HomeyIntegration.EventsProtocol.Event;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

/** Loads assigned Events and exposes sending only for the current Events projection. */
public final class EventsRepository {
    private static EventsRepository live;
    private static EventsRepository simulation;

    final Context app;
    final HomeyConnectionStore store;
    final boolean simulated;
    final EventDispatcher dispatcher;
    private final ExecutorService reads = Executors.newFixedThreadPool(2);
    private final MutableLiveData<View> catalog = new MutableLiveData<>();
    private static final long MIN_REFRESH_INTERVAL_MS = 30_000;
    private long request;
    private long lastSuccessElapsed = -1;
    private long lastSuccessWall;
    private boolean loading;
    private volatile Projection projection;
    private volatile View latest;
    private final CacheGuard cache = new CacheGuard();

    /** Keeps connection secrets outside the view and ties taps to the actual rendered objects. */
    static final class Projection {
        final Connection connection;
        final EventsProtocol.Catalog catalog;

        Projection(Connection connection, EventsProtocol.Catalog catalog) {
            this.connection = connection;
            this.catalog = catalog;
        }

        boolean shows(Event event) {
            for (Event assigned : catalog.events()) if (assigned == event) return true;
            return false;
        }
    }

    /** Storage failure cannot restore trust in the previous on-disk verification. */
    static final class CacheGuard {
        interface Write { void commit() throws Exception; }
        private Connection blocked;

        void persist(Connection current, boolean verified, Write write) throws Exception {
            blocked = current;
            write.commit();
            if (verified) blocked = null;
        }

        boolean blocks(Connection current) { return current.matches(blocked); }
    }

    /** Displayable catalog state. A null list represents an unavailable projection. */
    public static final class View {
        public final List<Event> events;
        public final boolean offline;
        public final boolean syncing;
        public final String result;
        public final long syncedAt;

        View(EventsProtocol.Catalog catalog, boolean offline, boolean syncing, Code result,
                long syncedAt) {
            this.events = catalog == null ? null : catalog.events();
            this.offline = offline;
            this.syncing = syncing;
            this.result = result.name();
            this.syncedAt = catalog == null ? 0 : syncedAt;
        }
    }

    /** Returns the process-scoped live Events repository. */
    public static synchronized EventsRepository get(Context context) {
        if (live == null) live = new EventsRepository(context, false);
        return live;
    }

    /** Returns the isolated Events repository for the configured simulation installation. */
    public static synchronized EventsRepository simulation(Context context) {
        if (simulation == null) simulation = new EventsRepository(context, true);
        return simulation;
    }

    private EventsRepository(Context context, boolean simulated) {
        this.app = context.getApplicationContext();
        this.simulated = simulated;
        this.store = HomeyConnectionStore.forRoute(app, simulated ? Route.SIMULATION : Route.RELAY);
        this.dispatcher = new EventDispatcher(this);
        store.onEventsInstallationChanged(this::installationChanged);
    }

    /** Observes the current projection and safe discovery or recovery status. */
    public LiveData<View> catalog() { return catalog; }

    /** Exposes the status of each event action in the current connection. */
    public LiveData<java.util.Map<String, EventDispatcher.Outcome>> outcomes() { return dispatcher.outcomes(); }

    /** Opens the catalog from memory or verified disk cache, then refreshes when due. */
    public void open() {
        synchronized (store) {
            if (loading) return;
            long now = SystemClock.elapsedRealtime();
            if (projection != null && lastSuccessElapsed >= 0
                    && now - lastSuccessElapsed < MIN_REFRESH_INTERVAL_MS) return;
            startRefresh();
        }
    }

    /** Forces discovery and Events refresh, coalescing an existing request. */
    public void refresh() {
        synchronized (store) {
            if (!loading) startRefresh();
        }
    }

    private void startRefresh() {
        long token = ++request;
        loading = true;
        Projection shown = projection;
        if (shown != null) {
            View previous = latest;
            latest = new View(shown.catalog, previous != null && previous.offline, true,
                    Code.OK, lastSuccessWall);
            catalog.postValue(latest);
        }
        reads.execute(() -> {
            if (shown == null) restoreCache(token);
            load(token);
        });
    }

    /** Reads only a cache verified for the current connection, away from the UI thread. */
    private void restoreCache(long token) {
        synchronized (store) {
            if (token != request || projection != null) return;
            try {
                Connection current = connection();
                if (current != null) {
                    EventsProtocol.Catalog saved = cached(current);
                    if (saved != null && token == request) {
                        projection = new Projection(current, saved);
                        latest = new View(saved, false, true, Code.OK, lastSuccessWall);
                        catalog.postValue(latest);
                    }
                }
            } catch (Exception unavailable) {
                // The normal load path reports storage and connection failures.
            }
        }
    }

    /** Returns the current in-memory display state without reading persistent storage. */
    public View current() { return latest; }

    /** Ignore a lifecycle replay from a superseded request while the new refresh is pending. */
    public boolean isCurrent(View view) { return view == latest; }

    /** Returns the current verified installation scope for persisted UI preferences. */
    public String currentScope(View view) {
        Projection shown = projection;
        return view != null && isCurrent(view) && view.events != null && shown != null
                ? shown.connection.scope : null;
    }

    /** Reserves the exact rendered action immediately, before any asynchronous admission or I/O. */
    public boolean send(Event event) {
        long elapsed = SystemClock.elapsedRealtime();
        long wall = System.currentTimeMillis();
        synchronized (dispatcher) {
            Projection shown = projection;
            return shown != null && shown.shows(event)
                    && dispatcher.submit(shown.connection, event.id(), wall, elapsed);
        }
    }

    /** Restores eligible pending live sends when Android next starts this process. */
    public static void restorePending(Context context) {
        get(context).dispatcher.restore();
    }

    private void installationChanged() {
        ++request;
        loading = false;
        lastSuccessElapsed = -1;
        lastSuccessWall = 0;
        publish(null, null, false, Code.CANCELLED);
        dispatcher.connectionChanged();
    }

    /** A detached snapshot of an established connection and its local generations. */
    static final class Connection {
        final HomeyConnectionStore.Binding binding;
        final String homey, scope, credential;

        Connection(HomeyConnectionStore.Binding binding, JSONObject state, boolean simulated) {
            this(binding, state.optString("homeyId"), state.optString("geofenceBindingEpoch"),
                    state.optString("geofenceCredentialEpoch"), simulated);
        }

        Connection(HomeyConnectionStore.Binding binding, String homey, String generation,
                   String credential, boolean simulated) {
            this.binding = binding;
            this.homey = homey;
            if (homey.isEmpty()) throw new IllegalArgumentException("Unverified Homey identity");
            JsonObject scope = EventsProtocol.tuple(binding.tuple);
            scope.addProperty("mode", simulated ? "simulation" : "live");
            scope.addProperty("homey", homey);
            scope.addProperty("generation", generation);
            this.scope = scope.toString();
            this.credential = credential;
        }

        boolean matches(Connection other) {
            return other != null && scope.equals(other.scope) && credential.equals(other.credential)
                    && Objects.equals(binding.key, other.binding.key);
        }
    }

    Connection connection() throws Exception {
        synchronized (store) {
            if (simulated && HomeyConnectionStore.get(app).hasLiveEventsConnection()) return null;
            JSONObject state = store.installation();
            if (state.has("claim") || state.has("claimConnection")) return null;
            if (simulated && !state.has("binding")) {
                PhoneBindingProtocol.Binding fixture = new PhoneBindingProtocol.Binding(
                        HomeySimulationTransport.PHONE, state.getString("installationId"), 1);
                HomeySimulationTransport.restore(fixture);
                return new Connection(new HomeyConnectionStore.Binding(
                        HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY, fixture),
                        "simulation", "", "", true);
            }
            if (!state.has("binding")) return null;
            Route route = simulated ? Route.SIMULATION : state.optBoolean("automaticRoute") ? Route.RELAY
                    : Route.valueOf(state.getString("route"));
            if (simulated != (route == Route.SIMULATION)) return null;
            HomeyConnectionStore.Binding binding = store.read(route);
            return binding == null || binding.tuple == null ? null : new Connection(binding, state, simulated);
        }
    }

    HomeyRestClient client(HomeyHttpsTransport.Gate gate) {
        HomeyRestClient.Transport transport = simulated
                ? (origin, key, op, body, budget) -> {
                    Reply rejected = gate.reject(op, body != null);
                    return rejected == null ? new HomeySimulationTransport().send(origin, key, op, body, budget) : rejected;
                }
                : new HomeyRoutingTransport(app, store, new HomeyHttpsTransport(gate));
        return new HomeyRestClient(transport, System::currentTimeMillis, Thread::sleep);
    }

    private void load(long token) {
        Connection sent = null;
        try {
            synchronized (store) {
                if (token != request) return;
                if (dispatcher.disabled()) {
                    publish(null, null, false, Code.CANCELLED);
                    return;
                }
                sent = connection();
                if (sent == null) {
                    publish(null, null, false, Code.PHONE_REQUIRED);
                    return;
                }
            }
            Connection current = sent;
            HomeyRestClient client = client((op, writing) -> {
                synchronized (store) {
                    try {
                        return token == request && current.matches(connection()) ? null
                                : new Reply(0, "", Code.CANCELLED);
                    } catch (Exception unavailable) {
                        return new Reply(0, "", Code.STORAGE_ERROR);
                    }
                }
            });
            Reply info = client.exchange(sent.binding.origin, sent.binding.key, Operation.INFO, null, 8000);
            Code discovery = EventsProtocol.discover(info, sent.homey);
            EventsProtocol.Result listed = discovery == Code.OK
                    ? EventsProtocol.list(client.exchange(sent.binding.origin, sent.binding.key, Operation.EVENTS,
                        EventsProtocol.tuple(sent.binding.tuple).toString(), 15000), sent.binding.tuple)
                    : new EventsProtocol.Result(discovery, info.status, null, false, 0);
            synchronized (store) {
                if (!currentRequest(request, token, sent, connection())) {
                    if (token == request) installationChanged();
                    return;
                }
                if (listed.code == Code.OK) {
                    save(sent, listed.catalog, System.currentTimeMillis());
                    lastSuccessElapsed = SystemClock.elapsedRealtime();
                    publish(sent, listed.catalog, false, Code.OK);
                } else if (listed.retryable()) {
                    publish(sent, cached(sent), true, listed.code);
                } else {
                    publish(null, null, false, listed.code);
                    if (projectionMustBeHidden(listed.code)) suspend(sent);
                }
            }
        } catch (Exception unavailable) {
            synchronized (store) {
                if (token == request) publish(null, null, false, Code.STORAGE_ERROR);
            }
        } finally {
            synchronized (store) {
                if (token == request) loading = false;
            }
        }
    }

    /** Rejects a superseded request or response from an earlier credential or binding. */
    static boolean currentRequest(long latest, long requested, Connection sent, Connection current) {
        return latest == requested && sent.matches(current);
    }

    /** Authentication, identity, feature and binding errors revoke the cached verification. */
    static boolean projectionMustBeHidden(Code code) {
        switch (code) {
            case AUTH_REQUIRED: case SCOPE_DENIED: case EVENTS_UNSUPPORTED: case INVALID_RESPONSE:
            case UNKNOWN_DEVICE: case BINDING_REQUIRED: case BINDING_MISMATCH: case DEVICE_UNAVAILABLE:
            case ROUTE_ERROR: case TLS_ERROR: case REDIRECT: case STATE_UNAVAILABLE:
                return true;
            default:
                return false;
        }
    }

    boolean canSubmit(Connection shown, String id) {
        Projection active = projection;
        return active != null && shown.matches(active.connection) && contains(active.catalog, id);
    }

    /** Called under the store monitor after matching the active connection, before outbox cleanup. */
    void rejectProjection(Connection sent, Code code, String eventId) throws Exception {
        if (code == Code.EVENT_NOT_AVAILABLE) {
            ++request;
            Projection active = projection;
            publish(null, null, false, code);
            try {
                // Commit the revocation first. A failed replacement leaves no trusted old list.
                suspend(sent);
                if (active != null && sent.matches(active.connection)) {
                    List<Event> events = new ArrayList<>(active.catalog.events());
                    events.removeIf(event -> event.id().equals(eventId));
                    EventsProtocol.Catalog reduced = new EventsProtocol.Catalog(active.catalog.revision(), events);
                    save(sent, reduced, lastSuccessWall);
                    publish(sent, reduced, false, code);
                }
            } finally {
                long token = ++request;
                reads.execute(() -> load(token));
            }
        } else if (projectionMustBeHidden(code)) {
            ++request;
            publish(null, null, false, code);
            suspend(sent);
        }
    }

    private static boolean contains(EventsProtocol.Catalog events, String id) {
        if (events == null) return false;
        for (Event event : events.events()) if (event.id().equals(id)) return true;
        return false;
    }

    private EventsProtocol.Catalog cached(Connection current) throws Exception {
        if (cache.blocks(current)) return null;
        JSONObject data = store.events(false);
        if (data == null || data.optBoolean("suspended") || !current.scope.equals(data.opt("scope"))
                || !current.credential.equals(data.opt("credential")) || !data.has("catalog")) return null;
        EventsProtocol.Catalog value = EventsProtocol.catalog(
                EventsProtocol.object(data.getString("catalog")));
        lastSuccessWall = Math.max(0, data.optLong("syncedAt", 0));
        return value;
    }

    /** Blocks work admitted under a rejected binding or credential, including recovery after restart. */
    boolean dispatchBlocked(Connection current) throws Exception {
        if (cache.blocks(current)) return true;
        JSONObject data = store.events(false);
        return data != null && current.scope.equals(data.opt("scope"))
                && current.credential.equals(data.opt("credential")) && data.optBoolean("suspended");
    }

    private void suspend(Connection current) throws Exception {
        cache.persist(current, false, () -> store.saveEvents(false, new JSONObject().put("scope", current.scope)
                .put("credential", current.credential).put("suspended", true)));
    }

    private void save(Connection current, EventsProtocol.Catalog value, long syncedAt) throws Exception {
        cache.persist(current, true, () -> store.saveEvents(false, new JSONObject().put("scope", current.scope)
                .put("credential", current.credential)
                .put("syncedAt", syncedAt)
                .put("catalog", EventsProtocol.catalogJson(value).toString())));
        lastSuccessWall = syncedAt;
    }

    private void publish(Connection current, EventsProtocol.Catalog value, boolean offline, Code code) {
        projection = value == null ? null : new Projection(current, value);
        latest = new View(value, offline && value != null, false, code, lastSuccessWall);
        catalog.postValue(latest);
    }
}
