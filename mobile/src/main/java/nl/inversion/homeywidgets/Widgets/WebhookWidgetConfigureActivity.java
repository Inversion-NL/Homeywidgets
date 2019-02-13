package nl.inversion.homeywidgets.Widgets;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;

import java.util.List;

import nl.inversion.homeywidgets.Adapters.WidgetWebhookAdapter;
import nl.inversion.homeywidgets.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Containers.WidgetInfo;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class WebhookWidgetConfigureActivity extends Activity {

    int mAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    private List<WebhookEvent> webhookEvents;
    private Context context;

    public WebhookWidgetConfigureActivity() {
        super();
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        setContentView(R.layout.new_app_widget_configure);

        context = this;

        // Set the result to CANCELED.  This will cause the widget host to cancel
        // out of the widget placement if the user presses the back button.
        setResult(RESULT_CANCELED);

        SharedPrefHelper sharedPrefHelper = new SharedPrefHelper(this);
        webhookEvents = sharedPrefHelper.getWebhookEvents();

        // Find the widget id from the intent.
        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        if (extras != null) {
            mAppWidgetId = extras.getInt(
                    AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        }

        // If this activity was started with an intent without an app widget ID, finish immediately
        if (mAppWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        createListView();
    }

    private void createListView() {
        final WidgetWebhookAdapter adapter = new WidgetWebhookAdapter(this, webhookEvents);
        ListView listView = findViewById(R.id.widget_listview);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                WebhookEvent webhookEvent = adapter.data.get(position);
                Timber.d("Creating widget for webhook: %s", webhookEvent.getName());
                new SharedPrefHelper(context).addWidget(new WidgetInfo(mAppWidgetId, webhookEvent.getId()));

                // It is the responsibility of the configuration activity to update the app widget
                AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                WebhookWidget.updateAppWidget(context, appWidgetManager, mAppWidgetId);

                // Make sure we pass back the original appWidgetId
                Intent resultValue = new Intent();
                resultValue.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mAppWidgetId);
                setResult(RESULT_OK, resultValue);
                finish();
            }
        });
    }
}