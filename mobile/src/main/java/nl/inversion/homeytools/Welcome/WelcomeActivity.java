package nl.inversion.homeytools.Welcome;

import android.os.Build;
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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** Presents the onboarding pages and gates completion on a confirmed pairing. */
public class WelcomeActivity extends AppCompatActivity {

    /** Wires the pager and its completion state to the Activity-scoped pairing model. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        nl.inversion.homeytools.HomeyIntegration.HomeyConnectionModel pairing = new androidx.lifecycle.ViewModelProvider(this)
                .get(nl.inversion.homeytools.HomeyIntegration.HomeyConnectionModel.class);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_welcome);
        applyWelcomeInsets();

        ViewPager2 pager = findViewById(R.id.welcome_pager);
        Button previous = findViewById(R.id.welcome_previous);
        Button next = findViewById(R.id.welcome_next);
        LinearLayout indicator = findViewById(R.id.welcome_indicator);

        boolean showLocalNetworkPage = Build.VERSION.SDK_INT >= 37;
        int pageCount = showLocalNetworkPage ? 4 : 3;
        indicator.getChildAt(3).setVisibility(showLocalNetworkPage ? View.VISIBLE : View.GONE);

        pager.setAdapter(new FragmentStateAdapter(this) {
            /** Creates the fragment for the requested stage. */
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 0:
                        return WelcomeWelcomeHomeyTools.newInstance();
                    case 1:
                        return WelcomePrepareHomey.newInstance();
                    case 2:
                        return showLocalNetworkPage ? new WelcomeLocalNetwork() : WelcomeConnectHomey.newInstance();
                    case 3:
                        return WelcomeConnectHomey.newInstance();
                    default:
                        throw new IllegalArgumentException("Invalid welcome page: " + position);
                }
            }

            /** Returns the number of wizard pages. */
            @Override
            public int getItemCount() {
                return pageCount;
            }
        });

        OnBackPressedCallback goToPreviousPage = new OnBackPressedCallback(false) {
            /** Returns to the preceding page. */
            @Override
            public void handleOnBackPressed() {
                pager.setCurrentItem(pager.getCurrentItem() - 1, true);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, goToPreviousPage);

        ViewPager2.OnPageChangeCallback pageChange = new ViewPager2.OnPageChangeCallback() {
            /** Updates the animated page indicators. */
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

            /** Updates navigation for the selected page and latest connection result. */
            @Override
            public void onPageSelected(int position) {
                previous.setVisibility(position == 0 ? View.INVISIBLE : View.VISIBLE);
                previous.setText(R.string.welcome_back);
                next.setEnabled(position != pageCount - 1
                        || Boolean.TRUE.equals(pairing.welcomeReady().getValue())
                        && !Boolean.TRUE.equals(pairing.welcomeBusy().getValue()));
                next.setText(position == pageCount - 1 ? R.string.welcome_done : R.string.welcome_next);
                indicator.setContentDescription(getString(R.string.welcome_page_number, position + 1, pageCount));
                goToPreviousPage.setEnabled(position > 0);
            }
        };
        pager.registerOnPageChangeCallback(pageChange);
        pageChange.onPageSelected(pager.getCurrentItem());
        pageChange.onPageScrolled(pager.getCurrentItem(), 0f, 0);

        pairing.welcomeReady().observe(this, value -> pageChange.onPageSelected(pager.getCurrentItem()));
        pairing.welcomeBusy().observe(this, value -> pageChange.onPageSelected(pager.getCurrentItem()));
        previous.setOnClickListener(view -> pager.setCurrentItem(pager.getCurrentItem() - 1, true));
        next.setOnClickListener(view -> {
            int page = pager.getCurrentItem();
            if (page == pageCount - 1) {
                if (Boolean.TRUE.equals(pairing.welcomeReady().getValue())
                        && !Boolean.TRUE.equals(pairing.welcomeBusy().getValue())) finishWelcome();
            } else {
                pager.setCurrentItem(page + 1, true);
            }
        });
    }

    /** Draws the purple header behind the status bar and keeps controls clear of Android bars and the keyboard. */
    private void applyWelcomeInsets() {
        if (android.os.Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
            getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        }
        View root = findViewById(R.id.welcome_root);
        View brand = findViewById(R.id.welcome_brand);
        int brandColor = getColor(R.color.colorPrimary);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(com.google.android.material.color.MaterialColors.isColorLight(brandColor));
        int height = brand.getLayoutParams().height;
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, 0, safe.right, Math.max(safe.bottom, keyboard.bottom));
            if (brand.getLayoutParams().height != height + safe.top) {
                brand.getLayoutParams().height = height + safe.top;
                brand.requestLayout();
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /** Marks onboarding complete only after authenticated pairing. */
    private void finishWelcome() {
        new SharedPrefHelper(this).setFirstStart(false);
        setResult(RESULT_OK);
        finish();
    }
}
