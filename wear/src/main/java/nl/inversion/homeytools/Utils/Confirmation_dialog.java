package nl.inversion.homeytools.Utils;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.fragment.app.FragmentActivity;

import nl.inversion.homeytools.R;

/**
 * Displays a message and confirmation prompt on the watch and returns the selected result.
 */
public class Confirmation_dialog extends FragmentActivity {


    /**
     * Inflates the dialog and reads the message and question from the launch intent.
     * @param savedInstanceState previously saved activity state, if available
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.confirmation_dialog);
        setListeners();

        if (getIntent().getExtras() != null) {
            @SuppressWarnings("HardCodedStringLiteral")
            String longText = getIntent().getStringExtra("longText");
            @SuppressWarnings("HardCodedStringLiteral")

            String question = getIntent().getStringExtra("question");

            TextView tv_longText = findViewById(R.id.tv_longtext);
            tv_longText.setText(longText);

            TextView tv_question = findViewById(R.id.tv_question);
            tv_question.setText(question);
        } else finish();
    }

    /**
     * Wires the confirmation and cancellation controls to their corresponding activity results.
     */
    private void setListeners() {

        AppCompatImageView cancel = findViewById(R.id.btn_cancel);
        cancel.setOnClickListener(view -> setReturnValueAndFinish(Activity.RESULT_CANCELED));
        cancel.bringToFront();
        AppCompatImageView ok = findViewById(R.id.btn_ok);
        ok.setOnClickListener(view -> setReturnValueAndFinish(Activity.RESULT_OK));
        ok.bringToFront();
    }

    /**
     * Sets the activity result and closes the dialog.
     * @param result activity result code for confirmation or cancellation
     */
    private void setReturnValueAndFinish(int result) {
        Intent returnIntent = new Intent();
        setResult(result, returnIntent);
        finish();
    }
}