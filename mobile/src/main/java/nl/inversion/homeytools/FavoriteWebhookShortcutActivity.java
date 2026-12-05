package nl.inversion.homeytools;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.containers.DashboardFavorite;
import timber.log.Timber;

public final class FavoriteWebhookShortcutActivity extends MainActivity {
    private static final String ACTION_SEND_FAVORITE = "nl.inversion.homeytools.action.SEND_FAVORITE";
    private static final String EXTRA_EVENT_ID = "eventId";
    private static final int MAX_FAVORITE_SHORTCUTS = 4;
    private static final Executor SHORTCUT_EXECUTOR = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) sendShortcutFavorite(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        sendShortcutFavorite(intent);
    }

    private void sendShortcutFavorite(Intent intent) {
        if (!ACTION_SEND_FAVORITE.equals(intent.getAction())) return;
        String eventId = intent.getStringExtra(EXTRA_EVENT_ID);
        for (DashboardFavorite favorite : new SharedPrefHelper(this).getDashboardFavorites()) {
            if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())
                    && eventId != null && eventId.equals(favorite.getEventId())) {
                WebhookEvent event = new WebhookUtil(this).getWebhookEventById(eventId);
                if (event != null) {
                    sendFavoriteEvent(event);
                    return;
                }
                break;
            }
        }

        Toast.makeText(this, R.string.mainActivity_favorite_shortcut_unavailable, Toast.LENGTH_SHORT).show();
    }

    static void publish(Context context, List<DashboardFavorite> favorites) {
        Context appContext = context.getApplicationContext();
        List<DashboardFavorite> webhookFavorites = new ArrayList<>();
        for (DashboardFavorite favorite : favorites) {
            if (DashboardFavorite.TYPE_WEBHOOK_EVENT.equals(favorite.getType())) {
                webhookFavorites.add(favorite);
                if (webhookFavorites.size() == MAX_FAVORITE_SHORTCUTS) break;
            }
        }
        SHORTCUT_EXECUTOR.execute(() -> publishShortcuts(appContext, webhookFavorites));
    }

    private static void publishShortcuts(Context context, List<DashboardFavorite> favorites) {
        ShortcutManager manager = context.getSystemService(ShortcutManager.class);
        if (manager == null) return;

        try {
            int count = Math.min(favorites.size(), manager.getMaxShortcutCountPerActivity());
            List<ShortcutInfo> shortcuts = new ArrayList<>();
            for (int rank = 0; rank < count; rank++) {
                DashboardFavorite favorite = favorites.get(rank);
                String eventId = favorite.getEventId();
                String label = favorite.getText();
                if (TextUtils.isEmpty(label)) label = context.getString(R.string.mainActivity_send_favorite);
                Intent intent = new Intent(ACTION_SEND_FAVORITE)
                        .setClass(context, FavoriteWebhookShortcutActivity.class)
                        .putExtra(EXTRA_EVENT_ID, eventId);
                shortcuts.add(new ShortcutInfo.Builder(context, "favorite_webhook_" + eventId)
                        .setActivity(new ComponentName(context, MainActivity.class))
                        .setShortLabel(label)
                        .setRank(rank)
                        .setIcon(Icon.createWithResource(context, R.drawable.ic_dashboard_play))
                        .setIntent(intent)
                        .build());
            }

            List<ShortcutInfo> current = new ArrayList<>(manager.getDynamicShortcuts());
            current.sort(Comparator.comparingInt(ShortcutInfo::getRank));
            if (!sameShortcuts(current, shortcuts) && !manager.setDynamicShortcuts(shortcuts)) {
                Timber.d("Launcher shortcut update was rate limited");
            }
        } catch (IllegalStateException e) {
            Timber.d(e, "Launcher shortcuts are temporarily unavailable");
        }
    }

    private static boolean sameShortcuts(List<ShortcutInfo> current, List<ShortcutInfo> desired) {
        if (current.size() != desired.size()) return false;
        for (int i = 0; i < desired.size(); i++) {
            if (!current.get(i).getId().equals(desired.get(i).getId())
                    || !TextUtils.equals(current.get(i).getShortLabel(), desired.get(i).getShortLabel())) {
                return false;
            }
        }
        return true;
    }
}
