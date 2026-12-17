package nl.inversion.homeytools.Tools.AndroidAuto;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import nl.inversion.homeytools.HomeyIntegration.AndroidAutoSync;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the current Android Auto projection state while the status screen is visible. */
public final class AndroidAutoActivity extends AppCompatActivity {
    private TextView lastSync;
    private long lastSuccess;
    private final Runnable lastSyncTick = this::refreshLastSyncLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_android_auto);
        WindowInsetsUtil.applySystemBarInsets(this);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        TextView status = findViewById(R.id.android_auto_status);
        TextView summary = findViewById(R.id.android_auto_sync);
        lastSync = findViewById(R.id.android_auto_last_sync);
        AndroidAutoSync sync = AndroidAutoSync.get(this);
        sync.connection().observe(this, message -> status.setText(message));
        sync.status().observe(this, state -> {
            int label = state.enabled
                    ? (state.pending ? R.string.auto_pending : R.string.auto_synced)
                    : (state.pending ? R.string.auto_disabling : R.string.auto_off);
            String text = getString(label);
            if (!state.paired) {
                text = getString(state.error.isEmpty() ? R.string.auto_pair_first : R.string.auto_storage_error);
            } else if (!state.error.isEmpty()) {
                text += "\n" + getString(R.string.auto_error, state.error);
                if (state.error.startsWith("BINDING_") || "UNKNOWN_DEVICE".equals(state.error)
                        || "AUTH_REQUIRED".equals(state.error)) text += "\n" + getString(R.string.auto_repair);
            }
            summary.setText(text);
            lastSuccess = state.lastSuccess;
            refreshLastSyncLabel();
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        refreshLastSyncLabel();
    }

    @Override
    protected void onStop() {
        lastSync.removeCallbacks(lastSyncTick);
        super.onStop();
    }

    /** Shows the last successful sync in the same relative form as the dashboard. */
    private void refreshLastSyncLabel() {
        lastSync.removeCallbacks(lastSyncTick);
        if (lastSuccess <= 0) {
            lastSync.setText(getString(R.string.auto_last_sync, "—"));
            return;
        }
        long now = System.currentTimeMillis();
        long timestamp = Math.min(lastSuccess, now);
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        LocalDate synced = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate();
        CharSequence relative;
        if (synced.equals(today.minusDays(1))) {
            relative = getString(R.string.mainActivity_last_sync_yesterday,
                    DateFormat.getTimeFormat(this).format(new Date(timestamp)));
        } else if (now - timestamp < DateUtils.MINUTE_IN_MILLIS) {
            relative = getText(R.string.mainActivity_last_sync_just_now);
        } else {
            relative = DateUtils.getRelativeTimeSpanString(timestamp, now,
                    DateUtils.MINUTE_IN_MILLIS, 0);
        }
        lastSync.setText(getString(R.string.auto_last_sync, relative));
        lastSync.postDelayed(lastSyncTick, DateUtils.MINUTE_IN_MILLIS);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
