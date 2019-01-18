package inversion.nl.homeywidgets.UI;

import android.content.Context;
import android.os.Build;
import android.support.v7.app.AlertDialog;

public class DialogUtil {


    public static void simpleAlertDialog(Context context, String title, String message) {
        AlertDialog.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder = new AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert);
        } else {
            builder = new AlertDialog.Builder(context);
        }
        builder.setTitle(title);
        builder.setMessage(message);
    }

}