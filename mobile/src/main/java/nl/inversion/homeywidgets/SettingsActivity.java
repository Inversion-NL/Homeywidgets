package nl.inversion.homeywidgets;

import android.os.Bundle;
import android.widget.Toast;

import com.fastaccess.permission.base.callback.OnPermissionCallback;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import nl.inversion.homeywidgets.Preference.PreferenceFragment;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

public class SettingsActivity extends AppCompatActivity implements OnPermissionCallback {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings_container, new PreferenceFragment())
                .commit();
    }

    @Override
    protected void onPause() {
        super.onPause();
        SharedPrefHelper sharedPrefHelper = new SharedPrefHelper(this);
        if (sharedPrefHelper.getEnabledGeofences().size() < 1) {
            sharedPrefHelper.setGeofenceEnabled(false);
            Toast.makeText(this, R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onPermissionGranted(@NonNull String[] permissionName) {
        //TODO handle permissions
    }

    @Override
    public void onPermissionDeclined(@NonNull String[] permissionName) {

    }

    @Override
    public void onPermissionPreGranted(@NonNull String permissionsName) {

    }

    @Override
    public void onPermissionNeedExplanation(@NonNull String permissionName) {

    }

    @Override
    public void onPermissionReallyDeclined(@NonNull String permissionName) {

    }

    @Override
    public void onNoPermissionNeeded() {

    }
}