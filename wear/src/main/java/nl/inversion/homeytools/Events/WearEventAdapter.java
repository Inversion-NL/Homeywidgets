package nl.inversion.homeytools.Events;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;

import nl.inversion.homeytools.R;

/** Static status and settings rows. Never expose cached legacy actions to the watch UI. */
public final class WearEventAdapter extends RecyclerView.Adapter<ViewHolder> {
    private final Runnable openSettings;

    /** Keeps watch settings accessible independently of phone connectivity. */
    public WearEventAdapter(Runnable openSettings) {
        this.openSettings = openSettings;
    }

    @Override public int getItemCount() { return 2; }

    @Override public int getItemViewType(int position) { return position; }

    @NonNull
    @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View row = inflater.inflate(type == 0 ? R.layout.webhook_list_status : R.layout.webhook_list_settings,
                parent, false);
        if (type == 0) {
            row.findViewById(R.id.webhook_sync_progress).setVisibility(View.GONE);
            row.findViewById(R.id.tv_noWebhooksCreated).setVisibility(View.VISIBLE);
        } else {
            row.findViewById(R.id.wear_open_settings).setOnClickListener(view -> openSettings.run());
        }
        return new ViewHolder(row) {};
    }

    @Override public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        // Both rows are static and have distinct view types.
    }
}
