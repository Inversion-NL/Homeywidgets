package nl.inversion.homeytools;

import android.content.Intent;
import android.os.Bundle;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.wear.widget.WearableRecyclerView;

import nl.inversion.homeytools.Battery.WearBatteryStatusWorker;
import nl.inversion.homeytools.Events.WearEventAdapter;

/** Keeps settings and battery sharing available while Wear Events are paused. */
public class MainActivity extends FragmentActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WearBatteryStatusWorker.ensureScheduled(this);

        WearableRecyclerView list = findViewById(R.id.wrv);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setHasFixedSize(true);
        list.setAdapter(new WearEventAdapter(
                () -> startActivity(new Intent(this, WearSettingsActivity.class))));
    }

    /** Queues a fresh battery report when the activity becomes visible. */
    @Override
    protected void onStart() {
        super.onStart();
        WearBatteryStatusWorker.sendOnOpen(this);
    }
}