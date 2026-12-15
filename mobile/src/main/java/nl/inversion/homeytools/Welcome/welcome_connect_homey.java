package nl.inversion.homeytools.Welcome;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.View;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionModel;
import nl.inversion.homeytools.HomeyIntegration.HomeyQrScannerActivity;
import nl.inversion.homeytools.HomeyIntegration.PairingCodeInput;
import nl.inversion.homeytools.R;

/** Pairs the phone with Homey and offers optional diagnostics on the last welcome page. */
public final class welcome_connect_homey extends Fragment {
    private HomeyConnectionModel model;

    private final ActivityResultLauncher<Intent> scanner = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                if (result.getResultCode() == android.app.Activity.RESULT_OK && data != null) {
                    submitCode(data.getStringExtra(HomeyQrScannerActivity.CODE));
                }
            });
    private final ActivityResultLauncher<String> camera = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) launchScanner();
                else Toast.makeText(requireContext(), R.string.homey_pair_camera_unavailable, Toast.LENGTH_LONG).show();
            });

    /** Creates the last pager page from its Material layout. */
    public welcome_connect_homey() {
        super(R.layout.fragment_welcom_connect_homey);
    }

    /** Creates the pairing page for the pager adapter. */
    static welcome_connect_homey newInstance() {
        return new welcome_connect_homey();
    }

    /** Binds local storage state and explicit test and pairing actions to the page. */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        model = new ViewModelProvider(requireActivity()).get(HomeyConnectionModel.class);
        View test = view.findViewById(R.id.welcome_relay_test);
        View scan = view.findViewById(R.id.welcome_relay_scan);
        View manual = view.findViewById(R.id.welcome_relay_manual);
        View recover = view.findViewById(R.id.welcome_relay_recover);
        View cancel = view.findViewById(R.id.welcome_relay_cancel);
        TextView status = view.findViewById(R.id.welcome_relay_status);
        TextView details = view.findViewById(R.id.welcome_relay_details);
        View troubleshooting = view.findViewById(R.id.welcome_troubleshooting_actions);
        android.widget.CompoundButton toggle = view.findViewById(R.id.welcome_troubleshooting);
        toggle.setOnCheckedChangeListener((button, checked) ->
                troubleshooting.setVisibility(checked ? View.VISIBLE : View.GONE));
        troubleshooting.setVisibility(toggle.isChecked() ? View.VISIBLE : View.GONE);

        Runnable render = () -> {
            String saved = model.welcomeOrigin().getValue();
            boolean configured = saved != null && !saved.isEmpty();
            boolean idle = !Boolean.TRUE.equals(model.welcomeBusy().getValue());
            test.setEnabled(idle && configured);
            scan.setEnabled(idle);
            manual.setEnabled(idle);
            recover.setEnabled(idle && configured);
            cancel.setEnabled(idle && configured);
        };
        model.welcomeOrigin().observe(getViewLifecycleOwner(), ignored -> render.run());
        model.welcomeBusy().observe(getViewLifecycleOwner(), ignored -> render.run());
        Runnable renderStatus = () -> {
            boolean paired = Boolean.TRUE.equals(model.welcomeReady().getValue());
            String message = paired ? getString(R.string.homey_pair_bound) : model.welcomeMessage().getValue();
            status.setBackgroundResource(paired ? R.drawable.dashboard_status_background : 0);
            status.setText(message);
            status.setVisibility(message == null || message.isEmpty() ? View.GONE : View.VISIBLE);
        };
        model.welcomeReady().observe(getViewLifecycleOwner(), ignored -> renderStatus.run());
        model.welcomeMessage().observe(getViewLifecycleOwner(), ignored -> renderStatus.run());
        model.welcomeResults().observe(getViewLifecycleOwner(), result -> {
            if (result != null && !result.isEmpty()) {
                int nextEntry = result.indexOf("\n\n");
                details.setText(nextEntry < 0 ? result : result.substring(0, nextEntry));
                details.setVisibility(View.VISIBLE);
            }
        });
        test.setOnClickListener(v -> model.testWelcomeConnection());
        scan.setOnClickListener(v -> {
            if (requireContext().checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchScanner();
            } else {
                camera.launch(Manifest.permission.CAMERA);
            }
        });
        manual.setOnClickListener(v -> PairingCodeInput.show(requireContext(), this::submitCode));
        recover.setOnClickListener(v -> model.resumeWelcomePairing());
        cancel.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.homey_pair_cancel_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.homey_pair_cancel, (dialog, which) -> model.cancelWelcomePairing())
                .show());
        if (model.welcomeOrigin().getValue().isEmpty()) model.loadWelcomeConnection();
    }

    /** Prompts for the API key after scanning or pasting the pairing code. */
    private void submitCode(String code) {
        if (code != null) PairingCodeInput.key(requireContext(), key -> model.pairLive(code, key));
    }

    /** Opens the existing private on-device scanner. */
    private void launchScanner() {
        scanner.launch(new Intent(requireContext(), HomeyQrScannerActivity.class));
    }
}
