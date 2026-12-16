package nl.inversion.homeytools.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.Event;
import timber.log.Timber;

public class WebhookUtil {

    private static final String PREF_WEBHOOKS = "pref_webhooks";
    private static final String PREF_EVENTS = "pref_webhook_events_v2";

    private final Context appContext;
    private final SharedPreferences sharedPrefs;
    private final SharedPreferences.Editor editor;

    @SuppressLint("CommitPrefEdits")
    public WebhookUtil(Context context) {
        appContext = context.getApplicationContext();
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(appContext);
        editor = sharedPrefs.edit();
    }

    public List<Webhook> getWebhooks() {
        return readList(PREF_WEBHOOKS, Webhook[].class);
    }

    public Webhook getWebhookById(String id) {
        for (Webhook webhook : getWebhooks()) {
            if (webhook.getId() != null && webhook.getId().equals(id)) return webhook;
        }
        return null;
    }

    public void addWebhook(Webhook webhook) {
        List<Webhook> webhooks = getWebhooks();
        webhooks.add(webhook);
        saveWebhooks(webhooks);
    }

    public void changeWebhook(Webhook webhook) {
        List<Webhook> webhooks = getWebhooks();
        for (int i = 0; i < webhooks.size(); i++) {
            if (webhooks.get(i).getId().equals(webhook.getId())) {
                webhooks.set(i, webhook);
                break;
            }
        }
        saveWebhooks(webhooks);
    }

    public boolean removeWebhook(Webhook webhook) {
        if (!getEventsByWebhookId(webhook.getId()).isEmpty()) return false;
        List<Webhook> webhooks = getWebhooks();
        webhooks.removeIf(item -> webhook.getId().equals(item.getId()));
        saveWebhooks(webhooks);
        return true;
    }

    public List<Event> getEvents() {
        return readList(PREF_EVENTS, Event[].class);
    }

    public void addEvent(Event event) {
        List<Event> events = getEvents();
        events.add(event);
        saveEvents(events);
    }

    public void changeEvent(Event event) {
        List<Event> events = getEvents();
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i).getId().equals(event.getId())) {
                events.set(i, event);
                break;
            }
        }
        saveEvents(events);
    }

    public void removeEvent(Event event) {
        List<Event> events = getEvents();
        events.removeIf(item -> event.getId().equals(item.getId()));
        saveEvents(events);
    }

    public Event getEventById(String id) {
        for (Event event : getEvents()) {
            if (event.getId() != null && event.getId().equals(id)) return event;
        }
        return null;
    }

    public List<Event> getAllEventsById(List<String> ids) {
        List<Event> result = new ArrayList<>();
        for (String id : ids) {
            Event event = getEventById(id);
            if (event != null) result.add(event);
        }
        return result;
    }

    public List<Event> getEventsByWebhookId(String webhookId) {
        List<Event> result = new ArrayList<>();
        for (Event event : getEvents()) {
            if (webhookId != null && webhookId.equals(event.getWebhookId())) result.add(event);
        }
        return result;
    }

    public String getAllEventsAsSerial() {
        return new Gson().toJson(getEvents());
    }

    public void saveWebhooks(List<Webhook> webhooks) {
        editor.putString(PREF_WEBHOOKS, new Gson().toJson(webhooks)).apply();
    }

    public void saveEvents(List<Event> events) {
        String serializedEvents = new Gson().toJson(events);
        if (serializedEvents.equals(sharedPrefs.getString(PREF_EVENTS, null))) return;

        editor.putString(PREF_EVENTS, serializedEvents).apply();
        new WearHelper(appContext).syncEvents(serializedEvents);
    }

    public int getNumberOfWebhooks() {
        return getWebhooks().size();
    }

    private <T> List<T> readList(String key, Class<T[]> type) {
        String json = sharedPrefs.getString(key, null);
        if (json == null || json.equals("null") || json.isEmpty()) return new ArrayList<>();
        try {
            T[] values = new Gson().fromJson(json, type);
            return values == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(values));
        } catch (RuntimeException exception) {
            Timber.e(exception, "Could not read webhook data");
            return new ArrayList<>();
        }
    }
}
