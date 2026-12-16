package nl.inversion.homeytools.Tools.BatteryStatus;

import android.content.Context;

import androidx.preference.PreferenceManager;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** Stores the user's local battery metric selections for each device. */
public final class BatterySelection {
    static final String PHONE = "phone";
    private static final String PREF_METRICS = "battery_homey_metrics";

    private static long revision;

    private BatterySelection() {}

    /** Returns the in-process revision used to invalidate frames when the saved phone selection changes. */
    public static synchronized long phoneRevision() {
        return revision;
    }

    /** Returns a defensive set of selected phone metrics, excluding all Wear sources. */
    public static synchronized Set<BatteryMetric> phoneMetrics(Context context) {
        return phoneMetrics(selections(context));
    }

    /** Returns a defensive set of selected phone metrics, excluding all Wear sources. */
    private static Set<BatteryMetric> phoneMetrics(Set<String> selected) {
        Set<BatteryMetric> result = EnumSet.noneOf(BatteryMetric.class);
        for (BatteryMetric metric : BatteryMetric.values()) {
            if (selected.contains(selectionKey(PHONE, metric))) result.add(metric);
        }
        return result;
    }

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

    /** Persists the user-confirmed selection and invalidates earlier phone frames when that selection changes. */
    static synchronized void save(Context context, Set<String> selected) {
        if (!phoneMetrics(context).equals(phoneMetrics(selected))) revision++;
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putStringSet(PREF_METRICS, new HashSet<>(selected)).apply();
    }
}
