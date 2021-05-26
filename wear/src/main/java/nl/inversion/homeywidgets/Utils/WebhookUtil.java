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

public class WebhookUtil {

    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_WEBHOOK_EVENTS = "pref_webhook_events";
    private final SharedPreferences sharedPrefs;
    private final SharedPreferences.Editor editor;

    @SuppressLint("CommitPrefEdits") //NON-NLS
    public WebhookUtil(Context context) {
        sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = sharedPrefs.edit();
    }

    public List<WebhookEvent> convertWebhookEventsFromSerial(String jsonWebhooks) {

        List<WebhookEvent> webhookEventList;

        Gson gson = new Gson();
        WebhookEvent[] webhookItem = gson.fromJson(jsonWebhooks, WebhookEvent[].class);
        webhookEventList = Arrays.asList(webhookItem);

        return new ArrayList<>(webhookEventList);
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

        return returnValue;
    }

    public String getWebhookEventsAsString() {

        if (sharedPrefs.contains(PREF_WEBHOOK_EVENTS)) {
            String jsonWebhooks = sharedPrefs.getString(PREF_WEBHOOK_EVENTS, null);
            //noinspection HardCodedStringLiteral
            if (jsonWebhooks == null || jsonWebhooks.equals("null")) return "";
            else return jsonWebhooks;
        } else return "";

    }

    public void saveWebhookEvents(List<WebhookEvent> webhookEvents) {
        Gson gson = new Gson();
        String jsonWebhookEvents = gson.toJson(webhookEvents);
        editor.putString(PREF_WEBHOOK_EVENTS, jsonWebhookEvents);
        editor.apply();
    }

    public int getNumberOfWebhooks() {
        return getWebhookEvents().size();
    }

}