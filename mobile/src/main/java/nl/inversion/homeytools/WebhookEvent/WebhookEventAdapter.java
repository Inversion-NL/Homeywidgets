package nl.inversion.homeytools.WebhookEvent;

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

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.Interfaces.WebhookListClickListener;
import nl.inversion.homeytools.R;

public class WebhookEventAdapter extends BaseAdapter {

    public final List<WebhookEvent> data;
    private final Context context;
    private final WebhookListClickListener listener;


    public WebhookEventAdapter(
            Context context,
            List<WebhookEvent> data,
            WebhookListClickListener listener
    ) {

            super();
            this.context = context;
            this.data = data;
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
        convertView.findViewById(R.id.webhookEventUsage).setVisibility(GONE);
        holder.remove = convertView.findViewById(R.id.button_sendWebhook);

        holder.webhookEventName.setText(webhookEvent.getName());

        if (!webhookEvent.getDescription().isEmpty()) {
            holder.webhookEventDescription.setText(webhookEvent.getDescription());
        } else {
            holder.webhookEventDescription.setVisibility(GONE);
        }

        holder.remove.setOnClickListener(v -> handleSendButtonClick(webhookEvent));

        convertView.setTag(holder);
        return convertView;
    }

    private void handleSendButtonClick(WebhookEvent webhookEvent) {
        if (listener != null)
            listener.onSendClick(webhookEvent);
    }

    static class ViewHolder {
        TextView webhookEventName;
        TextView webhookEventDescription;
        Button remove;
    }
}