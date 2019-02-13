package nl.inversion.homeywidgets.Utils;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;

import java.util.List;

import nl.inversion.homeywidgets.Containers.WidgetInfo;
import nl.inversion.homeywidgets.Widgets.WebhookWidget;

public class WidgetUtil {

    public static void RefreshAllWidgets(Context context) {
        List<WidgetInfo> widgets = new SharedPrefHelper(context).getWidgets();
        updateWidgets(context, widgets);
    }

    public static void RefreshWidgetByWebhookId(Context context, String webhookId) {
        List<WidgetInfo> widgets = new SharedPrefHelper(context).getAllWidgetsByWebhookId(webhookId);
        updateWidgets(context, widgets);
    }

    private static void updateWidgets(Context context, List<WidgetInfo> widgets) {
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
        }
    }
}