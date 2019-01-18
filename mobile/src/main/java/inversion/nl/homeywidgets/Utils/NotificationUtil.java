package inversion.nl.homeywidgets.Utils;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.support.annotation.RequiresApi;
import android.support.v4.app.NotificationCompat;

import inversion.nl.homeywidgets.MainActivity;
import inversion.nl.homeywidgets.R;

@SuppressWarnings("unused")
public class NotificationUtil {

    public interface PRIORITY {
        int HIGH = 2;
        int MAX = 1;
        int DEFAuLT = 0;
        int LOW = -1;
        int MIN = -2;
    }

    @SuppressWarnings("WeakerAccess")
    public static String CHANNEL_ID = "HomeyWidgets_geofence";
    @SuppressWarnings("WeakerAccess")
    public static String NOTIFICATION_GROUP_GEOFENCE = "Geofence";
    @SuppressWarnings("FieldCanBeLocal")
    private static int NOTIFICATION_ID = 12345;

    @SuppressWarnings({"WeakerAccess", "ConstantConditions"})
    public static void sendSimpleGeofenceNotification(int idx, String title, String text, int priority, final Context context) {

        SharedPrefHelper sharedPrefUtil = new SharedPrefHelper(context);

        if (!sharedPrefUtil.isGeofenceNotificationsEnabled()) return;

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
                    .setGroup(NOTIFICATION_GROUP_GEOFENCE)
                    .setAutoCancel(true);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                int nrOfNotifications = 1;
                StatusBarNotification[] activeNotifications = mNotificationManager.getActiveNotifications();
                if (activeNotifications != null) {
                    nrOfNotifications = activeNotifications.length;
                }
                builder.setNumber(nrOfNotifications);
            }

            builder.setSound(Uri.parse(sharedPrefUtil.getNotificationSound()));

            Intent targetIntent = new Intent(context, MainActivity.class);
            if (idx > -1) targetIntent.putExtra("TARGET_WEBHOOK", idx);
            PendingIntent contentIntent = PendingIntent.getActivity(context, 0, targetIntent, PendingIntent.FLAG_UPDATE_CURRENT);
            builder.setContentIntent(contentIntent);

            mNotificationManager.notify(NOTIFICATION_ID, builder.build());

        } catch (Exception ignore) {}
    }

    public static void sendSimpleGeofenceNotification(String title, String text, int priority, final Context context) {
        sendSimpleGeofenceNotification(-1, title, text, priority, context);
    }

    @SuppressWarnings("SameParameterValue")
    @RequiresApi(api = Build.VERSION_CODES.O)
    private static void CreateChannel(String channelId, int priority, boolean backgroundProcess, Context context) {

        SharedPrefHelper prefUtil = new SharedPrefHelper(context);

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
        if (!backgroundProcess && prefUtil.getNotificationVibrate()) {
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