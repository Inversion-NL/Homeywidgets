package nl.inversion.homeywidgets.Utils;

import android.content.Context;

public class WearUtils {


    public boolean isRound(Context context) {
        return context.getResources().getConfiguration().isScreenRound();
    }

}
