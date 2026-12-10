package nl.inversion.homeytools.BatteryStatus;

import android.content.Context;

import androidx.preference.PreferenceManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Stores the user's local battery metric selections for each device. */
public final class BatterySelection {
    static final String PHONE = "phone";
    private static final String PREF_METRICS = "battery_homey_metrics";

    private BatterySelection() {}

    /** Whether the saved phone selection includes its battery percentage. */
    public static boolean isPhonePercentageSelected(Context context) {
        return selections(context).contains(selectionKey(PHONE, BatteryMetric.LEVEL));
    }

    static String watchSource(String nodeId) {
        return "wear:" + nodeId;
    }

    static String selectionKey(String source, BatteryMetric metric) {
        return source + "/" + metric.key;
    }

    static Set<String> selections(Context context) {
        return new HashSet<>(PreferenceManager.getDefaultSharedPreferences(context)
                .getStringSet(PREF_METRICS, Collections.emptySet()));
    }

    static void save(Context context, Set<String> selected) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putStringSet(PREF_METRICS, new HashSet<>(selected)).apply();
    }
}
