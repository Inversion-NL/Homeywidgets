package nl.inversion.homeywidgets.Widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;

import java.util.Random;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Services.SendWebhookIntentService;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Utils.WidgetUtil;
import nl.inversion.homeywidgets.containers.WidgetInfo;
import timber.log.Timber;

public class WebhookWidget extends AppWidgetProvider {

    @SuppressWarnings("HardCodedStringLiteral")
    private static final String ACTION_WIDGET_SEND_WEBHOOK = "nl.inversion.homeywidgets_sendWebhook";
    @SuppressWarnings("HardCodedStringLiteral")
    private static final String INTENT_EXTRA_WIDGET_ID = "appWidgetId";

    public static void updateAppWidget(
            Context context,
            AppWidgetManager appWidgetManager,
            int appWidgetId) {

        WidgetUtil widgetUtil = new WidgetUtil(context);
        String name, description;

        WidgetInfo widgetInfo = widgetUtil.getWidgetById(appWidgetId);
        if (widgetInfo != null) {

            WebhookEvent webhookEvent =
                    new WebhookUtil(context).getWebhookEventById(widgetInfo.getWebhookId());

            if (webhookEvent != null) {
                name = webhookEvent.getName();
                description = webhookEvent.getDescription();

                RemoteViews remoteViews =
                        new RemoteViews(context.getPackageName(), R.layout.webhook_widget);
                remoteViews.setTextViewText(R.id.widget_webhookEventName, name);
                remoteViews.setTextViewText(R.id.widget_webhookEventDescription, description);

                remoteViews.setOnClickPendingIntent(
                        R.id.widget_button_sendWebhook,
                        getPendingSelfIntent(context, ACTION_WIDGET_SEND_WEBHOOK, appWidgetId)
                );

                appWidgetManager.updateAppWidget(appWidgetId, remoteViews);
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
        int requestCode = new Random().nextInt();
        return PendingIntent.getBroadcast(
                context,
                requestCode,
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