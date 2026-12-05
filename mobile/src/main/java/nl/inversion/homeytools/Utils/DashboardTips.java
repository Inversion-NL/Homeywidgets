package nl.inversion.homeytools.Utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nl.inversion.homeytools.R;

/**
 * Registry and access point for the dashboard's localized tips.
 *
 * <p>Add new tips to {@link #TIPS} with a stable ID and a localized string resource.
 * Dismissed tip IDs are stored by {@link SharedPrefHelper}.</p>
 */
public final class DashboardTips {

    /** All tips in the order in which they should be presented. */
    private static final List<Tip> TIPS = Collections.unmodifiableList(Arrays.asList(
            new Tip("dashboard_tip_widgets2", R.string.mainActivity_tip_widgets),
            new Tip("dashboard_tip_widgets_edit", R.string.mainActivity_tip_edit_favorites)
    ));

    /** Prevents instances of this static registry class. */
    private DashboardTips() {
    }

    /**
     * Returns dashboard tips that have not been dismissed by the user.
     *
     * @param preferences helper used to check each tip's dismissed state
     * @return the remaining tips in display order
     */
    public static List<Tip> getNotDismissedTips(SharedPrefHelper preferences) {
        List<Tip> availableTips = new ArrayList<>();
        for (Tip tip : getAll()) {
            if (!preferences.isDashboardTipDismissed(tip.getId())) {
                availableTips.add(tip);
            }
        }
        return Collections.unmodifiableList(availableTips);
    }

    /** Returns the complete ordered tip registry. */
    private static List<Tip> getAll() {
        return TIPS;
    }

    /**
     * Describes one dashboard tip and its localized message resource.
     */
    public static final class Tip {
        /** Stable preference key used to remember whether this tip was dismissed. */
        private final String id;
        /** String resource ID containing the localized message for this tip. */
        private final int messageResource;

        /**
         * Creates a dashboard tip.
         *
         * @param id stable identifier used to persist the dismissed state
         * @param messageResource localized string resource for the tip message
         */
        private Tip(String id, int messageResource) {
            this.id = id;
            this.messageResource = messageResource;
        }

        /** Returns the stable ID used to track whether this tip was dismissed. */
        public String getId() {
            return id;
        }

        /** Returns the string resource ID for this tip's localized message. */
        public int getMessageResource() {
            return messageResource;
        }
    }
}