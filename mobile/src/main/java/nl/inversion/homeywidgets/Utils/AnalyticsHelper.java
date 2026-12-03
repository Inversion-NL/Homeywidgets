package nl.inversion.homeywidgets.Utils;

import android.content.Context;
import android.os.Bundle;

import com.google.firebase.analytics.FirebaseAnalytics;

public class AnalyticsHelper {

    public interface CONSTANTS {
        interface ADS {
            interface TEST_DEVICES {
                String Pixel3XL = "FBA2DC3F9FD5F7B5A90FE5DF52F23F14";
                String Fold7 = "53F781BAE2182718817E274DE9A1B1EC";
            }
        }
    }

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