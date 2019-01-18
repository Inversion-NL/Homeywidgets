package inversion.nl.homeywidgets;

import android.content.DialogInterface;
import android.os.Build;
import android.os.Bundle;
import android.support.v7.app.AlertDialog;
import android.support.v7.app.AppCompatActivity;
import android.support.v7.widget.Toolbar;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.Toast;

import java.util.UUID;

import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;

public class WebhookEventEditor extends AppCompatActivity {

    private int action;
    private SharedPrefHelper sharedPrefHelper;
    private WebhookEvent webhookEvent;

    public interface ACTION {
        int EDIT = 0;
        int ADD = 1;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_webhook_event_editor);

        sharedPrefHelper = new SharedPrefHelper(this);

        // toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        if (savedInstanceState == null) {
            Bundle extras = getIntent().getExtras();
            if (extras != null) {
                action = extras.getInt("action", 1);
                String webhookEventID = extras.getString("webhookEventID");

                switch (action) {
                    case ACTION.EDIT:
                        editWebhookEvent(webhookEventID);
                        break;

                    case ACTION.ADD:
                        toolbar.setTitle("Add webhook event");
                    default:
                }
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (checkDataFields()) {
            saveWebhookEvent();
            super.onBackPressed();
        }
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

        switch (item.getItemId()) {
            case android.R.id.home:
                onBackPressed();
                break;

            case R.id.action_delete:
                if (action == ACTION.ADD) showDiscardChangesDialog();
                else showDeleteDialog();
                break;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.webhookeventeditoractivity_menu_toolbar, menu);
        return true;
    }

    private void showDeleteDialog() {
        AlertDialog.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        } else {
            builder = new AlertDialog.Builder(this);
        }
        builder.setTitle("Delete webhook?")
            .setMessage("Are you sure you want to delete this webhook?")
            .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    sharedPrefHelper.removeWebhookEvent(webhookEvent);
                    finish();
                }
            })
            .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                    // do nothing
                }
            })
            .show();
    }

    public void showDiscardChangesDialog() {
        AlertDialog.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        } else {
            builder = new AlertDialog.Builder(this);
        }
        builder.setTitle("Discard changes?")
            .setMessage("Are you sure you'd like to discard the changes?")
            .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    finish();
                }
            })
            .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        // do nothing
                    }
                })
            .show();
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
                sharedPrefHelper.addWebhookEvent(webhookEvent);
                break;

            case ACTION.EDIT:
                webhookEvent.setName(webhookNameText);
                webhookEvent.setDescription(webhookDescriptionText);
                webhookEvent.setEvent(webhookEventText);
                webhookEvent.setWebhookId(webhookIdText);
                webhookEvent.setToken(webhookTokenText);
                webhookEvent.setData1(webhookEventData1Text);
                webhookEvent.setData2(webhookEventData2Text);
                webhookEvent.setData3(webhookEventData3Text);
                sharedPrefHelper.changeWebhookEvent(webhookEvent);
                break;
        }
    }

    private void editWebhookEvent(String webhookEventID) {
        webhookEvent = sharedPrefHelper.getWebhookEventById(webhookEventID);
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