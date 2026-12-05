package nl.inversion.homeytools.Purchase;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.anjlab.android.iab.v3.BillingProcessor;
import com.android.billingclient.api.ProductDetails;

import java.util.List;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.PurchaseUtil;

public class PurchaseItemAdapter extends BaseAdapter {

    private final BillingProcessor bp;
    public final List<ProductDetails> data;
    private final Context context;


    public PurchaseItemAdapter(Context context, BillingProcessor bp, List<ProductDetails> products) {
        super();
        this.context = context;
        this.bp = bp;
        this.data = products;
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

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {

        final ViewHolder holder = new ViewHolder();
        int layoutResourceId;

        final ProductDetails productDetails = data.get(position);

        layoutResourceId = R.layout.row_purchase_item;
        LayoutInflater inflater = ((Activity) context).getLayoutInflater();
        convertView = inflater.inflate(layoutResourceId, parent, false);

        holder.itemName = convertView.findViewById(R.id.purchaseItemName);
        holder.itemDescription = convertView.findViewById(R.id.purchaseItemDescription);
        holder.itemPriceLabel = convertView.findViewById(R.id.price_label);
        holder.itemPriceValue = convertView.findViewById(R.id.price_value);

        holder.itemName.setText(new PurchaseUtil(context).getTitleWithoutPackageName(productDetails.getName()));
        holder.itemDescription.setText(productDetails.getDescription());
        if (bp.isPurchased(productDetails.getProductId())) {
            holder.itemPriceLabel.setTextColor(Color.RED);
            holder.itemPriceLabel.setText(R.string.purchase_alReadyBought);
            holder.itemPriceValue.setText("");
        } else {
            holder.itemPriceLabel.setText(R.string.purchase_price_text);
            ProductDetails.OneTimePurchaseOfferDetails offer = productDetails.getOneTimePurchaseOfferDetails();
            holder.itemPriceValue.setText(offer == null ? "" : offer.getFormattedPrice());
        }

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