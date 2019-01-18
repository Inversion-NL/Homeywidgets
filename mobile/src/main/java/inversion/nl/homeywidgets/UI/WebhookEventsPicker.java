package inversion.nl.homeywidgets.UI;

import android.content.Context;
import android.content.DialogInterface;
import android.support.v7.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import inversion.nl.homeywidgets.Containers.WebhookEvent;
import inversion.nl.homeywidgets.R;

public class WebhookEventsPicker {

    private final List<WebhookEvent> webhookEvents;
    private DismissListener dismissListener;
    private AlertDialog.Builder builder;

    public WebhookEventsPicker(final Context context, final List<WebhookEvent> webhookEvents, List<String> selectedWebhooksIds) {

        this.webhookEvents = webhookEvents;

        final String[] webhookNames = new String[webhookEvents.size()];
        final List<String> selectedWebhookNames= new ArrayList<>();

        // Create a list of which checkbox should be checked in the list
        boolean[] checkedItems = getSelectedWebhooks(selectedWebhooksIds);

        for (int i = 0; i < webhookEvents.size(); i++) {
            // Create a list of webhook names
            webhookNames[i] = webhookEvents.get(i).getName();

            // Also create a list of ID's which were selected
            if (checkedItems != null) {
                if (checkedItems[i]) selectedWebhookNames.add(webhookEvents.get(i).getName());
            } // checkedItems should be null when there are no checked items
        }

        builder = new AlertDialog.Builder(context);
        builder.setTitle(R.string.geofenceEditer_webhookEventPicker_title);
        builder.setMultiChoiceItems(webhookNames, checkedItems, new DialogInterface.OnMultiChoiceClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                if (isChecked) selectedWebhookNames.add(webhookNames[which]);
                else selectedWebhookNames.remove(webhookNames[which]);
            }
        });
        builder.setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                // This is handled by the dismiss listener
            }
        });
        builder.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                if (dismissListener != null) {
                    List<String> ids = getIdsFromNames(selectedWebhookNames);
                    dismissListener.onDismiss(ids);
                }
            }
        });
    }

    private List<String> getIdsFromNames(List<String> selectedWebhookNames){
        List<String> selectedWebhookIds = new ArrayList<>();

        for (WebhookEvent w : webhookEvents) {
            String id = w.getId();
            if (selectedWebhookNames.contains(w.getName())) selectedWebhookIds.add(w.getId());
        }

        return selectedWebhookIds;
    }

    private boolean[] getSelectedWebhooks(List<String> selectedWebhooksIds) {
        if (selectedWebhooksIds == null) return null;
        boolean[] checkedItems = new boolean[webhookEvents.size()];
        for (int i = 0; i < webhookEvents.size(); i++) {
            checkedItems[i] = selectedWebhooksIds.contains(webhookEvents.get(i).getId());
        }
        return checkedItems;
    }

    public void show() {
        builder.show();
    }

    public void setOnDismissListener(DismissListener dismissListener) {
        this.dismissListener = dismissListener;
    }

    public interface DismissListener {
        void onDismiss(List<String> selectedWebhookEventIds);
    }
}