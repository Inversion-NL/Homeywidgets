package nl.inversion.homeytools.Tools.AndroidAuto;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import java.text.DateFormat;
import java.util.Date;

import nl.inversion.homeytools.HomeyIntegration.AndroidAutoSync;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the current Android Auto projection state while the status screen is visible. */
public final class AndroidAutoActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_android_auto);
        WindowInsetsUtil.applySystemBarInsets(this);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        TextView status = findViewById(R.id.android_auto_status);
        TextView summary = findViewById(R.id.android_auto_sync);
        TextView last = findViewById(R.id.android_auto_last_sync);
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
            String when = state.lastSuccess > 0
                    ? DateFormat.getDateTimeInstance().format(new Date(state.lastSuccess)) : "—";
            last.setText(getString(R.string.auto_last_sync, when));
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
