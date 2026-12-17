package nl.inversion.homeytools.Utils.UI;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Favorites.DashboardFavorite;

public final class FavoriteActionsDialog {
    private static final int MAX_FAVORITES = 10;

    private FavoriteActionsDialog() {}

    public static void show(AppCompatActivity activity, List<DashboardFavorite> actions,
            List<DashboardFavorite> favorites, Consumer<List<DashboardFavorite>> onSave) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(activity);
        Context context = dialog.getContext();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 24), 0, dp(context, 24), 0);
        TextView instructions = new TextView(context);
        instructions.setText(context.getString(R.string.favorite_editor_instructions, MAX_FAVORITES));
        content.addView(instructions);

        int maxHeight = activity.findViewById(android.R.id.content).getHeight() / 2;
        RecyclerView list = new RecyclerView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                if (maxHeight > 0) {
                    int available = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                            ? maxHeight : Math.min(maxHeight, MeasureSpec.getSize(heightSpec));
                    heightSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        content.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setVerticalScrollBarEnabled(true);
        FavoriteAdapter adapter = new FavoriteAdapter(actions, favorites);
        list.setAdapter(adapter);
        list.addItemDecoration(new RecyclerView.ItemDecoration() {
            private final Paint divider = new Paint();

            @Override
            public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                    @NonNull RecyclerView.State state) {
                divider.setColor(MaterialColors.getColor(parent,
                        com.google.android.material.R.attr.colorOutlineVariant));
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View row = parent.getChildAt(i);
                    int position = parent.getChildAdapterPosition(row);
                    if (adapter.isHeading(position)) {
                        float bottom = Math.round(row.getY()) + row.getHeight();
                        canvas.drawRect(row.getLeft(), bottom - dp(context, 3), row.getRight(),
                                bottom, divider);
                    } else if (adapter.hasDividerAbove(position)) {
                        float top = Math.round(row.getY());
                        canvas.drawRect(row.getLeft(), top, row.getRight(),
                                top + dp(context, 1), divider);
                    }
                }
            }
        });
        adapter.dragHelper.attachToRecyclerView(list);

        SpannableString title = new SpannableString(context.getText(R.string.favorite_editor_title));
        title.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.colorPrimary)),
                0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        dialog.setTitle(title)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.favorite_editor_save, (d, which) ->
                        onSave.accept(adapter.orderedFavorites()))
                .show();
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class FavoriteAdapter extends RecyclerView.Adapter<Row> {
        private final List<DashboardFavorite> selected = new ArrayList<>();
        private final List<DashboardFavorite> available;
        private final java.util.Set<String> eligible = new java.util.HashSet<>();

        private final ItemTouchHelper dragHelper = new ItemTouchHelper(
                new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
                    @Override
                    public boolean isLongPressDragEnabled() {
                        return false;
                    }

                    @Override
                    public int getDragDirs(@NonNull RecyclerView recyclerView,
                            @NonNull RecyclerView.ViewHolder holder) {
                        return isSelected(holder.getBindingAdapterPosition())
                                ? super.getDragDirs(recyclerView, holder) : 0;
                    }

                    @Override
                    public boolean canDropOver(@NonNull RecyclerView recyclerView,
                            @NonNull RecyclerView.ViewHolder current,
                            @NonNull RecyclerView.ViewHolder target) {
                        return isSelected(target.getBindingAdapterPosition());
                    }

                    @Override
                    public boolean onMove(@NonNull RecyclerView recyclerView,
                            @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
                        return move(from.getBindingAdapterPosition(), to.getBindingAdapterPosition());
                    }

                    @Override
                    public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {}
                });

        FavoriteAdapter(List<DashboardFavorite> actions, List<DashboardFavorite> favorites) {
            Map<String, DashboardFavorite> remaining = new LinkedHashMap<>();
            for (DashboardFavorite action : actions) {
                remaining.putIfAbsent(key(action), action);
                eligible.add(key(action));
            }
            java.util.Set<String> selectedKeys = new java.util.HashSet<>();
            for (DashboardFavorite favorite : favorites) {
                if (favorite.getEventId() == null
                        && !DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())) continue;
                if (!selectedKeys.add(key(favorite)) || selected.size() >= MAX_FAVORITES) continue;
                DashboardFavorite action = remaining.remove(key(favorite));
                if (action != null) selected.add(action);
                else if (DashboardFavorite.TYPE_REST_EVENT.equals(favorite.getType())) selected.add(favorite);
            }
            available = new ArrayList<>(remaining.values());
        }

        private String key(DashboardFavorite favorite) {
            return favorite.getType() + ":" + favorite.getScope() + ":" + favorite.getEventId();
        }

        private boolean isSelected(int position) {
            return position > 0 && position <= selected.size();
        }

        private boolean isHeading(int position) {
            return position == 0 || position == selected.size() + 1;
        }

        private boolean hasDividerAbove(int position) {
            return (position > 1 && isSelected(position)) || position > selected.size() + 2;
        }

        private boolean move(int from, int to) {
            if (!isSelected(from) || !isSelected(to) || from == to) return false;
            selected.add(to - 1, selected.remove(from - 1));
            notifyItemMoved(from, to);
            return true;
        }

        List<DashboardFavorite> orderedFavorites() {
            List<DashboardFavorite> result = new ArrayList<>();
            for (DashboardFavorite favorite : selected) {
                result.add(new DashboardFavorite(favorite.getScope(), result.size() + 1,
                        favorite.getType(), favorite.getText(), favorite.getEventId()));
            }
            return result;
        }

        @Override
        public int getItemCount() {
            return selected.size() + available.size() + 2;
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Row row = new Row(parent.getContext());
            row.toggle.setOnClickListener(view -> {
                int position = row.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                if (isSelected(position)) {
                    DashboardFavorite removed = selected.remove(position - 1);
                    if (eligible.contains(key(removed))) available.add(removed);
                } else if (selected.size() < MAX_FAVORITES && position > selected.size() + 1) {
                    selected.add(available.remove(position - selected.size() - 2));
                }
                notifyDataSetChanged();
            });
            row.handle.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                        && isSelected(row.getBindingAdapterPosition())) {
                    dragHelper.startDrag(row);
                }
                return false;
            });
            return row;
        }

        @Override
        public void onBindViewHolder(@NonNull Row row, int position) {
            int availableHeading = selected.size() + 1;
            boolean heading = isHeading(position);
            row.heading.setVisibility(heading ? View.VISIBLE : View.GONE);
            row.action.setVisibility(heading ? View.GONE : View.VISIBLE);
            if (heading) {
                row.heading.setText(position == 0
                        ? R.string.favorite_editor_selected : R.string.favorite_editor_available);
                return;
            }

            boolean isFavorite = isSelected(position);
            DashboardFavorite favorite = isFavorite ? selected.get(position - 1)
                    : available.get(position - availableHeading - 1);
            Context context = row.itemView.getContext();
            CharSequence label = DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())
                    ? context.getText(R.string.mainActivity_refresh_now)
                    : !eligible.contains(key(favorite))
                    ? context.getText(R.string.events_no_longer_assigned) : favorite.getText();
            row.label.setText(label);
            row.toggle.setText(isFavorite ? "−" : "+");
            row.toggle.setEnabled(isFavorite || selected.size() < MAX_FAVORITES);
            row.toggle.setContentDescription(context.getString(isFavorite
                    ? R.string.favorite_editor_remove : R.string.favorite_editor_add, label));
            row.handle.setVisibility(isFavorite ? View.VISIBLE : View.INVISIBLE);
            row.handle.setContentDescription(context.getString(R.string.favorite_editor_reorder, label));
            ViewCompat.replaceAccessibilityAction(row.handle, AccessibilityActionCompat.ACTION_SCROLL_UP,
                    context.getString(R.string.favorite_editor_up), (view, args) -> moveBy(row, -1));
            ViewCompat.replaceAccessibilityAction(row.handle, AccessibilityActionCompat.ACTION_SCROLL_DOWN,
                    context.getString(R.string.favorite_editor_down), (view, args) -> moveBy(row, 1));
        }

        private boolean moveBy(Row row, int offset) {
            int position = row.getBindingAdapterPosition();
            return move(position, position + offset);
        }
    }

    private static final class Row extends RecyclerView.ViewHolder {
        final TextView heading;
        final LinearLayout action;
        final MaterialButton toggle;
        final TextView label;
        final TextView handle;

        Row(Context context) {
            super(new LinearLayout(context));
            LinearLayout container = (LinearLayout) itemView;
            container.setOrientation(LinearLayout.VERTICAL);
            container.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            heading = new TextView(context);
            heading.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
            heading.setTextColor(ContextCompat.getColor(context, R.color.colorPrimary));
            heading.setPadding(0, dp(context, 12), 0, dp(context, 4));
            ViewCompat.setAccessibilityHeading(heading, true);
            container.addView(heading);

            action = new LinearLayout(context);
            action.setGravity(Gravity.CENTER_VERTICAL);
            container.addView(action);
            int touchSize = dp(context, 48);
            toggle = (MaterialButton) LayoutInflater.from(context)
                    .inflate(R.layout.favorite_editor_toggle, action, false);
            action.addView(toggle);

            label = new TextView(context);
            label.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            textParams.setMarginStart(dp(context, 8));
            action.addView(label, textParams);

            handle = new TextView(context);
            handle.setText("☰");
            handle.setTextSize(20);
            handle.setGravity(Gravity.CENTER);
            handle.setFocusable(true);
            action.addView(handle, new LinearLayout.LayoutParams(touchSize, touchSize));
        }
    }
}
