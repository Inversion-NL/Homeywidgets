package nl.inversion.homeytools.HomeyIntegration;

import android.os.SystemClock;
import android.provider.Settings;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.HomeyIntegration.EventsQueue.Entry;
import nl.inversion.homeytools.HomeyIntegration.EventsRepository.Connection;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

/** Direct Events dispatcher and shared reservation owner for one installation namespace. */
public final class EventDispatcher {
    private static final long INITIAL_RESCUE_DELAY_MS = 1000;
    private static final int REQUEST_BUDGET_MS = 15_000;
    private static volatile boolean instrumentation;

    public enum Status { SENDING, QUEUED, ACCEPTED, FAILED, EXPIRED, PARTIAL, UNKNOWN }

    /** The result of one conscious action. An ACK confirms Homey's handoff only. */
    public static final class Outcome {
        public final Status status;
        public final String reason;
        public final boolean duplicate;

        Outcome(Status status, String reason, boolean duplicate) {
            this.status = status;
            this.reason = reason;
            this.duplicate = duplicate;
        }
    }

    private final EventsRepository repository;
    private final HomeyConnectionStore store;
    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
    private final EventsQueue.Reservations running = new EventsQueue.Reservations();
    private final Actions actions = new Actions();
    private final MutableLiveData<Map<String, Outcome>> outcomes = new MutableLiveData<>();
    private JSONObject simulatedQueue;

    EventDispatcher(EventsRepository repository) {
        this.repository = repository;
        this.store = repository.store;
    }

    static void disableForInstrumentation() { instrumentation = true; }

    LiveData<Map<String, Outcome>> outcomes() { return outcomes; }

    /** Active actions survive row replacement, admission delays and recovery. No disk I/O under this lock. */
    static final class Actions {
        private final Map<String, Outcome> recent = new LinkedHashMap<>();

        synchronized Outcome begin(String id) {
            if (active(id)) return null;
            return update(id, Status.SENDING, "", false);
        }

        synchronized boolean active(String id) {
            Outcome last = recent.get(id);
            return last != null && (last.status == Status.SENDING || last.status == Status.QUEUED);
        }

        synchronized Outcome update(String id, Status status, String reason, boolean duplicate) {
            Outcome value = new Outcome(status, reason, duplicate);
            recent.remove(id);
            recent.put(id, value);
            if (recent.size() > 100) {
                for (String key : recent.keySet()) {
                    if (!active(key)) {
                        recent.remove(key);
                        break;
                    }
                }
            }
            return value;
        }

        synchronized Map<String, Outcome> snapshot() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(recent));
        }
    }

    synchronized void connectionChanged() {
        actions.recent.clear();
        outcomes.postValue(Collections.emptyMap());
        if (!repository.simulated) restore();
    }

    synchronized boolean submit(Connection shown, String id, long wall, long elapsed) {
        Outcome pending = actions.begin(id);
        if (pending == null) return false;
        outcomes.postValue(actions.snapshot());
        executor.execute(() -> admit(shown, id, wall, elapsed, pending));
        return true;
    }

    private synchronized void failAdmission(String id, Outcome pending, Code reason) {
        if (actions.recent.get(id) == pending) publish(id, Status.FAILED, reason.name(), false);
    }

    private void admit(Connection shown, String id, long wall, long elapsed, Outcome pending) {
        Entry entry;
        try {
            synchronized (store) {
                synchronized (this) {
                    if (actions.recent.get(id) != pending) return;
                }
                if (disabled() || !shown.matches(repository.connection()) || !repository.canSubmit(shown, id)
                        || repository.dispatchBlocked(shown)) {
                    failAdmission(id, pending, Code.CANCELLED);
                    return;
                }
                EventsQueue queue = read(shown);
                boolean existing = queue.containsEvent(id);
                if (prune(queue)) save(queue, shown);
                if (existing) {
                    if (queue.containsEvent(id)) publish(id, Status.QUEUED, "", false);
                    return;
                }
                int boot = boot();
                EventsProtocol.Trigger trigger = EventsProtocol.trigger(shown.binding.tuple, id, newId(),
                        wall, Math.addExact(wall, EventsProtocol.WINDOW_MS));
                entry = new Entry(newId(), trigger, elapsed, boot);
                if (remaining(entry) == 0) {
                    publish(id, Status.EXPIRED, Code.EXPIRED.name(), false);
                    return;
                }
                if (queue.entries.size() >= EventsQueue.CAPACITY) {
                    publish(id, Status.FAILED, "QUEUE_FULL", false);
                    return;
                }
                queue.entries.add(entry);
                save(queue, shown);
                // The initial attempt stays SENDING. QUEUED is reserved for recovery and retries.
            }
        } catch (Exception failed) {
            failAdmission(id, pending, Code.STORAGE_ERROR);
            return;
        }
        if (!repository.simulated) {
            executor.execute(() -> enqueueRecovery(entry, INITIAL_RESCUE_DELAY_MS));
        }
        attempt(entry.token, 0);
    }

    /** Reconciles journal entries after process restart or a local binding change. */
    void restore() {
        if (disabled()) return;
        executor.execute(() -> {
            try {
                synchronized (store) {
                    if (store.events(true) == null) return;
                    Connection current = repository.connection();
                    if (current == null) {
                        store.saveEvents(true, new JSONObject());
                        return;
                    }
                    EventsQueue queue = read(current);
                    boolean changed = prune(queue);
                    if (changed || queue.entries.isEmpty()) save(queue, current);
                    for (Entry entry : queue.entries) {
                        if (!running.contains(entry.token)) {
                            publish(entry.trigger.eventId, Status.QUEUED, "", false);
                            schedule(entry);
                        }
                    }
                }
            } catch (Exception failure) {
                // Storage uncertainty never authorizes a send.
            }
        });
    }

    private boolean prune(EventsQueue queue) {
        boolean changed = false;
        for (Entry entry : new ArrayList<>(queue.entries)) {
            if (running.contains(entry.token) || !entry.reserved && remaining(entry) > 0) continue;
            queue.entries.remove(entry);
            changed = true;
            finishInterrupted(entry);
        }
        return changed;
    }

    /** Claims the persisted action once for either the foreground executor or WorkManager. */
    void attempt(String token, int expectedAttempts) {
        attempt(token, expectedAttempts, () -> false);
    }

    void attempt(String token, int expectedAttempts, java.util.function.BooleanSupplier stopped) {
        if (disabled() || stopped.getAsBoolean() || !HomeyRestClient.phoneId(token)) return;
        Connection current = null;
        Entry entry = null;
        boolean owner = false;
        try {
            synchronized (store) {
                current = repository.connection();
                if (current == null) return;
                EventsQueue queue = read(current);
                entry = running.acquire(queue, token, expectedAttempts);
                if (entry == null) return;
                try {
                    if (entry.reserved || remaining(entry) == 0 || repository.dispatchBlocked(current)) {
                        queue.entries.remove(entry);
                        save(queue, current);
                        finishInterrupted(entry);
                        return;
                    }
                    if (elapsed() < entry.due) {
                        scheduleInProcess(entry);
                        return;
                    }
                    entry.reserve();
                    save(queue, current);
                    owner = true;
                    publish(entry.trigger.eventId, Status.SENDING, "", false);
                } finally {
                    if (!owner) running.release(token);
                }
            }
            delivery(current, entry, stopped);
        } catch (Exception failed) {
            if (entry != null) {
                synchronized (store) {
                    publishIfCurrent(current, entry.trigger.eventId, Status.UNKNOWN, Code.STORAGE_ERROR.name());
                }
            }
        } finally {
            if (owner) running.release(token);
        }
    }

    private void delivery(Connection sent, Entry entry, java.util.function.BooleanSupplier cancelled) throws Exception {
        HomeyRestClient client = repository.client(new HomeyHttpsTransport.Gate() {
            @Override
            public Reply reject(Operation operation, boolean writingBody) {
                if (cancelled.getAsBoolean()) return stopped(Code.CANCELLED);
                return checkSend(sent, entry, operation == Operation.EVENTS_TRIGGER && writingBody);
            }

            @Override
            public int budget(int requested) {
                return (int) Math.min(requested, remaining(entry));
            }
        });
        int budget = (int) Math.min(REQUEST_BUDGET_MS, remaining(entry));
        Reply reply = budget == 0 ? stopped(Code.EXPIRED) : client.exchange(sent.binding.origin,
                sent.binding.key, Operation.EVENTS_TRIGGER, entry.trigger.body, budget);
        EventsProtocol.Result result = EventsProtocol.acknowledgement(reply, sent.binding.tuple, entry.trigger);
        synchronized (store) {
            if (!sent.matches(repository.connection())) return;
            // A failed journal write must never bypass the server's rejection.
            try {
                repository.rejectProjection(sent, result.code, entry.trigger.eventId);
            } catch (Exception storageFailure) {
                // In-memory revocation takes effect before the protected cache write.
            }
            EventsQueue queue = read(sent);
            Entry saved = queue.find(entry.token);
            if (saved == null || !saved.reserved || saved.attempts != entry.attempts) return;
            boolean uncertain = saved.handoff && result.uncertain();
            long nowElapsed = elapsed();
            long available = saved.remaining(System.currentTimeMillis(), nowElapsed, boot());
            boolean retryWindowClosed = false;
            if (result.retryable() && saved.attempts < EventsQueue.MAX_ATTEMPTS) {
                long after = SnapshotDelivery.retryAfter(reply.retryAfter, System.currentTimeMillis());
                long delay = EventsQueue.retryDelay(saved.attempts, after, ThreadLocalRandom.current().nextLong(250));
                if (delay < available) {
                    saved.queue(nowElapsed + delay, uncertain);
                    save(queue, sent);
                    publish(saved.trigger.eventId, Status.QUEUED, result.code.name(), false);
                    schedule(saved);
                    return;
                }
                retryWindowClosed = true;
            }
            queue.entries.remove(saved);
            EventsProtocol.Result terminal = result;
            if (result.retryable() && (available == 0 || retryWindowClosed) && !uncertain) {
                terminal = new EventsProtocol.Result(Code.EXPIRED, result.httpStatus, null, false, 0);
            }
            Status status = EventsQueue.terminal(terminal, saved.uncertain, saved.handoff);
            try {
                save(queue, sent);
            } catch (Exception storageFailure) {
                // The persisted reservation cannot be replayed. Keep the actual ACK or uncertainty.
            }
            cancelRecovery(saved.token);
            publish(saved.trigger.eventId, status, terminal.code.name(), result.duplicate);
        }
    }

    /** Records possible network handoff before the first byte can leave the authenticated transport. */
    private Reply checkSend(Connection sent, Entry entry, boolean write) {
        synchronized (store) {
            try {
                if (remaining(entry) == 0) return stopped(Code.EXPIRED);
                if (!sent.matches(repository.connection()) || repository.dispatchBlocked(sent)) {
                    return stopped(Code.CANCELLED);
                }
                if (write) {
                    EventsQueue queue = read(sent);
                    Entry saved = queue.find(entry.token);
                    if (saved == null || !saved.reserved || saved.attempts != entry.attempts || saved.handoff) {
                        return stopped(Code.CANCELLED);
                    }
                    saved.handoff = true;
                    save(queue, sent);
                }
                return remaining(entry) == 0 ? stopped(Code.EXPIRED) : null;
            } catch (Exception failed) {
                return stopped(Code.STORAGE_ERROR);
            }
        }
    }

    private void finishInterrupted(Entry entry) {
        cancelRecovery(entry.token);
        Status status = entry.handoff || entry.uncertain ? Status.UNKNOWN
                : remaining(entry) == 0 ? Status.EXPIRED : Status.FAILED;
        publish(entry.trigger.eventId, status, status == Status.EXPIRED ? Code.EXPIRED.name()
                : "INTERRUPTED", false);
    }

    private void schedule(Entry entry) {
        scheduleInProcess(entry);
        if (!repository.simulated) {
            long delay = Math.max(0, entry.due - elapsed());
            executor.execute(() -> enqueueRecovery(entry, delay));
        }
    }

    private void scheduleInProcess(Entry entry) {
        int attempts = entry.attempts;
        executor.schedule(() -> attempt(entry.token, attempts), Math.max(0, entry.due - elapsed()),
                TimeUnit.MILLISECONDS);
    }

    private void enqueueRecovery(Entry entry, long delay) {
        if (remaining(entry) <= delay) return;
        try {
            Data input = new Data.Builder().putString(EventRetryWorker.TOKEN, entry.token)
                    .putInt(EventRetryWorker.ATTEMPTS, entry.attempts).build();
            OneTimeWorkRequest work = new OneTimeWorkRequest.Builder(EventRetryWorker.class)
                    .setInputData(input)
                    .addTag("events-" + entry.token)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build();
            synchronized (store) {
                if (!actions.active(entry.trigger.eventId)) return;
                WorkManager.getInstance(repository.app).enqueueUniqueWork(
                        "events-" + entry.token + "-" + entry.attempts, ExistingWorkPolicy.KEEP, work);
            }
        } catch (RuntimeException unavailable) {
            // Foreground delivery and recovery on the next process start remain available.
        }
    }

    /** Don't wake for a recovery attempt after the foreground dispatcher has already finished. */
    private void cancelRecovery(String token) {
        if (repository.simulated) return;
        try {
            WorkManager.getInstance(repository.app).cancelAllWorkByTag("events-" + token);
        } catch (RuntimeException unavailable) {
            // A stale request will still have to claim its exact persisted token.
        }
    }

    private void publishIfCurrent(Connection sent, String id, Status status, String reason) {
        try {
            if (sent != null && sent.matches(repository.connection())) publish(id, status, reason, false);
        } catch (Exception unavailable) {
            // The old action cannot publish into an unverified connection.
        }
    }

    private synchronized void publish(String id, Status state, String reason, boolean duplicate) {
        actions.update(id, state, reason, duplicate);
        outcomes.postValue(actions.snapshot());
    }

    private EventsQueue read(Connection connection) throws Exception {
        JSONObject data = repository.simulated ? simulatedQueue : store.events(true);
        return EventsQueue.read(data == null ? null : EventsProtocol.object(data.toString()), connection);
    }

    private void save(EventsQueue queue, Connection connection) throws Exception {
        JSONObject data = new JSONObject(queue.json(connection).toString());
        if (repository.simulated) simulatedQueue = data;
        else store.saveEvents(true, data);
    }

    private long remaining(Entry entry) {
        return entry.remaining(System.currentTimeMillis(), elapsed(), boot());
    }

    private int boot() {
        try {
            return Settings.Global.getInt(repository.app.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException inaccessible) {
            return -1;
        }
    }

    boolean disabled() { return instrumentation && !repository.simulated; }

    private static long elapsed() { return SystemClock.elapsedRealtime(); }

    private static String newId() { return UUID.randomUUID().toString(); }

    private static Reply stopped(Code code) { return new Reply(0, "", code); }
}
