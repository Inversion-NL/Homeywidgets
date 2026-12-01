package nl.inversion.homeywidgets.Webhook;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.UUID;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.UI.DialogUtil;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Utils.WidgetUtil;
import nl.inversion.homeywidgets.containers.LocationInfo;

public class WebhookEventEditor extends AppCompatActivity {

    private int action;
    private WebhookEvent webhookEvent;
    private ActionBar toolbar;
    private WebhookUtil webhookUtil;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
        int COPY = 2;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_webhook_event_editor);

        webhookUtil = new WebhookUtil(this);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            toolbar = getSupportActionBar();
            toolbar.setDisplayHomeAsUpEnabled(true);
        }

        if (savedInstanceState == null) {
            Bundle extras = getIntent().getExtras();
            if (extras != null) {
                //noinspection HardCodedStringLiteral
                action = extras.getInt("action", ACTION.ADD);
                String webhookEventID = extras.getString("webhookEventID");

                switch (action) {
                    case ACTION.EDIT:
                    case ACTION.COPY:
                        editWebhookEvent(webhookEventID);
                        break;

                    case ACTION.ADD:
                        if (toolbar != null) toolbar.setTitle(getString(R.string.webhookEditor_toolbar_title));
                    default:
                }
            }
        }
    }

    private void handleBack() {
        if (checkDataFields()) {
            saveWebhookEvent();
            updateWidgets();
            finish();
        }
    }

    private void updateWidgets() {
        new WidgetUtil(this).RefreshWidgetByWebhookId(webhookEvent.getId());
    }

    private boolean checkDataFields() {

        EditText webhookName = findViewById(R.id.geofence_name_input);
        EditText webhookEventEvent = findViewById(R.id.webhook_event_input);
        EditText webhookId = findViewById(R.id.webhook_id_input);
        EditText webhookToken = findViewById(R.id.webhook_token_input);
        EditText webhookEventData1 = findViewById(R.id.webhook_data1_input);

        if (webhookName.getText().toString().trim().isEmpty()) {
            sendSimpleToast(getString(R.string.webhookEditor_webhook_noName));
            return false;
        }

        if (webhookId.getText().toString().trim().isEmpty()) {
            sendSimpleToast(getString(R.string.webhookEditor_webhook_noId));
            return false;
        }

        if (webhookToken.getText().toString().trim().isEmpty()) {
            sendSimpleToast(getString(R.string.webhookEditor_webhook_noToken));
            return false;
        }

        if (webhookEventEvent.getText().toString().trim().isEmpty()) {
            sendSimpleToast(getString(R.string.webhookEditor_webhook_noEvent));
            return false;
        }

        if (webhookEventData1.getText().toString().trim().isEmpty()) {
            sendSimpleToast(getString(R.string.webhookEditor_webhook_noData1));
            return false;
        }

        return true;
    }

    private void sendSimpleToast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            if (checkDataFields()) {
                getOnBackPressedDispatcher().onBackPressed();
                return false;
            } else return true;
        } else if (itemId == R.id.action_delete) {
            if (action == ACTION.ADD) showDiscardChangesDialog();
            else checkLastWebhookEvent();
            return false;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.webhookeventeditoractivity_menu_toolbar, menu);
        return true;
    }

    private void checkLastWebhookEvent() {
        List<LocationInfo> locations = new GeoUtil(this).getLocations();
        List<WebhookEvent> webhookEvents = webhookUtil.getWebhookEvents();
        if (!locations.isEmpty() && webhookEvents.size() == 1) showLastWebhookEventWarningDialog();
        else showDeleteDialog();
    }

    private void showLastWebhookEventWarningDialog() {
        DialogUtil.simpleAlertWithOkDialog(
                this,
                getString(R.string.mainActivity_dialog_removeLastWebhook_title),
                getString(R.string.mainActivity_dialog_removeLastWebhook_message), (dialog, which) -> {

                });
    }

    private void showDeleteDialog() {

        DialogUtil.simpleAlertWithOkAndCancelDialog(
            this,
            getString(R.string.webhookEditor_dialog_delete_title),
            getString(R.string.webhookEditor_dialog_delete_message),
                (dialog, which) -> {
                    webhookUtil.removeWebhookEvent(webhookEvent);
                    finish();
                },
                (dialog, which) -> {
                    // Do nothing
                });
    }

    public void showDiscardChangesDialog() {
        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.webhookEditor_dialog_discard_title),
                getString(R.string.webhookEditor_dialog_discard_message),
                (dialog, which) -> finish(),
                (dialog, which) -> {
                    // do nothing
                });
    }

    private void saveWebhookEvent() {
        EditText webhookName = findViewById(R.id.geofence_name_input);
        EditText webhookDescription = findViewById(R.id.webhook_description_input);
        EditText webhookEventEvent = findViewById(R.id.webhook_event_input);
        EditText webhookId = findViewById(R.id.webhook_id_input);
        EditText webhookToken = findViewById(R.id.webhook_token_input);
        EditText webhookEventData1 = findViewById(R.id.webhook_data1_input);
        EditText webhookEventData2 = findViewById(R.id.webhook_data2_input);
        EditText webhookEventData3 = findViewById(R.id.webhook_data3_input);

        String webhookNameText = webhookName.getText().toString().trim();
        String webhookDescriptionText = webhookDescription.getText().toString().trim();
        String webhookEventText = webhookEventEvent.getText().toString().trim();
        String webhookIdText = webhookId.getText().toString().trim();
        String webhookTokenText = webhookToken.getText().toString().trim();
        String webhookEventData1Text = webhookEventData1.getText().toString().trim();
        String webhookEventData2Text = webhookEventData2.getText().toString().trim();
        String webhookEventData3Text = webhookEventData3.getText().toString().trim();

        switch (action){
            case ACTION.ADD:
                webhookEvent = new WebhookEvent(
                    UUID.randomUUID().toString(),
                    webhookNameText,
                    webhookDescriptionText,
                    webhookIdText,
                    webhookTokenText,
                    webhookEventText,
                    webhookEventData1Text,
                    webhookEventData2Text,
                    webhookEventData3Text);
                webhookUtil.addWebhookEvent(webhookEvent);
                break;

            case ACTION.EDIT:
            case ACTION.COPY:
                webhookEvent.setName(webhookNameText);
                webhookEvent.setDescription(webhookDescriptionText);
                webhookEvent.setEvent(webhookEventText);
                webhookEvent.setWebhookId(webhookIdText);
                webhookEvent.setToken(webhookTokenText);
                webhookEvent.setData1(webhookEventData1Text);
                webhookEvent.setData2(webhookEventData2Text);
                webhookEvent.setData3(webhookEventData3Text);
                webhookUtil.changeWebhookEvent(webhookEvent);
                break;
        }
    }

    private void editWebhookEvent(String webhookEventID) {
        webhookEvent = webhookUtil.getWebhookEventById(webhookEventID);
        if (webhookEvent != null) setWebhookTextFields();
    }

    private void setWebhookTextFields() {
        EditText webhookName = findViewById(R.id.geofence_name_input);
        webhookName.setText(webhookEvent.getName());

        EditText webhookDescription = findViewById(R.id.webhook_description_input);
        webhookDescription.setText(webhookEvent.getDescription());

        EditText webhookEventInput = findViewById(R.id.webhook_event_input);
        webhookEventInput.setText(webhookEvent.getEvent());

        EditText webhookId = findViewById(R.id.webhook_id_input);
        webhookId.setText(webhookEvent.getWebhookId());

        EditText webhookToken = findViewById(R.id.webhook_token_input);
        webhookToken.setText(webhookEvent.getToken());

        EditText webhookEventData1 = findViewById(R.id.webhook_data1_input);
        webhookEventData1.setText(webhookEvent.getData1());

        EditText webhookEventData2 = findViewById(R.id.webhook_data2_input);
        webhookEventData2.setText(webhookEvent.getData2());

        EditText webhookEventData3 = findViewById(R.id.webhook_data3_input);
        webhookEventData3.setText(webhookEvent.getData3());
    }
}