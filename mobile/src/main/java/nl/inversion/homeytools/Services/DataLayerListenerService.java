package nl.inversion.homeytools.Services;

import androidx.annotation.NonNull;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.WearableListenerService;
import java.nio.charset.StandardCharsets;
import nl.inversion.api.Constants;

/** Lets older watches finish loading while Event actions on Wear are paused. */
public class DataLayerListenerService extends WearableListenerService {
    @Override public Task<byte[]> onRequest(@NonNull String nodeId, @NonNull String path, @NonNull byte[] request) {
        return Constants.WEAR.PATH.EVENTS_REQUEST.equals(path)
                ? Tasks.forResult("[]".getBytes(StandardCharsets.UTF_8))
                : super.onRequest(nodeId, path, request);
    }
}
