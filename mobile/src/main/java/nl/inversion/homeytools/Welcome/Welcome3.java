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

/** Verifies the configured relay and scans the QR shown by Homey on the last welcome page. */
public final class Welcome3 extends Fragment {
    private HomeyConnectionModel model;
    private String pendingCode;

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
    public Welcome3() {
        super(R.layout.fragment_welcome3);
    }

    /** Creates the pairing page for the pager adapter. */
    static Welcome3 newInstance() {
        return new Welcome3();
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
        model.welcomeResults().observe(getViewLifecycleOwner(), result -> {
            if (result != null && !result.isEmpty()) {
                int nextEntry = result.indexOf("\n\n");
                status.setText(nextEntry < 0 ? result : result.substring(0, nextEntry));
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

    /** Keeps API key input separate and shares the same code handler for scanning and pasting. */
    private void submitCode(String code) {
        if (android.os.Build.VERSION.SDK_INT >= 37 && PairingCodeInput.needsLocalPermission(requireContext(), code)) {
            pendingCode = code;
            pairingLocalPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
        } else {
            requestPairingKey(code);
        }
    }

    /** Continues with relay if LAN permission was declined. */
    private final ActivityResultLauncher<String> pairingLocalPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                String code = pendingCode;
                pendingCode = null;
                if (code != null) requestPairingKey(code);
            });

    /** Prompts for the credential without putting it into the pairing text. */
    private void requestPairingKey(String code) {
        PairingCodeInput.key(requireContext(), key -> model.pairLive(code, key));
    }

    /** Opens the existing private on-device scanner. */
    private void launchScanner() {
        scanner.launch(new Intent(requireContext(), HomeyQrScannerActivity.class));
    }
}
