package nl.inversion.homeytools.Events;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.Event;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.UI.DialogUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Webhook.WebhookEditor;

public class EventEditor extends AppCompatActivity {
    static final String EXTRA_EVENT_ID = "eventId";

    private static final int REQUEST_WEBHOOK_EDITOR = 1001;

    private int action;
    private Event event;
    private ActionBar toolbar;
    private WebhookUtil webhookUtil;
    private List<Webhook> webhooks = new ArrayList<>();
    @SuppressWarnings("FieldCanBeLocal")
    private ArrayAdapter<String> webhookAdapter;
    private boolean restoringSelection;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
        int COPY = 2;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_event_editor);
        WindowInsetsUtil.applySystemBarInsets(this);

        webhookUtil = new WebhookUtil(this);
        if (getSupportActionBar() != null) {
            toolbar = getSupportActionBar();
            toolbar.setDisplayHomeAsUpEnabled(true);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { handleBack(); }
        });

        action = getIntent().getIntExtra("action", ACTION.ADD);
        String eventId = getIntent().getStringExtra(EXTRA_EVENT_ID);
        if (action == ACTION.EDIT || action == ACTION.COPY) {
            editEvent(eventId);
        } else if (toolbar != null) {
            toolbar.setTitle(R.string.eventEditor_toolbar_title);
        }

        if (webhookUtil.getWebhooks().isEmpty()) {
            showNoWebhooksDialog();
        } else {
            setupWebhookSelector();
        }
    }

    private void showNoWebhooksDialog() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.eventEditor_noWebhooks)
                .setPositiveButton(R.string.yes, (dialog, which) ->
                        startActivityForResult(new Intent(this, WebhookEditor.class), REQUEST_WEBHOOK_EDITOR))
                .setNegativeButton(R.string.no, (dialog, which) -> {
                    setResult(RESULT_CANCELED);
                    finish();
                })
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void setupWebhookSelector() {
        webhooks = webhookUtil.getWebhooks();
        Spinner spinner = findViewById(R.id.webhook_selector);
        List<String> names = new ArrayList<>();
        for (Webhook webhook : webhooks) names.add(webhook.getName());

        webhookAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        webhookAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(webhookAdapter);

        int selection = 0;
        if (event != null) {
            for (int i = 0; i < webhooks.size(); i++) {
                if (webhooks.get(i).getId().equals(event.getWebhookId())) {
                    selection = i;
                    break;
                }
            }
        }
        restoringSelection = true;
        spinner.setSelection(selection);
        restoringSelection = false;

        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                if (event != null && !restoringSelection) event.setWebhookId(webhooks.get(position).getId());
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });

        ImageButton edit = findViewById(R.id.button_edit_webhook);
        edit.setOnClickListener(v -> {
            if (!webhooks.isEmpty()) {
                int position = spinner.getSelectedItemPosition();
                Intent intent = new Intent(this, WebhookEditor.class);
                intent.putExtra("webhookID", webhooks.get(position).getId());
                startActivityForResult(intent, REQUEST_WEBHOOK_EDITOR);
            }
        });
    }

    private void handleBack() {
        if (checkDataFields()) {
            saveEvent();
            if (event != null) new WidgetUtil(this).RefreshWidgetByWebhookId(event.getId());
            finish();
        }
    }

    private boolean checkDataFields() {
        EditText name = findViewById(R.id.geofence_name_input);
        EditText event = findViewById(R.id.event_input);
        EditText data1 = findViewById(R.id.webhook_data1_input);

        if (name.getText().toString().trim().isEmpty()) return toast(R.string.eventEditor_webhook_noName);
        if (event.getText().toString().trim().isEmpty()) return toast(R.string.eventEditor_webhook_noEvent);
        if (data1.getText().toString().trim().isEmpty()) return toast(R.string.eventEditor_webhook_noData1);
        return true;
    }

    private boolean toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        return false;
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.eventeditoractivity_menu_toolbar, menu);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        } else if (item.getItemId() == R.id.action_delete) {
            if (action == ACTION.ADD) {
                DialogUtil.simpleAlertWithOkAndCancelDialog(this,
                        getString(R.string.eventEditor_dialog_discard_title),
                        getString(R.string.eventEditor_dialog_discard_message),
                        (dialog, which) -> finish(), null);
            } else {
                DialogUtil.simpleAlertWithOkAndCancelDialog(this,
                        getString(R.string.eventEditor_dialog_delete_title),
                        getString(R.string.eventEditor_dialog_delete_message),
                        (dialog, which) -> { webhookUtil.removeEvent(event); finish(); }, null);
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void saveEvent() {
        EditText name = findViewById(R.id.geofence_name_input);
        EditText description = findViewById(R.id.webhook_description_input);
        EditText eventInput = findViewById(R.id.event_input);
        EditText data1 = findViewById(R.id.webhook_data1_input);
        EditText data2 = findViewById(R.id.webhook_data2_input);
        EditText data3 = findViewById(R.id.webhook_data3_input);
        Spinner spinner = findViewById(R.id.webhook_selector);

        String webhookId = webhooks.get(spinner.getSelectedItemPosition()).getId();
        if (action == ACTION.ADD) {
            event = new Event(UUID.randomUUID().toString(),
                    name.getText().toString().trim(),
                    description.getText().toString().trim(),
                    webhookId,
                    eventInput.getText().toString().trim(),
                    data1.getText().toString().trim(),
                    data2.getText().toString().trim(),
                    data3.getText().toString().trim());
            webhookUtil.addEvent(event);
        } else {
            event.setName(name.getText().toString().trim());
            event.setDescription(description.getText().toString().trim());
            event.setWebhookId(webhookId);
            event.setEvent(eventInput.getText().toString().trim());
            event.setData1(data1.getText().toString().trim());
            event.setData2(data2.getText().toString().trim());
            event.setData3(data3.getText().toString().trim());
            webhookUtil.changeEvent(event);
        }
    }

    private void editEvent(String id) {
        event = webhookUtil.getEventById(id);
        if (event != null) setWebhookTextFields();
    }

    private void setWebhookTextFields() {
        ((EditText) findViewById(R.id.geofence_name_input)).setText(event.getName());
        ((EditText) findViewById(R.id.webhook_description_input)).setText(event.getDescription());
        ((EditText) findViewById(R.id.event_input)).setText(event.getEvent());
        ((EditText) findViewById(R.id.webhook_data1_input)).setText(event.getData1());
        ((EditText) findViewById(R.id.webhook_data2_input)).setText(event.getData2());
        ((EditText) findViewById(R.id.webhook_data3_input)).setText(event.getData3());
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_WEBHOOK_EDITOR) {
            if (webhookUtil.getWebhooks().isEmpty()) {
                showNoWebhooksDialog();
            } else {
                setupWebhookSelector();
            }
        }
    }
}
