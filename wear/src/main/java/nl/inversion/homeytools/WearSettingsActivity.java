package nl.inversion.homeytools;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Switch;

import nl.inversion.homeytools.Battery.WearBatteryStatusWorker;

/** Lets the wearer control battery reports sent to the phone. */
public final class WearSettingsActivity extends Activity {
    /** Initializes the switch with the saved battery sharing preference. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wear_settings);

        Switch batterySharing = findViewById(R.id.wear_battery_sharing);
        batterySharing.setChecked(WearBatteryStatusWorker.isEnabled(this));
        batterySharing.setOnCheckedChangeListener((button, checked) ->
                WearBatteryStatusWorker.setEnabled(this, checked));
    }
}
