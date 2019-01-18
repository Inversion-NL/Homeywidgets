package inversion.nl.homeywidgets;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.support.constraint.ConstraintLayout;
import android.support.v7.app.AlertDialog;
import android.support.v7.app.AppCompatActivity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.List;

import inversion.nl.homeywidgets.API.HomeyWebhookConnector;
import inversion.nl.homeywidgets.Adapters.WebhookEventAdapter;
import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.Interfaces.SendTextWebhook;
import inversion.nl.homeywidgets.Interfaces.WebhookListClickListener;
import inversion.nl.homeywidgets.UI.DialogUtil;
import inversion.nl.homeywidgets.Utils.GeoUtil;
import inversion.nl.homeywidgets.Utils.SharedPrefHelper;
import timber.log.Timber;

public class MainActivity extends AppCompatActivity implements SendTextWebhook{

    private SharedPrefHelper sharedPrefs;
    private List<WebhookEvent> webhookEvents;

    private WebhookEventAdapter adapter;
    private final int webhookEventEditor_requestCode = 999;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sharedPrefs = new SharedPrefHelper(MainActivity.this);
        webhookEvents = new ArrayList<>();
        webhookEvents = sharedPrefs.getWebhookEvents();

        new GeoUtil(this).AddGeofences();

        if (BuildConfig.DEBUG) Timber.plant(new Timber.DebugTree());

        createListView();
    }

    private void enableNoWebhooksLayout(boolean enabled) {
        LinearLayout listviewLayout = findViewById(R.id.listviewLayout);
        ConstraintLayout noWebhooksLayout = findViewById(R.id.noWebhooksLayout);

        if (enabled) {
            noWebhooksLayout.setVisibility(View.VISIBLE);
            listviewLayout.setVisibility(View.GONE);

            Button add = findViewById(R.id.button_addNewWebhook);
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startAddWebhookActivity();
                }
            });

        } else {
            noWebhooksLayout.setVisibility(View.GONE);
            listviewLayout.setVisibility(View.VISIBLE);
        }
    }

    private void createListView() {
        adapter = new WebhookEventAdapter(this, webhookEvents, new WebhookListClickListener() {

            @Override
            public void onSendClick(final WebhookEvent webhookEvent) {
                HomeyWebhookConnector.sendTextWebhook(MainActivity.this, webhookEvent, MainActivity.this);
            }
        });

        ListView listView = findViewById(R.id.listView);
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                removeWebhookEvent(adapter.data.get(position));
                return true;
            }
        });

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                changeWebhookEvent(adapter.data.get(position));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webhookEvents == null || webhookEvents.size() < 1) {
            enableNoWebhooksLayout(true);
        }
    }

    private void removeWebhookEvent(final WebhookEvent webhookEvent) {
        AlertDialog.Builder builder;
        builder = new AlertDialog.Builder(MainActivity.this);
        builder.setTitle(R.string.dialog_deleteEntry_title)
                .setMessage(R.string.dialog_deleteEntry_message)
                .setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        for (WebhookEvent w : webhookEvents) {
                            if (w.getId().equals(webhookEvent.getId())) {
                                adapter.data.remove(w);
                                adapter.notifyDataSetChanged();
                                sharedPrefs.removeWebhookEvent(w);
                                if (webhookEvents.size() < 1) enableNoWebhooksLayout(true);
                                return;
                            }
                        }
                    }
                })
                .setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        // do nothing
                    }
                })
                .show();
    }

    private void changeWebhookEvent(WebhookEvent webhookEvent) {
        Intent i = new Intent(this, WebhookEventEditor.class);
        i.putExtra("action", WebhookEventEditor.ACTION.EDIT);
        i.putExtra("webhookEventID", webhookEvent.getId());
        startActivityForResult(i, webhookEventEditor_requestCode);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (adapter.data != null)
            sharedPrefs.saveWebhookEvents(adapter.data);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.mainactivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.action_settings:
                Intent settings = new Intent(this, SettingsActivity.class);
                startActivity(settings);
                return true;

            case R.id.action_add:
                startAddWebhookActivity();
                return true;

            case R.id.action_geofences:
                // TODO add check before launching geofence
                startGeofenceActivity();
                return true;

            default:
                return super.onOptionsItemSelected(item);

        }
    }

    private void startGeofenceActivity() {
        startActivity(new Intent(this, GeofenceListActivity.class));
    }

    private void startAddWebhookActivity() {
        Intent i = new Intent(this, WebhookEventEditor.class);
        i.putExtra("action", WebhookEventEditor.ACTION.ADD);
        startActivityForResult(i, webhookEventEditor_requestCode);
    }

    @Override
    public void result(String result) {

    }

    @Override
    public void error(Exception e) {
        DialogUtil.simpleAlertDialog(this, "Error", "Error while sending request\n" + e.getLocalizedMessage());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == webhookEventEditor_requestCode) {
            webhookEvents = sharedPrefs.getWebhookEvents();
            adapter.notifyDataSetChanged();
            adapter.notifyDataSetInvalidated();
            createListView();
        }
        super.onActivityResult(requestCode, resultCode, data);
    }
}