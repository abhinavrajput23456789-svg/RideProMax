package com.ridepromax.ui;
final class Gateway {
 static void open(android.app.Activity a, String key, org.json.JSONObject o) throws Exception {
  com.razorpay.Checkout c = new com.razorpay.Checkout(); c.setKeyID(key); c.open(a, o);
 }
}
