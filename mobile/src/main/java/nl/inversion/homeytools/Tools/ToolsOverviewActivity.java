package nl.inversion.homeytools.Tools;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import nl.inversion.homeytools.Tools.AndroidAuto.AndroidAutoActivity;
import nl.inversion.homeytools.Tools.BatteryStatus.BatteryStatusActivity;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.HomeyIntegration.AndroidAutoSync;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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

        SwitchCompat androidAutoSwitch = findViewById(R.id.tools_android_auto_enabled);
        androidAutoSwitch.setEnabled(false);
        AndroidAutoSync sync = AndroidAutoSync.get(this);
        sync.status().observe(this, state -> {
            androidAutoSwitch.setOnCheckedChangeListener(null);
            androidAutoSwitch.setChecked(state.enabled);
            androidAutoSwitch.setEnabled(true);
            androidAutoSwitch.setOnCheckedChangeListener((button, checked) -> {
                if (!checked) {
                    // Keep the last confirmed choice visible until the durable withdrawal is saved.
                    button.setChecked(true);
                    button.setEnabled(false);
                    sync.consent(state, false);
                    return;
                }
                // Restore the committed value until the binding-scoped choice is saved.
                button.setChecked(false);
                if (!state.paired) {
                    new MaterialAlertDialogBuilder(this)
                            .setMessage(state.error.isEmpty() ? R.string.auto_pair_first : R.string.auto_storage_error)
                            .setPositiveButton(android.R.string.ok, null).show();
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.tools_android_auto_enable)
                        .setMessage(R.string.auto_consent)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.auto_share, (dialog, which) -> sync.consent(state, true))
                        .show();
            });
        });
        findViewById(R.id.tools_open_android_auto).setOnClickListener(v ->
                startActivity(new Intent(this, AndroidAutoActivity.class)));

        batterySwitch = findViewById(R.id.tools_battery_enabled);
        findViewById(R.id.tools_open_battery).setOnClickListener(v ->
                startActivity(new Intent(this, BatteryStatusActivity.class)));
    }

    /** Applies the single Battery switch to local collection and authorized Homey synchronization. */
    @Override
    protected void onResume() {
        super.onResume();
        refreshBatterySwitch();
    }

    /** Reflects saved collection state and restores it if consent is cancelled. */
    private void refreshBatterySwitch() {
        batterySwitch.setEnabled(false);
        nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates.readBatteryToolState(this,
                checked -> runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    bindBatterySwitch(checked);
                }));
    }

    /** Reflects effective consent and sets the listener once the secure state is loaded. */
    private void bindBatterySwitch(boolean enabled) {
        batterySwitch.setOnCheckedChangeListener(null);
        batterySwitch.setChecked(enabled);
        batterySwitch.setEnabled(true);
        batterySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                long revision = nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates.batteryToolRevision(this);
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setMessage(R.string.homey_integration_battery_consent)
                        .setNegativeButton(android.R.string.cancel, (dialog, which) -> refreshBatterySwitch())
                        .setOnCancelListener(dialog -> refreshBatterySwitch())
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> changeBattery(true, revision)).show();
            } else {
                changeBattery(false, 0);
            }
        });
    }

    /** Updates collection and applies the same consent choice to the Homey worker. */
    private void changeBattery(boolean enabled, long revision) {
        BatteryStatusScheduler.setEnabled(this, enabled);
        batterySwitch.setEnabled(false);
        nl.inversion.homeytools.HomeyIntegration.AutomaticBatteryUpdates.onBatteryToolChanged(this, enabled, revision,
                () -> runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) refreshBatterySwitch();
                }));
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
