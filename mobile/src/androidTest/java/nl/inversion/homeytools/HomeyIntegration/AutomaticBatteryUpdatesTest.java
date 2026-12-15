package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import org.junit.Test;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import nl.inversion.homeytools.Utils.BatteryStatusUtil;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeFalse;

/** Exercises real WorkManager scheduling exclusively with the offline transport. */
public class AutomaticBatteryUpdatesTest {
    /** Exercises bound snapshots, one periodic job, consent changes and persisted aggregates without a live binding. */
    @Test
    public void simulationSchedulesOnceAndSupportsReloadOptOutAndAuthRecovery() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File file = new File(context.getNoBackupFilesDir(), "homey_automatic_battery_v1.json");
        assumeFalse(file.exists());
        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(context);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String collection = BatteryStatusUtil.PREF_ENABLED;
        String metrics = "battery_homey_metrics";
        boolean previousCollection = preferences.getBoolean(collection, true);
        boolean hadCollection = preferences.contains(collection);
        Set<String> previousMetrics = preferences.getStringSet(metrics, null);

        try {
            assertFalse(updates.enabled());
            HomeyConnectionStore storage = HomeyConnectionStore.forRoute(context, Route.SIMULATION);
            if (storage.read(Route.SIMULATION) == null) {
                PhonePairing pairing = new PhonePairing(storage, new HomeySimulationTransport());
                pairing.configure(Route.SIMULATION, HomeySimulationTransport.ORIGIN, HomeySimulationTransport.KEY);
                long now = System.currentTimeMillis();
                pairing.stage(PhoneBindingProtocol.scan(HomeySimulationTransport.ownerCode(now), now), now);
                pairing.claim(now);
            }
            assertTrue(updates.configure(Route.SIMULATION));
            preferences.edit().putBoolean(collection, true).remove(metrics).commit();
            assertFalse(updates.setEnabled(true));
            preferences.edit().putStringSet(metrics, Collections.singleton("phone/battery_percent")).commit();
            long revision = updates.bindingRevision();
            assertFalse(updates.enableFor(Route.RELAY, revision));
            assertFalse(updates.enableFor(Route.SIMULATION, revision + 1));
            assertTrue(updates.enableFor(Route.SIMULATION, revision));
            updates.ensureScheduled();
            WorkManager manager = WorkManager.getInstance(context);
            List<WorkInfo> periodic = manager.getWorkInfosForUniqueWork(AutomaticBatteryUpdates.PERIODIC)
                    .get(5, TimeUnit.SECONDS);
            assertEquals(1, periodic.stream().filter(info -> !info.getState().isFinished()).count());

            assertTrue(HomeyRestClient.claimBatteryUpload());
            try {
                updates.runNow();
                long workDeadline = android.os.SystemClock.elapsedRealtime() + 15_000;
                boolean finished = false;
                while (android.os.SystemClock.elapsedRealtime() < workDeadline) {
                    List<WorkInfo> immediate = manager.getWorkInfosForUniqueWork(AutomaticBatteryUpdates.IMMEDIATE)
                            .get(5, TimeUnit.SECONDS);
                    if (!immediate.isEmpty() && immediate.stream().allMatch(info -> info.getState().isFinished())) {
                        finished = true;
                        break;
                    }
                    Thread.sleep(100);
                }
                assertTrue(finished);
                assertEquals(0, updates.number("success"));
                assertEquals(0, updates.pending());
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }

            // A fresh opt-in also requests delivery before the first periodic interval.
            updates.scheduleFirstUpload();
            long deadline = android.os.SystemClock.elapsedRealtime() + 15_000;
            while (updates.number("success") == 0 && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(100);
            }
            assertEquals(1, updates.number("success"));
            assertEquals(0, updates.number("failure"));
            assertEquals(0, updates.pending());

            AutomaticBatteryUpdates reloaded = new AutomaticBatteryUpdates(context);
            assertTrue(reloaded.enabled());
            assertEquals(Route.SIMULATION, reloaded.route());
            assertEquals(1, reloaded.number("success"));

            AutomaticBatteryUpdates.Run pending = updates.begin();
            assertNotNull(pending);
            assertTrue(updates.sampled(pending, System.currentTimeMillis(), 78));
            assertEquals(1, updates.pending());
            assertTrue(updates.setEnabled(false));
            assertEquals(0, updates.pending());
            assertFalse(updates.canSend(pending));
            assertEquals(0, pending.cancelled.getCount());
            updates.finish(pending, Code.OK, 10);
            assertEquals(1, updates.number("success"));

            assertTrue(updates.setEnabled(true));
            AutomaticBatteryUpdates.Run unauthorized = updates.begin();
            assertNotNull(unauthorized);
            updates.finish(unauthorized, Code.AUTH_REQUIRED, 10);
            assertTrue(updates.authPaused());
            assertNull(updates.begin());
            assertTrue(new AutomaticBatteryUpdates(context).authPaused());
            updates.connectionVerified(Route.SIMULATION);
            assertFalse(updates.authPaused());
            updates.resetStatistics();
            assertEquals(0, updates.number("success"));
            assertEquals(-1, updates.number("lastSuccess"));

            assertTrue(updates.setEnabled(false));
            assertTrue(updates.configure(Route.RELAY));
            assertEquals(0, updates.number("failure"));

            assertTrue(updates.configure(Route.SIMULATION));

            java.util.Set<String> all = new java.util.HashSet<>();
            for (String name : BatterySnapshot.NAMES) all.add("phone/" + name);
            preferences.edit().putStringSet(metrics, all).commit();
            assertTrue(updates.setEnabled(true));
            AutomaticBatteryUpdates.requestRunNow(context);
            long snapshotDeadline = android.os.SystemClock.elapsedRealtime() + 15_000;
            while (updates.number("success") == 0 && android.os.SystemClock.elapsedRealtime() < snapshotDeadline) {
                Thread.sleep(100);
            }
            assertEquals(1, updates.number("success"));
            assertEquals(1, updates.number("attempts"));
            assertEquals(13, updates.number("metricsSent"));
            assertTrue(updates.number("payloadBytes") > 0);
            AutomaticBatteryUpdates persisted = new AutomaticBatteryUpdates(context);
            assertEquals(13, persisted.number("metricsSent"));

            HomeyConnectionStore.Binding simulated = storage.read(Route.SIMULATION);
            SnapshotPublisher publisher = new SnapshotPublisher(context);
            preferences.edit().putStringSet(metrics, Collections.emptySet()).commit();
            BatterySnapshot withdrawal = publisher.prepare(Route.SIMULATION, simulated);
            assertNotNull(withdrawal);
            assertEquals(BatterySnapshot.NAMES, withdrawal.disabled);
            preferences.edit().putBoolean(collection, false).commit();
            BatterySnapshot whileCollectionOff = publisher.prepare(Route.SIMULATION, simulated);
            assertNotNull(whileCollectionOff);
            assertEquals(whileCollectionOff.touched, whileCollectionOff.disabled);
            preferences.edit().putBoolean(collection, true).commit();
            preferences.edit().putStringSet(metrics, Collections.singleton("phone/battery_percent")).commit();
            BatterySnapshot optedBackIn = publisher.prepare(Route.SIMULATION, simulated);
            assertNotNull(optedBackIn);
            assertFalse(optedBackIn.disabled.contains("battery_percent"));
            updates.pauseSnapshot(Route.SIMULATION);
            assertTrue(new AutomaticBatteryUpdates(context).compatibilityPaused());
            assertNull(updates.begin());
            assertTrue(updates.setEnabled(false));
            assertTrue(updates.setEnabled(true));
            assertFalse(updates.compatibilityPaused());
        } finally {
            updates.setEnabled(false);
            updates.configure(Route.SIMULATION);

            updates.connectionVerified(Route.SIMULATION);
            updates.resetStatistics();
            SharedPreferences.Editor restore = preferences.edit();
            if (hadCollection) restore.putBoolean(collection, previousCollection);
            else restore.remove(collection);
            if (previousMetrics != null) restore.putStringSet(metrics, previousMetrics);
            else restore.remove(metrics);
            restore.commit();
            java.nio.file.Files.deleteIfExists(file.toPath());
        }
    }
}
