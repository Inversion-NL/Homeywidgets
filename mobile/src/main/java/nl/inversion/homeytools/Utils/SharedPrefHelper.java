package nl.inversion.homeytools.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;

import androidx.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Favorites.DashboardFavorite;

@SuppressWarnings({"unused", "FieldCanBeLocal", "HardCodedStringLiteral", "RedundantSuppression"})
public class SharedPrefHelper {

    private final SharedPreferences.Editor editor;
    private final Context context;
    private final SharedPreferences prefs;

    public static final String PREF_NOTIFICATION_SOUND = "pref_notification_sound";
    public static final String PREF_THEME_MODE = "pref_themeMode";
    public static final String THEME_MODE_LIGHT = "light";
    public static final String THEME_MODE_DARK = "dark";
    public static final String THEME_MODE_SYSTEM = "system";

    private final String PREF_FIRST_START = "pref_isFirstStart";

    private final String PREF_PRIVACY_ANALYTICS_DISABLED = "pref_privacy_disableAnalytics";
    private final String PREF_EVENT_GEOFENCE_NOTICE_SHOWN = "pref_webhook_event_geofence_notice_shown";
    private static final String PREF_GEOFENCE_MAP_EXPANDED = "pref_geofence_map_expanded";

    /** Creates a helper connected to the app's default shared preferences. */
    @SuppressLint("CommitPrefEdits")
    public SharedPrefHelper(Context context) {
        this.context = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(this.context);
        editor = prefs.edit();
    }

    /** Returns whether the app should show its first-start flow. */
    public boolean isFirstStart() {
        return prefs.getBoolean(PREF_FIRST_START, true);
    }

    /** Stores whether the first-start flow has been completed. */
    public void setFirstStart(boolean isFirstStart) {
        editor.putBoolean(PREF_FIRST_START, isFirstStart);
        editor.apply();
    }

    /** Removes cached purchase and subscription entries from shared preferences. */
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

    /** Returns the selected notification sound URI, or the system default. */
    public String getNotificationSound() {
        String uri = String.valueOf(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        return prefs.getString(PREF_NOTIFICATION_SOUND, uri);
    }

    /** Returns the selected notification sound as a URI. */
    Uri getNotificationSoundUri() {
        Uri defaultNotificationSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        String sound = prefs.getString(PREF_NOTIFICATION_SOUND, "");
        if (sound.isEmpty()) return defaultNotificationSound;
        else return Uri.parse(sound);
    }

    /** Stores the selected notification sound URI. */
    public void setNotificationSound(Uri uri) {
        editor.putString(PREF_NOTIFICATION_SOUND, String.valueOf(uri));
        editor.apply();
    }

    /** Stores the selected notification sound URI as a string. */
    public void setNotificationSound(String uri) {
        editor.putString(PREF_NOTIFICATION_SOUND, uri);
        editor.apply();
    }

    /** Returns the saved theme mode setting. */
    public String getThemeMode() {
        return prefs.getString(PREF_THEME_MODE, THEME_MODE_SYSTEM);
    }

    /** Stores the theme mode setting. */
    public void setThemeMode(String themeMode) {
        editor.putString(PREF_THEME_MODE, themeMode);
        editor.apply();
    }

    /** Returns whether the first-event geofence notice has been shown. */
    public boolean isEventGeofenceNoticeShown() {
        return prefs.getBoolean(PREF_EVENT_GEOFENCE_NOTICE_SHOWN, false);
    }

    /** Stores whether the first-event geofence notice has been shown. */
    public void setEventGeofenceNoticeShown(boolean shown) {
        editor.putBoolean(PREF_EVENT_GEOFENCE_NOTICE_SHOWN, shown);
        editor.apply();
    }

    private static final String PREF_DISMISSED_DASHBOARD_TIPS = "pref_dismissed_dashboard_tips";

    /** Returns whether the dashboard tip with the given ID has been dismissed. */
    public boolean isDashboardTipDismissed(String tipId) {
        return prefs.getStringSet(PREF_DISMISSED_DASHBOARD_TIPS, java.util.Collections.emptySet())
                .contains(tipId);
    }

    /** Marks the dashboard tip with the given ID as dismissed. */
    public void dismissDashboardTip(String tipId) {
        java.util.Set<String> dismissed = new java.util.HashSet<>(
                prefs.getStringSet(PREF_DISMISSED_DASHBOARD_TIPS, java.util.Collections.emptySet()));
        dismissed.add(tipId);
        editor.putStringSet(PREF_DISMISSED_DASHBOARD_TIPS, dismissed);
        editor.apply();
    }

    private static final String PREF_DASHBOARD_FAVORITES = "pref_dashboard_favorites";

    /** Loads dashboard favorites from preferences, ordered by grid position. */
    public List<DashboardFavorite> getDashboardFavorites() {
        String serialized = prefs.getString(PREF_DASHBOARD_FAVORITES, null);
        if (serialized == null) {
            return Collections.singletonList(new DashboardFavorite(
                    1,
                    DashboardFavorite.TYPE_REFRESH,
                    context.getString(R.string.mainActivity_refresh_now),
                    null));
        }

        List<DashboardFavorite> favorites = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(serialized);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                String type = object.optString("type", "");
                String text = object.optString("text", "");
                int position = object.optInt("position", i + 1);
                String eventId = object.isNull("eventId")
                        ? null
                        : object.optString("eventId", null);
                String scope = object.optString("scope", null);
                if (!type.isEmpty()) {
                    favorites.add(new DashboardFavorite(scope, position, type, text, eventId));
                }
            }
        } catch (JSONException exception) {
            return new ArrayList<>();
        }
        favorites.sort((first, second) ->
                Integer.compare(first.getPosition(), second.getPosition()));
        return favorites;
    }

    /** Saves dashboard favorites, including their order and action-specific data. */
    public void setDashboardFavorites(List<DashboardFavorite> favorites) {
        JSONArray array = new JSONArray();
        try {
            for (DashboardFavorite favorite : favorites) {
                JSONObject object = new JSONObject();
                object.put("position", favorite.getPosition());
                object.put("type", favorite.getType());
                object.put("text", favorite.getText());
                object.put("eventId", favorite.getEventId());
                object.put("scope", favorite.getScope());
                array.put(object);
            }
            editor.putString(PREF_DASHBOARD_FAVORITES, array.toString());
            editor.apply();
        } catch (JSONException exception) {
            // JSON values used here are supported primitives, so this is not expected.
        }
    }

    /** Returns whether the geofence map overview is expanded. */
    public boolean isGeofenceMapOverviewExpanded() {
        return prefs.getBoolean(PREF_GEOFENCE_MAP_EXPANDED, true);
    }

    /** Stores whether the geofence map overview is expanded. */
    public void setGeofenceMapOverviewExpanded(boolean expanded) {
        editor.putBoolean(PREF_GEOFENCE_MAP_EXPANDED, expanded);
        editor.apply();
    }

    /** Returns whether analytics collection has been disabled by the user. */
    public boolean isAnalyticsDisabled() {
        return !prefs.getBoolean(PREF_PRIVACY_ANALYTICS_DISABLED, true);
    }
}