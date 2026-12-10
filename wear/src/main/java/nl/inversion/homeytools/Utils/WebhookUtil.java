package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;

/** Validates and stores webhook snapshots synced from the phone. */
public class WebhookUtil {

    private static final String TAG = "WearWebhookUtil";
    private static final String PREF_WEBHOOK_EVENTS = "pref_webhook_events";
    private final SharedPreferences sharedPrefs;
    private final Gson gson = new Gson();

    /**
     * Opens the watch app's default shared preferences.
     * @param context context associated with the watch app
     */
    public WebhookUtil(Context context) {
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
    }

    /**
     * Reads the locally stored webhook list.
     * @return a mutable list, empty if no valid snapshot is stored
     */
    public List<WebhookEvent> getWebhookEvents() {
        WebhookEvent[] events = readEvents(sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null));
        return events == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(events));
    }

    /**
     * Checks whether a valid snapshot has been stored, including an empty webhook list.
     * @return whether local preferences contain a valid webhook snapshot
     */
    public boolean hasSyncedWebhookEvents() {
        return sharedPrefs.contains(PREF_WEBHOOK_EVENTS)
                && readEvents(sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null)) != null;
    }

    /**
     * Stores a valid snapshot while preventing concurrent updates from replacing data unexpectedly.
     * @param serializedEvents JSON webhook list received from the phone
     * @param onlyIfMissing whether to retain an existing valid snapshot
     * @return whether the stored snapshot changed
     */
    public boolean saveSyncedWebhookEvents(String serializedEvents, boolean onlyIfMissing) {
        if (readEvents(serializedEvents) == null) return false;

        synchronized (WebhookUtil.class) {
            String previous = sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null);
            if (serializedEvents.equals(previous) || (onlyIfMissing && readEvents(previous) != null)) {
                return false;
            }
            sharedPrefs.edit().putString(PREF_WEBHOOK_EVENTS, serializedEvents).apply();
            return true;
        }
    }

    /**
     * Deserializes a webhook snapshot from JSON.
     * @param serializedEvents JSON webhook list, or {@code null} if absent
     * @return the decoded events, or {@code null} if absent or invalid
     */
    private WebhookEvent[] readEvents(String serializedEvents) {
        if (serializedEvents == null) return null;
        try {
            return gson.fromJson(serializedEvents, WebhookEvent[].class);
        } catch (JsonParseException error) {
            Log.w(TAG, "Invalid webhook list");
            return null;
        }
    }
}
