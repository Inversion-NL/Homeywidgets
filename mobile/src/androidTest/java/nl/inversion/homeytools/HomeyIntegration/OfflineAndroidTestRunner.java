package nl.inversion.homeytools.HomeyIntegration;

import android.app.Application;
import android.content.Context;

import androidx.test.runner.AndroidJUnitRunner;

/** Prevent the application or pre-existing workers from using live Android Auto consent during tests. */
public final class OfflineAndroidTestRunner extends AndroidJUnitRunner {
    /** Close the gate before AndroidX Startup can initialize WorkManager via a ContentProvider. */
    @Override public Application newApplication(ClassLoader loader, String name, Context context)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AndroidAutoSync.disableForInstrumentation();
        EventDispatcher.disableForInstrumentation();
        return super.newApplication(loader, name, context);
    }
}
