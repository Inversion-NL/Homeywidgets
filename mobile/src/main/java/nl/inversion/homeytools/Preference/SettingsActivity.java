package nl.inversion.homeytools.Preference;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        WindowInsetsUtil.applySystemBarInsets(this);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings_container, new PreferenceFragment())
                .commit();
    }

    @Override
    protected void onResume() {
        super.onResume();
        nl.inversion.homeytools.Utils.PermissionUtil.reconcileGeofencePermissionState(this);
    }

    @Override
    protected void onPause() {
        super.onPause();

        GeoUtil geoUtil = new GeoUtil(this);

        if (geoUtil.isGeofenceEnabled() && geoUtil.getEnabledGeofences().isEmpty()) {
            geoUtil.setGeofenceEnabled(false);
            Toast.makeText(this, R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
        }
    }

}