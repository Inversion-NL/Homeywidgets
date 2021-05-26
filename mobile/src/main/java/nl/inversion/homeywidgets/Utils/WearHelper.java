package nl.inversion.homeywidgets.Utils;

import android.content.Context;
import android.widget.Toast;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.Random;

import nl.inversion.api.Constants;
import nl.inversion.homeywidgets.R;
import timber.log.Timber;

public class WearHelper {

    private final Context context;

    public WearHelper(Context context) {
        this.context = context;
    }

    public void sendWebhooksToWear(boolean background, String webHookEventsAsSerial) {

        Timber.d("Sending webhooks to wearable");

        PutDataMapRequest putDataMapReq =
                PutDataMapRequest.create(Constants.WEAR.PATH.WEBHOOK_EVENTS).setUrgent();
        // Add changing data so message will be send
        putDataMapReq.getDataMap().putInt(Constants.WEAR.DATA.ID, new Random().nextInt(1200));
        putDataMapReq.getDataMap().putLong(Constants.WEAR.DATA.TIME, System.currentTimeMillis());
        putDataMapReq.getDataMap().putString(Constants.WEAR.DATA.WEBHOOK_LIST, webHookEventsAsSerial);

        PutDataRequest request = putDataMapReq.asPutDataRequest().setUrgent();
        Task<DataItem> dataItemTask = Wearable.getDataClient(context).putDataItem(request);

        if (!background) {
            dataItemTask.addOnFailureListener(dataItem ->
                    Toast.makeText(
                            context,
                            context.getString(R.string.wear_send_failed),
                            Toast.LENGTH_LONG
                    ).show()
            );
        }

    }
}