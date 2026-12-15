package nl.inversion.homeytools.Widgets;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

import nl.inversion.api.Containers.Event;
import nl.inversion.homeytools.R;

public class WidgetWebhookAdapter extends BaseAdapter {
    private final Context context;
    private final List<Event> events;
    private final Consumer<Event> onSelect;

    public WidgetWebhookAdapter(Context context, List<Event> events,
            Consumer<Event> onSelect) {
        this.context = context;
        this.events = events;
        this.onSelect = onSelect;
    }

    @Override
    public int getCount() {
        return events.size();
    }

    @Override
    public Event getItem(int position) {
        return events.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView == null
                ? LayoutInflater.from(context).inflate(R.layout.row_widget_webhook, parent, false)
                : convertView;
        Event event = getItem(position);
        ((TextView) view.findViewById(R.id.eventName)).setText(event.getName());

        CharSequence subtitle = event.getDescription();
        TextView description = view.findViewById(R.id.eventDescription);
        description.setText(subtitle);
        description.setVisibility(TextUtils.isEmpty(subtitle) ? View.GONE : View.VISIBLE);

        View button = view.findViewById(R.id.widget_selector_use);
        button.setContentDescription(context.getString(
                R.string.configureWidgetActivity_use_named, event.getName()));
        button.setOnClickListener(v -> onSelect.accept(event));
        return view;
    }
}
