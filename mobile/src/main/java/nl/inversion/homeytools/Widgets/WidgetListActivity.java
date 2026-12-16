package nl.inversion.homeytools.Widgets;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Explains the temporary pause while preserving existing widget setup. */
public class WidgetListActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        TextView message = new TextView(this);
        message.setGravity(Gravity.CENTER);
        message.setText(R.string.events_legacy_paused);
        message.setTextSize(16);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        message.setPadding(padding, padding, padding, padding);
        setContentView(message);
        WindowInsetsUtil.applySystemBarInsets(this);
    }

    @Override public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
