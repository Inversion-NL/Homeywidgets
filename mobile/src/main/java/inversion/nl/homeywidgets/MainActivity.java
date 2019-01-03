package inversion.nl.homeywidgets;

import android.support.v7.app.AppCompatActivity;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import com.infideap.atomic.Atom;
import com.infideap.atomic.FutureCallback;

import timber.log.Timber;

public class MainActivity extends AppCompatActivity {

    @SuppressWarnings("FieldCanBeLocal")
    private final String athomWebhookUrl = "https://webhooks.athom.com/webhook/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (BuildConfig.DEBUG)
            Timber.plant(new Timber.DebugTree());

        Button send = findViewById(R.id.button_send);
        send.setOnClickListener(new View.OnClickListener() {

            public void onClick(View v) {
                sendWebhook();
            }
        });
    }

    private void sendWebhook() {

        String url = getAthomWebhookUrl() + getWebhookData();
        Timber.d("Url: ".concat(url));

        Atom.with(this)
                .load(url, Atom.POST_METHOD)
                .asString()
                .setCallback(new FutureCallback<String>() {
                    @Override
                    public void onCompleted(Exception e, String result) {
                        if (e != null) {
                            e.printStackTrace();
                        } else if (result != null) {
                            Toast.makeText(MainActivity.this, "Response: " + result, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private String getWebhookData() {

        EditText eventInput = findViewById(R.id.webhookEvent_input);
        String event = eventInput.getText().toString();

        EditText data1Input = findViewById(R.id.webhookEventData1_input);
        String data1 = data1Input.getText().toString();

        //&event=your_event_name_here&data1=data_field_1_here&data2=data_field_2_here&data3=data_field_3_here'

        return "&event=" + event + "&data1=" + data1 ;
    }

    private String getAthomWebhookUrl() {

        EditText webhookIdInput = findViewById(R.id.webhookId_input);
        String webhookId = webhookIdInput.getText().toString();

        EditText webhookTokenInput = findViewById(R.id.webhookToken_input);
        String webhookToken = webhookTokenInput.getText().toString();

        if (BuildConfig.DEBUG) {
            if (webhookToken.isEmpty()) webhookToken = "Ql13Ww0T23";
            if (webhookId.isEmpty()) webhookId = "57274085acb3bd6d24b3d200";
        } else Toast.makeText(this, "Webhook data invalid or empty", Toast.LENGTH_SHORT).show();

        return athomWebhookUrl.concat(webhookId).concat("/?token=").concat(webhookToken);
    }
}
