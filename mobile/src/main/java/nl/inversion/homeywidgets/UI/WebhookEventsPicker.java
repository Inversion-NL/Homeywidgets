package nl.inversion.homeywidgets.UI;

import android.content.Context;

import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;

public class WebhookEventsPicker {

    private final List<WebhookEvent> webhookEvents;
    private DismissListener dismissListener;
    private final AlertDialog.Builder builder;

    public WebhookEventsPicker(
            final Context context,
            final List<WebhookEvent> webhookEvents,
            List<String> selectedWebhookIds,
            @StringRes int titleResource
    ) {
        this.webhookEvents = webhookEvents;

        String[] webhookNames = new String[webhookEvents.size()];
        List<String> selectedIds = selectedWebhookIds == null
                ? new ArrayList<>()
                : new ArrayList<>(selectedWebhookIds);
        boolean[] checkedItems = getSelectedWebhooks(selectedWebhookIds);

        for (int i = 0; i < webhookEvents.size(); i++) {
            webhookNames[i] = webhookEvents.get(i).getName();
        }

        builder = new AlertDialog.Builder(context);
        builder.setTitle(titleResource);
        builder.setMultiChoiceItems(webhookNames, checkedItems, (dialog, which, isChecked) -> {
            String webhookId = webhookEvents.get(which).getId();
            if (isChecked) {
                if (!selectedIds.contains(webhookId)) selectedIds.add(webhookId);
            } else {
                selectedIds.remove(webhookId);
            }
        });
        builder.setPositiveButton(android.R.string.ok, (dialog, which) -> {
            // The final selection is delivered by the dismiss listener.
        });
        builder.setOnDismissListener(dialog -> {
            if (dismissListener != null) dismissListener.onDismiss(new ArrayList<>(selectedIds));
        });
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