package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.api.Containers.Event;
import timber.log.Timber;

public class WebhookUtil {

    private static final String PREF_EVENTS = "pref_webhook_events_v2";

    private final SharedPreferences sharedPrefs;
    public WebhookUtil(Context context) {
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    public List<Event> getEvents() {
        return readList(PREF_EVENTS, Event[].class);
    }

    public Event getEventById(String id) {
        for (Event event : getEvents()) {
            if (event.getId() != null && event.getId().equals(id)) return event;
        }
        return null;
    }

    private <T> List<T> readList(String key, Class<T[]> type) {
        String json = sharedPrefs.getString(key, null);
        if (json == null || json.equals("null") || json.isEmpty()) return new ArrayList<>();
        try {
            T[] values = new Gson().fromJson(json, type);
            return values == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(values));
        } catch (RuntimeException exception) {
            Timber.e("Could not read saved Event data");
            return new ArrayList<>();
        }
    }
}
