package nl.inversion.homeytools.Geofence;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.Nullable;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.ArrayList;
import java.util.List;

import nl.inversion.homeytools.HomeyIntegration.GeofenceRestIntegration;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.NotificationUtil;

/** Converts Play Services callbacks into durable local observations. HTTP belongs to WorkManager. */
public final class GeofenceTransitionIntentService extends Service {
    /** This service is never bound by clients. */
    @Nullable @Override public IBinder onBind(Intent intent) { return null; }

    /** Retains the existing foreground callback lifetime until the local transaction completes. */
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, NotificationUtil.geofenceCallbackNotification(this).build());
        GeofencingEvent event = intent == null ? null : GeofencingEvent.fromIntent(intent);
        if (event == null || event.hasError() || event.getTriggeringGeofences() == null) {
            if (event != null && event.hasError()) new GeoUtil(this).monitoringLost();
            finishStart(startId);
            return START_NOT_STICKY;
        }
        int transition = event.getGeofenceTransition();
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER && transition != Geofence.GEOFENCE_TRANSITION_DWELL
                && transition != Geofence.GEOFENCE_TRANSITION_EXIT) {
            finishStart(startId);
            return START_NOT_STICKY;
        }
        List<String> ids = new ArrayList<>();
        for (Geofence geofence : event.getTriggeringGeofences()) ids.add(geofence.getRequestId());
        GeofenceRestIntegration.reportTransitions(this, ids,
                transition == Geofence.GEOFENCE_TRANSITION_EXIT ? "outside" : "inside",
                System.currentTimeMillis(), () -> finishStart(startId));
        return START_NOT_STICKY;
    }

    /** Stops only if this is the latest service start. */
    private void finishStart(int startId) {
        stopSelfResult(startId);
    }
}
