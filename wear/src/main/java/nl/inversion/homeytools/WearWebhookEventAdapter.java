package nl.inversion.homeytools;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;

import java.util.List;

import nl.inversion.api.Containers.WebhookEvent;

public class WearWebhookEventAdapter extends RecyclerView.Adapter<ViewHolder> {

    private static final int TYPE_LOGO = 0;
    private static final int TYPE_WEBHOOK = 1;

    private final Context mContext;
    private final LayoutInflater mInflater;
    private final List<WebhookEvent> mItems;
    private final AdapterCallback callback;

    public interface AdapterCallback{
        void onItemClicked(WebhookEvent webhookEvent);
    }

    public WearWebhookEventAdapter(Context context, List<WebhookEvent> items, AdapterCallback callback) {
        this.mContext = context;
        this.mItems = items;
        this.callback = callback;
        mInflater = LayoutInflater.from(context);
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? TYPE_LOGO : TYPE_WEBHOOK;
    }

    @Override
    @NonNull
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_LOGO) {
            return new ViewHolder(mInflater.inflate(R.layout.webhook_list_logo, parent, false)) {};
        }
        return new Holder(mInflater.inflate(R.layout.app_item_layout, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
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

    @Override
    public int getItemCount() {
        return mItems.size() + 1;
    }

    static class Holder extends ViewHolder {
        final TextView mTextView;
        final View sendButton;

        public Holder(final View itemView) {
            super(itemView);
            mTextView = itemView.findViewById(R.id.icon_text_view);
            sendButton = itemView.findViewById(R.id.button_send_webhook);
        }

        /** Bind appItem info to main screen (displays the item). */
        public void bind(WebhookEvent item) {
            mTextView.setText(item.getName());
        }
    }
}
