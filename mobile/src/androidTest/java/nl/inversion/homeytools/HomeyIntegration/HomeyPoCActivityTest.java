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
public class HomeyPoCActivityTest {
    @Test
    public void opensFromSettingsAndReturns() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scrollToPoc(scenario);
            onView(withText(R.string.homey_title)).perform(click());
            onView(withText(R.string.homey_intro)).check(matches(isDisplayed()));
            androidx.test.espresso.Espresso.pressBack();
            scrollToPoc(scenario);
            onView(withText(R.string.homey_summary)).check(matches(isDisplayed()));
        }
    }

    private void scrollToPoc(ActivityScenario<SettingsActivity> scenario) {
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
        try (ActivityScenario<HomeyPoCTestActivity> scenario = ActivityScenario.launch(HomeyPoCTestActivity.class)) {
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
        try (ActivityScenario<HomeyPoCTestActivity> scenario = ActivityScenario.launch(HomeyPoCTestActivity.class)) {
            scenario.onActivity(activity -> {
                assertTrue((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
                HomeyPoCModel model = new androidx.lifecycle.ViewModelProvider(activity).get(HomeyPoCModel.class);
                assertEquals("", model.results.getValue());
                assertFalse(model.isBusy());
            });
            scenario.recreate();
            onView(withText(R.string.homey_simulation)).check(matches(isDisplayed()));
        }
    }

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
            store.clear(Route.LOCAL);
            store.clear(Route.RELAY);
            store.write(Route.LOCAL, new Binding(origin, key, null));
            File file = new File(isolated.getNoBackupFilesDir(), "homey_poc_LOCAL");
            assertTrue(file.isFile());
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains(key));
            Binding stored = store.read(Route.LOCAL);
            assertNotNull(stored);
            assertEquals(key, stored.key);
            assertEquals(origin, stored.origin);
            assertNull(store.read(Route.RELAY));
            store.clear(Route.LOCAL);
            assertNull(store.read(Route.LOCAL));
        } finally {
            store.clear(Route.LOCAL);
            store.clear(Route.RELAY);
            Files.deleteIfExists(directory.toPath());
        }
    }
}
