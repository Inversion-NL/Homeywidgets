package nl.inversion.homeywidgets.Adapters;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeywidgets.R;

public class WidgetWebhookAdapter extends BaseAdapter {

    public final List<WebhookEvent> data;
    private final Context context;


    public WidgetWebhookAdapter(Context context, List<WebhookEvent> data) {

        super();

        this.context = context;
        this.data = data;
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

    @SuppressLint("ViewHolder") //NON-NLS
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        final ViewHolder holder;
        int layoutResourceId;

        final WebhookEvent webhookEvent = data.get(position);
        holder = new ViewHolder();

        layoutResourceId = R.layout.row_widget_webhook;
        LayoutInflater inflater = ((Activity) context).getLayoutInflater();
        convertView = inflater.inflate(layoutResourceId, parent, false);

        holder.webhookEventName = convertView.findViewById(R.id.webhookEventName);
        holder.webhookEventDescription = convertView.findViewById(R.id.webhookEventDescription);

        holder.webhookEventName.setText(webhookEvent.getName());
        holder.webhookEventDescription.setText(webhookEvent.getDescription());

        convertView.setTag(holder);
        return convertView;
    }

    static class ViewHolder {
        TextView webhookEventName;
        TextView webhookEventDescription;
    }
}