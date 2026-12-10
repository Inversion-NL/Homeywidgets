package nl.inversion.homeytools.Widgets;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.api.HomeyWebhookErrorUtil;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.UI.DialogUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.containers.WidgetInfo;

public class WidgetListActivity extends AppCompatActivity {

    private final List<WidgetEntry> widgetEvents = new ArrayList<>();
    private WebhookUtil webhookUtil;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_widget_list);
        WindowInsetsUtil.applySystemBarInsets(this);

        webhookUtil = new WebhookUtil(this);
        loadWidgetEvents();

        GridView gridView = findViewById(R.id.widget_grid);
        TextView emptyView = findViewById(R.id.widget_list_empty);
        gridView.setAdapter(new WidgetAdapter());
        gridView.setEmptyView(emptyView);
    }

    private void loadWidgetEvents() {
        for (WidgetInfo widget : new WidgetUtil(this).getWidgets()) {
            WebhookEvent event = webhookUtil.getWebhookEventById(widget.getWebhookId());
            if (event != null) widgetEvents.add(new WidgetEntry(widget.getId(), event));
        }
    }

    private void sendEvent(WebhookEvent event) {
        Webhook webhook = webhookUtil.getWebhookById(event.getWebhookId());
        if (webhook == null) {
            DialogUtil.simpleAlertDialog(
                    this,
                    getString(R.string.mainActivity_send_favorite),
                    getString(R.string.mainActivity_favorite_webhook_missing));
            return;
        }

        Toast.makeText(this, R.string.mainActivity_webhook_sending, Toast.LENGTH_SHORT).show();
        HomeyWebhookConnector.sendTextWebhook(webhook, event, new HomeyWebhookConnector.Callback() {
            @Override
            public void result(String result) {
                String message = HomeyWebhookErrorUtil.getHumanReadableResult(WidgetListActivity.this, result);
                if ("ok".equals(message)) {
                    Toast.makeText(WidgetListActivity.this,
                            getString(R.string.mainActivity_favorite_sent, event.getName()),
                            Toast.LENGTH_SHORT).show();
                } else {
                    showSendError(message);
                }
            }

            @Override
            public void error(Exception exception) {
                showSendError(HomeyWebhookErrorUtil.getHumanReadableError(exception));
            }
        });
    }

    private void showSendError(String message) {
        DialogUtil.simpleAlertDialog(
                this,
                getString(R.string.mainActivity_send_favorite),
                getString(R.string.mainActivity_favorite_send_failed, message));
    }

    private static final class WidgetEntry {
        final int widgetId;
        final WebhookEvent event;

        WidgetEntry(int widgetId, WebhookEvent event) {
            this.widgetId = widgetId;
            this.event = event;
        }
    }

    private final class WidgetAdapter extends BaseAdapter {
        private final LayoutInflater inflater = LayoutInflater.from(WidgetListActivity.this);

        @Override
        public int getCount() {
            return widgetEvents.size();
        }

        @Override
        public WidgetEntry getItem(int position) {
            return widgetEvents.get(position);
        }

        @Override
        public long getItemId(int position) {
            return getItem(position).widgetId;
        }

        @NonNull
        @Override
        public View getView(int position, View convertView, @NonNull ViewGroup parent) {
            View card = convertView == null
                    ? inflater.inflate(R.layout.row_dashboard_widget, parent, false)
                    : convertView;
            WidgetEntry widget = getItem(position);
            WebhookEvent event = widget.event;
            ((TextView) card.findViewById(R.id.widget_event_name)).setText(event.getName());
            ((TextView) card.findViewById(R.id.widget_event_description)).setText(event.getDescription());
            View send = card.findViewById(R.id.button_sendWebhook);
            send.setContentDescription(getString(R.string.widget_editor_send_named, event.getName()));
            send.setOnClickListener(view -> sendEvent(event));
            View edit = card.findViewById(R.id.widget_list_edit);
            edit.setContentDescription(getString(R.string.widget_editor_edit_named, event.getName()));
            edit.setOnClickListener(view ->
                    startActivity(WidgetEditorActivity.createIntent(WidgetListActivity.this, widget.widgetId)));
            card.setOnClickListener(view -> sendEvent(event));
            return card;
        }
    }
}