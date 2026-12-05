package nl.inversion.api;

import android.content.Context;

import org.json.JSONObject;

public final class HomeyWebhookErrorUtil {

    private HomeyWebhookErrorUtil() {
    }

    public static String getHumanReadableError(Exception exception) {
        String message = exception.getLocalizedMessage();
        return message == null || message.isEmpty()
                ? exception.getClass().getSimpleName()
                : message;
    }

    public static String getHumanReadableResult(Context context, String result) {
        if (result == null) {
            return context.getString(R.string.HomeyWebhookErrorUtil_error_unknown);
        }
        if ("ok".equals(result)) return result;
        if (result.contains("504")) {
            return context.getString(R.string.HomeyWebhookErrorUtil_error_timeout);
        }

        try {
            JSONObject json = new JSONObject(result);
            if (json.has("error")) return json.getString("error");
        } catch (Exception ignored) {
            // Keep the generic message for non-JSON responses.
        }
        return context.getString(R.string.HomeyWebhookErrorUtil_error_unknown);
    }
}
