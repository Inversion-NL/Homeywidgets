package nl.inversion.homeytools.Widgets;

import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import nl.inversion.homeytools.R;

/** Cancels new Event widget configuration while the feature is paused. */
public class WebhookWidgetConfigureActivity extends AppCompatActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        Toast.makeText(this, R.string.events_legacy_paused, Toast.LENGTH_SHORT).show();
        finish();
    }
}
