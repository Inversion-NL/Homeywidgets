package nl.inversion.homeytools.Geofence;

import android.content.Context;
import android.text.format.DateFormat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;

import nl.inversion.homeytools.HomeyIntegration.GeofenceRestIntegration.Diagnostics;
import nl.inversion.homeytools.HomeyIntegration.GeofenceRestIntegration.FenceDiagnostics;
import nl.inversion.homeytools.R;

/** Displays a snapshot from local storage and WorkManager in the existing Settings flow. */
public final class GeofenceDiagnosticsDialog {
    private GeofenceDiagnosticsDialog() { }

    /** Opens the detailed status without requesting location or contacting Homey. */
    public static void show(Context context, Diagnostics snapshot) {
        StringBuilder message = new StringBuilder(context.getString(statusLabel(snapshot.syncStatus)));
        message.append("\n").append(context.getString(R.string.geofence_diag_schedule,
                time(context, snapshot.lastRefresh), time(context, snapshot.nextRefresh)));
        if (!snapshot.fences.isEmpty()) {
            message.append("\n\n").append(context.getString(R.string.geofence_diag_explanation));
        }
        for (FenceDiagnostics fence : snapshot.fences) {
            message.append("\n\n").append(fence.name).append("\n");
            message.append(context.getString(R.string.geofence_diag_fence,
                    value(context, fence.local), time(context, fence.callbackAt),
                    value(context, fence.desired),
                    context.getString(fence.monitoring ? R.string.geofence_diag_active : R.string.geofence_diag_inactive),
                    value(context, fence.attempted), time(context, fence.attemptedAt),
                    value(context, fence.confirmed), time(context, fence.confirmedReportedAt),
                    time(context, fence.confirmedAt), context.getString(statusLabel(fence.syncStatus))));
            int reason = reasonLabel(fence.unknownReason);
            if (reason != 0) message.append("\n").append(context.getString(
                    R.string.geofence_diag_reason, context.getString(reason)));
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.geofence_rest_status)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** Localizes the synchronization status used by both the Settings row and its details. */
    public static int statusLabel(String status) {
        switch (status) {
            case "pending": return R.string.geofence_rest_pending;
            case "synced": return R.string.geofence_rest_synced;
            case "unknown": return R.string.geofence_rest_unknown;
            case "error": return R.string.geofence_rest_error;
            case "unpaired": return R.string.geofence_rest_unpaired;
            case "repair": return R.string.geofence_rest_repair;
            case "unconfirmed": return R.string.geofence_diag_unconfirmed;
            default: return R.string.geofence_rest_off;
        }
    }

    private static int reasonLabel(String reason) {
        switch (reason) {
            case "disabled": return R.string.geofence_diag_disabled;
            case "inactive": return R.string.geofence_diag_no_monitor;
            case "registering": return R.string.geofence_diag_registering;
            case "baseline": return R.string.geofence_diag_no_baseline;
            case "stale": return R.string.geofence_diag_stale;
            default: return 0;
        }
    }

    private static String value(Context context, String state) {
        switch (state) {
            case "inside": return context.getString(R.string.geofence_diag_inside);
            case "outside": return context.getString(R.string.geofence_diag_outside);
            case "unknown": return context.getString(R.string.geofence_diag_unknown);
            default: return context.getString(R.string.geofence_diag_no_value);
        }
    }

    private static String time(Context context, long millis) {
        if (millis <= 0) return context.getString(R.string.geofence_diag_no_value);
        Date time = new Date(millis);
        return DateFormat.getDateFormat(context).format(time) + " "
                + DateFormat.getTimeFormat(context).format(time);
    }
}
