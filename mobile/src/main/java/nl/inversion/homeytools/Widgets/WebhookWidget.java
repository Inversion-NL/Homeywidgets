package nl.inversion.homeytools.Widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;

import java.util.LinkedHashMap;
import java.util.Map;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.Services.SendWebhookIntentService;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.containers.WidgetAppearance;
import nl.inversion.homeytools.containers.WidgetInfo;
import timber.log.Timber;

public class WebhookWidget extends AppWidgetProvider {

    private static final int WIDE_MIN_WIDTH_DP = 120;

    @SuppressWarnings("HardCodedStringLiteral")
    private static final String ACTION_WIDGET_SEND_WEBHOOK = "nl.inversion.homeywidgets_sendWebhook";
    @SuppressWarnings("HardCodedStringLiteral")
    private static final String INTENT_EXTRA_WIDGET_ID = "appWidgetId";

    public static void updateAppWidget(
            Context context,
            AppWidgetManager appWidgetManager,
            int appWidgetId) {

        WidgetUtil widgetUtil = new WidgetUtil(context);

        WidgetInfo widgetInfo = widgetUtil.getWidgetById(appWidgetId);
        if (widgetInfo != null) {

            WebhookEvent webhookEvent =
                    new WebhookUtil(context).getWebhookEventById(widgetInfo.getWebhookId());

            if (webhookEvent != null) {
                WidgetAppearance appearance = widgetInfo.getAppearance();
                if (appearance == null) appearance = WidgetRenderer.defaultAppearance();
                PendingIntent send = getPendingSelfIntent(context, ACTION_WIDGET_SEND_WEBHOOK, appWidgetId);
                RemoteViews wide = WidgetRenderer.create(context, webhookEvent,
                        webhookEvent.getDescription(), appearance, send);
                RemoteViews compact = WidgetRenderer.compact(context, webhookEvent, appearance, send);

                RemoteViews views;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Map<SizeF, RemoteViews> sizes = new LinkedHashMap<>();
                    sizes.put(new SizeF(1, 1), compact);
                    sizes.put(new SizeF(WIDE_MIN_WIDTH_DP, 1), wide);
                    views = new RemoteViews(sizes);
                } else {
                    int width = appWidgetManager.getAppWidgetOptions(appWidgetId).getInt(
                            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WIDE_MIN_WIDTH_DP);
                    views = width > 0 && width < WIDE_MIN_WIDTH_DP ? compact : wide;
                }
                appWidgetManager.updateAppWidget(appWidgetId, views);
            }
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {

        // There may be multiple widgets active, so update all of them
        for (int appWidgetId : appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int appWidgetId,
            Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, manager, appWidgetId, newOptions);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) updateAppWidget(context, manager, appWidgetId);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        if (ACTION_WIDGET_SEND_WEBHOOK.equals(intent.getAction())) {
            Bundle extras = intent.getExtras();
            if (extras != null) {
                int appWidgetId = extras.getInt(INTENT_EXTRA_WIDGET_ID, 0);
                if (appWidgetId != 0) startWebhookSendService(context, appWidgetId);
            }
        }
    }

    @SuppressWarnings("SameParameterValue")
    protected static PendingIntent getPendingSelfIntent(
            Context context,
            String action,
            int appWidgetId) {

        Intent intent = new Intent(context, WebhookWidget.class);
        intent.setAction(action);
        intent.putExtra(INTENT_EXTRA_WIDGET_ID, appWidgetId);
        return PendingIntent.getBroadcast(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void startWebhookSendService(Context context, int appWidgetId) {
        WidgetInfo widgetInfo = new WidgetUtil(context).getWidgetById(appWidgetId);

        if (widgetInfo != null) {
            Intent intent = new Intent(context, SendWebhookIntentService.class);
            intent.setAction(SendWebhookIntentService.ACTION_SEND_WEBHOOK);
            intent.putExtra(SendWebhookIntentService.PARAM_WEBHOOK_ID, widgetInfo.getWebhookId());

            ContextCompat.startForegroundService(context, intent);
        } else Timber.d("Widget id %d, loaded from shared prefs, was null", appWidgetId);

    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        super.onDeleted(context, appWidgetIds);

        WidgetUtil widgetUtil = new WidgetUtil(context);

        for (int appWidgetId : appWidgetIds) {
            widgetUtil.removeWidgetById(appWidgetId);
        }
    }

    @Override
    public void onRestored(Context context, int[] oldWidgetIds, int[] newWidgetIds) {
        super.onRestored(context, oldWidgetIds, newWidgetIds);
        //TODO add action when app is being restored
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        new WidgetUtil(context).removeAllWidgets();
    }
}