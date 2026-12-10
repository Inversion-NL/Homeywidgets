package nl.inversion.homeytools.Widgets;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.PurchaseUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

public class WebhookWidgetConfigureActivity extends AppCompatActivity {

    int mAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    private List<WebhookEvent> webhookEvents;

    private PurchaseUtil purchaseUtil;
    private final ActivityResultLauncher<Intent> widgetEditor = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK, result.getData());
                    finish();
                }
            });

    public WebhookWidgetConfigureActivity() {
        super();
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        setContentView(R.layout.new_app_widget_configure);
        WindowInsetsUtil.applySystemBarInsets(this);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.configureWidgetActivity_toolbar);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        // Set the result to CANCELED. This will cause the widget host to cancel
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

        if (new WidgetUtil(this).getWidgetById(mAppWidgetId) != null) {
            startActivity(WidgetEditorActivity.createIntent(this, mAppWidgetId)
                    .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT));
            finish();
            return;
        }

        // if (!hitVersionLimits()) createListView();
        createListView();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void createListView() {
        ListView listView = findViewById(R.id.widget_listview);
        listView.setItemsCanFocus(true);
        View header = getLayoutInflater().inflate(R.layout.widget_selector_header, listView, false);
        listView.addHeaderView(header, null, false);
        header.findViewById(R.id.widget_selector_empty).setVisibility(
                webhookEvents.isEmpty() ? View.VISIBLE : View.GONE);
        listView.setAdapter(new WidgetWebhookAdapter(this, webhookEvents, this::editNewWidget));
    }

    private void editNewWidget(WebhookEvent event) {
        widgetEditor.launch(WidgetEditorActivity.newWidgetIntent(this, mAppWidgetId, event.getId()));
    }

    private void showMaxNumberLayout(int maxNumberOfWidgets) {
        setTitle(R.string.configureWidgetActivity_explanation_limitReached);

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