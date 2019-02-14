package nl.inversion.homeywidgets.Report;

import android.os.Bundle;

import com.github.paolorotolo.gitty_reporter.GittyReporter;

public class ReportActivity extends GittyReporter {

    @Override
    public void init(Bundle savedInstanceState) {
        //noinspection HardCodedStringLiteral
        setTargetRepository("Inversion-NL", "HomeyWidgets-Issues");
        //noinspection HardCodedStringLiteral,SpellCheckingInspection
        setGuestOAuth2Token("24f45f4e01ce7db5432b87b422d58b67b5c1cfca");
    }
}