package nl.inversion.homeytools.Welcome;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.fragment.app.Fragment;

import nl.inversion.homeytools.R;

/** Explains optional LAN access and requests it only when the user presses the permission button. */
@RequiresApi(37)
public final class WelcomeLocalNetwork extends Fragment {
    private static final String REQUEST_ANSWERED = "local_network_request_answered";
    private boolean requestAnswered;

    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                requestAnswered = true;
                if (getView() != null) render(getView());
            });

    public WelcomeLocalNetwork() {
        super(R.layout.fragment_welcome_local_network);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        if (state != null) requestAnswered = state.getBoolean(REQUEST_ANSWERED);
        view.findViewById(R.id.welcome_local_network_button).setOnClickListener(button -> {
            if (hasPermission()) return;
            if (shouldOpenSettings()) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null)));
            } else {
                permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
            }
        });
        render(view);
    }

    @Override
    public void onResume() {
        super.onResume();
        render(requireView());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(REQUEST_ANSWERED, requestAnswered);
    }

    /** Updates the action after a permission result or after returning from Android settings. */
    private void render(View view) {
        boolean granted = hasPermission();
        Button button = view.findViewById(R.id.welcome_local_network_button);
        button.setVisibility(granted ? View.GONE : View.VISIBLE);
        button.setText(shouldOpenSettings() ? R.string.welcome_local_network_settings
                : R.string.welcome_local_network_give);
        TextView status = view.findViewById(R.id.welcome_local_network_status);
        status.setVisibility(granted ? View.VISIBLE : View.GONE);
    }

    private boolean hasPermission() {
        return requireContext().checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** The page itself explains the rationale before either a first request or a retry. */
    private boolean shouldOpenSettings() {
        return requestAnswered && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK);
    }
}
