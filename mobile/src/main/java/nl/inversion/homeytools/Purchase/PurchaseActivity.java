package nl.inversion.homeytools.Purchase;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.anjlab.android.iab.v3.BillingProcessor;
import com.android.billingclient.api.ProductDetails;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.PurchaseUtil;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

public class PurchaseActivity extends AppCompatActivity implements BillingProcessor.IBillingHandler {

    private BillingProcessor bp;
    private boolean readyToPurchase;

    private static final String MERCHANT_ID = "03404213946506917894";

    private PurchaseItemAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_purchase);
        WindowInsetsUtil.applySystemBarInsets(this);

        // add back arrow to toolbar
        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        new PurchaseUtil(this).checkPurchasedProductsCache();

        showWaitLayout(true);
        showListView(false);
        showErrorLayout(false, null);

        bp = new BillingProcessor(
                this,
                getString(R.string.iapkey),
                MERCHANT_ID,
                this);
        bp.initialize();

        if(!BillingProcessor.isIabServiceAvailable(this)) {
            showListView(false);
            showWaitLayout(false);
            showErrorLayout(true, getString(R.string.purchase_IAP_unavailable_explanation));
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.purchaseactivity_menu_toolbar, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // if-else instead of switch: R.id values are not compile-time constants (nonFinalResIds)
        int itemId = item.getItemId();
        if (itemId == R.id.action_restore) {
            if (readyToPurchase) {
                bp.loadOwnedPurchasesFromGoogleAsync(new BillingProcessor.IPurchasesResponseListener() {
                    @Override
                    public void onPurchasesSuccess() {
                        runOnUiThread(() -> {
                            new PurchaseUtil(PurchaseActivity.this).saveListOfOwnedProducts(bp.listOwnedProducts());
                            showToast(getString(R.string.purchase_message_historyRestored));
                            if (adapter != null) adapter.notifyDataSetChanged();
                        });
                    }

                    @Override
                    public void onPurchasesError() {
                        runOnUiThread(() -> showErrorLayout(
                                true,
                                getString(R.string.purchase_GoogleConnection_notReady)));
                    }
                });
            }
            else {
                showListView(false);
                showWaitLayout(false);
                showErrorLayout(true, getString(R.string.purchase_GoogleConnection_notReady));
            }
            return true;
        } else if (itemId == android.R.id.home) {
            super.onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showWaitLayout(boolean show) {
        ConstraintLayout pleaseWaitLayout = findViewById(R.id.layout_pleaseWait);
        if (show) pleaseWaitLayout.setVisibility(View.VISIBLE);
        else pleaseWaitLayout.setVisibility(View.GONE);
    }

    private void showErrorLayout(boolean show, String text) {
        ConstraintLayout errorLayout = findViewById(R.id.layout_error);

        if (show) {
            errorLayout.setVisibility(View.VISIBLE);
            TextView errorMessage = findViewById(R.id.textView_error);
            errorMessage.setText(text);
        } else {
            errorLayout.setVisibility(View.GONE);
        }
    }

    private void showListView(boolean show) {
        ListView listView = findViewById(R.id.purchaseListView);
        if (show) listView.setVisibility(View.VISIBLE);
        else listView.setVisibility(View.GONE);
    }

    private void createListView() {
        ListView listView = findViewById(R.id.purchaseListView);
        bp.getPurchaseProductDetailsAsync(
                new PurchaseUtil(this).getProductList(),
                new BillingProcessor.IProductDetailsResponseListener() {
                    @Override
                    public void onProductDetailsResponse(@NonNull java.util.List<ProductDetails> products) {
                        runOnUiThread(() -> {
                            if (products.isEmpty()) {
                                showWaitLayout(false);
                                showListView(false);
                                showErrorLayout(true, getString(R.string.purchase_GoogleConnection_notReady));
                                return;
                            }
                            adapter = new PurchaseItemAdapter(PurchaseActivity.this, bp, products);
                            listView.setAdapter(adapter);
                            listView.setOnItemClickListener((parent, view, position, id) -> {
                                ProductDetails product = adapter.data.get(position);
                                if (!bp.isPurchased(product.getProductId())) {
                                    bp.purchase(PurchaseActivity.this, product);
                                }
                            });
                            showErrorLayout(false, null);
                            showWaitLayout(false);
                            showListView(true);
                        });
                    }

                    @Override
                    public void onProductDetailsError(@NonNull String error) {
                        runOnUiThread(() -> {
                            showWaitLayout(false);
                            showListView(false);
                            showErrorLayout(true, error);
                        });
                    }
                });
    }

    private void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bp != null)
            bp.release();
    }

    @Override
    public void onProductPurchased(@NonNull String productId, @Nullable com.anjlab.android.iab.v3.PurchaseInfo details) {
        showToast(new PurchaseUtil(this).getPurchasedMessage(productId));
    }

    @Override
    public void onPurchaseHistoryRestored() {
        showToast(getString(R.string.purchase_message_historyRestored));
    }

    @Override
    public void onBillingError(int errorCode, Throwable error) {
        if (error != null) showErrorLayout(
                true,
                String.format(getString(R.string.purchase_errorOnBilling),
                error.getLocalizedMessage()));
    }

    @Override
    public void onBillingInitialized() {
        readyToPurchase = true;
        createListView();
        new PurchaseUtil(this).saveListOfOwnedProducts(bp.listOwnedProducts());
    }

}