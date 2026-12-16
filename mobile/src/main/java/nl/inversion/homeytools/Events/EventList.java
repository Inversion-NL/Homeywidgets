package nl.inversion.homeytools.Events;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import java.util.List;
import java.util.UUID;

import nl.inversion.api.Containers.Event;
import nl.inversion.api.HomeyWebhookConnector;
import nl.inversion.api.HomeyWebhookErrorUtil;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.UI.DialogUtil;
import nl.inversion.homeytools.Utils.AnalyticsHelper;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Utils.WebhookUtil;

public class EventList extends AppCompatActivity implements HomeyWebhookConnector.Callback {

    private final int CONTEXT_MENU_ITEM_EDIT = 1;
    private final int CONTEXT_MENU_ITEM_COPY = 2;
    private final int CONTEXT_MENU_ITEM_DELETE = 3;

    private interface TEST_DEVICES {
        String Pixel3XL = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Pixel3XL;
        String Fold7 = AnalyticsHelper.CONSTANTS.ADS.TEST_DEVICES.Fold7;
    }

    private SharedPrefHelper sharedPrefHelper;
    private List<Event> events;
    private EventAdapter adapter;

    private final int REQUEST_CODE_WEBHOOK_EDITOR = 999;
    @SuppressWarnings("FieldCanBeLocal")
    private final int REQUEST_CODE_SETTINGS = 888;
    private WebhookUtil webhookUtil;
    private GeoUtil geoUtil;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_event_list);
        WindowInsetsUtil.applySystemBarInsets(this);

        sharedPrefHelper = new SharedPrefHelper(EventList.this);
        webhookUtil = new WebhookUtil(this);
        events = webhookUtil.getEvents();
        geoUtil = new GeoUtil(this);

        //Fabric.with(this, new Crashlytics());
        createListView();
    }

    @SuppressWarnings("SameParameterValue")
    private void sendStatistics(String name, String data) {
        if (!sharedPrefHelper.isAnalyticsDisabled()) {
            AnalyticsHelper analyticsHelper = new AnalyticsHelper(this);
            analyticsHelper.sendStatistics(name, data);
        }
    }

    @SuppressWarnings("SameParameterValue")
    private void showNoWebhooksLayout(boolean enabled) {
        LinearLayout listviewLayout = findViewById(R.id.webhookListViewLayout);
        ConstraintLayout noWebhooksLayout = findViewById(R.id.noWebhooksLayout);

        if (enabled) {
            noWebhooksLayout.setVisibility(View.VISIBLE);
            listviewLayout.setVisibility(View.GONE);

            Button add = findViewById(R.id.button_addNewWebhook);
            add.setOnClickListener(v -> startAddWebhookActivity());

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listviewLayout.setVisibility(View.VISIBLE);
        }
    }

    private void createListView() {
        adapter = new EventAdapter(
                this,
                events,
                event -> HomeyWebhookConnector.sendTextWebhook(
                        webhookUtil.getWebhookById(event.getWebhookId()),
                        event,
                        EventList.this));

        ListView webhookListView = findViewById(R.id.webhookListView);
        webhookListView.setAdapter(adapter);

        webhookListView.setOnCreateContextMenuListener((menu, v, menuInfo) -> {
            menu.setHeaderTitle(R.string.contextMenu_header);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_EDIT, 0, R.string.contextMenu_Edit);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_COPY, 1, R.string.contextMenu_Copy);
            menu.add(Menu.NONE, CONTEXT_MENU_ITEM_DELETE, 2, R.string.contextMenu_Delete);
        });
    }

    @Override
    public boolean onContextItemSelected(@NonNull MenuItem item) {

        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        Event event = null;
        if (info != null) {
            event = adapter.data.get(info.position);
        }
        if (event != null){
            switch (item.getItemId()) {
                case CONTEXT_MENU_ITEM_EDIT:
                    startEventEditor(event, EventEditor.ACTION.EDIT);
                    break;

                case CONTEXT_MENU_ITEM_COPY:
                    copyEvent(event);
                    break;

                case CONTEXT_MENU_ITEM_DELETE:
                    removeEvent(event);
                    break;
            }
            return super.onContextItemSelected(item);
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }

        if (events == null || events.isEmpty()) {
            showNoWebhooksLayout(true);
        }
    }

    private void copyEvent(final Event event) {

        // Add (copy) to name
        String name = event.getName();
        //noinspection HardCodedStringLiteral
        name = name + String.format(" (%s)", getString(R.string.copyEvent_copy_addendum).toLowerCase());
        event.setName(name);

        // Generate new random ID
        String id = UUID.randomUUID().toString();
        event.setId(id);

        // Save new event
        webhookUtil.addEvent(event);

        startEventEditor(event, EventEditor.ACTION.COPY);
    }

    /** Deletes a webhook independently of REST geofences. */
    private void removeEvent(final Event event) {
        showDeleteWarningDialog(event);
    }

    private void showDeleteWarningDialog(final Event event) {
        DialogUtil.simpleAlertWithOkAndCancelDialog(
                this,
                getString(R.string.mainActivity_dialog_deleteEntry_title),
                getString(R.string.mainActivity_dialog_deleteEntry_message),
                (dialog, which) -> {
                    for (Event w : events) {
                        if (w.getId().equals(event.getId())) {
                            adapter.data.remove(w);
                            adapter.notifyDataSetChanged();
                            webhookUtil.removeEvent(w);
                            if (events.isEmpty()) showNoWebhooksLayout(true);
                            return;
                        }
                    }
                },
                (dialog, which) -> {
                    // Do nothing
                });
    }

    private void startEventEditor(Event event, int action) {
        Intent i = new Intent(this, EventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", action);
        i.putExtra(EventEditor.EXTRA_EVENT_ID, event.getId());
        startActivityForResult(i, REQUEST_CODE_WEBHOOK_EDITOR);
    }

    private void startAddWebhookActivity() {
        Intent i = new Intent(this, EventEditor.class);
        //noinspection HardCodedStringLiteral
        i.putExtra("action", EventEditor.ACTION.ADD);
        startActivityForResult(i, REQUEST_CODE_WEBHOOK_EDITOR);
    }


    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.events_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_add_event) {
            startAddWebhookActivity();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void result(String result) {
        String message = HomeyWebhookErrorUtil.getHumanReadableResult(this, result);

        //noinspection HardCodedStringLiteral
        if (!message.equals("ok")) {
            DialogUtil.simpleAlertDialog(
                    this,
                    getString(R.string.mainActivity_dialog_webhookError_title),
                    String.format(getString(R.string.mainActivity_dialog_webhookError_message), message));
        }
    }

    @Override
    public void error(Exception e) {
        String message = HomeyWebhookErrorUtil.getHumanReadableError(e);
        sendStatistics(AnalyticsHelper.SEND.WEBHOOK_FAILED, e.getLocalizedMessage());
        DialogUtil.simpleAlertDialog(
                this,
                getString(R.string.mainActivity_dialog_webhookError_title),
                String.format(getString(R.string.mainActivity_dialog_webhookError_message), message));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {

        switch (requestCode) {
            case REQUEST_CODE_WEBHOOK_EDITOR:
                events = webhookUtil.getEvents();
                if (!events.isEmpty()) {
                    showNoWebhooksLayout(false);
                    adapter.notifyDataSetChanged();
                    adapter.notifyDataSetInvalidated();
                    createListView();

                } else {
                    showNoWebhooksLayout(true);
                }
                break;

            case REQUEST_CODE_SETTINGS:
                if (geoUtil.isGeofenceEnabled())
                    new GeoUtil(this).startGeofences();
                break;

        }
        super.onActivityResult(requestCode, resultCode, data);
    }

}