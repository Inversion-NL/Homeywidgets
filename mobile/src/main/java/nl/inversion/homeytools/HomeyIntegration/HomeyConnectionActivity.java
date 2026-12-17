package nl.inversion.homeytools.HomeyIntegration;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the live Homey connection, credentials, phone binding and synchronization. */
public final class HomeyConnectionActivity extends AppCompatActivity {
    private static final Route LIVE = Route.RELAY;
    private HomeyConnectionModel model;
    private LinearLayout content;
    private String pendingCode;
    private Runnable refresh;

    /** Binds the four Material cards to local state and explicit connection actions. */
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.homey_integration_title);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        model = new ViewModelProvider(this).get(HomeyConnectionModel.class);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.list_background));
        content = column();
        content.setPadding(dp(16), dp(16), dp(16), dp(8));
        scroll.addView(content);
        setContentView(scroll);
        WindowInsetsUtil.applySystemBarInsets(this);

        LinearLayout connection = card(R.string.homey_integration_homey);
        TextView connected = line(connection, "");
        row(connection, R.string.homey_integration_mode, getString(R.string.homey_integration_automatic));
        TextView active = row(connection, R.string.homey_integration_active, "—");
        TextView local = row(connection, R.string.homey_local, "—");
        TextView relay = row(connection, R.string.homey_relay, "—");
        action(connection, R.string.homey_integration_test, false, model::testWelcomeConnection);

        LinearLayout auth = card(R.string.homey_integration_auth);
        TextView masked = row(auth, R.string.homey_key, "—");
        TextView authStatus = row(auth, R.string.homey_integration_status, "—");
        MaterialButton replace = action(auth, R.string.homey_integration_replace, true,
                () -> PairingCodeInput.key(this, key -> model.repairKey(LIVE, key)));

        LinearLayout phone = card(0);
        title(phone, Build.MODEL);
        TextView paired = line(phone, "");
        paired.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action(phone, R.string.homey_integration_repair, true, this::pairingChoices);

        LinearLayout sync = card(R.string.homey_integration_sync);
        TextView last = row(sync, R.string.homey_integration_last, "—");
        TextView syncStatus = line(sync, "");
        sync.setOnLongClickListener(view -> {
            showSyncStatistics();
            return true;
        });

        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(this);
        Runnable renderVerification = () -> {
            HomeyConnectionModel.Integration info = model.integration.getValue();
            if (info == null) return;
            boolean repairRequired = updates.bindingNeedsRepair(LIVE);
            boolean verified = Boolean.TRUE.equals(model.welcomeReady().getValue());
            boolean bindingConfirmed = info.paired && verified && !repairRequired && !info.pending;
            int pairingStatus = R.string.homey_pair_not_bound;
            if (info.pending) {
                pairingStatus = R.string.homey_pair_pending;
            } else if (repairRequired) {
                pairingStatus = R.string.homey_integration_pair_rejected;
            } else if (bindingConfirmed) {
                pairingStatus = R.string.homey_integration_pair_confirmed;
            } else if (info.paired) {
                pairingStatus = R.string.homey_integration_pair_saved;
            }
            if (!getText(pairingStatus).equals(paired.getText())) paired.setText(pairingStatus);
            authStatus.setText(info.authFailed ? R.string.homey_auto_auth
                    : !info.configured ? R.string.homey_integration_missing
                    : verified ? R.string.homey_integration_verified : R.string.homey_integration_key_saved);
            statusColor(paired, bindingConfirmed);
            statusColor(authStatus, verified && info.configured && !info.authFailed);
        };
        model.integration.observe(this, info -> {
            connected.setText(info.configured ? R.string.homey_integration_saved : R.string.homey_config_required);
            masked.setText(info.maskedKey);
            renderVerification.run();
            replace.setEnabled(info.paired && !model.isBusy());
        });
        model.welcomeReady().observe(this, verified -> renderVerification.run());
        model.busy.observe(this, busy -> {
            HomeyConnectionModel.Integration info = model.integration.getValue();
            replace.setEnabled(info != null && info.paired && !busy);
        });
        model.results.observe(this, result -> {
            if (result == null || result.isEmpty()) return;
            String latest = result.split("\\n\\n", 2)[0];
            int separator = latest.lastIndexOf('\n');
            connected.setText(separator < 0 ? latest : latest.substring(separator + 1));
        });
        refresh = new Runnable() {
            /** Refreshes local display state without making a network request. */
            @Override public void run() {
                renderVerification.run();
                active.setText(HomeyRoutingTransport.activeLabel());
                local.setText(routeStatus(HomeyRoutingTransport.localResult()));
                relay.setText(routeStatus(HomeyRoutingTransport.relayResult()));
                long time = updates.number("lastSuccess");
                last.setText(time < 0 ? "—" : android.text.format.DateFormat.getTimeFormat(HomeyConnectionActivity.this)
                        .format(new java.util.Date(time)));
                String status = updates.status();
                syncStatus.setText("SCHEDULED".equals(status) && time >= 0
                        ? R.string.homey_integration_sync_ok
                        : "OFF".equals(status) ? R.string.homey_integration_sync_off
                        : updates.authPaused() || updates.compatibilityPaused() ? R.string.homey_integration_sync_paused
                        : R.string.homey_integration_sync_waiting);
                statusColor(local, "200".equals(HomeyRoutingTransport.localResult()));
                statusColor(relay, "200".equals(HomeyRoutingTransport.relayResult()));
                statusColor(syncStatus, "SCHEDULED".equals(status) && time >= 0);
                if (!isDestroyed()) content.postDelayed(this, 1000);
            }
        };
        model.loadWelcomeConnection();
    }

    /** Refreshes local display state only while this Activity is visible. */
    @Override protected void onStart() {
        super.onStart();
        content.post(refresh);
    }

    /** Stops local display refresh when leaving the screen. */
    @Override protected void onStop() {
        content.removeCallbacks(refresh);
        super.onStop();
    }

    /** Keeps positive text legible in both the light and dark surfaces. */
    private void statusColor(TextView view, boolean positive) {
        boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        view.setTextColor(positive ? android.graphics.Color.parseColor(night ? "#82D9A5" : "#126738")
                : getColor(R.color.color_on_surface));
    }

    /** Displays a selectable, scrollable snapshot of local diagnostics without contacting Homey. */
    private void showSyncStatistics() {
        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(this);
        String message;
        synchronized (updates) {
            long count = liveCount(updates, "durationCount");
            long average = count == 0 ? -1 : liveCount(updates, "durationTotal") / count;
            long localMin = updates.number(Route.LOCAL, "durationMin");
            long relayMin = updates.number(Route.RELAY, "durationMin");
            long minimum = localMin < 0 ? relayMin : relayMin < 0 ? localMin : Math.min(localMin, relayMin);
            long maximum = Math.max(updates.number(Route.LOCAL, "durationMax"), updates.number(Route.RELAY, "durationMax"));
            long lastSuccess = Math.max(updates.number(Route.LOCAL, "lastSuccess"), updates.number(Route.RELAY, "lastSuccess"));
            String timestamp = lastSuccess < 0 ? "—" : android.text.format.DateFormat.getMediumDateFormat(this)
                    .format(new java.util.Date(lastSuccess)) + " " + android.text.format.DateFormat.getTimeFormat(this)
                    .format(new java.util.Date(lastSuccess));
            message = getString(R.string.homey_sync_statistics_summary, HomeyRoutingTransport.activeLabel(),
                    routeStatus(HomeyRoutingTransport.localResult()), routeStatus(HomeyRoutingTransport.relayResult()),
                    timestamp, liveCount(updates, "success"), liveCount(updates, "failure"),
                    liveCount(updates, "attempts"), liveCount(updates, "retries"),
                    millis(average), millis(minimum), millis(maximum));
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.homey_sync_statistics_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null).show();
        TextView text = dialog.findViewById(android.R.id.message);
        if (text != null) text.setTextIsSelectable(true);
    }

    /** Combines historical live scheduler buckets and excludes offline simulation. */
    private static long liveCount(AutomaticBatteryUpdates updates, String key) {
        return Math.max(0, updates.number(Route.LOCAL, key)) + Math.max(0, updates.number(Route.RELAY, key));
    }

    /** Formats a measured duration or an em dash when a measurement is unavailable. */
    private String millis(long value) {
        return value < 0 ? "—" : getString(R.string.homey_sync_statistics_ms, value);
    }

    /** Translates the most recent HTTPS observation without inferring an untested route. */
    private String routeStatus(String status) {
        if ("—".equals(status)) return status;
        return getString("200".equals(status) ? R.string.homey_integration_available
                : R.string.homey_integration_unavailable);
    }

    /** Shows scan, paste and pending-claim recovery within the pairing action. */
    private void pairingChoices() {
        int[] labels = {R.string.homey_pair_scan, R.string.homey_pair_manual,
                R.string.homey_pair_recover, R.string.homey_pair_cancel};
        CharSequence[] choices = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) choices[i] = getText(labels[i]);
        new MaterialAlertDialogBuilder(this).setTitle(R.string.homey_integration_repair)
                .setItems(choices, (dialog, index) -> {
                    switch (index) {
                        case 0: scanPairingCode(); break;
                        case 1: PairingCodeInput.show(this, this::submitPairingCode); break;
                        case 2: model.recover(LIVE); break;
                        case 3: new MaterialAlertDialogBuilder(this)
                                .setMessage(R.string.homey_pair_cancel_warning)
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(android.R.string.ok, (d, w) -> model.clear(LIVE)).show();
                                break;
                        default: break;
                    }
                }).show();
    }

    /** Processes the scanner result in the current route's protocol flow. */
    private final ActivityResultLauncher<Intent> scanResult = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    submitPairingCode(result.getData().getStringExtra(HomeyQrScannerActivity.CODE));
                }
            });

    /** Handles camera grant or denial without opening the scanner on denial. */
    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) launchScanner();
                else Toast.makeText(this, R.string.homey_pair_camera_unavailable, Toast.LENGTH_LONG).show();
            });

    /** Routes both manual and camera input to the same pairing transaction. */
    private void submitPairingCode(String code) {
        if (android.os.Build.VERSION.SDK_INT >= 37 && PairingCodeInput.needsLocalPermission(this, code)) {
            pendingCode = code;
            pairingLocalPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
        } else {
            requestPairingKey(code);
        }
    }

    /** Continues to the key prompt even if the user chooses the relay by denying LAN access. */
    private final ActivityResultLauncher<String> pairingLocalPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                String code = pendingCode;
                pendingCode = null;
                if (code != null) requestPairingKey(code);
            });

    /** Prompts separately for the credential after collecting the pair or repair code. */
    private void requestPairingKey(String code) {
        PairingCodeInput.key(this, key -> model.pairLive(code, key));
    }

    /** Requests camera access for an owner QR. */
    private void scanPairingCode() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchScanner();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    /** Opens the private on-device scanner. */
    private void launchScanner() {
        scanResult.launch(new Intent(this, HomeyQrScannerActivity.class));
    }


    /** Builds a card using the app's Material surface and spacing. */
    private LinearLayout card(int heading) {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(dp(24));
        card.setCardElevation(dp(2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.leftMargin = dp(2);
        params.rightMargin = dp(2);
        params.bottomMargin = dp(14);
        content.addView(card, params);
        LinearLayout body = column();
        body.setPadding(dp(20), dp(16), dp(20), dp(14));
        card.addView(body);
        if (heading != 0) title(body, getString(heading));
        return body;
    }

    /** Creates a simple vertical Material card container. */
    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setClipChildren(false);
        view.setClipToPadding(false);
        return view;
    }

    /** Displays a major heading. */
    private void title(LinearLayout card, String heading) {
        TextView view = line(card, heading);
        view.setTextSize(22);
        view.setTypeface(null, android.graphics.Typeface.BOLD);
    }

    /** Adds wrapping status text with readable spacing. */
    private TextView line(LinearLayout card, String text) {
        TextView view = new TextView(this);
        view.setTextSize(16);
        view.setPadding(0, dp(4), 0, dp(6));
        view.setText(text);
        card.addView(view);
        return view;
    }

    /** Adds a wrapping label/value row and returns its value for updates. */
    private TextView row(LinearLayout card, int label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        TextView name = line(row, getString(label));
        name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView data = line(row, value);
        data.setGravity(android.view.Gravity.END);
        data.setMaxWidth(dp(160));
        return data;
    }

    /** Creates either a filled primary action or an outlined secondary action. */
    private MaterialButton action(LinearLayout card, int label, boolean outlined, Runnable action) {
        MaterialButton button = new MaterialButton(this, null, outlined
                ? com.google.android.material.R.attr.materialButtonOutlinedStyle
                : com.google.android.material.R.attr.materialButtonStyle);
        button.setText(label);
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> { if (!model.isBusy()) action.run(); });
        card.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    /** Converts density-independent dimensions for the programmatic card layout. */
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Returns to Settings. */
    @Override public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
