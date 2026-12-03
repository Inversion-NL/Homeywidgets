package nl.inversion.homeywidgets.Widgets;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Adapters.WidgetWebhookAdapter;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.PurchaseUtil;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Utils.WidgetUtil;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;
import nl.inversion.homeywidgets.containers.WidgetInfo;
import timber.log.Timber;

public class WebhookWidgetConfigureActivity extends Activity {

    int mAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    private List<WebhookEvent> webhookEvents;
    private Context context;
    private PurchaseUtil purchaseUtil;

    public WebhookWidgetConfigureActivity() {
        super();
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        setContentView(R.layout.new_app_widget_configure);
        WindowInsetsUtil.applySystemBarInsets(this);

        context = this;

        // Set the result to CANCELED.  This will cause the widget host to cancel
        // out of the widget placement if the user presses the back button.
        setResult(RESULT_CANCELED);

        webhookEvents = new WebhookUtil(this).getWebhookEvents();
        purchaseUtil = new PurchaseUtil(this);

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

        // if (!hitVersionLimits()) createListView();
        createListView();
    }

    private void createListView() {
        final WidgetWebhookAdapter adapter = new WidgetWebhookAdapter(this, webhookEvents);
        ListView listView = findViewById(R.id.widget_listview);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            WebhookEvent webhookEvent = adapter.data.get(position);
            Timber.d("Creating widget for webhook: %s", webhookEvent.getName());
            new WidgetUtil(context).addWidget(new WidgetInfo(mAppWidgetId, webhookEvent.getId()));

            // It is the responsibility of the configuration activity to update the app widget
            AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
            WebhookWidget.updateAppWidget(context, appWidgetManager, mAppWidgetId);

            // Make sure we pass back the original appWidgetId
            Intent resultValue = new Intent();
            resultValue.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mAppWidgetId);
            setResult(RESULT_OK, resultValue);
            finish();
        });
    }

    private void showMaxNumberLayout(int maxNumberOfWidgets) {
        TextView explanation = findViewById(R.id.explanation);
        explanation.setText(R.string.configureWidgetActivity_explanation_limitReached);
        explanation.setGravity(Gravity.CENTER);

        ListView listView = findViewById(R.id.widget_listview);
        listView.setVisibility(View.GONE);

        TextView maxNumberOfWidgetsTextView = findViewById(R.id.maxNumberOfWidgets);
        maxNumberOfWidgetsTextView.setVisibility(View.VISIBLE);

        String text = getString(R.string.configureWidgetActivity_dialog_limit_reached_widgets_message1, maxNumberOfWidgets);
        text = text.concat("\n\n" + getString(R.string.configureWidgetActivity_dialog_limit_reached_widgets_message2));
        text = text.concat("\n" + getString(R.string.configureWidgetActivity_dialog_limit_reached_widgets_message3));
        text = text.concat("\n" + getString(R.string.configureWidgetActivity_dialog_limit_reached_widgets_message4));
        text = text.concat("\n\n" + getString(R.string.configureWidgetActivity_dialog_limit_reached_widgets_message5));
        maxNumberOfWidgetsTextView.setText(text);
    }

    private boolean hitVersionLimits() {

        List<String> ownedProducts = purchaseUtil.getListOfOwnedProducts();
        int numberOfWidgets = new WidgetUtil(this).getNumberOfWidgets();

        if (
                ownedProducts.isEmpty() &&
                        numberOfWidgets >= PurchaseUtil.PRODUCT_ADFREE_MAX_WIDGETS) {
            showMaxNumberLayout(PurchaseUtil.PRODUCT_ADFREE_MAX_WIDGETS);
            return true;
        } else if (ownedProducts.contains(PurchaseUtil.PRODUCT_ID_FULL)) {
            return false;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PRO) &&
                        numberOfWidgets == PurchaseUtil.PRODUCT_PRO_MAX_WIDGETS) {
            showMaxNumberLayout(PurchaseUtil.PRODUCT_PRO_MAX_WIDGETS);
            // Within the limits of pro
            return true;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_PLUS) &&
                        numberOfWidgets == PurchaseUtil.PRODUCT_PLUS_MAX_WIDGETS) {
            showMaxNumberLayout(PurchaseUtil.PRODUCT_PLUS_MAX_WIDGETS);
            // Within the limits of pro
            return true;
        } else if (
                ownedProducts.contains(PurchaseUtil.PRODUCT_ID_AD_FREE) &&
                        numberOfWidgets == PurchaseUtil.PRODUCT_ADFREE_MAX_WIDGETS) {
            showMaxNumberLayout(PurchaseUtil.PRODUCT_ADFREE_MAX_WIDGETS);
            // Within the limits of pro
            return true;
        }
        return false;
    }
}