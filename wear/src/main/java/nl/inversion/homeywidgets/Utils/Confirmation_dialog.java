package nl.inversion.homeywidgets.Utils;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.fragment.app.FragmentActivity;

import nl.inversion.homeywidgets.R;

public class Confirmation_dialog extends FragmentActivity {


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

    private void setListeners() {

        AppCompatImageView cancel = findViewById(R.id.btn_cancel);
        cancel.setOnClickListener(view -> setReturnValueAndFinish(Activity.RESULT_CANCELED));
        cancel.bringToFront();
        AppCompatImageView ok = findViewById(R.id.btn_ok);
        ok.setOnClickListener(view -> setReturnValueAndFinish(Activity.RESULT_OK));
        ok.bringToFront();
    }

    private void setReturnValueAndFinish(int result) {
        Intent returnIntent = new Intent();
        setResult(result, returnIntent);
        finish();
    }
}