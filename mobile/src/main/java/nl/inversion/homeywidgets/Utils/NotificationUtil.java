package nl.inversion.homeywidgets.Utils;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;

import nl.inversion.homeywidgets.MainActivity;
import nl.inversion.homeywidgets.R;

@SuppressWarnings({"unused", "RedundantSuppression"})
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

    @SuppressWarnings("FieldCanBeLocal")
    private static final int NOTIFICATION_ID = 12345;

    @SuppressWarnings("SameParameterValue")
    private static void sendSimpleGeofenceNotification(int webhookId, String title, String text, int priority, final Context context) {

        String notificationGroup = context.getString(R.string.notification_group_name);

        GeoUtil geoUtil = new GeoUtil(context);
        SharedPrefHelper sharedPrefHelper = new SharedPrefHelper(context);

        if (!geoUtil.isGeofenceNotificationsEnabled()) return;

        try {
            NotificationManager mNotificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                CreateChannel(CHANNEL_ID, priority, false, context);
            }

            NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.widgets_black_24x24)
                    .setLargeIcon(BitmapFactory.decodeResource(context.getResources(), R.mipmap.widgets_black_192x192))
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().setSummaryText(text))
                    .setGroupSummary(true)
                    .setGroup(notificationGroup)
                    .setAutoCancel(true);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                int nrOfNotifications = 1;
                StatusBarNotification[] activeNotifications = new StatusBarNotification[0];
                if (mNotificationManager != null) {
                    activeNotifications = mNotificationManager.getActiveNotifications();
                }
                if (activeNotifications != null) {
                    nrOfNotifications = activeNotifications.length;
                }
                builder.setNumber(nrOfNotifications);
            }

            builder.setSound(sharedPrefHelper.getNotificationSoundUri());

            Intent targetIntent = new Intent(context, MainActivity.class);
            if (webhookId > -1) //noinspection HardCodedStringLiteral
                targetIntent.putExtra("TARGET_WEBHOOK", webhookId);
            PendingIntent contentIntent = PendingIntent.getActivity(context, 0, targetIntent, PendingIntent.FLAG_UPDATE_CURRENT);
            builder.setContentIntent(contentIntent);

            if (mNotificationManager != null) {
                mNotificationManager.notify(NOTIFICATION_ID, builder.build());
            }

        } catch (Exception ignore) {}
    }

    public static void sendSimpleGeofenceNotification(String title, String text, int priority, final Context context) {
        sendSimpleGeofenceNotification(-1, title, text, priority, context);
    }

    public static NotificationCompat.Builder sendSimplePermanentNotification(String title, String text, final Context context) {
        NotificationManager mNotificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CreateChannel(CHANNEL_ID, NotificationUtil.PRIORITY.DEFAuLT, true, context);
        }

        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                0);

        PendingIntent pendingCloseIntent = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .setAction(NOTIFICATION_CLOSE_ACTION),
                0);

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

    @SuppressWarnings("SameParameterValue")
    @RequiresApi(api = Build.VERSION_CODES.O)
    private static void CreateChannel(String channelId, int priority, boolean backgroundProcess, Context context) {

        GeoUtil geoUtil = new GeoUtil(context);

        NotificationManager mNotificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        NotificationChannel channel = new NotificationChannel(
                channelId,
                channelId,
                GetPriority(priority));

        if (!backgroundProcess) {
            channel.setShowBadge(true);
            channel.enableLights(true);
            channel.setDescription(context.getString(R.string.notification_geofence_channel_description));
            channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            channel.setLightColor(Color.WHITE);
        }
        if (!backgroundProcess && geoUtil.getGeofenceNotificationVibrate()) {
            channel.enableVibration(true);
        }
        if (mNotificationManager != null) mNotificationManager.createNotificationChannel(channel);
    }

    private static int GetPriority(int priority) {
        int prio = 0;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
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
        }
        return prio;
    }
}