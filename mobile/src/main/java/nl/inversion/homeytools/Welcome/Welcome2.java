package nl.inversion.homeytools.Welcome;

import androidx.fragment.app.Fragment;
import nl.inversion.homeytools.R;

/** Explains how to prepare Homey before pairing. */
public final class Welcome2 extends Fragment {
    /** Loads the preparation page layout. */
    public Welcome2() {
        super(R.layout.fragment_welcome_prepare_homey);
    }

    /** Creates the preparation page for the pager adapter. */
    static Welcome2 newInstance() {
        return new Welcome2();
    }
}
