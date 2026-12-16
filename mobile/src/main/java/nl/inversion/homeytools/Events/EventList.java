package nl.inversion.homeytools.Events;

import android.content.Intent;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.LinkedHashMap;
import java.util.Map;

import nl.inversion.homeytools.HomeyIntegration.EventDispatcher;
import nl.inversion.homeytools.HomeyIntegration.EventsProtocol.Event;
import nl.inversion.homeytools.HomeyIntegration.EventsRepository;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Shows the Events assigned to the current phone and their dispatch outcomes. */
public class EventList extends AppCompatActivity {
    private static final String DEMO = "eventsDemo";
    private final Map<String, Row> rows = new LinkedHashMap<>();
    private EventsRepository repository;
    private LinearLayout items;
    private TextView summary, detail, heading, warning;
    private boolean demo;

    /** Opens the isolated Events fixture without completing Homey onboarding. */
    public static Intent demoIntent(Context context) {
        return new Intent(context, EventList.class).putExtra(DEMO, true);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        demo = getIntent().getBooleanExtra(DEMO, false);
        repository = demo ? EventsRepository.simulation(this) : EventsRepository.get(this);
        setTitle(demo ? R.string.events_demo_title : R.string.eventList_activity_title);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getColor(R.color.list_background));
        LinearLayout content = column();
        content.setPadding(dp(20), dp(18), dp(20), dp(24));
        scroll.addView(content);
        MaterialCardView statusCard = card(content);
        LinearLayout status = column();
        status.setPadding(dp(18), dp(16), dp(18), dp(16));
        statusCard.addView(status);
        summary = text(status, 20, true);
        detail = text(status, 15, false);
        detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        warning = text(status, 15, true);
        warning.setVisibility(View.GONE);
        warning.setPadding(0, dp(8), 0, 0);
        warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heading = text(content, 22, true);
        heading.setPadding(0, dp(8), 0, dp(12));
        heading.setText(R.string.events_your_events);
        heading.setTextColor(getColor(R.color.colorPrimary));
        heading.setAccessibilityHeading(true);
        items = column();
        content.addView(items);
        TextView footnote = text(content, 15, false);
        footnote.setPadding(dp(8), dp(8), dp(8), 0);
        footnote.setText(demo ? R.string.events_demo_explanation : R.string.events_manage_homey);
        setContentView(scroll);
        WindowInsetsUtil.applySystemBarInsets(this);
        summary.setText(R.string.events_loading);
        heading.setVisibility(View.GONE);
        repository.catalog().observe(this, this::render);
        repository.outcomes().observe(this, this::renderOutcomes);
        refresh();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.events_menu_toolbar, menu);
        return true;
    }

    @Override public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (item.getItemId() == R.id.action_refresh_events) {
            refresh();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void refresh() {
        detail.setText(R.string.events_loading);
        repository.refresh();
    }

    private void render(EventsRepository.View view) {
        if (!repository.isCurrent(view)) return;
        items.removeAllViews();
        rows.clear();
        boolean available = view.events != null && !view.events.isEmpty();
        heading.setVisibility(available ? View.VISIBLE : View.GONE);
        if (view.events == null) {
            summary.setText(R.string.events_sync_failed);
            detail.setText(demo ? R.string.events_demo_unavailable : syncMessage(view.result));
            renderOutcomes(repository.outcomes().getValue());
            return;
        }
        int count = view.events.size();
        summary.setText(getResources().getQuantityString(R.plurals.events_available, count, count));
        detail.setText(view.offline ? R.string.events_offline
                : "EVENT_NOT_AVAILABLE".equals(view.result) ? R.string.events_no_longer_assigned
                : count == 0 ? R.string.events_empty : R.string.events_synced);
        for (Event event : view.events) addEvent(event);
        renderOutcomes(repository.outcomes().getValue());
    }
    private int syncMessage(String reason) {
        switch (reason) {
            case "PHONE_REQUIRED": return R.string.events_pair_required;
            case "AUTH_REQUIRED": case "SCOPE_DENIED": return R.string.events_key_required;
            case "UNKNOWN_DEVICE": case "BINDING_REQUIRED": case "BINDING_MISMATCH":
                return R.string.events_pair_required;
            case "EVENTS_UNSUPPORTED": case "ROUTE_ERROR": return R.string.events_unsupported;
            default: return R.string.events_sync_retry;
        }
    }

    private void addEvent(Event event) {
        MaterialCardView card = card(items);
        LinearLayout content = column();
        content.setPadding(dp(16), dp(12), dp(12), dp(12));
        card.addView(content);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(line);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(R.drawable.ic_dashboard_play);
        icon.setColorFilter(getColor(R.color.colorPrimary));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        MaterialShapeDrawable badge = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
                .setAllCornerSizes(dp(24)).build());
        badge.setFillColor(android.content.res.ColorStateList.valueOf(getColor(R.color.color_surface_container_highest)));
        icon.setBackground(badge);
        icon.setPadding(dp(11), dp(11), dp(11), dp(11));
        line.addView(icon, dp(44), dp(44));
        LinearLayout labels = column();
        labels.setPaddingRelative(dp(12), 0, dp(8), 0);
        line.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        text(labels, 18, true).setText(event.name());
        if (event.description() != null && !event.description().isEmpty()) {
            text(labels, 15, false).setText(event.description());
        }

        MaterialButton send = new MaterialButton(this);
        send.setText(R.string.events_send);
        send.setAllCaps(false);
        send.setMinimumHeight(dp(48));
        send.setContentDescription(getString(R.string.events_send_named, event.name()));
        if (getResources().getConfiguration().fontScale >= 1.35f
                || getResources().getConfiguration().screenWidthDp < 360) {
            LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-2, -2);
            action.gravity = Gravity.END;
            content.addView(send, action);
        } else {
            line.addView(send, new LinearLayout.LayoutParams(-2, -2));
        }
        TextView outcome = text(content, 14, false);
        outcome.setPaddingRelative(dp(4), dp(4), dp(4), 0);
        outcome.setVisibility(View.GONE);
        outcome.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Row row = new Row(send, outcome);
        rows.put(event.id(), row);
        send.setOnClickListener(v -> {
            if (repository.send(event)) row.render(R.string.events_sending, true);
        });
    }

    private void renderOutcomes(Map<String, EventDispatcher.Outcome> outcomes) {
        for (Map.Entry<String, Row> item : rows.entrySet()) {
            EventDispatcher.Outcome outcome = outcomes == null ? null : outcomes.get(item.getKey());
            if (outcome == null) {
                item.getValue().render(0, false);
                continue;
            }
            item.getValue().render(message(outcome.status, outcome.reason), isActive(outcome.status));
        }
        // A later rejection can remove a row before the outcome observer runs (or vice versa).
        int notice = 0;
        if (outcomes != null) {
            for (Map.Entry<String, EventDispatcher.Outcome> item : outcomes.entrySet()) {
                EventDispatcher.Outcome outcome = item.getValue();
                int candidate = missingMessage(rows.containsKey(item.getKey()), outcome.status, outcome.reason);
                if (candidate == R.string.events_unknown || candidate == R.string.events_partial) {
                    notice = candidate;
                    break;
                }
                if (candidate != 0) notice = candidate;
            }
        }
        warning.setVisibility(notice == 0 ? View.GONE : View.VISIBLE);
        if (notice != 0) warning.setText(notice);
    }

    /** Keep uncertainty visible without retaining names or identifiers from a withdrawn projection. */
    static int missingMessage(boolean visible, EventDispatcher.Status status, String reason) {
        if (visible) return 0;
        if (status == EventDispatcher.Status.UNKNOWN || status == EventDispatcher.Status.PARTIAL) {
            return message(status, reason);
        }
        return "EVENT_NOT_AVAILABLE".equals(reason) ? R.string.events_no_longer_assigned : 0;
    }

    static boolean isActive(EventDispatcher.Status status) {
        return status == EventDispatcher.Status.SENDING || status == EventDispatcher.Status.QUEUED;
    }

    static int message(EventDispatcher.Status status, String reason) {
        switch (status) {
            case SENDING: return R.string.events_sending;
            case QUEUED: return R.string.events_queued;
            case ACCEPTED: return R.string.events_accepted;
            case EXPIRED: return R.string.events_expired;
            case PARTIAL: return R.string.events_partial;
            case UNKNOWN: return R.string.events_unknown;
            default: return "QUEUE_FULL".equals(reason) ? R.string.events_queue_full : R.string.events_failed;
        }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private MaterialCardView card(LinearLayout parent) {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(dp(22));
        card.setCardElevation(dp(2));
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(getColor(R.color.card_surface));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(14);
        parent.addView(card, params);
        return card;
    }

    private TextView text(LinearLayout parent, int size, boolean title) {
        TextView text = new TextView(this);
        text.setTextSize(size);
        text.setTextColor(getColor(title ? R.color.color_on_surface : R.color.color_on_surface_variant));
        if (title) text.setTypeface(text.getTypeface(), android.graphics.Typeface.BOLD);
        parent.addView(text);
        return text;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class Row {
        final MaterialButton send;
        final TextView message;

        Row(MaterialButton send, TextView message) {
            this.send = send;
            this.message = message;
        }

        void render(int text, boolean active) {
            send.setEnabled(!active);
            message.setVisibility(text == 0 ? View.GONE : View.VISIBLE);
            if (text != 0) message.setText(text);
        }
    }
}
