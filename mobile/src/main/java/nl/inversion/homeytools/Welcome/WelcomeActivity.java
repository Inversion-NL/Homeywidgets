package nl.inversion.homeytools.Welcome;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.SharedPrefHelper;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

public class WelcomeActivity extends AppCompatActivity {

    public static final int RESULT_SKIPPED = RESULT_FIRST_USER;
    private static final int PAGE_COUNT = 3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_welcome);
        WindowInsetsUtil.applySystemBarInsets(this);

        ViewPager2 pager = findViewById(R.id.welcome_pager);
        Button previous = findViewById(R.id.welcome_previous);
        Button next = findViewById(R.id.welcome_next);
        LinearLayout indicator = findViewById(R.id.welcome_indicator);

        pager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 0:
                        return Welcome1.newInstance();
                    case 1:
                        return Welcome2.newInstance();
                    case 2:
                        return Welcome3.newInstance();
                    default:
                        throw new IllegalArgumentException("Invalid welcome page: " + position);
                }
            }

            @Override
            public int getItemCount() {
                return PAGE_COUNT;
            }
        });

        OnBackPressedCallback goToPreviousPage = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                pager.setCurrentItem(pager.getCurrentItem() - 1, true);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, goToPreviousPage);

        ViewPager2.OnPageChangeCallback pageChange = new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                float currentPage = position + positionOffset;
                for (int i = 0; i < indicator.getChildCount(); i++) {
                    View dot = indicator.getChildAt(i);
                    float emphasis = 1f - Math.min(1f, Math.abs(i - currentPage));
                    float scale = 0.75f + 0.25f * emphasis;
                    dot.setScaleX(scale);
                    dot.setScaleY(scale);
                    dot.setAlpha(0.35f + 0.65f * emphasis);
                }
            }

            @Override
            public void onPageSelected(int position) {
                previous.setText(position == 0 ? R.string.welcome_skip : R.string.welcome_back);
                next.setText(position == PAGE_COUNT - 1 ? R.string.welcome_done : R.string.welcome_next);
                indicator.setContentDescription(getString(R.string.welcome_page_number, position + 1, PAGE_COUNT));
                goToPreviousPage.setEnabled(position > 0);
            }
        };
        pager.registerOnPageChangeCallback(pageChange);
        pageChange.onPageSelected(pager.getCurrentItem());
        pageChange.onPageScrolled(pager.getCurrentItem(), 0f, 0);

        previous.setOnClickListener(view -> {
            int page = pager.getCurrentItem();
            if (page == 0) {
                finishWelcome(RESULT_SKIPPED);
            } else {
                pager.setCurrentItem(page - 1, true);
            }
        });
        next.setOnClickListener(view -> {
            int page = pager.getCurrentItem();
            if (page == PAGE_COUNT - 1) {
                finishWelcome(RESULT_OK);
            } else {
                pager.setCurrentItem(page + 1, true);
            }
        });
    }

    private void finishWelcome(int result) {
        new SharedPrefHelper(this).setFirstStart(false);
        setResult(result);
        finish();
    }
}
