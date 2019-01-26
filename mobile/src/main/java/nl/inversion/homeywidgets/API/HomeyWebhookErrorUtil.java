package nl.inversion.homeywidgets.API;

import android.content.Context;

import org.json.JSONObject;

import nl.inversion.homeywidgets.R;
import timber.log.Timber;

public class HomeyWebhookErrorUtil {

    public static String getHumanReadableError(Exception e) {
        return e.getLocalizedMessage();
    }

    public static String getHumanReadableResult(Context context, String result) {
        Timber.d("Homey webhook result %s", result);
        String message = context.getString(R.string.HomeyWebhookErrorUtil_unknownError);

        //noinspection HardCodedStringLiteral
        if (result.equals("ok")) return result;

        try {
            JSONObject json = new JSONObject(result);
            //noinspection HardCodedStringLiteral
            if (json.has("error")) {
                //noinspection HardCodedStringLiteral
                message = json.getString("error");
            }
        } catch (Exception ignore){}

        return message;
    }

}