package nl.inversion.homeywidgets.Report;

import android.os.Bundle;

import com.github.paolorotolo.gitty_reporter.GittyReporter;

import nl.inversion.homeywidgets.BuildConfig;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;

public class ReportActivity extends GittyReporter {

    @Override
    public void init(Bundle savedInstanceState) {
        //noinspection HardCodedStringLiteral
        setTargetRepository("Inversion-NL", "HomeyWidgets-Issues");
        // Token comes from local.properties (gittyGuestToken), not from source control
        setGuestOAuth2Token(BuildConfig.GITTY_GUEST_TOKEN);
        WindowInsetsUtil.applySystemBarInsets(this);
    }
}