package nl.inversion.homeytools.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import timber.log.Timber;

public class WebhookUtil {

    private static final String PREF_WEBHOOKS = "pref_webhooks";
    private static final String PREF_WEBHOOK_EVENTS = "pref_webhook_events_v2";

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
        if (!getWebhookEventsByWebhookId(webhook.getId()).isEmpty()) return false;
        List<Webhook> webhooks = getWebhooks();
        webhooks.removeIf(item -> webhook.getId().equals(item.getId()));
        saveWebhooks(webhooks);
        return true;
    }

    public List<WebhookEvent> getWebhookEvents() {
        return readList(PREF_WEBHOOK_EVENTS, WebhookEvent[].class);
    }

    public void addWebhookEvent(WebhookEvent webhookEvent) {
        List<WebhookEvent> webhookEvents = getWebhookEvents();
        webhookEvents.add(webhookEvent);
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

    public void removeWebhookEvent(WebhookEvent webhookEvent) {
        List<WebhookEvent> webhookEvents = getWebhookEvents();
        webhookEvents.removeIf(item -> webhookEvent.getId().equals(item.getId()));
        saveWebhookEvents(webhookEvents);
    }

    public WebhookEvent getWebhookEventById(String id) {
        for (WebhookEvent event : getWebhookEvents()) {
            if (event.getId() != null && event.getId().equals(id)) return event;
        }
        return null;
    }

    public List<WebhookEvent> getAllWebhookEventsById(List<String> ids) {
        List<WebhookEvent> result = new ArrayList<>();
        for (String id : ids) {
            WebhookEvent event = getWebhookEventById(id);
            if (event != null) result.add(event);
        }
        return result;
    }

    public List<WebhookEvent> getWebhookEventsByWebhookId(String webhookId) {
        List<WebhookEvent> result = new ArrayList<>();
        for (WebhookEvent event : getWebhookEvents()) {
            if (webhookId != null && webhookId.equals(event.getWebhookId())) result.add(event);
        }
        return result;
    }

    public String getAllWebhookEventsAsSerial() {
        return new Gson().toJson(getWebhookEvents());
    }

    public void saveWebhooks(List<Webhook> webhooks) {
        editor.putString(PREF_WEBHOOKS, new Gson().toJson(webhooks)).apply();
    }

    public void saveWebhookEvents(List<WebhookEvent> webhookEvents) {
        String serializedEvents = new Gson().toJson(webhookEvents);
        if (serializedEvents.equals(sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null))) return;

        editor.putString(PREF_WEBHOOK_EVENTS, serializedEvents).apply();
        new WearHelper(appContext).syncWebhookEvents(serializedEvents);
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
