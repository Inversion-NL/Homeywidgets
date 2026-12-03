package nl.inversion.homeywidgets.Webhook;

import static android.view.View.GONE;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Interfaces.WebhookListClickListener;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.GeoUtil;
import nl.inversion.homeywidgets.containers.LocationInfo;

public class WebhookEventAdapter extends BaseAdapter {

    public final List<WebhookEvent> data;
    private final Context context;
    private final WebhookListClickListener listener;

    private final GeoUtil geoUtil;
    private final Map<String, List<String>> geofenceNamesByWebhookId = new HashMap<>();

    public WebhookEventAdapter(
            Context context,
            List<WebhookEvent> data,
            WebhookListClickListener listener
    ) {

            super();
            this.context = context;
            geoUtil = new GeoUtil(context);
            this.data = data;
            refreshGeofenceUsage();
            this.listener = listener;

    }

    @Override
    public int getCount() {
        if (data == null) return 0;
        return data.size();
    }

    @Override
    public Object getItem(int position) {
        return data.get(position);
    }

    @Override
    public long getItemId(int position) {
        return 0;
    }

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("ViewHolder")
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        final ViewHolder holder;
        int layoutResourceId;

        final WebhookEvent webhookEvent = data.get(position);
        holder = new ViewHolder();

        layoutResourceId = R.layout.row_webhook_event;
        LayoutInflater inflater = ((Activity) context).getLayoutInflater();
        convertView = inflater.inflate(layoutResourceId, parent, false);

        holder.webhookEventName = convertView.findViewById(R.id.webhookEventName);
        holder.webhookEventDescription = convertView.findViewById(R.id.webhookEventDescription);
        holder.webhookEventUsage = convertView.findViewById(R.id.webhookEventUsage);
        holder.remove = convertView.findViewById(R.id.button_sendWebhook);

        holder.webhookEventName.setText(webhookEvent.getName());

        if (!webhookEvent.getDescription().isEmpty()) {
            holder.webhookEventDescription.setText(webhookEvent.getDescription());
        } else {
            holder.webhookEventDescription.setVisibility(GONE);
        }

        List<String> geofenceNames = geofenceNamesByWebhookId.get(webhookEvent.getId());
        if (geofenceNames == null || geofenceNames.isEmpty()) {
            holder.webhookEventUsage.setVisibility(GONE);
        } else {
            holder.webhookEventUsage.setVisibility(View.VISIBLE);
            if (geofenceNames.size() == 1) {
                holder.webhookEventUsage.setText(context.getString(
                        R.string.mainActivity_webhookUsedBy_one, geofenceNames.get(0)));
            } else {
                holder.webhookEventUsage.setText(context.getString(
                        R.string.mainActivity_webhookUsedBy_multiple, geofenceNames.size()));
            }
        }

        holder.remove.setOnClickListener(v -> handleSendButtonClick(webhookEvent));

        convertView.setTag(holder);
        return convertView;
    }

    public void refreshGeofenceUsage() {
        geofenceNamesByWebhookId.clear();

        for (LocationInfo location : geoUtil.getLocations()) {
            Set<String> selectedWebhookIds = new HashSet<>();
            selectedWebhookIds.addAll(location.getWebhookEventEnterIds());
            selectedWebhookIds.addAll(location.getWebhookEventExitIds());

            for (String webhookId : selectedWebhookIds) {
                List<String> names = geofenceNamesByWebhookId.get(webhookId);
                if (names == null) {
                    names = new ArrayList<>();
                    geofenceNamesByWebhookId.put(webhookId, names);
                }
                names.add(location.getName());
            }
        }
    }

    private void handleSendButtonClick(WebhookEvent webhookEvent) {
        if (listener != null)
            listener.onSendClick(webhookEvent);
    }

    static class ViewHolder {
        TextView webhookEventName;
        TextView webhookEventDescription;
        TextView webhookEventUsage;
        Button remove;
    }
}