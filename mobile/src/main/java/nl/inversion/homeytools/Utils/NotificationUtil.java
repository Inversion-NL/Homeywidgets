package nl.inversion.homeytools.Utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;

import androidx.core.app.NotificationCompat;

import nl.inversion.homeytools.WebhookEvent.WebhookEventList;
import nl.inversion.homeytools.R;

@SuppressWarnings({"RedundantSuppression"})
public class NotificationUtil {

    @SuppressWarnings({"FieldCanBeLocal", "HardCodedStringLiteral"})
    private static final String NOTIFICATION_CLOSE_ACTION = "close";

    public interface PRIORITY {
        int HIGH = 2;
        int MAX = 1;
        int DEFAuLT = 0;
        int LOW = -1;
        int MIN = -2;
    }

    @SuppressWarnings("HardCodedStringLiteral")
    private static final String CHANNEL_ID = "Geofencing";

    /** Status notification for the existing short geofence callback service. */
    public static NotificationCompat.Builder geofenceCallbackNotification(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(new NotificationChannel(
                    "geofence_monitor", context.getString(R.string.settingsActivity_category_geofence_title),
                    NotificationManager.IMPORTANCE_LOW));
        }
        Intent list = new Intent(context, nl.inversion.homeytools.Geofence.GeofenceListActivity.class);
        return new NotificationCompat.Builder(context, "geofence_monitor")
                .setSmallIcon(R.mipmap.widgets_black_24x24)
                .setContentTitle(context.getString(R.string.settingsActivity_category_geofence_title))
                .setContentIntent(PendingIntent.getActivity(context, 0, list, PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(true);
    }

    /** Existing status notification for the standalone webhook sender. */
    public static NotificationCompat.Builder sendSimplePermanentNotification(String title, String text, final Context context) {
        NotificationManager mNotificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        CreateChannel(CHANNEL_ID, PRIORITY.DEFAuLT, context);

        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0,
                new Intent(context, WebhookEventList.class)
                        .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);

        PendingIntent pendingCloseIntent = PendingIntent.getActivity(context, 0,
                new Intent(context, WebhookEventList.class)
                        .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .setAction(NOTIFICATION_CLOSE_ACTION),
                PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.widgets_black_24x24)
            .setLargeIcon(BitmapFactory.decodeResource(context.getResources(), R.mipmap.widgets_black_192x192))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, context.getString(R.string.notification_geofence_action_stop), pendingCloseIntent)
            .setOngoing(true);
    }

    /** Creates the existing webhook notification channel if needed. */
    @SuppressWarnings("SameParameterValue")
    private static void CreateChannel(String channelId, int priority, Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(
                new NotificationChannel(channelId, channelId, GetPriority(priority)));
    }

    private static int GetPriority(int priority) {
        int prio;
        prio = NotificationManager.IMPORTANCE_DEFAULT;
        switch (priority) {
            case 1:
                prio = NotificationManager.IMPORTANCE_HIGH;
                break;
            case 2:
                prio = NotificationManager.IMPORTANCE_MAX;
                break;
            case -1:
                prio = NotificationManager.IMPORTANCE_LOW;
                break;
            case -2:
                prio = NotificationManager.IMPORTANCE_MIN;
                break;
        }
        return prio;
    }
}