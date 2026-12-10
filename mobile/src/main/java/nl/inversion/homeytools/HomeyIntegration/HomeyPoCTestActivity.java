package nl.inversion.homeytools.HomeyIntegration;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyPoCModel.Auth;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/**
 * Temporary developer screen for configuring and testing the Homey REST connection.
 * Opens in offline simulation and dispatches tests only from explicit controls.
 * A separate confirmation gates reading and sending the current phone percentage.
 */
public final class HomeyPoCTestActivity extends AppCompatActivity {
    private final List<View> controls = new ArrayList<>();
    private HomeyPoCModel model;
    private LinearLayout content;
    private LinearLayout connectionFields;
    private TextView savedOrigin;
    private TextInputEditText origin;
    private TextInputEditText key;
    private TextInputLayout keyField;
    private TextInputEditText percentage;
    private MaterialButton realUpload;
    private MaterialButton cancel;
    private Route route;
    private AutomaticBatteryCard automaticBatteryCard;
    private final ActivityResultLauncher<String> localPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    Toast.makeText(this, R.string.homey_local_granted, Toast.LENGTH_SHORT).show();
                } else if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
                    new MaterialAlertDialogBuilder(this)
                            .setMessage(R.string.homey_local_permission)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.homey_open_app_settings, (dialog, which) ->
                                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            android.net.Uri.fromParts("package", getPackageName(), null))))
                            .show();
                }
            });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        model = new ViewModelProvider(this).get(HomeyPoCModel.class);
        route = state == null ? Route.SIMULATION : Route.valueOf(state.getString("route", "SIMULATION"));

        ScrollView scroll = new ScrollView(this);
        scroll.setId(R.id.homey_scroll);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.list_background));
        content = column(16);
        content.setFocusableInTouchMode(true);
        scroll.addView(content);
        setContentView(scroll);
        WindowInsetsUtil.applySystemBarInsets(this);

        text(content, R.string.homey_intro);
        connectionSection();
        test(section(R.string.homey_identity), R.string.homey_info, Operation.INFO, Auth.SAVED);
        LinearLayout phone = section(R.string.homey_phone);
        text(phone, R.string.homey_phone_help);
        test(phone, R.string.homey_get_phone, Operation.PHONE, Auth.SAVED);
        test(section(R.string.homey_echo_section), R.string.homey_echo, Operation.ECHO, Auth.SAVED);

        LinearLayout battery = section(R.string.homey_battery);
        text(battery, R.string.homey_battery_help);
        percentage = input(battery, R.string.homey_percentage, InputType.TYPE_CLASS_NUMBER);
        percentage.setId(R.id.homey_percentage);
        button(battery, R.string.homey_send_fake, this::sendFake);
        realUpload = button(battery, R.string.homey_send_real, this::confirmRealUpload);

        automaticBatteryCard = new AutomaticBatteryCard(this, section(R.string.homey_auto_title),
                selected -> !model.isBusy() && canTest(selected, R.string.homey_auto_title));

        LinearLayout negative = section(R.string.homey_negative);
        test(negative, R.string.homey_missing_key, Operation.INFO, Auth.MISSING);
        test(negative, R.string.homey_invalid_key, Operation.INFO, Auth.INVALID);
        test(negative, R.string.homey_invalid_echo, Operation.INVALID_ECHO, Auth.SAVED);

        LinearLayout diagnosis = section(R.string.homey_results);
        cancel = button(diagnosis, R.string.homey_cancel, () -> {
            model.cancel();
            Toast.makeText(this, R.string.homey_cancel_requested, Toast.LENGTH_SHORT).show();
        });
        controls.remove(cancel);
        TextView results = text(diagnosis, R.string.homey_no_results);
        results.setTextIsSelectable(true);
        results.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(diagnosis, R.string.homey_clear_results, () -> model.clearResults(route));

        model.configuredOrigin.observe(this, value -> {
            boolean saved = !value.isEmpty();
            origin.setText(value);
            savedOrigin.setText(saved ? getString(R.string.homey_active_origin, value)
                    : getString(R.string.homey_config_required));
            keyField.setHint(getString(saved ? R.string.homey_using_saved_key : R.string.homey_key));
        });
        model.results.observe(this, value -> results.setText(value.isEmpty()
                ? getString(R.string.homey_no_results) : value));
        model.busy.observe(this, busy -> updateControls());
        updateControls();
        if (!model.isBusy() && model.configuredOrigin.getValue().isEmpty()) model.select(route);
    }

    private void connectionSection() {
        LinearLayout connection = section(R.string.homey_config);
        RadioGroup routes = new RadioGroup(this);
        routes.setOrientation(RadioGroup.VERTICAL);
        for (Route option : Route.values()) {
            MaterialRadioButton radio = new MaterialRadioButton(this);
            radio.setId(View.generateViewId());
            radio.setText(HomeyPoCModel.routeLabel(option));
            routes.addView(radio);
            controls.add(radio);
            if (option == route) radio.setChecked(true);
        }
        connection.addView(routes);
        connectionFields = column(0);
        connection.addView(connectionFields);
        text(connectionFields, R.string.homey_verify_help);
        savedOrigin = text(connectionFields, R.string.homey_config_required);
        origin = input(connectionFields, R.string.homey_origin,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        keyField = inputField(connectionFields, R.string.homey_key,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyField.setDefaultHintTextColor(android.content.res.ColorStateList.valueOf(
                getColor(R.color.color_on_surface_variant)));
        key = (TextInputEditText) keyField.getEditText();
        key.setSaveEnabled(false);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        button(connectionFields, R.string.homey_save, this::verifyAndSave);
        button(connectionFields, R.string.homey_clear, () -> {
            origin.setText("");
            key.setText("");
            model.clear(route);
        });
        routes.setOnCheckedChangeListener((group, id) -> {
            View selected = group.findViewById(id);
            if (selected == null) return;
            route = Route.values()[group.indexOfChild(selected)];
            origin.setText("");
            key.setText("");
            model.select(route);
            updateControls();
        });
    }

    private void verifyAndSave() {
        URI verified;
        String secret = key.getText().toString().trim();
        try {
            verified = HomeyRestClient.origin(origin.getText().toString().trim());
        } catch (IllegalArgumentException invalid) {
            origin.setError(getString(R.string.homey_bad_origin));
            return;
        }
        if (!secret.matches("[!-~]{1,2048}")) {
            key.setError(getString(R.string.homey_bad_key));
            return;
        }
        Route selected = route;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.homey_verify_title)
                .setMessage(getString(R.string.homey_verify_confirm, verified.toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.homey_verify_yes, (dialog, which) -> {
                    model.save(selected, verified, secret);
                    key.setText("");
                })
                .show();
    }

    private void sendFake() {
        try {
            int value = Integer.parseInt(percentage.getText().toString());
            if (value < 0 || value > 100) throw new NumberFormatException();
            if (canTest(R.string.homey_send_fake)) model.upload(route, R.string.homey_send_fake, value);
        } catch (NumberFormatException invalid) {
            percentage.setError(getString(R.string.homey_bad_percentage));
        }
    }

    private void confirmRealUpload() {
        if (!canTest(R.string.homey_send_real)) return;
        Route selected = route;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.homey_send_real)
                .setMessage(getString(R.string.homey_real_consent, getString(HomeyPoCModel.routeLabel(selected))))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.homey_send_once,
                        (dialog, which) -> model.upload(selected, R.string.homey_send_real, null))
                .show();
    }

    private void updateControls() {
        boolean busy = model.isBusy();
        for (View view : controls) view.setEnabled(!busy);
        connectionFields.setVisibility(route == Route.SIMULATION ? View.GONE : View.VISIBLE);
        realUpload.setEnabled(!busy && route != Route.SIMULATION);
        cancel.setEnabled(busy);
    }

    private void test(LinearLayout parent, int label, Operation operation, Auth auth) {
        button(parent, label, () -> {
            if (canTest(label)) model.test(route, label, operation, auth);
        });
    }

    /**
     * Checks Android 17 local network access before a local test. A permission
     * grant leaves the user in control of starting the test again.
     */
    private boolean canTest(int label) {
        return canTest(route, label);
    }

    private boolean canTest(Route selected, int label) {
        if (selected != Route.LOCAL || Build.VERSION.SDK_INT < 37
                || checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        model.localPermissionRequired(label);
        if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.homey_local_permission)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, (dialog, which) ->
                            localPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK))
                    .show();
        } else {
            localPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        return false;
    }

    @Override
    protected void onStart() {
        super.onStart();
        automaticBatteryCard.start();
    }

    @Override
    protected void onStop() {
        automaticBatteryCard.stop();
        super.onStop();
    }

    private LinearLayout section(int title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(getColor(R.color.card_surface));
        card.setRadius(dp(16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        content.addView(card, params);
        LinearLayout section = column(14);
        card.addView(section);
        TextView heading = text(section, title);
        TextViewCompat.setTextAppearance(heading, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        heading.setAccessibilityHeading(true);
        return section;
    }

    private LinearLayout column(int padding) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int size = dp(padding);
        layout.setPadding(size, size, size, size);
        return layout;
    }

    private TextView text(LinearLayout parent, int label) {
        TextView view = new TextView(this);
        view.setText(label);
        parent.addView(view);
        return view;
    }

    private MaterialButton button(LinearLayout parent, int label, Runnable action) {
        MaterialButton view = new MaterialButton(this);
        view.setText(label);
        view.setOnClickListener(clicked -> action.run());
        parent.addView(view, matchWidth());
        controls.add(view);
        return view;
    }

    private TextInputEditText input(LinearLayout parent, int label, int type) {
        return (TextInputEditText) inputField(parent, label, type).getEditText();
    }

    private TextInputLayout inputField(LinearLayout parent, int label, int type) {
        TextInputLayout field = new TextInputLayout(this);
        field.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        field.setHint(getString(label));
        TextInputEditText edit = new TextInputEditText(field.getContext());
        edit.setInputType(type);
        edit.setSingleLine(true);
        field.addView(edit, matchWidth());
        parent.addView(field, matchWidth());
        controls.add(field);
        return field;
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("route", route.name());
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
