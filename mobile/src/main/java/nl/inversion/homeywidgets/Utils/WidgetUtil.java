package nl.inversion.homeywidgets.Utils;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.inversion.homeywidgets.Widgets.WebhookWidget;
import nl.inversion.homeywidgets.containers.WidgetInfo;
import timber.log.Timber;

public class WidgetUtil {

    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_WIDGETS_LIST = "pref_widgets_list";

    private final SharedPreferences prefs;
    private final SharedPreferences.Editor editor;
    private final Context context;

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("CommitPrefEdits")
    public WidgetUtil(Context context) {
        this.context = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = prefs.edit();
    }

    public void RefreshAllWidgets() {
        List<WidgetInfo> widgets = getWidgets();
        updateWidgets(widgets);
    }

    public void RefreshWidgetByWebhookId(String webhookId) {
        List<WidgetInfo> widgets = getAllWidgetsByWebhookId(webhookId);
        updateWidgets(widgets);
    }

    private void updateWidgets(List<WidgetInfo> widgets) {
        if (widgets.size() > 0) {
            int[] ids = new int[widgets.size()];
            int i = 0;

            for (WidgetInfo w : widgets) {
                ids[i] = w.getId();
                i++;
            }

            Intent intent = new Intent(context, WebhookWidget.class);
            intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);

            context.sendBroadcast(intent);
        } else {
            Timber.d("No widgets to update");
        }
    }

    public int getNumberOfWidgets() {
        return getWidgets().size();
    }

    public List<WidgetInfo> getWidgets() {
        List<WidgetInfo> widgetList = new ArrayList<>();
        List<WidgetInfo> returnValue;

        if (prefs.contains(PREF_WIDGETS_LIST)) {
            String jsonLocations = prefs.getString(PREF_WIDGETS_LIST, null);
            //noinspection HardCodedStringLiteral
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

    private List<WidgetInfo> getAllWidgetsByWebhookId(String webhookId) {
        List<WidgetInfo> widgets = getWidgets();
        List<WidgetInfo> widgetsWithMatchingWebhookId = new ArrayList<>();

        for (WidgetInfo w : widgets) {
            if (w.getWebhookId().equals(webhookId)) widgetsWithMatchingWebhookId.add(w);
        }
        return widgetsWithMatchingWebhookId;
    }

    private void saveWidgets(List<WidgetInfo> widgetInfoList) {
        Timber.d("Saving %d widgets", widgetInfoList.size());
        Gson gson = new Gson();
        String jsonWebhookEvents = gson.toJson(widgetInfoList);
        editor.putString(PREF_WIDGETS_LIST, jsonWebhookEvents);
        editor.apply();
    }

    public void removeWidget(WidgetInfo widgetInfo) {
        Timber.d("removing widget: %s", widgetInfo.getId());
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
        Timber.d("removing widget: %s", id);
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
        Timber.d("Adding widget: %s", widgetInfo.getId());
        List<WidgetInfo> widgets = getWidgets();
        if (widgets == null) widgets = new ArrayList<>();
        widgets.add(widgetInfo);
        saveWidgets(widgets);
    }

    public void removeAllWidgets() {
        List<WidgetInfo> widgets = new ArrayList<>();
        Timber.d("Removing all widgets (%d)", widgets.size());
        saveWidgets(widgets);
    }
}