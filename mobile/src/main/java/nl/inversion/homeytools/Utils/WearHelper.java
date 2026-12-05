package nl.inversion.homeytools.Utils;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.wear.remote.interactions.RemoteActivityHelper;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.CapabilityInfo;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;

import com.google.common.util.concurrent.ListenableFuture;

import nl.inversion.api.Constants;
import nl.inversion.homeytools.R;
import timber.log.Timber;

public class WearHelper {

    private static final String WATCH_CAPABILITY = "homey_tools_watch";
    private static final String PREFS_WEAR = "wear_devices";
    private static final String PREF_SEEN_WATCHES = "seen_watches";

    private final Context context;

    public WearHelper(Context context) {
        this.context = context.getApplicationContext();
    }

    public void syncWebhookEvents(String serializedEvents) {
        PutDataMapRequest request = PutDataMapRequest.create(Constants.WEAR.PATH.WEBHOOK_EVENTS);
        request.getDataMap().putString(Constants.WEAR.DATA.WEBHOOK_LIST, serializedEvents);
        Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent())
                .addOnFailureListener(error -> Timber.w(error, "Could not publish webhook events to Wear OS"));
    }

    public Task<String> findWatchToRecommend(String currentOffer) {
        return getConnectedWatchStatus().onSuccessTask(status -> {
            Set<String> seen = getSeenWatches();
            boolean updated = false;
            String candidate = null;
            for (Map.Entry<Node, Boolean> watch : status.entrySet()) {
                String id = watch.getKey().getId();
                if (watch.getValue()) {
                    updated |= seen.add(id);
                } else if (id.equals(currentOffer) || (candidate == null && !seen.contains(id))) {
                    candidate = id;
                }
            }
            if (updated) saveSeenWatches(seen);
            return Tasks.forResult(candidate);
        });
    }

    public Task<List<Node>> findWatchesWithoutApp() {
        return getConnectedWatchStatus().onSuccessTask(status -> {
            List<Node> watchesWithoutApp = new ArrayList<>();
            for (Map.Entry<Node, Boolean> watch : status.entrySet()) {
                if (!watch.getValue()) watchesWithoutApp.add(watch.getKey());
            }
            return Tasks.forResult(watchesWithoutApp);
        });
    }

    private Task<Map<Node, Boolean>> getConnectedWatchStatus() {
        Task<List<Node>> connected = Wearable.getNodeClient(context).getConnectedNodes();
        Task<CapabilityInfo> installed = Wearable.getCapabilityClient(context)
                .getCapability(WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE);

        return Tasks.whenAll(connected, installed).onSuccessTask(ignored -> {
            Set<String> installedIds = new HashSet<>();
            for (Node node : installed.getResult().getNodes()) {
                installedIds.add(node.getId());
            }

            Map<Node, Boolean> status = new LinkedHashMap<>();
            for (Node node : connected.getResult()) {
                status.put(node, installedIds.contains(node.getId()));
            }
            return Tasks.forResult(status);
        });
    }

    public void addWatchAppListener(CapabilityClient.OnCapabilityChangedListener listener) {
        Wearable.getCapabilityClient(context).addListener(listener, WATCH_CAPABILITY)
                .addOnFailureListener(error -> Timber.d(error, "Could not observe the Wear app status"));
    }

    public void removeWatchAppListener(CapabilityClient.OnCapabilityChangedListener listener) {
        Wearable.getCapabilityClient(context).removeListener(listener, WATCH_CAPABILITY);
    }

    public boolean markWatchSeen(String id) {
        Set<String> seen = getSeenWatches();
        if (!seen.add(id)) return false;
        saveSeenWatches(seen);
        return true;
    }

    private Set<String> getSeenWatches() {
        return new HashSet<>(getPreferences().getStringSet(PREF_SEEN_WATCHES, Collections.emptySet()));
    }

    private void saveSeenWatches(Set<String> seen) {
        getPreferences().edit().putStringSet(PREF_SEEN_WATCHES, seen).apply();
    }

    private SharedPreferences getPreferences() {
        return context.getSharedPreferences(PREFS_WEAR, Context.MODE_PRIVATE);
    }

    public void openWatchPlayStore(String nodeId) {
        Intent store = new Intent(Intent.ACTION_VIEW,
                Uri.parse("market://details?id=" + context.getPackageName()))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        Executor executor = ContextCompat.getMainExecutor(context);
        ListenableFuture<Void> launch = new RemoteActivityHelper(context, executor).startRemoteActivity(store, nodeId);
        launch.addListener(() -> {
            try {
                launch.get();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException error) {
                Timber.w(error, "Could not open the Play Store on the watch");
                Toast.makeText(context, R.string.wear_store_open_failed, Toast.LENGTH_LONG).show();
            }
        }, executor);
    }
}
