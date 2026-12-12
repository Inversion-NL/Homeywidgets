package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.Consumer;

import nl.inversion.homeytools.R;

/** Collects owner-provided JSON without retaining it in view state or reading the clipboard directly. */
public final class PairingCodeInput {
    /** This class provides only the shared input dialog. */
    private PairingCodeInput() {}

    /** Checks whether this validated owner code can use a route that needs Android's LAN permission. */
    public static boolean needsLocalPermission(Context context, String code) {
        if (android.os.Build.VERSION.SDK_INT < 37 || context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try {
            return PhoneBindingProtocol.scan(code, System.currentTimeMillis()).local != null;
        } catch (java.io.IOException | org.json.JSONException invalid) {
            return false;
        }
    }

    /** Requests the bearer credential separately from the owner pairing code. */
    public static void key(Context context, Consumer<String> submit) {
        EditText key = new EditText(context);
        key.setHint(R.string.homey_key);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setSaveEnabled(false);
        new MaterialAlertDialogBuilder(context).setTitle(R.string.homey_key).setView(key)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String value = key.getText().toString().trim();
                    key.setText("");
                    if (value.matches("[!-~]{1,2048}")) submit.accept(value);
                    else android.widget.Toast.makeText(context, R.string.homey_bad_key, android.widget.Toast.LENGTH_LONG).show();
                }).show();
    }

    /** Sends the entered text to the same handler used after scanning. */
    public static void show(Context context, Consumer<String> submit) {
        EditText code = new EditText(context);
        code.setHint(R.string.homey_pair_code_hint);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        code.setSaveEnabled(false);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        FrameLayout frame = new FrameLayout(context);
        int padding = Math.round(24 * context.getResources().getDisplayMetrics().density);
        frame.setPadding(padding, 0, padding, 0);
        frame.addView(code);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.homey_pair_manual)
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> submit.accept(code.getText().toString()))
                .show();
    }
}
