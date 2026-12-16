package nl.inversion.homeytools.Welcome;

import androidx.fragment.app.Fragment;
import nl.inversion.homeytools.R;

/** Explains how to prepare Homey before pairing. */
public final class WelcomePrepareHomey extends Fragment {
    /** Loads the preparation page layout. */
    public WelcomePrepareHomey() {
        super(R.layout.fragment_welcome_prepare_homey);
    }

    /** Creates the preparation page for the pager adapter. */
    static WelcomePrepareHomey newInstance() {
        return new WelcomePrepareHomey();
    }
}
