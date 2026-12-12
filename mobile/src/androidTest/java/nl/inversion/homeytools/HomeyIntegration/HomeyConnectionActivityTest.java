package nl.inversion.homeytools.HomeyIntegration;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.Preference.SettingsActivity;
import nl.inversion.homeytools.R;

/** Checks the Settings entry point, Activity recreation, themes and isolated credential storage. */
public class HomeyConnectionActivityTest {
    /** Verifies header placement and that navigation cannot complete without a verified pairing. */
    @Test
    public void welcomeRequiresConfirmedPairingToFinish() {
        try (ActivityScenario<nl.inversion.homeytools.Welcome.WelcomeActivity> scenario =
                     ActivityScenario.launch(nl.inversion.homeytools.Welcome.WelcomeActivity.class)) {
            scenario.onActivity(activity -> {
                android.view.View brand = activity.findViewById(R.id.welcome_brand);
                android.view.View logo = activity.findViewById(R.id.welcome_logo);
                assertTrue(logo.getHeight() > 0);
                assertEquals(brand.getBottom(), logo.getTop() + logo.getHeight() / 2, 1);
                assertEquals(0, brand.getTop());
                assertEquals(android.view.View.INVISIBLE, activity.findViewById(R.id.welcome_previous).getVisibility());
                androidx.viewpager2.widget.ViewPager2 pager = activity.findViewById(R.id.welcome_pager);
                pager.setCurrentItem(2, false);
                assertFalse(activity.findViewById(R.id.welcome_next).isEnabled());
            });
        }
    }

    /** Verifies the Settings entry point and return navigation. */
    @Test
    public void opensFromSettingsAndReturns() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scrollToHomeyConnection(scenario);
            onView(withText(R.string.homey_title)).perform(click());
            onView(withText(R.string.homey_intro)).check(matches(isDisplayed()));
            androidx.test.espresso.Espresso.pressBack();
            scrollToHomeyConnection(scenario);
            onView(withText(R.string.homey_summary)).check(matches(isDisplayed()));
        }
    }

    private void scrollToHomeyConnection(ActivityScenario<SettingsActivity> scenario) {
        scenario.onActivity(activity -> {
            PreferenceFragmentCompat fragment = (PreferenceFragmentCompat) activity.getSupportFragmentManager()
                    .findFragmentById(R.id.settings_container);
            assertNotNull(fragment);
            RecyclerView list = fragment.getListView();
            assertNotNull(list.getAdapter());
            list.scrollToPosition(list.getAdapter().getItemCount() - 1);
        });
    }

    @Test
    public void screenUsesBothAppThemes() {
        int original = AppCompatDelegate.getDefaultNightMode();
        try (ActivityScenario<HomeyConnectionActivity> scenario = ActivityScenario.launch(HomeyConnectionActivity.class)) {
            for (int night : new int[]{AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.MODE_NIGHT_NO}) {
                scenario.onActivity(activity -> AppCompatDelegate.setDefaultNightMode(night));
                onView(withText(R.string.homey_intro)).check(matches(isDisplayed()));
                scenario.onActivity(activity -> assertEquals(
                        night == AppCompatDelegate.MODE_NIGHT_YES
                                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO,
                        activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK));
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(
                    () -> AppCompatDelegate.setDefaultNightMode(original));
        }
    }

    @Test
    public void rotationRetainsSimulationAndOpeningStartsWithNoResults() {
        try (ActivityScenario<HomeyConnectionActivity> scenario = ActivityScenario.launch(HomeyConnectionActivity.class)) {
            scenario.onActivity(activity -> {
                assertTrue((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
                HomeyConnectionModel model = new androidx.lifecycle.ViewModelProvider(activity).get(HomeyConnectionModel.class);
                assertEquals("", model.results.getValue());
            });
            scenario.recreate();
            onView(withText(R.string.homey_simulation)).check(matches(isDisplayed()));
        }
    }

    /** Exercises the same pairing UI with the simulated owner code and no external network. */
    @Test
    public void pairsFromMaterialScreenUsingOfflineFixture() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        HomeyConnectionStore storage = HomeyConnectionStore.forRoute(context, Route.SIMULATION);
        Binding previous = storage.read(Route.SIMULATION);
        long oldGeneration = previous == null || previous.tuple == null ? 0 : previous.tuple.bindingVersion;
        try (ActivityScenario<HomeyConnectionActivity> scenario = ActivityScenario.launch(HomeyConnectionActivity.class)) {
            awaitIdle(scenario);
            onView(withText(R.string.homey_pair_scan))
                    .perform(androidx.test.espresso.action.ViewActions.scrollTo(), click());
            awaitIdle(scenario);
            scenario.onActivity(activity -> {
                HomeyConnectionModel model = new androidx.lifecycle.ViewModelProvider(activity).get(HomeyConnectionModel.class);
                assertTrue(model.pairingStatus.getValue().contains(activity.getString(R.string.homey_pair_bound)));
            });
            Binding current = storage.read(Route.SIMULATION);
            assertNotNull(current);
            assertNotNull(current.tuple);
            assertTrue(current.tuple.bindingVersion > oldGeneration);
        }
    }

    /** Waits for the local encrypted store and offline response executor to become idle. */
    private static void awaitIdle(ActivityScenario<HomeyConnectionActivity> scenario) throws InterruptedException {
        java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean(true);
        long deadline = android.os.SystemClock.elapsedRealtime() + 10_000;
        do {
            scenario.onActivity(activity ->
                    busy.set(new androidx.lifecycle.ViewModelProvider(activity).get(HomeyConnectionModel.class).isBusy()));
            if (!busy.get()) return;
            Thread.sleep(25);
        } while (android.os.SystemClock.elapsedRealtime() < deadline);
        fail("Pairing screen remained busy");
    }

    /** Checks that the paired connection is encrypted and cannot be read as a different route. */
    @Test
    public void testKeyIsEncryptedOutsideBackupAndSeparatePerRoute() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = Files.createTempDirectory(target.getNoBackupFilesDir().toPath(), "homey-test-").toFile();
        Context isolated = new ContextWrapper(target) {
            @Override
            public File getNoBackupFilesDir() {
                return directory;
            }
        };
        HomeyConnectionStore store = new HomeyConnectionStore(isolated);
        URI origin = URI.create("https://homey.example");
        String key = "test-key-storage-example";
        try {
            org.json.JSONObject state = store.installation().put("origin", origin.toString())
                    .put("key", key).put("route", Route.LOCAL.name());
            store.saveInstallation(state);
            File file = new File(isolated.getNoBackupFilesDir(), "homey_installation_v1");
            assertTrue(file.isFile());
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains(key));
            Binding stored = store.read(Route.LOCAL);
            assertNotNull(stored);
            assertEquals(key, stored.key);
            assertEquals(origin, stored.origin);
            assertNull(store.read(Route.RELAY));
            assertEquals(state.getString("installationId"),
                    new HomeyConnectionStore(isolated).installation().getString("installationId"));
        } finally {
            Files.deleteIfExists(new File(directory, "homey_installation_v1").toPath());
            Files.deleteIfExists(directory.toPath());
        }
    }
}
