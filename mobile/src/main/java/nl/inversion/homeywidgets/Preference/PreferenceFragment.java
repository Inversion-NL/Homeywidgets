package nl.inversion.homeywidgets.Preference;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.fastaccess.permission.base.PermissionHelper;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.Utils.PermissionUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

@SuppressWarnings({"FieldCanBeLocal", "HardCodedStringLiteral"})
public class PreferenceFragment extends PreferenceFragmentCompat {

    private final int REQUEST_CODE_ALERT_RINGTONE = 1;
    private final String PREF_NOTIFICATION_SOUND = SharedPrefHelper.PREF_NOTIFICATION_SOUND;
    private final String PREF_GEOFENCE_ENABLED = GeoUtil.PREF_GEOFENCE_ENABLED;
    private final String PREF_APP_PERMISSIONS = "pref_permissions";
    private final String PREF_PRIVACY_STATEMENT = "pref_privacy_statement";
    private final String PREF_APP_BUILD_VERSION = "pref_app_buildVersion";

    private SharedPrefHelper sharedPrefHelper;
    private PermissionHelper permissionHelper;
    private Activity activity;

    @Override
    public void onCreatePreferences(Bundle bundle, String s) {

        addPreferencesFromResource(R.xml.app_preferences);
        activity = getActivity();
        sharedPrefHelper = new SharedPrefHelper(activity);
        permissionHelper = PermissionHelper.getInstance(activity);

        handleGeofenceEnable();
        setAppVersion();
    }

    private void setAppVersion() {
        Preference buildVersion = findPreference(PREF_APP_BUILD_VERSION);
        if (buildVersion != null) {
            buildVersion.setSummary(appVersion());
        }
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (preference.getKey().equals(PREF_NOTIFICATION_SOUND)) {
            return showNotificationSoundPicker();
        } else if (preference.getKey().equals(PREF_APP_PERMISSIONS)) {
            permissionHelper.openSettingsScreen();
            return true;
        } else if (preference.getKey().equals(PREF_PRIVACY_STATEMENT)) {
            @SuppressWarnings("HardCodedStringLiteral") String url = "https://github.com/Inversion-NL/PrivacyPolicy/blob/master/README.md";
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setData(Uri.parse(url));
            startActivity(i);
            return true;
        } else return super.onPreferenceTreeClick(preference);
    }

    private void handleGeofenceEnable() {
        final SwitchPreferenceCompat geofenceEnabled = (SwitchPreferenceCompat) findPreference(PREF_GEOFENCE_ENABLED);
        if (geofenceEnabled != null) {
            geofenceEnabled.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enabled = (boolean) newValue;
                if (enabled) {
                    if (!new PermissionUtil(getContext()).canAccessLocation()) {
                        // Request permission
                        permissionHelper.request(PermissionUtil.INITIAL_LOCATION_PERMS);
                    } else {
                        // We have permission!
                        if (new GeoUtil(getContext()).getEnabledGeofences().size() > 0) new GeoUtil(activity).startGeofences();
                        else {
                            // No enabled geofences
                            Toast.makeText(activity, R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
                            geofenceEnabled.setChecked(false);
                        }
                    }
                } else new GeoUtil(activity).RemoveGeofences();
                return true;
            });
        }
    }

    private boolean showNotificationSoundPicker() {
        Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI);

        String existingValue = sharedPrefHelper.getNotificationSound();
        if (existingValue != null) {
            if (existingValue.length() == 0) {
                // Select "Silent"
                intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, (Uri) null);
            } else {
                intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(existingValue));
            }
        } else {
            // No ringtone has been selected, set to the default
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Settings.System.DEFAULT_NOTIFICATION_URI);
        }

        startActivityForResult(intent, REQUEST_CODE_ALERT_RINGTONE);
        return true;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_ALERT_RINGTONE && data != null) {
            Uri ringtone = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (ringtone != null) {
                sharedPrefHelper.setNotificationSound(ringtone);
            } else {
                // "Silent" was selected
                sharedPrefHelper.setNotificationSound("");
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @SuppressWarnings("ConstantConditions")
    private String appVersion() {
        String version = "v0.0.0";
        try {
            PackageInfo pInfo = getActivity().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            version = pInfo.versionName;
        } catch (Exception ignored){}
        return version;
    }

}