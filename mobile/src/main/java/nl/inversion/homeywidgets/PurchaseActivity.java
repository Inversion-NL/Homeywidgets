package nl.inversion.homeywidgets;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.anjlab.android.iab.v3.BillingProcessor;
import com.anjlab.android.iab.v3.SkuDetails;
import com.anjlab.android.iab.v3.TransactionDetails;

import java.util.ArrayList;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import nl.inversion.homeywidgets.Adapters.PurchaseItemAdapter;
import nl.inversion.homeywidgets.Utils.PurchaseUtil;

public class PurchaseActivity extends AppCompatActivity implements BillingProcessor.IBillingHandler {

    private BillingProcessor bp;
    private boolean readyToPurchase;

    private static final String MERCHANT_ID = "03404213946506917894";

    private PurchaseItemAdapter adapter;
    private ArrayList<String> productList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_purchase);

        // add back arrow to toolbar
        if (getSupportActionBar() != null){
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        showWaitLayout(true);
        showListView(false);
        showErrorLayout(false, null);

        productList = PurchaseUtil.GetProductList();

        bp = new BillingProcessor(
                this,
                getString(R.string.iapkey),
                MERCHANT_ID,
                this);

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
        switch (item.getItemId()) {
            case R.id.action_restore:
                if (readyToPurchase) bp.loadOwnedPurchasesFromGoogle();
                else {
                    showListView(false);
                    showWaitLayout(false);
                    showErrorLayout(true, getString(R.string.purchase_GoogleConnection_notReady));
                }
                return true;

            case android.R.id.home:
                super.onBackPressed();
                return true;

            default:
                return super.onOptionsItemSelected(item);

        }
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

        showListView(true);
        showWaitLayout(false);
        showErrorLayout(false, null);

        ListView listView = findViewById(R.id.purchaseListView);
        adapter = new PurchaseItemAdapter(this, bp.getPurchaseListingDetails(productList));
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                SkuDetails sku = adapter.data.get(position);

                if (bp.isPurchased(sku.productId)) {
                    String message = String.format(getString(R.string.purchase_message_alreadyPurchased), PurchaseUtil.GetTitleWithoutPackageName(sku));
                    showToast(message);
                } else {
                    String title = PurchaseUtil.GetTitleWithoutPackageName(sku);
                    showToast(title);

                    bp.purchase(PurchaseActivity.this, sku.productId);
                }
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
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (!bp.handleActivityResult(requestCode, resultCode, data))
            super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onProductPurchased(String productId, TransactionDetails details) {
        showToast(PurchaseUtil.GetPurchasedMessage(this, productId));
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
    }

}