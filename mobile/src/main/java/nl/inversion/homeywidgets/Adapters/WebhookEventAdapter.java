package nl.inversion.homeywidgets.Adapters;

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

import nl.inversion.homeywidgets.Containers.WebhookEvent;
import nl.inversion.homeywidgets.Interfaces.WebhookListClickListener;
import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

public class WebhookEventAdapter extends BaseAdapter {

    public List<WebhookEvent> data;
    private Context context;
    private WebhookListClickListener listener;

    private SharedPrefHelper mSharedPrefs;

    public WebhookEventAdapter(Context context, List<WebhookEvent> data, WebhookListClickListener l) {

        super();

        this.context = context;
        mSharedPrefs = new SharedPrefHelper(context);
        this.data = data;
        this.listener = l;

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
        holder.remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                //noinspection CatchMayIgnoreException
                try {
                    handleSendButtonClick(data.get(v.getId()));
                } catch (Exception e) {}
            }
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