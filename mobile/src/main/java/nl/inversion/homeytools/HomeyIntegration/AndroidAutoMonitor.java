package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;

import androidx.annotation.MainThread;
import androidx.car.app.connection.CarConnection;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** One application-owned registration. All lifecycle operations and emissions run on main. */
final class AndroidAutoMonitor {
    enum Status {
        CONNECTED("connected"), DISCONNECTED("disconnected"), NATIVE("unknown"), UNKNOWN("unknown");

        final String wire;
        Status(String wire) { this.wire = wire; }

        static Status from(Integer type) {
            if (type == null) return UNKNOWN;
            switch (type) {
                case CarConnection.CONNECTION_TYPE_PROJECTION: return CONNECTED;
                case CarConnection.CONNECTION_TYPE_NOT_CONNECTED: return DISCONNECTED;
                case CarConnection.CONNECTION_TYPE_NATIVE: return NATIVE;
                default: return UNKNOWN;
            }
        }
    }

    interface Source { Runnable observe(Consumer<Integer> callback); }
    interface Sink { void observed(String token, Status status, long measured); }

    private final Source source;
    private final LongSupplier clock;
    private final Sink sink;
    private Runnable remove;
    private long revision;
    private String token;
    private Status last;

    /** A new CarConnection forces a new provider query instead of replaying LiveData's last value. */
    AndroidAutoMonitor(Context app, Sink sink) {
        this(callback -> {
            LiveData<Integer> live = new CarConnection(app).getType();
            Observer<Integer> observer = callback::accept;
            try {
                live.observeForever(observer);
            } catch (RuntimeException failed) {
                live.removeObserver(observer);
                throw failed;
            }
            return () -> live.removeObserver(observer);
        }, System::currentTimeMillis, sink);
    }

    AndroidAutoMonitor(Source source, LongSupplier clock, Sink sink) {
        this.source = source;
        this.clock = clock;
        this.sink = sink;
    }

    /** Replace on refresh or generation change. Old provider completions become harmless. */
    @MainThread
    void update(String next, boolean refresh) {
        if (!refresh && next != null && next.equals(token)) return;
        long current = ++revision;
        if (remove != null) {
            try { remove.run(); } catch (IllegalArgumentException alreadyUnregistered) { /* Detached. */ }
            remove = null;
        }
        token = next;
        last = null;
        if (next == null) return;
        try {
            remove = source.observe(value -> emit(current, Status.from(value)));
        } catch (RuntimeException unavailable) {
            emit(current, Status.UNKNOWN);
        }
    }

    /** A missing initial response is unknown. A subsequent real callback is still welcome. */
    @MainThread
    void timeout(long expected) {
        if (last == null && token != null) emit(expected, Status.UNKNOWN);
    }

    long revision() { return revision; }

    private void emit(long expected, Status status) {
        if (revision != expected || last == status) return;
        last = status;
        sink.observed(token, status, clock.getAsLong());
    }
}
