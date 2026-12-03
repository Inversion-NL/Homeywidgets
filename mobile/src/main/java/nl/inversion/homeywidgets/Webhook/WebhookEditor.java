package nl.inversion.homeywidgets.Webhook;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.UUID;

import nl.inversion.api.Containers.Webhook;
import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.API.HomeyWebhookConnector;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.WebhookUtil;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;

public class WebhookEditor extends AppCompatActivity {

    private static final String WEBHOOK_ID = "webhookID";

    private WebhookUtil webhookUtil;
    private Webhook webhook;
    private boolean isNew;
    private String originalFingerprint;
    private String testedFingerprint;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_webhook_editor);
        WindowInsetsUtil.applySystemBarInsets(this);
        webhookUtil = new WebhookUtil(this);

        String id = getIntent().getStringExtra(WEBHOOK_ID);
        webhook = id == null ? null : webhookUtil.getWebhookById(id);
        isNew = webhook == null;
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(isNew ? R.string.webhookEditor_new_title : R.string.webhookEditor_edit_title);
        }
        if (!isNew) {
            setFields();
            originalFingerprint = currentFingerprint();
        }

        Button testButton = findViewById(R.id.button_test_webhook);
        testButton.setOnClickListener(view -> testCurrentWebhook());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { saveAndFinish(); }
        });
    }

    private void setFields() {
        ((EditText) findViewById(R.id.webhook_name_input)).setText(webhook.getName());
        ((EditText) findViewById(R.id.webhook_description_input)).setText(webhook.getDescription());
        ((EditText) findViewById(R.id.webhook_id_input)).setText(webhook.getWebhookId());
        ((EditText) findViewById(R.id.webhook_token_input)).setText(webhook.getToken());
    }

    private boolean validate() {
        if (text(R.id.webhook_name_input).isEmpty()) return error(R.string.webhookEditor_webhook_noName);
        if (text(R.id.webhook_id_input).isEmpty()) return error(R.string.webhookEditor_webhook_noId);
        if (text(R.id.webhook_token_input).isEmpty()) return error(R.string.webhookEditor_webhook_noToken);
        return true;
    }

    private boolean error(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        return false;
    }

    private String text(int id) {
        return ((EditText) findViewById(id)).getText().toString().trim();
    }

    private String currentFingerprint() {
        return fingerprint(
                text(R.id.webhook_name_input),
                text(R.id.webhook_description_input),
                text(R.id.webhook_id_input),
                text(R.id.webhook_token_input)
        );
    }

    private String fingerprint(String name, String description, String webhookId, String token) {
        return name + "\u0000" + description + "\u0000" + webhookId + "\u0000" + token;
    }

    private Webhook currentWebhookForTesting() {
        String id = isNew ? UUID.randomUUID().toString() : webhook.getId();
        return new Webhook(
                id,
                text(R.id.webhook_name_input),
                text(R.id.webhook_description_input),
                text(R.id.webhook_id_input),
                text(R.id.webhook_token_input)
        );
    }

    private void testCurrentWebhook() {
        if (!validate()) return;

        Webhook webhookToTest = currentWebhookForTesting();
        String fingerprint = currentFingerprint();
        Button testButton = findViewById(R.id.button_test_webhook);
        testButton.setEnabled(false);

        HomeyWebhookConnector.testWebhook(webhookToTest, new HomeyWebhookConnector.TestWebhookCallback() {
            @Override public void result(int statusCode) {
                testButton.setEnabled(true);
                if (statusCode >= 200 && statusCode < 300) {
                    testedFingerprint = fingerprint;
                    Toast.makeText(
                            WebhookEditor.this,
                            getString(R.string.webhookEditor_test_success, statusCode),
                            Toast.LENGTH_LONG
                    ).show();
                } else {
                    Toast.makeText(
                            WebhookEditor.this,
                            getString(R.string.webhookEditor_test_failed, statusCode),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override public void error(Exception exception) {
                testButton.setEnabled(true);
                String message = exception.getLocalizedMessage();
                if (message == null || message.isEmpty()) message = exception.getClass().getSimpleName();
                Toast.makeText(
                        WebhookEditor.this,
                        getString(R.string.webhookEditor_test_error, message),
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void saveAndFinish() {
        if (!validate()) return;
        String fingerprint = currentFingerprint();
        boolean unchangedExistingWebhook = !isNew && fingerprint.equals(originalFingerprint);
        if (!unchangedExistingWebhook && !fingerprint.equals(testedFingerprint)) {
            error(R.string.webhookEditor_test_required);
            return;
        }

        if (isNew) {
            webhook = new Webhook(
                    UUID.randomUUID().toString(),
                    text(R.id.webhook_name_input),
                    text(R.id.webhook_description_input),
                    text(R.id.webhook_id_input),
                    text(R.id.webhook_token_input)
            );
            webhookUtil.addWebhook(webhook);
        } else {
            webhook.setName(text(R.id.webhook_name_input));
            webhook.setDescription(text(R.id.webhook_description_input));
            webhook.setWebhookId(text(R.id.webhook_id_input));
            webhook.setToken(text(R.id.webhook_token_input));
            webhookUtil.changeWebhook(webhook);
        }
        setResult(RESULT_OK);
        finish();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.webhookeditoractivity_menu_toolbar, menu);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            saveAndFinish();
            return true;
        }
        if (item.getItemId() == R.id.action_delete) {
            handleDelete();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void handleDelete() {
        if (isNew) {
            finish();
            return;
        }

        List<WebhookEvent> events = webhookUtil.getWebhookEventsByWebhookId(webhook.getId());
        if (!events.isEmpty()) {
            StringBuilder message = new StringBuilder(getString(R.string.webhookEditor_in_use));
            for (WebhookEvent event : events) message.append("\n• ").append(event.getName());
            new AlertDialog.Builder(this)
                    .setMessage(message.toString())
                    .setPositiveButton(R.string.yes, null)
                    .show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.webhookEditor_dialog_delete_title)
                .setMessage(R.string.webhookEditor_dialog_delete_message)
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    webhookUtil.removeWebhook(webhook);
                    setResult(RESULT_OK);
                    finish();
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }
}
