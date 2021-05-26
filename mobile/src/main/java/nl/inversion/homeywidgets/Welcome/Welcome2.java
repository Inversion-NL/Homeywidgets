package nl.inversion.homeywidgets.Welcome;


import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import org.jetbrains.annotations.NotNull;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.TextUtil;

public class Welcome2 extends Fragment {

    public Welcome2() {
        // Required empty public constructor
    }

    static Welcome2 newInstance() {
        return new Welcome2();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(@NotNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        // Inflate the layout for this fragment
        View view = inflater.inflate(R.layout.fragment_welcome2, container, false);

        String text1 = getString(R.string.welcome2_explanation_message1) + TextUtil.newLine();
        String text2 = getString(R.string.welcome2_explanation_message2) + TextUtil.newLine() +
        getString(R.string.welcome2_explanation_message3) + TextUtil.newLine();
        String allText = text1 + text2;
        ((TextView) view.findViewById(R.id.welcome_webhookExplanation)).setText(allText);

        //noinspection HardCodedStringLiteral
        String link = "<a href=https://apps.athom.com/app/webhook.manager>Homey webhook manager app</a>";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ((TextView) view.findViewById(R.id.welcome_link)).setMovementMethod(LinkMovementMethod.getInstance());
            ((TextView) view.findViewById(R.id.welcome_link)).setText(Html.fromHtml(link, Html.FROM_HTML_MODE_LEGACY));
        } else {
            ((TextView) view.findViewById(R.id.welcome_link)).setMovementMethod(LinkMovementMethod.getInstance());
            ((TextView) view.findViewById(R.id.welcome_link)).setText(Html.fromHtml(link));
        }

        return view;
    }
}