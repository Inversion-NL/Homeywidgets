package nl.inversion.homeytools.WebhookEvents;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;

import java.util.Collections;
import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;
import nl.inversion.homeytools.R;

/** Displays webhook actions and a settings button at the end of the list. */
public class WearWebhookEventAdapter extends RecyclerView.Adapter<ViewHolder> {

    private static final int TYPE_LOGO = 0;
    private static final int TYPE_WEBHOOK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_STATUS = 3;

    private final Context mContext;
    private final LayoutInflater mInflater;
    private List<WebhookEvent> mItems = Collections.emptyList();
    private boolean loading;
    private final Runnable openSettings;
    private final AdapterCallback callback;

    /** Receives the event chosen through a row's send button. */
    public interface AdapterCallback{
        /**
         * Handles selection of a webhook action.
         * @param webhookEvent event associated with the selected row
         */
        void onItemClicked(WebhookEvent webhookEvent);
    }

    /**
     * Creates an adapter for the supplied webhook list.
     * @param context context for inflating and labeling rows
     * @param callback recipient of send-button selections
     * @param openSettings action invoked by the last row
     */
    public WearWebhookEventAdapter(Context context, AdapterCallback callback, Runnable openSettings) {
        this.mContext = context;
        this.openSettings = openSettings;
        this.callback = callback;
        mInflater = LayoutInflater.from(context);
    }

    /** Updates the rows and the status shown while the webhook list is empty. */
    public void setItems(List<WebhookEvent> items, boolean loading) {
        this.mItems = items;
        this.loading = loading;
        notifyDataSetChanged();
    }

    /**
     * Chooses the row layout for the given position.
     * @param position adapter position including the logo
     * @return the corresponding row type
     */
    @Override
    public int getItemViewType(int position) {
        if (position == 0) return mItems.isEmpty() ? TYPE_STATUS : TYPE_LOGO;
        return position == getItemCount() - 1 ? TYPE_SETTINGS : TYPE_WEBHOOK;
    }

    /**
     * Inflates a row for the requested view type.
     * @param parent container that will host the row
     * @param viewType type returned by {@link #getItemViewType(int)}
     * @return a holder for the inflated row
     */
    @Override
    @NonNull
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_LOGO) {
            return new ViewHolder(mInflater.inflate(R.layout.webhook_list_logo, parent, false)) {};
        }
        if (viewType == TYPE_SETTINGS) {
            View row = mInflater.inflate(R.layout.webhook_list_settings, parent, false);
            row.findViewById(R.id.wear_open_settings).setOnClickListener(view -> openSettings.run());
            return new ViewHolder(row) {};
        }
        if (viewType == TYPE_STATUS) {
            return new ViewHolder(mInflater.inflate(R.layout.webhook_list_status, parent, false)) {};
        }
        return new Holder(mInflater.inflate(R.layout.app_item_layout, parent, false));
    }

    /**
     * Binds a webhook label, accessible button description, and send action to a reusable row.
     * @param viewHolder holder for the current row
     * @param position adapter position including the logo
     */
    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
        if (getItemViewType(position) == TYPE_STATUS) {
            viewHolder.itemView.findViewById(R.id.webhook_sync_progress)
                    .setVisibility(loading ? View.VISIBLE : View.GONE);
            viewHolder.itemView.findViewById(R.id.tv_noWebhooksCreated)
                    .setVisibility(loading ? View.GONE : View.VISIBLE);
            return;
        }
        if (!(viewHolder instanceof Holder)) return;

        Holder holder = (Holder) viewHolder;
        final WebhookEvent webhookEvent = mItems.get(position - 1);
        holder.bind(webhookEvent);
        holder.sendButton.setContentDescription(mContext.getString(R.string.wear_send_webhook_named,
                webhookEvent.getName()));
        holder.sendButton.setOnClickListener(view -> {
            callback.onItemClicked(webhookEvent);
            Toast.makeText(mContext, webhookEvent.getName(), Toast.LENGTH_SHORT).show();
        });
    }

    /**
     * Returns the number of webhook rows plus the header and settings rows.
     * @return total row count
     */
    @Override
    public int getItemCount() {
        return mItems.size() + 2;
    }

    /** Holds the label and send control for a webhook row. */
    static class Holder extends ViewHolder {
        final TextView mTextView;
        final View sendButton;

        /**
         * Finds the controls within an inflated webhook row.
         * @param itemView root view of the row
         */
        public Holder(final View itemView) {
            super(itemView);
            mTextView = itemView.findViewById(R.id.icon_text_view);
            sendButton = itemView.findViewById(R.id.button_send_webhook);
        }

        /**
         * Shows the event name in the row label.
         * @param item webhook event displayed by the row
         */
        public void bind(WebhookEvent item) {
            mTextView.setText(item.getName());
        }
    }
}
