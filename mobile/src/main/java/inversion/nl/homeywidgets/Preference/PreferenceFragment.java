package inversion.nl.homeywidgets.Preference;

import android.os.Bundle;
import android.support.v7.preference.PreferenceFragmentCompat;

import inversion.nl.homeywidgets.R;

public class PreferenceFragment extends PreferenceFragmentCompat {
    @Override
    public void onCreatePreferences(Bundle bundle, String s) {

        addPreferencesFromResource(R.xml.app_preferences);
    }
}