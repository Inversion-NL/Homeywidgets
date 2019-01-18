package inversion.nl.homeywidgets.Services;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.support.annotation.Nullable;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.List;

import inversion.nl.homeywidgets.API.HomeyWebhookConnector;
import inversion.nl.homeywidgets.Containers.LocationInfo;
import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.Interfaces.SendTextWebhook;
import inversion.nl.homeywidgets.R;
import inversion.nl.homeywidgets.Utils.NotificationUtil;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class GeofenceTransitionIntentService extends Service {

    private Context context;
    private SharedPrefHelper sharedPrefHelper;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        context = getApplicationContext();
        if (sharedPrefHelper == null)
            sharedPrefHelper = new SharedPrefHelper(context);

        GeofencingEvent geoFenceEvent = GeofencingEvent.fromIntent(intent);
        if (geoFenceEvent.hasError()) {
            Timber.e("Error: %s", geoFenceEvent.getErrorCode());
        } else {
            Timber.d("Received geofence event.");
            handleEnterExit(geoFenceEvent);
        }

        stopSelf();

        return START_NOT_STICKY;
    }

    private void handleEnterExit(GeofencingEvent geoFenceEvent) {
        try {

            if (geoFenceEvent.hasError()) {

                int errorCode = geoFenceEvent.getErrorCode();
                Timber.e("Location Services error: %s", errorCode);

            } else {

                int transitionType = geoFenceEvent.getGeofenceTransition();
                String notificationTitle;
                String notificationDescription;

                if (Geofence.GEOFENCE_TRANSITION_ENTER == transitionType || Geofence.GEOFENCE_TRANSITION_DWELL == transitionType) {

                    for (Geofence geofence : geoFenceEvent.getTriggeringGeofences()) {
                        LocationInfo locationFound = sharedPrefHelper.getLocation(geofence.getRequestId());
                        Timber.d("Triggered entering a geofence location: %s", locationFound.getName());

                        if (locationFound.isTriggerEnter()) {

                            notificationTitle = String.format(getString(R.string.notification_geofence_enter_title), locationFound.getName());
                            notificationDescription = String.format(getString(R.string.notification_geofence_enter_text), locationFound.getName());
                            sendSimpleNotification(notificationTitle, notificationDescription);

                            List<WebhookEvent> webhookEvents = sharedPrefHelper.getAllWebhookEventsById(locationFound.getWebhookEventIds());
                            sendWebhookEvents(webhookEvents);
                        }
                    }
                } else if (Geofence.GEOFENCE_TRANSITION_EXIT == transitionType) {

                    for (Geofence geofence : geoFenceEvent.getTriggeringGeofences()) {
                        LocationInfo locationFound = sharedPrefHelper.getLocation(geofence.getRequestId());
                        Timber.d("Triggered exiting a geofence location: %s", locationFound.getName());

                        if (locationFound.isTriggerExit()) {

                            notificationTitle = String.format(getString(R.string.notification_geofence_exit_title), locationFound.getName());
                            notificationDescription = String.format(getString(R.string.notification_geofence_exit_text), locationFound.getName());
                            sendSimpleNotification(notificationTitle, notificationDescription);

                            List<WebhookEvent> webhookEvents = sharedPrefHelper.getAllWebhookEventsById(locationFound.getWebhookEventIds());
                            sendWebhookEvents(webhookEvents);
                        }
                    }
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void sendWebhookEvents(List<WebhookEvent> webhookEvents) {
        for (WebhookEvent w: webhookEvents) {

            final WebhookEvent webhookEvent = w;
            HomeyWebhookConnector.sendTextWebhook(context, webhookEvent, new SendTextWebhook() {
                @Override
                public void result(String result) {
                    // Good, everything went like is should
                }

                @Override
                public void error(Exception e) {
                    if (sharedPrefHelper.isGeofenceWebhookErrorNotificationEnabled()) {
                        String text = String.format(getString(R.string.notification_geofence_errorSendingWebhook_text), webhookEvent.getName());
                        NotificationUtil.sendSimpleGeofenceNotification(getString(R.string.notification_geofence_errorSendingWebhook_title), text, NotificationUtil.PRIORITY.DEFAuLT, context);
                    }
                }
            });
        }
    }

    private void sendSimpleNotification(String notificationTitle, String notificationDescription) {
        if (sharedPrefHelper.isGeofenceNotificationsEnabled()) {
            NotificationUtil.sendSimpleGeofenceNotification(
                    notificationTitle,
                    notificationDescription,
                    0,
                    context);
        }
    }
}