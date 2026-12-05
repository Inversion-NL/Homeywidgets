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

public class WebhookUtil {

    private static final String TAG = "WearWebhookUtil";
    private static final String PREF_WEBHOOK_EVENTS = "pref_webhook_events";
    private final SharedPreferences sharedPrefs;
    private final Gson gson = new Gson();

    public WebhookUtil(Context context) {
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
    }

    public List<WebhookEvent> getWebhookEvents() {
        WebhookEvent[] events = readEvents(sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null));
        return events == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(events));
    }

    public boolean hasSyncedWebhookEvents() {
        return sharedPrefs.contains(PREF_WEBHOOK_EVENTS)
                && readEvents(sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null)) != null;
    }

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
