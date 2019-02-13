package nl.inversion.homeywidgets.Adapters;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.anjlab.android.iab.v3.SkuDetails;

import java.util.List;

import nl.inversion.homeywidgets.R;
import nl.inversion.homeywidgets.Utils.PurchaseUtil;
import nl.inversion.homeywidgets.Utils.SharedPrefHelper;

public class PurchaseItemAdapter extends BaseAdapter {

    public List<SkuDetails> data;
    private Context context;

    private SharedPrefHelper mSharedPrefs;

    public PurchaseItemAdapter(Context context, List<SkuDetails> data) {

        super();

        this.context = context;
        mSharedPrefs = new SharedPrefHelper(context);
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

    @SuppressLint("ViewHolder")
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        final ViewHolder holder;
        int layoutResourceId;

        final SkuDetails skuDetails = data.get(position);
        holder = new ViewHolder();

        layoutResourceId = R.layout.row_purchase_item;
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

        holder.itemName = convertView.findViewById(R.id.purchaseItemName);
        holder.itemDescription = convertView.findViewById(R.id.purchaseItemDescription);
        holder.itemPriceLabel = convertView.findViewById(R.id.price_label);
        holder.itemPriceValue = convertView.findViewById(R.id.price_value);

        holder.itemName.setText(PurchaseUtil.GetTitleWithoutPackageName(skuDetails));
        holder.itemDescription.setText(skuDetails.description);
        holder.itemPriceLabel.setText(R.string.purchase_price_text);
        holder.itemPriceValue.setText(skuDetails.priceText);

        convertView.setTag(holder);
        return convertView;
    }

    static class ViewHolder {
        TextView itemName;
        TextView itemDescription;
        TextView itemPriceLabel;
        TextView itemPriceValue;
    }
}