package nl.inversion.homeytools.Utils;

import android.content.Context;

/** Provides helpers for Wear OS device configuration. */
public class WearUtils {

    /**
     * Checks the screen shape reported by the current resource configuration.
     * @param context context whose display configuration is queried
     * @return whether the screen is round
     */
    public static boolean isRound(Context context) {
        return context.getResources().getConfiguration().isScreenRound();
    }

}