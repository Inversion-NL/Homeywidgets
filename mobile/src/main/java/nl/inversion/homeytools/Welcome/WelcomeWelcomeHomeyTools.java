package nl.inversion.homeytools.Welcome;

import androidx.fragment.app.Fragment;

import nl.inversion.homeytools.R;

public class WelcomeWelcomeHomeyTools extends Fragment {

    public WelcomeWelcomeHomeyTools() {
        super(R.layout.fragment_welcome_welcome_homey_tools);
    }

    @Override public void onViewCreated(@androidx.annotation.NonNull android.view.View view,
                                        android.os.Bundle state) {
        super.onViewCreated(view, state);
        view.findViewById(R.id.open_events_demo).setOnClickListener(v ->
                startActivity(nl.inversion.homeytools.Events.EventList.demoIntent(requireContext())));
    }

    static WelcomeWelcomeHomeyTools newInstance() {
        return new WelcomeWelcomeHomeyTools();
    }
}
