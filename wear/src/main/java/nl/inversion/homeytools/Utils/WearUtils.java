package nl.inversion.homeytools.Utils;

import android.content.Context;

public class WearUtils {

    public static boolean isRound(Context context) {
        return context.getResources().getConfiguration().isScreenRound();
    }

}