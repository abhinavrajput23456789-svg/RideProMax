package com.ridepromax.ui;
import com.android.billingclient.api.*;
import com.ridepromax.data.Pay;
import java.util.Collections;
final class Buy {
 private static final String[] STATES = {"ANDHRA PRADESH","ARUNACHAL PRADESH","ASSAM","BIHAR","CHHATTISGARH","DELHI","GOA","GUJARAT","HARYANA","HIMACHAL PRADESH","JAMMU AND KASHMIR","JHARKHAND","KARNATAKA","KERALA","LADAKH","MADHYA PRADESH","MAHARASHTRA","MANIPUR","MEGHALAYA","MIZORAM","NAGALAND","ODISHA","PUDUCHERRY","PUNJAB","RAJASTHAN","SIKKIM","TAMIL NADU","TELANGANA","TRIPURA","UTTAR PRADESH","UTTARAKHAND","WEST BENGAL","CHANDIGARH","ANDAMAN AND NICOBAR ISLANDS","DADRA AND NAGAR HAVELI AND DAMAN AND DIU","LAKSHADWEEP"};
 private static BillingClient client;
 static void go(ScreenActivity a, String pid, Runnable razorpay, Runnable reset, java.util.function.Consumer<String> done) {
  String product = "plan_" + pid.toLowerCase(java.util.Locale.US);
  Pay.extToken = null;
  if (client != null) client.endConnection();
  client = BillingClient.newBuilder(a)
   .setListener((r, list) -> a.runOnUiThread(() -> {
     reset.run();
     if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && list != null)
      for (Purchase p : list) settle(a, pid, product, p, done);
   }))
   .enableUserChoiceBilling(d -> a.runOnUiThread(() -> new android.app.AlertDialog.Builder(a)
     .setTitle("Your state").setCancelable(false)
     .setItems(STATES, (x, i) -> { Pay.extToken = d.getExternalTransactionToken(); Pay.extState = STATES[i]; razorpay.run(); })
     .show()))
   .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
   .build();
  client.startConnection(new BillingClientStateListener() {
   @Override public void onBillingServiceDisconnected() { }
   @Override public void onBillingSetupFinished(BillingResult r) {
    if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) { fail(a, reset); return; }
    client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(), (qr, owned) -> {
     for (Purchase p : owned) if (p.getProducts().contains(product) && p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
      a.runOnUiThread(() -> { reset.run(); settle(a, pid, product, p, done); }); return; }
     QueryProductDetailsParams q = QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(
       QueryProductDetailsParams.Product.newBuilder().setProductId(product).setProductType(BillingClient.ProductType.INAPP).build())).build();
     client.queryProductDetailsAsync(q, (pr, res) -> a.runOnUiThread(() -> {
      if (res.getProductDetailsList().isEmpty()) { fail(a, reset); return; }
      client.launchBillingFlow(a, BillingFlowParams.newBuilder()
        .setObfuscatedAccountId(com.google.firebase.auth.FirebaseAuth.getInstance().getUid())
        .setProductDetailsParamsList(Collections.singletonList(BillingFlowParams.ProductDetailsParams.newBuilder()
          .setProductDetails(res.getProductDetailsList().get(0)).build())).build());
      reset.run();
     }));
    });
   }
  });
 }
 private static void settle(ScreenActivity a, String pid, String product, Purchase p, java.util.function.Consumer<String> done) {
  if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) { Ui.toast(a, "Payment is pending."); return; }
  Pay.google(a, pid, product, p.getPurchaseToken(), (j, err) -> {
   if (err != null || j == null) Ui.toast(a, err == null ? "Please try again." : err);
   else done.accept(j.optString("message"));
  });
 }
 private static void fail(ScreenActivity a, Runnable reset) { a.runOnUiThread(() -> { reset.run(); Ui.toast(a, "Payment is not available right now."); }); }
}
