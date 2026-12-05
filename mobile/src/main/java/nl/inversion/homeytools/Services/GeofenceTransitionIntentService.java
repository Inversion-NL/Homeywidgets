package nl.inversion.homeytools.Services;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.NotificationUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.containers.LocationInfo;
import timber.log.Timber;

public class GeofenceTransitionIntentService extends Service {

    private Context context;
    private GeoUtil geoUtil;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        Timber.d("onStartCommand");

        context = getApplicationContext();
        geoUtil = new GeoUtil(context);

        NotificationCompat.Builder builder = NotificationUtil.sendSimplePermanentNotification(
                getString(R.string.notification_geofence_waitWhileSending_title),
                getString(R.string.notification_geofence_waitWhileSending_message),
                getApplicationContext());

        startForeground(1, builder.build());

        try {
            GeofencingEvent geoFenceEvent = GeofencingEvent.fromIntent(intent);
            if (geoFenceEvent == null) {
                Timber.w("Intent does not contain a geofence event.");
            } else if (geoFenceEvent.hasError()) {
                Timber.e("Error: %s", geoFenceEvent.getErrorCode());
            } else {
                Timber.d("Received geofence event.");
                handleEnterExit(geoFenceEvent);
            }
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE);
        }

        stopSelf();

        return START_NOT_STICKY;
    }

    protected void handleEnterExit(GeofencingEvent geoFenceEvent) {
        try {

            if (geoFenceEvent.hasError()) {

                int errorCode = geoFenceEvent.getErrorCode();
                Timber.e("Location Services error: %s", errorCode);

            } else {

                int transitionType = geoFenceEvent.getGeofenceTransition();

                if (Geofence.GEOFENCE_TRANSITION_ENTER == transitionType || Geofence.GEOFENCE_TRANSITION_DWELL == transitionType) {

                    for (Geofence geofence : geoFenceEvent.getTriggeringGeofences()) {
                        LocationInfo locationFound = geoUtil.getLocation(geofence.getRequestId());
                        Timber.d("Triggered entering a geofence location: %s", locationFound.getName());

                        if (locationFound.isTriggerEnter()) {

                            List<WebhookEvent> webhookEvents = new WebhookUtil(this).getAllWebhookEventsById(locationFound.getWebhookEventEnterIds());
                            if (!webhookEvents.isEmpty()) sendWebhookEvents(webhookEvents, locationFound, transitionType);
                        }
                    }
                } else if (Geofence.GEOFENCE_TRANSITION_EXIT == transitionType) {

                    for (Geofence geofence : geoFenceEvent.getTriggeringGeofences()) {
                        LocationInfo locationFound = geoUtil.getLocation(geofence.getRequestId());
                        Timber.d("Triggered exiting a geofence location: %s", locationFound.getName());

                        if (locationFound.isTriggerExit()) {
                            List<WebhookEvent> webhookEvents = new WebhookUtil(this).getAllWebhookEventsById(locationFound.getWebhookEventExitIds());
                            if (!webhookEvents.isEmpty()) sendWebhookEvents(webhookEvents, locationFound, transitionType);
                        }
                    }
                }
            }

        } catch (Exception e) {
            Timber.e(e, "Error handling geofence transition");
        }
    }

    private void sendWebhookEvents(List<WebhookEvent> webhookEvents, LocationInfo locationFound, int transitionType) {

        boolean first = true;
        String webhookEventNames = "";

        for (WebhookEvent w: webhookEvents) {

            if (first) {
                webhookEventNames = webhookEventNames.concat(w.getName());
                first = false;
            } else webhookEventNames = webhookEventNames.concat(", " + w.getName());

            final WebhookEvent webhookEvent = w;
            WebhookUtil webhookUtil = new WebhookUtil(context);
            Webhook webhook = webhookUtil.getWebhookById(webhookEvent.getWebhookId());
            HomeyWebhookConnector.sendTextWebhook(webhook, webhookEvent, new HomeyWebhookConnector.Callback() {
                @Override
                public void result(String result) {
                    // TODO Analyse result
                }

                @Override
                public void error(Exception e) {
                    if (geoUtil.isGeofenceWebhookErrorNotificationEnabled()) {
                        String text = String.format(getString(R.string.notification_geofence_errorSendingWebhook_text), webhookEvent.getName());
                        NotificationUtil.sendSimpleGeofenceNotification(getString(R.string.notification_geofence_errorSendingWebhook_title), text, NotificationUtil.PRIORITY.DEFAuLT, context);
                    }
                }
            });
        }

        String notificationTitle = "";
        if (transitionType == Geofence.GEOFENCE_TRANSITION_EXIT)
            notificationTitle = String.format(getString(R.string.notification_geofence_exit_title), locationFound.getName());
        else if (transitionType == Geofence.GEOFENCE_TRANSITION_ENTER)
            notificationTitle = String.format(getString(R.string.notification_geofence_enter_title), locationFound.getName());

        String notificationDescription = String.format(getString(R.string.notification_geofence_enter_and_exit_text), webhookEventNames);
        sendSimpleNotification(notificationTitle, notificationDescription);
    }

    private void sendSimpleNotification(String notificationTitle, String notificationDescription) {
        if (geoUtil.isGeofenceNotificationsEnabled()) {
            NotificationUtil.sendSimpleGeofenceNotification(
                    notificationTitle,
                    notificationDescription,
                    0,
                    context);
        }
    }
}