package nl.inversion.homeytools.Tools;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.car.app.connection.CarConnection;
import androidx.preference.PreferenceManager;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the current Android Auto projection state while the status screen is visible. */
public final class AndroidAutoActivity extends AppCompatActivity {
    static final String ENABLED = "tools_android_auto_enabled";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_android_auto);
        WindowInsetsUtil.applySystemBarInsets(this);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        TextView status = findViewById(R.id.android_auto_status);
        if (!PreferenceManager.getDefaultSharedPreferences(this).getBoolean(ENABLED, false)) {
            status.setText(R.string.tools_android_auto_disabled);
            return;
        }

        new CarConnection(this).getType().observe(this, type -> {
            int message = R.string.tools_android_auto_unknown;
            if (type != null) {
                switch (type) {
                    case CarConnection.CONNECTION_TYPE_PROJECTION:
                        message = R.string.tools_android_auto_connected;
                        break;
                    case CarConnection.CONNECTION_TYPE_NOT_CONNECTED:
                        message = R.string.tools_android_auto_disconnected;
                        break;
                    case CarConnection.CONNECTION_TYPE_NATIVE:
                        message = R.string.tools_android_auto_native;
                        break;
                    default:
                        break;
                }
            }
            status.setText(message);
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
