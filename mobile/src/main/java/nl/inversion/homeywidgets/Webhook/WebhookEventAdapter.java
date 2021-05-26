package nl.inversion.homeywidgets.Webhook;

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
import nl.inversion.homeywidgets.Interfaces.WebhookListClickListener;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

public class WebhookEventAdapter extends BaseAdapter {

    public final List<WebhookEvent> data;
    private final Context context;
    private final WebhookListClickListener listener;

    private final SharedPrefHelper mSharedPrefs;

    public WebhookEventAdapter(
            Context context,
            List<WebhookEvent> data,
            WebhookListClickListener listener
    ) {

            super();
            this.context = context;
            mSharedPrefs = new SharedPrefHelper(context);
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

        //noinspection StatementWithEmptyBody
        if (mSharedPrefs.isDarkThemeEnabled()) {
            //TODO Create drawables for dark theme
            /*
            (convertView.findViewById(R.id.row_wrapper)).setBackground(ContextCompat.getDrawable(context, R.drawable.bordershadowdark));
            (convertView.findViewById(R.id.row_global_wrapper)).setBackgroundColor(ContextCompat.getColor(context, R.color.background_dark));

            if ((convertView.findViewById(R.id.remove_button)) != null)
                (convertView.findViewById(R.id.remove_button)).setBackground(ContextCompat.getDrawable(context, R.drawable.button_status_dark));
        */
        }

        holder.webhookEventName = convertView.findViewById(R.id.webhookEventName);
        holder.webhookEventDescription = convertView.findViewById(R.id.webhookEventDescription);
        holder.remove = convertView.findViewById(R.id.button_sendWebhook);

        holder.webhookEventName.setText(webhookEvent.getName());
        holder.webhookEventDescription.setText(webhookEvent.getDescription());

        holder.remove.setId(position);
        holder.remove.setOnClickListener(v -> {
            //noinspection CatchMayIgnoreException
            try {
                handleSendButtonClick(data.get(v.getId()));
            } catch (Exception e) {}
        });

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