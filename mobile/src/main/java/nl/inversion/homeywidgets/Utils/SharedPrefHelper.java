package nl.inversion.homeywidgets.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.preference.PreferenceManager;
import android.widget.Toast;

import com.google.android.gms.location.Geofence;
import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.homeywidgets.Containers.LocationInfo;
import nl.inversion.homeywidgets.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Containers.WidgetInfo;
import nl.inversion.homeywidgets.R;
import timber.log.Timber;

@SuppressWarnings({"unused", "FieldCanBeLocal", "HardCodedStringLiteral"})
public class SharedPrefHelper {

    private final SharedPreferences.Editor editor;
    private final Context mContext;
    private final SharedPreferences prefs;

    public static final String PREF_NOTIFICATION_SOUND = "pref_notification_sound";
    public static final String PREF_GEOFENCE_ENABLED = "pref_geofenceEnabled";
    private final String PREF_THEME_DARK_ENABLED = "pref_themeDarkEnabled";
    private final String PREF_FIRST_START = "pref_isFirstStart";
    private final String PREF_GEOFENCE_NOTIFICATIONS_ENABLED = "pref_geofenceNotificationEnabled";
    private final String PREF_GEOFENCE_NOTIFICATIONS_VIBRATE = "pref_geofenceNotification_vibrate";
    private final String PREF_GEOFENCE_ERROR_NOTIFICATIONS_ENABLED = "pref_notification_sound_error";
    private final String PREF_GEOFENCE_LOCATIONS = "pref_GeofenceLocations";
    private final String PREF_WEBHOOK_EVENTS = "pref_webhook_events";
    private final String PREF_PRIVACY_ANALYTICS_DISABLED = "pref_privacy_disableAnalytics";
    private final String PREF_WIDGETS_LIST = "pref_widgets_list";

    @SuppressLint("CommitPrefEdits")
    public SharedPrefHelper(Context context) {
        this.mContext = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        editor = prefs.edit();
    }

    public boolean isFirstStart() {
        return prefs.getBoolean(PREF_FIRST_START, true);
    }

    public void setFirstStart(boolean isFirstStart) {
        editor.putBoolean(PREF_FIRST_START, isFirstStart);
        editor.apply();
    }

    public boolean isDarkThemeEnabled() {
        return prefs.getBoolean(PREF_THEME_DARK_ENABLED, false);
    }

    public void setDarkThemeEnabled(boolean enabled) {
        editor.putBoolean(PREF_THEME_DARK_ENABLED, enabled);
        editor.apply();
    }

    public boolean isGeofenceNotificationsEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, false);
    }

    public void setGeofenceNotificationsEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_NOTIFICATIONS_ENABLED, enabled);
        editor.apply();
    }

    public boolean isGeofenceWebhookErrorNotificationEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ERROR_NOTIFICATIONS_ENABLED, false);
    }

    public boolean isGeofenceEnabled() {
        return prefs.getBoolean(PREF_GEOFENCE_ENABLED, false);
    }

    @SuppressWarnings("SameParameterValue")
    public void setGeofenceEnabled(boolean enabled) {
        editor.putBoolean(PREF_GEOFENCE_ENABLED, enabled);
        editor.apply();
    }

    @SuppressWarnings("WeakerAccess")
    public List<Geofence> getEnabledGeofences() {
        final List<Geofence> mGeofenceList = new ArrayList<>();
        final List<LocationInfo> locations = getLocations();

        if (locations == null) return null;

        for (LocationInfo locationInfo : locations)
            if (locationInfo.isEnabled())
                mGeofenceList.add(locationInfo.toGeofence());
        return mGeofenceList;
    }

    public List<LocationInfo> getLocations() {
        List<LocationInfo> returnValue = new ArrayList<>();
        List<LocationInfo> locations;
        boolean incorrectDetected = false;

        if (prefs.contains(PREF_GEOFENCE_LOCATIONS)) {
            String jsonLocations = prefs.getString(PREF_GEOFENCE_LOCATIONS, null);
            Gson gson = new Gson();
            LocationInfo[] locationItem = gson.fromJson(jsonLocations, LocationInfo[].class);
            locations = Arrays.asList(locationItem);

            for (LocationInfo l : locations) {
                if (l.toGeofence() != null) {
                    returnValue.add(l);
                } else {
                    incorrectDetected = true;
                }
            }
            if (incorrectDetected) {
                saveLocations(returnValue);
                Toast.makeText(mContext,
                        R.string.sharedPrefHelper_error_errorCreatingGeofences,
                        Toast.LENGTH_LONG).show();
            }
        } else return new ArrayList<>();

        return returnValue;
    }

    public LocationInfo getLocation(String id) {
        List<LocationInfo> locations = getLocations();
        for (LocationInfo l : locations) {
            if (l.getId().equals(id))
                return l;
        }

        return null;
    }

    public void saveLocations(List<LocationInfo> locations) {
        Gson gson = new Gson();
        String jsonLocations = gson.toJson(locations);
        editor.putString(PREF_GEOFENCE_LOCATIONS, jsonLocations);
        editor.apply();
    }

    public void saveLocation(LocationInfo locationInfo ) {
        List<LocationInfo> locations = getLocations();
        locations.add(locationInfo);
        saveLocations(locations);
    }

    public void changeLocation(LocationInfo locationInfo) {
        List<LocationInfo> locations = getLocations();

        for (int i = 0; i < locations.size(); i++) {
            if (locations.get(i).getId().equals(locationInfo.getId())) {
                locations.set(i, locationInfo);
                break;
            }
        }
        saveLocations(locations);
    }

    public void removeLocation(LocationInfo locationInfo) {
        List<LocationInfo> locations = getLocations();

        for (LocationInfo l : locations) {
            Timber.d("Loaded %s", l.getId());
            if (l.getId().equals(locationInfo.getId())) {
                locations.remove(l);
                break;
            }
        }
        saveLocations(locations);
    }

    public List<WebhookEvent> getWebhookEvents() {
        List<WebhookEvent> webhookEventList = new ArrayList<>();
        List<WebhookEvent> returnValue;

        if (prefs.contains(PREF_WEBHOOK_EVENTS)) {
            String jsonLocations = prefs.getString(PREF_WEBHOOK_EVENTS, null);
            if (jsonLocations == null || jsonLocations.equals("null")) return webhookEventList;

            Gson gson = new Gson();
            WebhookEvent[] locationItem = gson.fromJson(jsonLocations,
                    WebhookEvent[].class);
            webhookEventList = Arrays.asList(locationItem);

            returnValue = new ArrayList<>(webhookEventList);

        } else return webhookEventList;

        Timber.d("Loaded %s webhook events", returnValue.size());
        return returnValue;
    }

    public WebhookEvent getWebhookEventById(String id) {
        List<WebhookEvent> webhookEvents = getWebhookEvents();
        for (WebhookEvent w : webhookEvents) {
            if (w.getId().equals(id)) {
                return w;
            }
        }
        return null;
    }

    public List<WebhookEvent> getAllWebhookEventsById(List<String> webhookEventIds) {
        List<WebhookEvent> webhookEvents = new ArrayList<>();

        for (String w : webhookEventIds) {
            webhookEvents.add(getWebhookEventById(w));
        }
        return webhookEvents;
    }

    public void saveWebhookEvents(List<WebhookEvent> webhookEvents) {
        Gson gson = new Gson();
        String jsonWebhookEvents = gson.toJson(webhookEvents);
        editor.putString(PREF_WEBHOOK_EVENTS, jsonWebhookEvents);
        editor.apply();
    }

    public void addWebhookEvent(WebhookEvent webhookEvent){
        List<WebhookEvent> webhookEvents = getWebhookEvents();
        if (webhookEvents == null) webhookEvents = new ArrayList<>();
        webhookEvents.add(webhookEvent);
        saveWebhookEvents(webhookEvents);
    }

    public void removeWebhookEvent(WebhookEvent webhookEvent) {
        List<WebhookEvent> webhookEvents = getWebhookEvents();

        for (WebhookEvent w : webhookEvents) {
            if (w.getId().equals(webhookEvent.getId())) {
                webhookEvents.remove(w);
                break;
            }
        }
        saveWebhookEvents(webhookEvents);
    }

    public void changeWebhookEvent(WebhookEvent webhookEvent) {
        List<WebhookEvent> webhookEvents = getWebhookEvents();

        for (int i = 0; i < webhookEvents.size(); i++) {
            if (webhookEvents.get(i).getId().equals(webhookEvent.getId())) {
                webhookEvents.set(i, webhookEvent);
                break;
            }
        }
        saveWebhookEvents(webhookEvents);
    }

    public List<WidgetInfo> getWidgets() {
        List<WidgetInfo> widgetList = new ArrayList<>();
        List<WidgetInfo> returnValue;

        if (prefs.contains(PREF_WIDGETS_LIST)) {
            String jsonLocations = prefs.getString(PREF_WIDGETS_LIST, null);
            if (jsonLocations == null || jsonLocations.equals("null")) return widgetList;

            Gson gson = new Gson();
            WidgetInfo[] widgetItem = gson.fromJson(jsonLocations,
                    WidgetInfo[].class);
            widgetList = Arrays.asList(widgetItem);

            returnValue = new ArrayList<>(widgetList);
            Timber.d("Loaded %s widgets", returnValue.size());
            return returnValue;

        } else return widgetList;
    }

    public WidgetInfo getWidgetById(int id) {
        List<WidgetInfo> widgets = getWidgets();
        for (WidgetInfo w : widgets) {
            if (w.getId() == id) return w;
        }
        return null;
    }

    List<WidgetInfo> getAllWidgetsByWebhookId(String webhookId) {
        List<WidgetInfo> widgets = getWidgets();
        List<WidgetInfo> widgetsWithMatchingWebhookId = new ArrayList<>();

        for (WidgetInfo w : widgets) {
            if (w.getWebhookId().equals(webhookId)) widgetsWithMatchingWebhookId.add(w);
        }
        return widgetsWithMatchingWebhookId;
    }

    private void saveWidgets(List<WidgetInfo> widgetInfoList) {
        Gson gson = new Gson();
        String jsonWebhookEvents = gson.toJson(widgetInfoList);
        editor.putString(PREF_WIDGETS_LIST, jsonWebhookEvents);
        editor.apply();
    }

    public void removeWidget(WidgetInfo widgetInfo) {
        List<WidgetInfo> widgets = getWidgets();

        for (WidgetInfo w : widgets) {
            if (w.getId() == widgetInfo.getId()) {
                widgets.remove(w);
                break;
            }
        }
        saveWidgets(widgets);
    }

    public void removeWidgetById(int id) {
        List<WidgetInfo> widgets = getWidgets();

        for (WidgetInfo w : widgets) {
            if (w.getId() == id) {
                widgets.remove(w);
                break;
            }
        }
        saveWidgets(widgets);
    }

    public void addWidget(WidgetInfo widgetInfo){
        List<WidgetInfo> widgets = getWidgets();
        if (widgets == null) widgets = new ArrayList<>();
        widgets.add(widgetInfo);
        saveWidgets(widgets);
    }

    public void removeAllWidgets() {
        List<WidgetInfo> widgets = new ArrayList<>();
        saveWidgets(widgets);
    }

    @SuppressWarnings("WeakerAccess")
    public boolean getNotificationVibrate() {
        return prefs.getBoolean(PREF_GEOFENCE_NOTIFICATIONS_VIBRATE, true);
    }

    @SuppressWarnings("WeakerAccess")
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

    public boolean isAnalyticsDisabled() {
        return prefs.getBoolean(PREF_PRIVACY_ANALYTICS_DISABLED, false);
    }
}