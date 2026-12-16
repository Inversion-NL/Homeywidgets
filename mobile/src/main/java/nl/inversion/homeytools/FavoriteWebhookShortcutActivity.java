package nl.inversion.homeytools;

import android.content.Context;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Handles shortcuts saved by launchers before the Events cutover. */
public final class FavoriteWebhookShortcutActivity extends AppCompatActivity {
    private static final Executor CLEANUP = Executors.newSingleThreadExecutor();
    private static final String PREFIX = "favorite_webhook_";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Toast.makeText(this, R.string.mainActivity_favorite_shortcut_unavailable, Toast.LENGTH_SHORT).show();
        finish();
    }

    /** Retires only legacy Event shortcuts, including copies pinned by launchers. */
    static void retire(Context context) {
        Context app = context.getApplicationContext();
        CLEANUP.execute(() -> {
            ShortcutManager manager = app.getSystemService(ShortcutManager.class);
            if (manager == null) return;
            try {
                List<String> dynamic = legacyIds(manager.getDynamicShortcuts());
                if (!dynamic.isEmpty()) manager.removeDynamicShortcuts(dynamic);
                List<String> pinned = legacyIds(manager.getPinnedShortcuts());
                if (!pinned.isEmpty()) manager.disableShortcuts(pinned,
                        app.getText(R.string.mainActivity_favorite_shortcut_unavailable));
            } catch (IllegalStateException ignored) {
                // The old activity still handles shortcuts if the launcher is unavailable.
            }
        });
    }

    private static List<String> legacyIds(List<ShortcutInfo> shortcuts) {
        List<String> ids = new ArrayList<>();
        for (ShortcutInfo shortcut : shortcuts) {
            if (shortcut.isEnabled() && shortcut.getId().startsWith(PREFIX)) ids.add(shortcut.getId());
        }
        return ids;
    }
}
