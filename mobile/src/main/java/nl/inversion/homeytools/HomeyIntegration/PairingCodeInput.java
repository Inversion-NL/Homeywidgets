package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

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
        View content = LayoutInflater.from(context).inflate(R.layout.dialog_homey_api_key, null);
        TextInputLayout field = content.findViewById(R.id.homey_key_field);
        EditText key = content.findViewById(R.id.homey_key_input);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.homey_key)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnDismissListener(ignored -> key.setText(""));
        if (dialog.getWindow() != null) {
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        key.requestFocus();
        dialog.show();
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setOnClickListener(view -> {
            String value = key.getText().toString().trim();
            if (!value.matches("[!-~]{1,2048}")) {
                field.setError(context.getString(R.string.homey_bad_key));
                return;
            }
            key.setText("");
            dialog.dismiss();
            submit.accept(value);
        });
        key.setOnEditorActionListener((view, action, event) ->
                action == EditorInfo.IME_ACTION_DONE && confirm.performClick());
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
