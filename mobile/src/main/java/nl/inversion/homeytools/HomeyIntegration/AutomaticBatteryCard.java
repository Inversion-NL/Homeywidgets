package nl.inversion.homeytools.HomeyIntegration;

import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import android.text.format.DateUtils;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import nl.inversion.api.BatteryReading;
import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.BatteryStatusUtil;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;

/** Renders automatic upload preferences and statistics independently of the manual tests. */
final class AutomaticBatteryCard {
    private static final Executor STATE_WRITES = Executors.newSingleThreadExecutor();
    private static final int[] INTERVALS = {15, 30, 60};

    private final HomeyConnectionActivity activity;
    private final AutomaticBatteryUpdates updates;
    private final Predicate<Route> allowsRoute;
    private final LinearLayout card;
    private final MaterialSwitch enabled;
    private final MaterialButton route;
    private final MaterialButton interval;
    private final MaterialButton run;
    private final TextView stats;
    private final Runnable refresh = this::refresh;
    private boolean rendering;
    private boolean saving;

    /** Builds the Material card and connects its controls to shared automatic upload state. */
    AutomaticBatteryCard(HomeyConnectionActivity activity, LinearLayout card, Predicate<Route> allowsRoute) {
        this.activity = activity;
        this.card = card;
        this.allowsRoute = allowsRoute;
        updates = AutomaticBatteryUpdates.get(activity);

        enabled = new MaterialSwitch(activity);
        enabled.setText(R.string.homey_auto_enable);
        card.addView(enabled);
        enabled.setOnCheckedChangeListener((view, checked) -> {
            if (rendering) return;
            if (checked) confirmEnable();
            else disable();
            render();
        });
        route = button(this::chooseRoute);
        interval = button(this::chooseInterval);
        stats = new TextView(activity);
        card.addView(stats);
        stats.setTextIsSelectable(true);
        run = button(updates::runNow);
        run.setText(R.string.homey_auto_now);
        button(() -> writeState(updates::resetStatistics)).setText(R.string.homey_auto_reset);
    }

    /** Reconciles periodic work and refreshes the card while the Activity is visible. */
    void start() {
        updates.ensureScheduled();
        refresh();
    }

    /** Cancels UI refresh callbacks without stopping the background schedule. */
    void stop() {
        card.removeCallbacks(refresh);
    }

    /** Updates the card and posts its next one-second render. */
    private void refresh() {
        render();
        card.postDelayed(refresh, 1000);
    }

    /** Obtains consent for the exact route and mode, then rechecks its binding revision before saving. */
    private void confirmEnable() {
        Route selected = updates.route();
        long confirmedRevision = updates.bindingRevision();
        if (!updates.collectionAllowed()) {
            toast(R.string.homey_auto_snapshot_collection);
            return;
        }
        if (updates.authPaused()) {
            toast(R.string.homey_auto_auth);
            return;
        }
        if (!allowsRoute.test(selected)) return;
        if (selected == Route.SIMULATION) {
            writeState(() -> updates.enableFor(selected, confirmedRevision));
            return;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.homey_auto_title)
                .setMessage(activity.getString(R.string.homey_auto_snapshot_consent,
                        activity.getString(HomeyConnectionModel.routeLabel(selected))))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.homey_auto_enable, (dialog, which) ->
                        writeState(() -> updates.enableFor(selected, confirmedRevision)))
                .show();
    }

    /** Stops pending sends immediately and persists opt-out on the settings executor. */
    private void disable() {
        updates.suppressSending();
        writeState(() -> updates.setEnabled(false));
    }

    /** Runs a settings write off the main thread and renders its result if the Activity survives. */
    private void writeState(BooleanSupplier action) {
        saving = true;
        render();
        STATE_WRITES.execute(() -> {
            boolean saved = action.getAsBoolean();
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                saving = false;
                if (!saved) toast(R.string.homey_storage_error);
                render();
            });
        });
    }

    /** Shows the explicit route chooser while automatic sharing is off. */
    private void chooseRoute() {
        Route[] routes = Route.values();
        String[] labels = new String[routes.length];
        for (int i = 0; i < routes.length; i++) labels[i] = activity.getString(HomeyConnectionModel.routeLabel(routes[i]));
        new MaterialAlertDialogBuilder(activity).setTitle(R.string.homey_auto_route_title)
                .setSingleChoiceItems(labels, updates.route().ordinal(), (dialog, which) -> {
                    writeState(() -> updates.configure(routes[which], updates.interval()));
                    dialog.dismiss();
                    render();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Shows the supported 15-, 30- and 60-minute intervals. */
    private void chooseInterval() {
        String[] labels = new String[INTERVALS.length];
        int selected = 0;
        for (int i = 0; i < INTERVALS.length; i++) {
            labels[i] = activity.getString(R.string.homey_auto_minutes, INTERVALS[i]);
            if (INTERVALS[i] == updates.interval()) selected = i;
        }
        new MaterialAlertDialogBuilder(activity).setTitle(R.string.homey_auto_interval_title)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    writeState(() -> updates.configure(updates.route(), INTERVALS[which]));
                    dialog.dismiss();
                    render();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Displays current controls, pause reasons and persisted diagnostics. */
    private void render() {
        boolean on = updates.enabled();
        rendering = true;
        enabled.setChecked(on);
        rendering = false;
        enabled.setEnabled(!saving);
        route.setEnabled(!saving && !on);
        interval.setEnabled(!saving && !on);
        route.setText(activity.getString(R.string.homey_auto_route,
                activity.getString(HomeyConnectionModel.routeLabel(updates.route()))));
        interval.setText(activity.getString(R.string.homey_auto_interval, updates.interval()));
        run.setEnabled(!saving && on && !updates.authPaused() && !updates.compatibilityPaused()
                && !"RUNNING".equals(updates.status()));

        long level = latestPercentage();
        long duration = updates.number("duration");
        String summary = activity.getString(R.string.homey_auto_stats,
                level < 0 ? "—" : level + "%", status(),
                time("measurement"), time("lastSuccess"),
                duration < 0 ? "—" : activity.getString(R.string.homey_auto_ms, duration),
                updates.number("success"), updates.number("failure"), updates.pending(), updates.outcome());
        stats.setText(summary + "\n\n" + extendedStats());
    }

    /** Formats elapsed time, logical and HTTP counts, latency and route totals without exposing payloads. */
    private String extendedStats() {
        long success = count("success");
        long logicalUploads = Math.max(count("logical"), success + count("failure"));
        long started = updates.number("started");
        String percentage = logicalUploads == 0 ? "—"
                : NumberFormat.getPercentInstance().format((double) success / logicalUploads);
        long ended = updates.number("ended");
        long through = ended > 0 ? ended : System.currentTimeMillis();
        String result = activity.getString(R.string.homey_auto_extended_stats, time("started"),
                started <= 0 ? "—" : elapsed(through - started),
                count("tasks"), logicalUploads, count("attempts"), percentage,
                millis(average("durationTotal", "durationCount")), millis(updates.number("durationMin")),
                millis(updates.number("durationMax")), elapsed(average("gapTotal", "gapCount")),
                elapsed(updates.number("gapMax")), count("retries"), count("duplicates"), count("expired"),
                count("partial"), count("uncertain"), count("throttled"), count("payloadBytes"), count("metricsSent"));
        StringBuilder allRoutes = new StringBuilder(result);
        for (Route route : Route.values()) {
            allRoutes.append('\n').append(activity.getString(R.string.homey_auto_route_counts,
                    activity.getString(HomeyConnectionModel.routeLabel(route)), updates.number(route, "success"),
                    updates.number(route, "failure")));
        }
        return allRoutes.toString();
    }

    /** Reads a counter as zero until the first recorded observation. */
    private long count(String key) {
        return Math.max(0, updates.number(key));
    }

    /** Returns an aggregate average or minus one until there is an observation. */
    private long average(String total, String count) {
        long divisor = count(count);
        return divisor == 0 ? -1 : count(total) / divisor;
    }

    /** Formats a duration in milliseconds or a placeholder for missing data. */
    private String millis(long value) {
        return value < 0 ? "—" : activity.getString(R.string.homey_auto_ms, value);
    }

    /** Formats an elapsed millisecond duration as a device-local stopwatch value. */
    private static String elapsed(long millis) {
        return millis < 0 ? "—" : DateUtils.formatElapsedTime(millis / 1000);
    }

    /** Shows the newest local or legacy measurement, or the simulation fixture. */
    private long latestPercentage() {
        if (updates.route() == Route.SIMULATION) return 78;
        if (!updates.collectionAllowed()) return -1;
        BatteryReading local = BatteryStatusUtil.readSaved(activity);
        long uploaded = updates.number("level");
        return uploaded < 0 || local.timestamp >= updates.number("measurement") ? local.level : uploaded;
    }

    /** Translates fixed scheduler state codes into user-facing explanations. */
    private String status() {
        switch (updates.status()) {
            case "RUNNING": return activity.getString(R.string.homey_auto_running);
            case "SCHEDULED": return activity.getString(R.string.homey_auto_scheduled);
            case "SNAPSHOT_UNSUPPORTED": return activity.getString(R.string.homey_snapshot_unsupported);
            case "BINDING_REQUIRED": return activity.getString(R.string.homey_pair_owner_repair);
            case "AUTH_PAUSED": return activity.getString(R.string.homey_auto_auth);
            case "COLLECTION_BLOCKED": return activity.getString(R.string.homey_auto_snapshot_collection);
            case "STORAGE_ERROR": return activity.getString(R.string.homey_storage_error);
            default: return activity.getString(R.string.homey_auto_off);
        }
    }

    /** Formats a stored epoch-millisecond timestamp in the current locale. */
    private String time(String name) {
        long value = updates.number(name);
        return value <= 0 ? "—" : DateFormat.getDateTimeInstance().format(new Date(value));
    }

    /** Adds a Material action to the automatic card. */
    private MaterialButton button(Runnable action) {
        MaterialButton button = new MaterialButton(activity);
        card.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    /** Displays a localized validation or storage message. */
    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
