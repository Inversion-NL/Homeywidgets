package nl.inversion.homeywidgets;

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

public class WearWebhookEventAdapter extends RecyclerView.Adapter<WearWebhookEventAdapter.Holder> {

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
    @NonNull
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        /* Add check for viewType here if used.
        See LongListRecyclerViewAdapter for an example. */

        return new Holder(mInflater.inflate(R.layout.app_item_layout, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        if (mItems.isEmpty()) {
            return;
        }
        final WebhookEvent webhookEvent = mItems.get(position);
        holder.bind(webhookEvent);
        holder.itemView.setOnClickListener(view -> {
            callback.onItemClicked(webhookEvent);
            Toast.makeText(mContext, webhookEvent.getName(), Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    static class Holder extends ViewHolder {
        final TextView mTextView;

        public Holder(final View itemView) {
            super(itemView);
            mTextView = itemView.findViewById(R.id.icon_text_view);
        }

        /** Bind appItem info to main screen (displays the item). */
        public void bind(WebhookEvent item) {
            mTextView.setText(item.getName());
        }
    }
}
