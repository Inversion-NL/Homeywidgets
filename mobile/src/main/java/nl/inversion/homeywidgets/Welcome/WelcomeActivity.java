package nl.inversion.homeywidgets.Welcome;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.github.paolorotolo.appintro.AppIntro2;
import com.github.paolorotolo.appintro.AppIntroFragment;
import com.github.paolorotolo.appintro.model.SliderPage;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

public class WelcomeActivity extends AppIntro2 {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SliderPage sliderPage = new SliderPage();
        sliderPage.setTitle("Welcome to Homey Widgets");
        sliderPage.setDescription("Homey Widgets is an app developed by a third party developer which has no affiliation with Homey or Athom");
        sliderPage.setImageDrawable(R.drawable.homey);
        sliderPage.setBgColor(getResources().getColor(R.color.white));
        sliderPage.setTitleColor(getResources().getColor(android.R.color.tab_indicator_text));
        sliderPage.setDescColor(getResources().getColor(android.R.color.tab_indicator_text));
        addSlide(AppIntroFragment.newInstance(sliderPage));

        addSlide(Welcome2.newInstance());
        addSlide(Welcome3.newInstance());

        setIndicatorColor(getResources().getColor(android.R.color.tab_indicator_text),getResources().getColor(android.R.color.tab_indicator_text));
    }

    @Override
    public void onDonePressed(Fragment currentFragment) {
        super.onDonePressed(currentFragment);
        new SharedPrefHelper(this).setFirstStart(false);
        finishWithResult(true);
    }

    @Override
    public void onSlideChanged(@Nullable Fragment oldFragment, @Nullable Fragment newFragment) {
        super.onSlideChanged(oldFragment, newFragment);
    }

    @Override
    public void onSkipPressed(Fragment currentFragment) {
        super.onSkipPressed(currentFragment);
        new SharedPrefHelper(this).setFirstStart(false);
        finishWithResult(true);
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finishWithResult(true);

    }

    public void finishWithResult(boolean success) {
        Intent intent = new Intent();
        setResult(RESULT_OK, intent);
        super.finish();
    }
}