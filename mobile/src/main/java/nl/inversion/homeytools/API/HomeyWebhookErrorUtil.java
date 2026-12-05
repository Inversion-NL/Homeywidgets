package nl.inversion.homeytools.API;

import android.content.Context;

/** @deprecated Use {@link nl.inversion.api.HomeyWebhookErrorUtil}. */
@Deprecated
public final class HomeyWebhookErrorUtil {

    private HomeyWebhookErrorUtil() {
    }

    public static String getHumanReadableError(Exception exception) {
        return nl.inversion.api.HomeyWebhookErrorUtil.getHumanReadableError(exception);
    }

    public static String getHumanReadableResult(Context context, String result) {
        return nl.inversion.api.HomeyWebhookErrorUtil.getHumanReadableResult(context, result);
    }
}
