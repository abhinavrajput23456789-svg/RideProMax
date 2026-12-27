package com.ridepromax.ui;
public class PayActivity extends androidx.appcompat.app.AppCompatActivity implements com.razorpay.PaymentResultWithDataListener {
 public interface PayResult { void ok(String paymentId, String orderId, String signature); void fail(int code, String description); }
 public PayResult payResult;
 @Override public void onPaymentSuccess(String id, com.razorpay.PaymentData d) {
  if (payResult != null) payResult.ok(id, d == null ? "" : d.getOrderId(), d == null ? "" : d.getSignature());
 }
 @Override public void onPaymentError(int code, String s, com.razorpay.PaymentData d) { if (payResult != null) payResult.fail(code, s); }
}
