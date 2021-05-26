package nl.inversion.homeywidgets.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import timber.log.Timber;

public class WebhookUtil {

    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_WEBHOOK_EVENTS = "pref_webhook_events";

    private final SharedPreferences sharedPrefs;
    private final SharedPreferences.Editor editor;

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("CommitPrefEdits")
    public WebhookUtil(Context context) {
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = sharedPrefs.edit();
    }

    public void addWebhookEvent(WebhookEvent webhookEvent){
        List<WebhookEvent> webhookEvents = getWebhookEvents();
        if (webhookEvents == null) webhookEvents = new ArrayList<>();
        webhookEvents.add(webhookEvent);
        saveWebhookEvents(webhookEvents);
    }

    public List<WebhookEvent> getWebhookEvents() {
        List<WebhookEvent> webhookEventList = new ArrayList<>();
        List<WebhookEvent> returnValue;

        if (sharedPrefs.contains(PREF_WEBHOOK_EVENTS)) {
            String jsonWebhooks = sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null);
            //noinspection HardCodedStringLiteral
            if (jsonWebhooks == null || jsonWebhooks.equals("null")) return webhookEventList;

            Gson gson = new Gson();
            WebhookEvent[] webhookItem = gson.fromJson(jsonWebhooks, WebhookEvent[].class);
            webhookEventList = Arrays.asList(webhookItem);

            returnValue = new ArrayList<>(webhookEventList);

        } else return webhookEventList;

        Timber.d("Loaded %s webhook events", returnValue.size());
        return returnValue;
    }

    public String getAllWebhookEventsAsSerial() {
        return new Gson().toJson(getWebhookEvents());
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

    public List<WebhookEvent> getAllWebhookEventsById(List<String> webhookEventIds) {
        List<WebhookEvent> webhookEvents = new ArrayList<>();

        for (String w : webhookEventIds) {
            webhookEvents.add(getWebhookEventById(w));
        }
        return webhookEvents;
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

    public void saveWebhookEvents(List<WebhookEvent> webhookEvents) {
        Gson gson = new Gson();
        String jsonWebhookEvents = gson.toJson(webhookEvents);
        editor.putString(PREF_WEBHOOK_EVENTS, jsonWebhookEvents);
        editor.apply();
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

    @SuppressWarnings({"unused", "RedundantSuppression"})
    public int getNumberOfWebhooks() {
        return getWebhookEvents().size();
    }
}