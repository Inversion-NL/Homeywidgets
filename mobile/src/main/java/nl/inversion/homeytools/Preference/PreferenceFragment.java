package nl.inversion.homeytools.Preference;

import android.app.Activity;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.Node;

import java.util.Collections;
import java.util.List;

import nl.inversion.homeytools.HomeyWidgetsApplication;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusScheduler;
import nl.inversion.homeytools.Utils.BatteryStatusUtil;
import nl.inversion.homeytools.Utils.GeoUtil;
import nl.inversion.homeytools.Utils.PermissionUtil;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WearHelper;
import timber.log.Timber;

@SuppressWarnings({"FieldCanBeLocal", "HardCodedStringLiteral"})
public class PreferenceFragment extends PreferenceFragmentCompat {

    private final int REQUEST_CODE_ALERT_RINGTONE = 1;
    // Compile-time constants so they can be used as switch case labels
    private static final String PREF_NOTIFICATION_SOUND = SharedPrefHelper.PREF_NOTIFICATION_SOUND;
    private static final String PREF_GEOFENCE_ENABLED = GeoUtil.PREF_GEOFENCE_ENABLED;
    private static final String PREF_APP_PERMISSIONS = "pref_permissions";
    private static final String PREF_PRIVACY_STATEMENT = "pref_privacy_statement";
    private static final String PREF_APP_BUILD_VERSION = "pref_app_buildVersion";
    private static final String PREF_THEME_MODE = "pref_themeMode";
    private static final String PREF_WEAR_INSTALL = "pref_wear_install";

    private SharedPrefHelper sharedPrefHelper;
    private PermissionUtil permissionUtil;
    private Activity activity;
    private WearHelper wearHelper;
    private int wearRefreshGeneration;
    private final CapabilityClient.OnCapabilityChangedListener watchAppListener =
            capability -> refreshWearInstallOptions();

    // Android 13+ runtime permission for notifications (needed for the geofence foreground service notification)
    private final ActivityResultLauncher<String> notificationPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            granted -> Timber.d("POST_NOTIFICATIONS granted: %s", granted));

    @Override
    public void onCreatePreferences(Bundle bundle, String s) {

        addPreferencesFromResource(R.xml.app_preferences);
        activity = getActivity();
        sharedPrefHelper = new SharedPrefHelper(activity);
        permissionUtil = new PermissionUtil(this, requireContext());
        wearHelper = new WearHelper(requireContext());

        handleGeofenceEnable();
        handleBatteryStatus();
        handleDarkTheme();
        setAppVersion();
    }

    @Override
    public void onResume() {
        super.onResume();
        wearHelper.addWatchAppListener(watchAppListener);
        refreshWearInstallOptions();
    }

    @Override
    public void onPause() {
        wearRefreshGeneration++;
        wearHelper.removeWatchAppListener(watchAppListener);
        super.onPause();
    }

    private void refreshWearInstallOptions() {
        if (!isResumed()) return;
        int generation = ++wearRefreshGeneration;
        wearHelper.findWatchesWithoutApp()
                .addOnSuccessListener(watches -> {
                    if (isResumed() && generation == wearRefreshGeneration) {
                        showWearInstallOptions(watches);
                    }
                })
                .addOnFailureListener(error -> {
                    if (isResumed() && generation == wearRefreshGeneration) {
                        showWearInstallOptions(Collections.emptyList());
                    }
                });
    }

    private void showWearInstallOptions(List<Node> watches) {
        PreferenceCategory category = findPreference(PREF_WEAR_INSTALL);
        if (category == null) return;

        category.removeAll();
        category.setVisible(!watches.isEmpty());
        for (Node watch : watches) {
            Preference install = new Preference(requireContext());
            install.setTitle(getString(R.string.wear_install_on_watch, watch.getDisplayName()));
            install.setSummary(R.string.wear_install_tip_action);
            install.setOnPreferenceClickListener(preference -> {
                wearHelper.openWatchPlayStore(watch.getId());
                return true;
            });
            category.addPreference(install);
        }
    }

    private void handleBatteryStatus() {
        SwitchPreferenceCompat enabled = findPreference(BatteryStatusUtil.PREF_ENABLED);
        if (enabled != null) {
            enabled.setOnPreferenceChangeListener((preference, newValue) -> {
                BatteryStatusScheduler.setEnabled(activity, (Boolean) newValue);
                return true;
            });
        }

        ListPreference interval = findPreference(BatteryStatusUtil.PREF_INTERVAL_MINUTES);
        if (interval != null) {
            interval.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            interval.setOnPreferenceChangeListener((preference, newValue) -> {
                if (BatteryStatusScheduler.isEnabled(activity)) {
                    BatteryStatusScheduler.schedule(activity);
                }
                return true;
            });
        }
    }

    private void handleDarkTheme() {
        ListPreference themeMode = findPreference(PREF_THEME_MODE);
        if (themeMode != null) {
            themeMode.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            themeMode.setOnPreferenceChangeListener((preference, newValue) -> {
                AppCompatDelegate.setDefaultNightMode(
                        HomeyWidgetsApplication.getNightMode(String.valueOf(newValue)));
                return true;
            });
        }
    }

    private void setAppVersion() {
        Preference buildVersion = findPreference(PREF_APP_BUILD_VERSION);
        if (buildVersion != null) {
            buildVersion.setSummary(appVersion());
        }
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        switch (preference.getKey()) {
            case "pref_homey_connection":
                startActivity(new Intent(requireContext(),
                        nl.inversion.homeytools.HomeyIntegration.HomeyConnectionActivity.class));
                return true;
            case PREF_NOTIFICATION_SOUND:
                return showNotificationSoundPicker();
            case PREF_APP_PERMISSIONS:
                permissionUtil.openApplicationSettings();
                return true;
            case PREF_PRIVACY_STATEMENT: {
                String url = "https://github.com/Inversion-NL/PrivacyPolicy/blob/master/README.md";
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setData(Uri.parse(url));
                startActivity(i);
                return true;
            }
            default:
                return super.onPreferenceTreeClick(preference);
        }
    }

    private void handleGeofenceEnable() {
        final SwitchPreferenceCompat geofenceEnabled = findPreference(PREF_GEOFENCE_ENABLED);
        if (geofenceEnabled != null) {
            geofenceEnabled.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enabled = (Boolean) newValue;
                if (enabled) {
                    requestNotificationPermissionIfNeeded();
                    permissionUtil.requestGeofencePermissions(granted -> {
                        if (granted && !new GeoUtil(activity).getEnabledGeofences().isEmpty()) {
                            new GeoUtil(activity).setGeofenceEnabled(true);
                            new GeoUtil(activity).startGeofences();
                            geofenceEnabled.setChecked(true);
                        } else {
                            new GeoUtil(activity).setGeofenceEnabled(false);
                            new GeoUtil(activity).RemoveGeofences();
                            geofenceEnabled.setChecked(false);
                            if (granted) Toast.makeText(activity,
                                    R.string.geofencing_noEnabledGeofences_text, Toast.LENGTH_SHORT).show();
                        }
                    });
                    return false;
                } else {
                    new GeoUtil(activity).setGeofenceEnabled(false);
                    new GeoUtil(activity).RemoveGeofences();
                    return true;
                }
            });
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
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
            if (existingValue.isEmpty()) {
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
            Uri ringtone = getPickedRingtone(data);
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

    @SuppressWarnings("deprecation")
    private static Uri getPickedRingtone(Intent data) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);
        }
        return data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
    }

    @SuppressWarnings("ConstantConditions")
    private String appVersion() {
        try {
            PackageInfo pInfo = getActivity().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            return pInfo.versionName;
        } catch (Exception ignored) {
            return "v0.0.0";
        }
    }

}