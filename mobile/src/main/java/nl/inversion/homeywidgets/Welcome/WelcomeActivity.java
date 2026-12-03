package nl.inversion.homeywidgets.Welcome;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.github.appintro.AppIntro2;
import com.github.appintro.AppIntroFragment;
import com.github.appintro.model.SliderPage;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;
import nl.inversion.homeywidgets.Utils.WindowInsetsUtil;

public class WelcomeActivity extends AppIntro2 {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SliderPage sliderPage = new SliderPage();
        sliderPage.setTitle(getString(R.string.welcome1_welcome_message1));
        sliderPage.setDescription(getString(R.string.welcome1_welcome_message2));
        sliderPage.setImageDrawable(R.drawable.homey);
        sliderPage.setBackgroundColor(getResources().getColor(R.color.surface_background));
        sliderPage.setTitleColor(getResources().getColor(R.color.color_on_surface));
        sliderPage.setDescriptionColor(getResources().getColor(R.color.color_on_surface));
        addSlide(AppIntroFragment.newInstance(sliderPage));

        addSlide(Welcome2.newInstance());
        addSlide(Welcome3.newInstance());

        setIndicatorColor(
                getResources().getColor(R.color.colorPrimary),
                getResources().getColor(R.color.colorPrimary));
        WindowInsetsUtil.applySystemBarInsets(this);
    }

    @Override
    public void onDonePressed(Fragment currentFragment) {
        super.onDonePressed(currentFragment);
        new SharedPrefHelper(this).setFirstStart(false);
        finishWithResult();
    }

    @Override
    public void onSlideChanged(@Nullable Fragment oldFragment, @Nullable Fragment newFragment) {
        super.onSlideChanged(oldFragment, newFragment);
    }

    @Override
    public void onSkipPressed(Fragment currentFragment) {
        super.onSkipPressed(currentFragment);
        new SharedPrefHelper(this).setFirstStart(false);
        finishWithResult();
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finishWithResult();

    }

    public void finishWithResult() {
        Intent intent = new Intent();
        setResult(RESULT_OK, intent);
        super.finish();
    }
}