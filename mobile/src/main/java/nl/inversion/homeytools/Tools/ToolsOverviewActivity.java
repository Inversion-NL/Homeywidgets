package nl.inversion.homeytools.Tools;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import nl.inversion.homeytools.BatteryStatus.BatteryStatusActivity;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the available tools and their main switches. */
public final class ToolsOverviewActivity extends AppCompatActivity {
    private SwitchCompat batterySwitch;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tools_overview);
        WindowInsetsUtil.applySystemBarInsets(this);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        batterySwitch = findViewById(R.id.tools_battery_enabled);
        findViewById(R.id.tools_open_battery).setOnClickListener(v ->
                startActivity(new Intent(this, BatteryStatusActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        batterySwitch.setOnCheckedChangeListener(null);
        boolean enabled = BatteryStatusScheduler.isEnabled(this);
        batterySwitch.setChecked(enabled);
        batterySwitch.setOnCheckedChangeListener((button, checked) -> {
            BatteryStatusScheduler.setEnabled(this, checked);
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
