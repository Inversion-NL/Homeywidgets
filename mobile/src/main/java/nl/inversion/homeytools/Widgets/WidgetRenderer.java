package nl.inversion.homeytools.Widgets;

import android.app.PendingIntent;
import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.containers.WidgetAppearance;

/** Builds the same RemoteViews for the launcher and the editor preview. */
final class WidgetRenderer {
    enum ButtonStyle {
        CLASSIC(R.string.widget_button_classic, R.drawable.widget_fill_pill, true, true, true, 12),
        FILLED(R.string.widget_button_filled, R.drawable.widget_fill_pill, false, true, true, 12),
        OUTLINE(R.string.widget_button_outline, R.drawable.widget_outline_pill, true, true, false, 12),
        COMPACT(R.string.widget_button_compact, R.drawable.widget_outline_compact, true, true, false, 5),
        ICON(R.string.widget_button_icon, 0, true, false, false, 8);

        final int label;
        final int background;
        final boolean icon;
        final boolean text;
        final boolean filled;
        final int paddingDp;

        ButtonStyle(int label, int background, boolean icon, boolean text, boolean filled, int paddingDp) {
            this.label = label;
            this.background = background;
            this.icon = icon;
            this.text = text;
            this.filled = filled;
            this.paddingDp = paddingDp;
        }

        static ButtonStyle fromId(String id) {
            for (ButtonStyle style : values()) if (style.name().equals(id)) return style;
            return CLASSIC;
        }
    }

    // Add a preset here with its label, surface, text, accent and text-on-accent colors.
    enum Preset {
        PURPLE(R.string.widget_preset_purple, R.color.widget_surface, R.color.widget_label_text,
                R.color.colorPrimary, R.color.color_on_primary),
        LAVENDER(R.string.widget_preset_lavender, R.color.widget_lavender_surface, R.color.widget_lavender_text,
                R.color.widget_lavender_accent, R.color.widget_preset_white),
        CONTRAST(R.string.widget_preset_contrast, R.color.widget_preset_white, R.color.widget_preset_black,
                R.color.widget_preset_black, R.color.widget_preset_white),
        GREEN(R.string.widget_preset_green, R.color.widget_green_surface, R.color.widget_green_text,
                R.color.widget_green_accent, R.color.widget_preset_white),
        MIDNIGHT(R.string.widget_preset_midnight, R.color.widget_midnight_surface, R.color.widget_preset_white,
                R.color.widget_midnight_accent, R.color.widget_midnight_surface);

        final int label;
        final int surface;
        final int text;
        final int accent;
        final int onAccent;

        Preset(int label, int surface, int text, int accent, int onAccent) {
            this.label = label;
            this.surface = surface;
            this.text = text;
            this.accent = accent;
            this.onAccent = onAccent;
        }

        static Preset fromId(String id) {
            for (Preset preset : values()) if (preset.name().equals(id)) return preset;
            return PURPLE;
        }
    }

    private WidgetRenderer() {}

    static RemoteViews create(Context context, WebhookEvent event, String description,
            WidgetAppearance appearance, PendingIntent send) {
        Preset preset = Preset.fromId(appearance.getPreset());
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.webhook_widget_custom);
        applySurface(context, views, appearance, preset);
        views.setTextViewText(R.id.widget_webhookEventName, event.getName());
        views.setTextColor(R.id.widget_webhookEventName, color(context, preset.accent));
        views.setTextViewText(R.id.widget_custom_description, description);
        views.setTextColor(R.id.widget_custom_description, color(context, preset.text));
        views.setViewVisibility(R.id.widget_custom_description,
                appearance.showsDescription() && !TextUtils.isEmpty(description) ? View.VISIBLE : View.GONE);
        views.removeAllViews(R.id.widget_custom_action);
        views.addView(R.id.widget_custom_action, button(context,
                ButtonStyle.fromId(appearance.getButtonStyle()), preset, send));
        return views;
    }

    static WidgetAppearance defaultAppearance() {
        return new WidgetAppearance(false, 0, ButtonStyle.CLASSIC.name(), Preset.PURPLE.name());
    }

    static RemoteViews compact(Context context, WebhookEvent event, WidgetAppearance appearance,
            PendingIntent send) {
        Preset preset = Preset.fromId(appearance.getPreset());
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.webhook_widget_compact);
        applySurface(context, views, appearance, preset);
        views.setInt(R.id.widget_send_icon, "setColorFilter", color(context, preset.text));
        views.setContentDescription(R.id.widget_button_sendWebhook,
                context.getString(R.string.widget_editor_send_named, event.getName()));
        views.setOnClickPendingIntent(R.id.widget_button_sendWebhook, send);
        return views;
    }

    private static void applySurface(Context context, RemoteViews views,
            WidgetAppearance appearance, Preset preset) {
        views.setInt(R.id.widget_custom_surface, "setColorFilter", color(context, preset.surface));
        views.setInt(R.id.widget_custom_surface, "setImageAlpha",
                Math.round(255 * (100 - appearance.getTransparency()) / 100f));
    }

    static RemoteViews button(Context context, ButtonStyle style, Preset preset, PendingIntent send) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.webhook_widget_send_button);
        int accent = color(context, preset.accent);
        int foreground = style.filled ? color(context, preset.onAccent) : accent;
        views.setViewVisibility(R.id.widget_send_surface, style.background == 0 ? View.GONE : View.VISIBLE);
        views.setImageViewResource(R.id.widget_send_surface, style.background);
        views.setInt(R.id.widget_send_surface, "setColorFilter", accent);
        views.setViewVisibility(R.id.widget_send_icon, style.icon ? View.VISIBLE : View.GONE);
        views.setInt(R.id.widget_send_icon, "setColorFilter", foreground);
        views.setViewVisibility(R.id.widget_send_label, style.text ? View.VISIBLE : View.GONE);
        views.setTextColor(R.id.widget_send_label, foreground);
        int padding = Math.round(style.paddingDp * context.getResources().getDisplayMetrics().density);
        views.setViewPadding(R.id.widget_send_content, padding, 0, padding, 0);
        views.setOnClickPendingIntent(R.id.widget_button_sendWebhook, send);
        return views;
    }

    private static int color(Context context, int resource) {
        return ContextCompat.getColor(context, resource);
    }
}
