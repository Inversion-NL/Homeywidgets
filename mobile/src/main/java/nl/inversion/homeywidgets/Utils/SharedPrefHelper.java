package nl.inversion.homeywidgets.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.preference.PreferenceManager;

import java.util.Map;

@SuppressWarnings({"unused", "FieldCanBeLocal", "HardCodedStringLiteral", "RedundantSuppression"})
public class SharedPrefHelper {

    private final SharedPreferences.Editor editor;
    private final Context context;
    private final SharedPreferences prefs;

    public static final String PREF_NOTIFICATION_SOUND = "pref_notification_sound";
    private final String PREF_FIRST_START = "pref_isFirstStart";

    private final String PREF_PRIVACY_ANALYTICS_DISABLED = "pref_privacy_disableAnalytics";
    private final String PREF_WEBHOOK_EVENT_GEOFENCE_NOTICE_SHOWN = "pref_webhook_event_geofence_notice_shown";

    @SuppressLint("CommitPrefEdits")
    public SharedPrefHelper(Context context) {
        this.context = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(this.context);
        editor = prefs.edit();
    }

    public boolean isFirstStart() {
        return prefs.getBoolean(PREF_FIRST_START, true);
    }

    public void setFirstStart(boolean isFirstStart) {
        editor.putBoolean(PREF_FIRST_START, isFirstStart);
        editor.apply();
    }

    @SuppressWarnings("UnnecessaryLocalVariable")
    void clearPurchasedProductsCache() {
        Map<String, ?> allPrefs = prefs.getAll();

        for (Map.Entry<String, ?> stringEntry : allPrefs.entrySet()) {
            Map.Entry pair = stringEntry;
            if (pair.getKey().toString().contains("_preferences.products") || pair.getKey().toString().contains("_preferences.subscriptions")) {
                editor.remove(pair.getKey().toString());
            }
        }
        editor.commit();
    }

    public String getNotificationSound() {
        String uri = String.valueOf(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        return prefs.getString(PREF_NOTIFICATION_SOUND, uri);
    }

    Uri getNotificationSoundUri() {
        Uri defaultNotificationSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        String sound = prefs.getString(PREF_NOTIFICATION_SOUND, "");
        if (sound.isEmpty()) return defaultNotificationSound;
        else return Uri.parse(sound);
    }

    public void setNotificationSound(Uri uri) {
        editor.putString(PREF_NOTIFICATION_SOUND, String.valueOf(uri));
        editor.apply();
    }

    public void setNotificationSound(String uri) {
        editor.putString(PREF_NOTIFICATION_SOUND, uri);
        editor.apply();
    }

    public boolean isWebhookEventGeofenceNoticeShown() {
        return prefs.getBoolean(PREF_WEBHOOK_EVENT_GEOFENCE_NOTICE_SHOWN, false);
    }

    public void setWebhookEventGeofenceNoticeShown(boolean shown) {
        editor.putBoolean(PREF_WEBHOOK_EVENT_GEOFENCE_NOTICE_SHOWN, shown);
        editor.apply();
    }

    public boolean isAnalyticsDisabled() {
        return prefs.getBoolean(PREF_PRIVACY_ANALYTICS_DISABLED, false);
    }
}