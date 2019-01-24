package nl.inversion.homeywidgets.Utils;

import android.content.Context;
import android.os.Bundle;

import com.google.firebase.analytics.FirebaseAnalytics;

public class AnalyticsHelper {

    public interface SEND {
        @SuppressWarnings("HardCodedStringLiteral")
        String WEBHOOK_FAILED = "Send webhook failed";
    }

    private final FirebaseAnalytics mFirebaseAnalytics;

    public AnalyticsHelper(Context context) {
        mFirebaseAnalytics = FirebaseAnalytics.getInstance(context);
    }

    public void sendStatistics(String name, String data) {
        Bundle bundle = new Bundle();
        bundle.putString(FirebaseAnalytics.Param.CONTENT_TYPE, name);
        bundle.putString(FirebaseAnalytics.Param.CONTENT, data);
        mFirebaseAnalytics.logEvent(FirebaseAnalytics.Event.SELECT_CONTENT, bundle);
    }
}