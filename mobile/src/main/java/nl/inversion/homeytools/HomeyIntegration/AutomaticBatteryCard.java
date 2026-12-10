package nl.inversion.homeytools.HomeyIntegration;

import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.text.DateFormat;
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

    private final HomeyPoCTestActivity activity;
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

    AutomaticBatteryCard(HomeyPoCTestActivity activity, LinearLayout card, Predicate<Route> allowsRoute) {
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
        run = button(updates::runNow);
        run.setText(R.string.homey_auto_now);
        button(() -> writeState(updates::resetStatistics)).setText(R.string.homey_auto_reset);
    }

    void start() {
        updates.ensureScheduled();
        refresh();
    }

    void stop() {
        card.removeCallbacks(refresh);
    }

    private void refresh() {
        render();
        card.postDelayed(refresh, 1000);
    }

    private void confirmEnable() {
        Route selected = updates.route();
        long confirmedRevision = updates.bindingRevision();
        if (!updates.collectionAllowed()) {
            toast(R.string.homey_auto_collection);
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
                .setMessage(activity.getString(R.string.homey_auto_consent,
                        activity.getString(HomeyPoCModel.routeLabel(selected))))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.homey_auto_enable, (dialog, which) ->
                        writeState(() -> updates.enableFor(selected, confirmedRevision)))
                .show();
    }

    private void disable() {
        updates.suppressSending();
        writeState(() -> updates.setEnabled(false));
    }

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

    private void chooseRoute() {
        Route[] routes = Route.values();
        String[] labels = new String[routes.length];
        for (int i = 0; i < routes.length; i++) labels[i] = activity.getString(HomeyPoCModel.routeLabel(routes[i]));
        new MaterialAlertDialogBuilder(activity).setTitle(R.string.homey_auto_route_title)
                .setSingleChoiceItems(labels, updates.route().ordinal(), (dialog, which) -> {
                    writeState(() -> updates.configure(routes[which], updates.interval()));
                    dialog.dismiss();
                    render();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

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

    private void render() {
        boolean on = updates.enabled();
        rendering = true;
        enabled.setChecked(on);
        rendering = false;
        enabled.setEnabled(!saving);
        route.setEnabled(!saving && !on);
        interval.setEnabled(!saving && !on);
        route.setText(activity.getString(R.string.homey_auto_route,
                activity.getString(HomeyPoCModel.routeLabel(updates.route()))));
        interval.setText(activity.getString(R.string.homey_auto_interval, updates.interval()));
        run.setEnabled(!saving && on && !updates.authPaused() && updates.collectionAllowed()
                && !"RUNNING".equals(updates.status()));

        long level = latestPercentage();
        long duration = updates.number("duration");
        stats.setText(activity.getString(R.string.homey_auto_stats,
                level < 0 ? "—" : level + "%", status(),
                time("measurement"), time("lastSuccess"),
                duration < 0 ? "—" : activity.getString(R.string.homey_auto_ms, duration),
                updates.number("success"), updates.number("failure"), updates.pending(), updates.outcome()));
    }

    private long latestPercentage() {
        if (updates.route() == Route.SIMULATION) return 78;
        if (!updates.collectionAllowed()) return -1;
        BatteryReading local = BatteryStatusUtil.readSaved(activity);
        return local.timestamp >= updates.number("measurement") ? local.level : updates.number("level");
    }

    private String status() {
        switch (updates.status()) {
            case "RUNNING": return activity.getString(R.string.homey_auto_running);
            case "SCHEDULED": return activity.getString(R.string.homey_auto_scheduled);
            case "AUTH_PAUSED": return activity.getString(R.string.homey_auto_auth);
            case "COLLECTION_BLOCKED": return activity.getString(R.string.homey_auto_collection);
            case "STORAGE_ERROR": return activity.getString(R.string.homey_storage_error);
            default: return activity.getString(R.string.homey_auto_off);
        }
    }

    private String time(String name) {
        long value = updates.number(name);
        return value <= 0 ? "—" : DateFormat.getDateTimeInstance().format(new Date(value));
    }

    private MaterialButton button(Runnable action) {
        MaterialButton button = new MaterialButton(activity);
        card.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
