package nl.inversion.homeytools.Events;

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

import nl.inversion.api.Containers.Event;
import nl.inversion.homeytools.Interfaces.WebhookListClickListener;
import nl.inversion.homeytools.R;

public class EventAdapter extends BaseAdapter {

    public final List<Event> data;
    private final Context context;
    private final WebhookListClickListener listener;


    public EventAdapter(
            Context context,
            List<Event> data,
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

        final Event event = data.get(position);
        holder = new ViewHolder();

        layoutResourceId = R.layout.row_event;
        LayoutInflater inflater = ((Activity) context).getLayoutInflater();
        convertView = inflater.inflate(layoutResourceId, parent, false);

        holder.eventName = convertView.findViewById(R.id.eventName);
        holder.eventDescription = convertView.findViewById(R.id.eventDescription);
        convertView.findViewById(R.id.eventUsage).setVisibility(GONE);
        holder.remove = convertView.findViewById(R.id.button_sendWebhook);

        holder.eventName.setText(event.getName());

        if (!event.getDescription().isEmpty()) {
            holder.eventDescription.setText(event.getDescription());
        } else {
            holder.eventDescription.setVisibility(GONE);
        }

        holder.remove.setOnClickListener(v -> handleSendButtonClick(event));

        convertView.setTag(holder);
        return convertView;
    }

    private void handleSendButtonClick(Event event) {
        if (listener != null)
            listener.onSendClick(event);
    }

    static class ViewHolder {
        TextView eventName;
        TextView eventDescription;
        Button remove;
    }
}