package nl.inversion.homeytools.Widgets;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.slider.Slider;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WebhookUtil;
import nl.inversion.homeytools.Utils.WidgetUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;
import nl.inversion.homeytools.Widgets.WidgetRenderer.ButtonStyle;
import nl.inversion.homeytools.Widgets.WidgetRenderer.Preset;
import nl.inversion.homeytools.containers.WidgetAppearance;
import nl.inversion.homeytools.containers.WidgetInfo;

public final class WidgetEditorActivity extends AppCompatActivity {
    private static final String EXTRA_NEW_EVENT_ID = "new_event_id";
    private static final String STATE_STYLE = "style";
    private static final String STATE_PRESET = "preset";
    private static final String STATE_TRANSPARENCY = "transparency";
    private static final String STATE_DESCRIPTION = "description";
    private static final int MENU_SAVE = 1;

    private int widgetId;
    private boolean creatingWidget;
    private WebhookEvent event;
    private WidgetUtil widgets;
    private ButtonStyle style;
    private Preset preset;
    private FrameLayout preview;
    private Slider transparency;
    private MaterialSwitch description;
    private TextView percentage;
    private MaterialButton styleSelector;
    private MaterialButton presetSelector;
    private LinearLayout styleOptions;
    private LinearLayout presetOptions;

    static Intent createIntent(Context context, int widgetId) {
        return new Intent(context, WidgetEditorActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
    }

    static Intent newWidgetIntent(Context context, int widgetId, String eventId) {
        return createIntent(context, widgetId).putExtra(EXTRA_NEW_EVENT_ID, eventId);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        widgets = new WidgetUtil(this);
        WidgetInfo widget = widgets.getWidgetById(widgetId);
        creatingWidget = getIntent().hasExtra(EXTRA_NEW_EVENT_ID);
        String eventId = creatingWidget ? getIntent().getStringExtra(EXTRA_NEW_EVENT_ID)
                : widget == null ? null : widget.getWebhookId();
        event = eventId == null ? null : new WebhookUtil(this).getWebhookEventById(eventId);
        if (event == null || (creatingWidget && widget != null)) {
            finishMissingWidget();
            return;
        }

        WidgetAppearance initial = creatingWidget ? null : widget.getAppearance();
        if (initial == null) initial = WidgetRenderer.defaultAppearance();
        style = ButtonStyle.fromId(state == null ? initial.getButtonStyle() : state.getString(STATE_STYLE));
        preset = Preset.fromId(state == null ? initial.getPreset() : state.getString(STATE_PRESET));

        setContentView(R.layout.activity_widget_editor);
        WindowInsetsUtil.applySystemBarInsets(this);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        preview = findViewById(R.id.widget_editor_preview);
        transparency = findViewById(R.id.widget_editor_transparency);
        description = findViewById(R.id.widget_editor_description);
        percentage = findViewById(R.id.widget_editor_percentage);
        styleSelector = findViewById(R.id.widget_editor_style_selector);
        presetSelector = findViewById(R.id.widget_editor_preset_selector);
        styleOptions = findViewById(R.id.widget_editor_style_options);
        presetOptions = findViewById(R.id.widget_editor_preset_options);
        transparency.setValue(state == null ? initial.getTransparency() : state.getInt(STATE_TRANSPARENCY));
        String eventDescription = event.getDescription();
        boolean hasDescription = eventDescription != null && !eventDescription.trim().isEmpty();
        description.setSaveEnabled(false);
        description.setChecked(hasDescription
                && (state == null ? initial.showsDescription() : state.getBoolean(STATE_DESCRIPTION)));

        transparency.addOnChangeListener((slider, value, fromUser) -> updatePreview());
        description.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !hasDescription) {
                button.setChecked(false);
                Toast.makeText(this, R.string.widget_editor_description_unavailable, Toast.LENGTH_SHORT).show();
            }
            updatePreview();
        });
        styleSelector.setOnClickListener(v -> toggleOptions(styleOptions, presetOptions, true));
        presetSelector.setOnClickListener(v -> toggleOptions(presetOptions, styleOptions, false));
        if (creatingWidget) setTitle(R.string.configureWidgetActivity_toolbar);
        updatePreview();
    }

    private WidgetAppearance currentAppearance() {
        return new WidgetAppearance(description.isChecked(), Math.round(transparency.getValue()),
                style.name(), preset.name());
    }

    private void updatePreview() {
        WidgetAppearance appearance = currentAppearance();
        percentage.setText(getString(R.string.batteryStatus_percentage, appearance.getTransparency()));
        styleSelector.setText(style.label);
        presetSelector.setText(preset.label);
        preview.removeAllViews();
        View widget = WidgetRenderer.create(this, event, event.getDescription(), appearance, null)
                .apply(this, preview);
        preview.addView(widget, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72), Gravity.CENTER));
    }

    private void toggleOptions(LinearLayout options, LinearLayout other, boolean showStyles) {
        boolean expand = options.getVisibility() != View.VISIBLE;
        other.setVisibility(View.GONE);
        options.setVisibility(expand ? View.VISIBLE : View.GONE);
        if (!expand) return;
        options.removeAllViews();

        if (showStyles) {
            for (ButtonStyle option : ButtonStyle.values()) {
                LinearLayout row = addOption(options, option.label, option == style, () -> {
                    style = option;
                    options.setVisibility(View.GONE);
                    updatePreview();
                });
                FrameLayout sample = new FrameLayout(this);
                sample.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                sample.addView(WidgetRenderer.button(this, option, preset, null).apply(this, sample));
                row.addView(sample);
            }
        } else {
            for (Preset option : Preset.values()) {
                LinearLayout row = addOption(options, option.label, option == preset, () -> {
                    preset = option;
                    options.setVisibility(View.GONE);
                    updatePreview();
                });
                addSwatch(row, option.text);
                addSwatch(row, option.surface);
                addSwatch(row, option.accent);
            }
        }
    }

    private LinearLayout addOption(LinearLayout options, int label, boolean checked, Runnable select) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        MaterialRadioButton radio = new MaterialRadioButton(this);
        radio.setText(label);
        radio.setChecked(checked);
        radio.setMinHeight(dp(48));
        radio.setOnClickListener(v -> select.run());
        row.addView(radio, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> select.run());
        options.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void addSwatch(LinearLayout row, int color) {
        View swatch = new View(this);
        GradientDrawable background = new GradientDrawable();
        background.setColor(ContextCompat.getColor(this, color));
        background.setCornerRadius(dp(4));
        background.setStroke(dp(1), ContextCompat.getColor(this, R.color.color_surface_container_highest));
        swatch.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(18), dp(14));
        params.setMarginStart(dp(4));
        row.addView(swatch, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void save() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (manager.getAppWidgetInfo(widgetId) == null) {
            finishMissingWidget();
            return;
        }

        WidgetAppearance appearance = currentAppearance();
        boolean saved;
        if (creatingWidget) {
            WidgetInfo widget = new WidgetInfo(widgetId, event.getId());
            widget.setAppearance(appearance);
            saved = new WebhookUtil(this).getWebhookEventById(event.getId()) != null
                    && widgets.addWidget(widget);
        } else {
            saved = widgets.updateAppearance(widgetId, appearance);
        }
        if (!saved) {
            finishMissingWidget();
            return;
        }
        WebhookWidget.updateAppWidget(this, manager, widgetId);
        Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, result);
        finish();
    }

    private void finishMissingWidget() {
        Toast.makeText(this, R.string.widget_editor_missing, Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (transparency == null) return;
        outState.putString(STATE_STYLE, style.name());
        outState.putString(STATE_PRESET, preset.name());
        outState.putInt(STATE_TRANSPARENCY, Math.round(transparency.getValue()));
        outState.putBoolean(STATE_DESCRIPTION, description.isChecked());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (event == null) return false;
        menu.add(Menu.NONE, MENU_SAVE, Menu.NONE, creatingWidget
                        ? R.string.configureWidgetActivity_toolbar : R.string.widget_editor_save)
                .setIcon(R.drawable.widget_editor_done)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == MENU_SAVE) {
            save();
            return true;
        }
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
