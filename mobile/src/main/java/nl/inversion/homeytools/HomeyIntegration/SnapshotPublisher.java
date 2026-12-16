package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONException;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.Tools.BatteryStatus.BatteryMetric;
import nl.inversion.homeytools.Tools.BatteryStatus.BatterySelection;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Result;

/** Builds a fresh request and remembers only which fields may need withdrawal. */
final class SnapshotPublisher {
    private final Context context;
    private final AutomaticBatteryUpdates updates;

    /** Uses the existing battery reader and destination-scoped consent ledger. */
    SnapshotPublisher(Context context) {
        this.context = context;
        updates = AutomaticBatteryUpdates.get(context);
    }

    /**
     * Builds a fresh snapshot from one selected phone reading and any pending withdrawals.
     * Returns null when no eligible reading or withdrawal exists.
     */
    BatterySnapshot prepare(Route route, Binding binding) throws JSONException {
        Set<BatteryMetric> selected = BatterySelection.phoneMetrics(context);
        Set<String> disabled = updates.exposed(route, binding);
        for (BatteryMetric metric : selected) disabled.remove(metric.key);
        if (!BatteryStatusScheduler.isEnabled(context)) selected = Collections.emptySet();
        if (selected.isEmpty() && disabled.isEmpty()) return null;
        BatteryReading reading = selected.isEmpty() ? null : route == Route.SIMULATION
                ? HomeySimulationTransport.reading() : BatteryReading.read(context);
        return fromReading(binding, selected, disabled, reading);
    }

    /** Uses a real measurement timestamp or creates a fresh disable-only declaration when there is no reading. */
    static BatterySnapshot fromReading(Binding binding, Set<BatteryMetric> selected, Set<String> disabled,
                                       BatteryReading reading) throws JSONException {
        if (reading == null || reading.timestamp <= 0) {
            if (disabled.isEmpty()) return null;
            return new BatterySnapshot(binding.tuple, System.currentTimeMillis(), null,
                    Collections.emptySet(), disabled);
        }
        return new BatterySnapshot(binding.tuple, reading.timestamp, reading, selected, disabled);
    }

    /**
     * Persists potential exposure before the first attempt and acknowledges withdrawals after validated success.
     * Keeps backoff responsive to the supplied cancellation predicate.
     */
    Result upload(Route route, Binding binding, BatterySnapshot sample, HomeyRestClient client,
                  BooleanSupplier cancelled, UploadAttempts attempts) throws JSONException {
        if (cancelled.getAsBoolean()) return Result.of(Code.CANCELLED, 0);
        Set<String> submitted = new LinkedHashSet<>(sample.touched);
        submitted.removeAll(sample.disabled);
        if (!updates.remember(route, binding, submitted, Collections.emptySet())) {
            return Result.of(Code.STORAGE_ERROR, 0);
        }
        SnapshotDelivery delivery = new SnapshotDelivery(client, System::currentTimeMillis, millis -> {
            long until = SystemClock.elapsedRealtime() + millis;
            while (!cancelled.getAsBoolean()) {
                long remaining = until - SystemClock.elapsedRealtime();
                if (remaining <= 0) break;
                Thread.sleep(Math.min(remaining, 100));
            }
        });
        Result response = delivery.upload(binding, sample, cancelled, attempts);
        if (response.code == Code.OK && !sample.disabled.isEmpty()) {
            updates.remember(route, binding, Collections.emptySet(), sample.disabled);
        }
        return response;
    }
}
