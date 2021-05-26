package nl.inversion.homeywidgets.Utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.anjlab.android.iab.v3.SkuDetails;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nl.inversion.homeywidgets.R;

@SuppressWarnings({"unused", "RedundantSuppression"})
public class PurchaseUtil {

     @SuppressWarnings("HardCodedStringLiteral")
     public final static String PRODUCT_ID_FULL = "full";
    @SuppressWarnings("HardCodedStringLiteral")
     public final static String PRODUCT_ID_PRO = "pro";
    @SuppressWarnings("HardCodedStringLiteral")
     public final static String PRODUCT_ID_PLUS = "plus";
    @SuppressWarnings("HardCodedStringLiteral")
     public final static String PRODUCT_ID_AD_FREE = "ad_free";

    public final static int PRODUCT_ADFREE_MAX_GEOFENCES = 1;
    public final static int PRODUCT_ADFREE_MAX_WEBHOOKS = 1;
    public final static int PRODUCT_ADFREE_MAX_WIDGETS = 1;

    public final static int PRODUCT_PRO_MAX_GEOFENCES = 5;
    public final static int PRODUCT_PRO_MAX_WEBHOOKS = 5;
    public final static int PRODUCT_PRO_MAX_WIDGETS = 5;

    public final static int PRODUCT_PLUS_MAX_GEOFENCES = 2;
    public final static int PRODUCT_PLUS_MAX_WEBHOOKS = 2;
    public final static int PRODUCT_PLUS_MAX_WIDGETS = 2;
    private static final int MAX_CACHE_AGE = 90;

    private final SharedPreferences prefs;
    private final SharedPreferences.Editor editor;
    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_OWNED_PRODUCTS = "pref_products_owned";
    @SuppressWarnings("HardCodedStringLiteral")
    private final String PREF_RENEWAL_DATE_OWNED_PRODUCTS = "pref_renewalDate_products_owned";
    private final Context context;

    @SuppressWarnings("HardCodedStringLiteral")
    @SuppressLint("CommitPrefEdits")
    public PurchaseUtil(Context context) {

        this.context = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        editor = prefs.edit();
    }

    public ArrayList<String> getProductList(){
        ArrayList<String> productList = new ArrayList<>();

        productList.add(PRODUCT_ID_AD_FREE);
        productList.add(PRODUCT_ID_PLUS);
        productList.add(PRODUCT_ID_PRO);
        productList.add(PRODUCT_ID_FULL);

        return productList;
    }

    public String getPurchasedMessage(String productId) {
        String product = "";
        switch (productId) {

            case PRODUCT_ID_AD_FREE:
                //noinspection HardCodedStringLiteral
                product = "Ad Free";
                break;

            case PRODUCT_ID_FULL:
                //noinspection HardCodedStringLiteral
                product = "Full";
                break;

            case PRODUCT_ID_PLUS:
                //noinspection HardCodedStringLiteral
                product = "Plus";
                break;

            case PRODUCT_ID_PRO:
                //noinspection HardCodedStringLiteral
                product = "Pro";
                break;
        }
        return String.format(context.getString(R.string.purchase_message_thankYouForBuying), product);
    }

    public String getTitleWithoutPackageName(SkuDetails sku) {
        String[] titles = sku.title.trim().split(" \\(");
        return titles[0];
    }

    private void clearPurchasedProductsCache() {
        new SharedPrefHelper(context).clearPurchasedProductsCache();
    }

    public void checkPurchasedProductsCache() {
        Date cacheDate2 = getRenewalDateOfListOfOwnedProducts();

        Calendar maxCacheAge = Calendar.getInstance();

        Calendar cacheDate = Calendar.getInstance();
        cacheDate.setTimeInMillis(cacheDate2.getTime());

        maxCacheAge.add(Calendar.DAY_OF_YEAR, -MAX_CACHE_AGE);

        if (cacheDate.getTimeInMillis() <= maxCacheAge.getTimeInMillis()) {
            clearPurchasedProductsCache();
        }
    }

    public List<String> getListOfOwnedProducts() {

        List<String> list = new ArrayList<>();

        if (!prefs.contains(PREF_OWNED_PRODUCTS)) return list;

        Set<String> set = prefs.getStringSet(PREF_OWNED_PRODUCTS, new HashSet<>());
        if (set != null) list.addAll(set);
        return list;
    }

    public void saveListOfOwnedProducts(List<String> listOfOwnedProducts) {
        Set<String> set = new HashSet<>(listOfOwnedProducts);
        editor.putStringSet(PREF_OWNED_PRODUCTS, set);
        editor.apply();
        saveRenewalDateOfListOfOwnedProducts();
    }

    private void saveRenewalDateOfListOfOwnedProducts() {
        Date date = new Date(System.currentTimeMillis());
        long millis = date.getTime();
        editor.putLong(PREF_RENEWAL_DATE_OWNED_PRODUCTS, millis);
        editor.apply();
    }

    private Date getRenewalDateOfListOfOwnedProducts() {
        return new Date(prefs.getLong(PREF_RENEWAL_DATE_OWNED_PRODUCTS, 0));
    }
}