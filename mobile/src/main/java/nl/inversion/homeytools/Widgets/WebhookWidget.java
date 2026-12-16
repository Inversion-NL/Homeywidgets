package nl.inversion.homeytools.Widgets;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WidgetUtil;

/** Replaces previously rendered send actions with an unavailable state at cutover. */
public class WebhookWidget extends AppWidgetProvider {
    public static void updateAppWidget(Context context, AppWidgetManager manager, int id) {
        manager.updateAppWidget(id, new RemoteViews(context.getPackageName(), R.layout.widget_events_unavailable));
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            onUpdate(context, manager, manager.getAppWidgetIds(new ComponentName(context, WebhookWidget.class)));
        }
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateAppWidget(context, manager, id);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAppWidget(context, manager, id);
    }

    @Override public void onDeleted(Context context, int[] ids) {
        WidgetUtil widgets = new WidgetUtil(context);
        for (int id : ids) widgets.removeWidgetById(id);
    }
}
