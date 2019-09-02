package nl.inversion.homeywidgets.Welcome;


import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;

import org.jetbrains.annotations.NotNull;

import nl.inversion.homeywidgets.R;

public class Welcome3 extends Fragment {

    public Welcome3() {
        // Required empty public constructor
    }

    static Welcome3 newInstance() {
        return new Welcome3();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(@NotNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        // Inflate the layout for this fragment
        View view = inflater.inflate(R.layout.fragment_welcome3, container, false);

        return view;
    }
}