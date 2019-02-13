package nl.inversion.homeywidgets.Utils;

import android.content.Context;

import com.anjlab.android.iab.v3.SkuDetails;

import java.util.ArrayList;

import nl.inversion.homeywidgets.R;

public class PurchaseUtil {

    private static final String PRODUCT_ID_FULL = "full";
    @SuppressWarnings("HardCodedStringLiteral")
    private static final String PRODUCT_ID_PRO = "pro";
    @SuppressWarnings("HardCodedStringLiteral")
    private static final String PRODUCT_ID_PLUS = "plus";
    @SuppressWarnings("HardCodedStringLiteral")
    private static final String PRODUCT_ID_AD_FREE = "ad_free";

    public static ArrayList<String> GetProductList(){
        ArrayList<String> productList = new ArrayList<>();

        productList.add(PRODUCT_ID_AD_FREE);
        productList.add(PRODUCT_ID_PLUS);
        productList.add(PRODUCT_ID_PRO);
        productList.add(PRODUCT_ID_FULL);

        return productList;
    }

    public static String GetPurchasedMessage(Context context, String productId) {
        String product = "";
        switch (productId) {

            case PurchaseUtil.PRODUCT_ID_AD_FREE:
                //noinspection HardCodedStringLiteral
                product = "Ad Free";
                break;

            case PurchaseUtil.PRODUCT_ID_FULL:
                //noinspection HardCodedStringLiteral
                product = "Full";
                break;

            case PurchaseUtil.PRODUCT_ID_PLUS:
                //noinspection HardCodedStringLiteral
                product = "Plus";
                break;

            case PurchaseUtil.PRODUCT_ID_PRO:
                //noinspection HardCodedStringLiteral
                product = "Pro";
                break;
        }
        return String.format(context.getString(R.string.purchase_message_thankYouForBuying), product);
    }

    public static String GetTitleWithoutPackageName(SkuDetails sku) {
        String[] titles = sku.title.trim().split(" \\(");
        return titles[0];
    }
}