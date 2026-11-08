package com.ridepromax.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;

/**
 * One Activity class, one routed instance per screen id (1..60). Each id has its own builder in
 * ScreensA..ScreensF and its own back-stack entry, so Back behaves like a normal multi-screen app.
 */
public class ScreenActivity extends AppCompatActivity implements com.razorpay.PaymentResultWithDataListener, com.cashfree.pg.core.api.callback.CFCheckoutResponseCallback {
    private static final int REQ_PICK_ACCOUNT = 7001;
    private boolean entered;
    private java.util.function.Consumer<String> emailCallback;

    /**
     * Opens the system Google-account chooser. Needs no permission: the app only receives the one
     * account the user taps. This proves the email is a signed-in account on this phone, not that
     * the server has verified it.
     */
    public void pickEmail(java.util.function.Consumer<String> cb) {
        emailCallback = cb;
        try {
            Intent i = android.accounts.AccountManager.newChooseAccountIntent(null, null,
                    new String[]{"com.google"}, null, null, null, null);
            startActivityForResult(i, REQ_PICK_ACCOUNT);
        } catch (Exception e) {
            Ui.toast(this, "No Google account picker available on this phone");
        }
    }

    // ---- Razorpay Checkout (official SDK). Success here only triggers SERVER verification. ----
    private android.widget.TextView payStatus;
    private String payOrder = "";

    public void startRazorpay(org.json.JSONObject order, android.widget.TextView status) {
        payStatus = status;
        payOrder = order.optString("order_id");
        try {
            com.razorpay.Checkout.preload(getApplicationContext());
            com.razorpay.Checkout co = new com.razorpay.Checkout();
            co.setKeyID(order.optString("key_id"));
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("name", "RidePro");
            o.put("description", "Subscription");
            o.put("order_id", payOrder);
            o.put("currency", order.optString("currency", "INR"));
            o.put("amount", String.valueOf(order.optLong("amount")));
            o.put("theme.color", "#3478F6");
            co.open(this, o);
        } catch (Exception e) {
            status.setText("Could not open the payment window.");
        }
    }

    // ---- Cashfree (official SDK, web checkout). The app only reports back; the SERVER asks Cashfree if it is PAID. ----
    public void startCashfree(org.json.JSONObject order, android.widget.TextView status) {
        payStatus = status;
        payOrder = order.optString("order_id");
        try {
            com.cashfree.pg.api.CFPaymentGatewayService.getInstance().setCheckoutCallback(this);
            com.cashfree.pg.core.api.CFSession session = new com.cashfree.pg.core.api.CFSession.CFSessionBuilder()
                    .setEnvironment("production".equals(order.optString("environment"))
                            ? com.cashfree.pg.core.api.CFSession.Environment.PRODUCTION
                            : com.cashfree.pg.core.api.CFSession.Environment.SANDBOX)
                    .setPaymentSessionID(order.optString("payment_session_id"))
                    .setOrderId(payOrder)
                    .build();
            com.cashfree.pg.core.api.webcheckout.CFWebCheckoutPayment pay =
                    new com.cashfree.pg.core.api.webcheckout.CFWebCheckoutPayment.CFWebCheckoutPaymentBuilder()
                            .setSession(session).build();
            com.cashfree.pg.api.CFPaymentGatewayService.getInstance().doPayment(this, pay);
        } catch (Exception e) {
            status.setText("Could not open the payment window.");
        }
    }

    @Override
    public void onPaymentVerify(String orderId) {
        if (payStatus == null) return;
        payStatus.setTextColor(Ui.col(this, R.color.yellow));
        payStatus.setText("Checking the payment with the server…");
        try {
            org.json.JSONObject b = new org.json.JSONObject().put("gateway", "cashfree").put("order_id", orderId);
            com.ridepromax.net.ApiClient.call(this, "POST", "subscription/verify", b, true, r -> {
                if (isFinishing() || isDestroyed()) return;
                if (!r.ok) {
                    payStatus.setTextColor(Ui.col(this, R.color.red));
                    payStatus.setText(r.status == 0
                            ? "Could not reach the server to confirm. Do not pay again; check Subscription details in a few minutes."
                            : "The server could not confirm this payment: " + r.message);
                    return;
                }
                if (!"paid".equals(r.obj().optString("status"))) {
                    payStatus.setTextColor(Ui.col(this, R.color.yellow));
                    payStatus.setText("Payment is still pending with the bank. Your plan activates automatically once it is confirmed. Check Subscription details later.");
                    return;
                }
                com.ridepromax.net.ApiClient.call(this, "GET", "subscription", null, true, s -> {
                    if (isFinishing() || isDestroyed()) return;
                    boolean active = s.ok && "active".equals(s.obj().optString("status"));
                    payStatus.setTextColor(Ui.col(this, active ? R.color.green : R.color.yellow));
                    payStatus.setText(active ? "Payment confirmed. " + s.obj().optString("plan_name") + " is active until " + s.obj().optString("ends_at") + " (UTC)."
                            : "Payment received; your plan will show as active shortly.");
                });
            });
        } catch (Exception e) {
            payStatus.setText("Could not confirm the payment. Check Subscription details later.");
        }
    }

    @Override
    public void onPaymentFailure(com.cashfree.pg.core.api.utils.CFErrorResponse err, String orderId) {
        if (payStatus == null) return;
        payStatus.setTextColor(Ui.col(this, R.color.red));
        payStatus.setText("Payment failed or was cancelled. No plan was activated.");
    }

    @Override
    public void onPaymentSuccess(String paymentId, com.razorpay.PaymentData data) {
        if (payStatus == null) return;
        payStatus.setTextColor(Ui.col(this, R.color.yellow));
        payStatus.setText("Verifying payment with the server…");
        try {
            org.json.JSONObject b = new org.json.JSONObject().put("razorpay_order_id", payOrder)
                    .put("razorpay_payment_id", paymentId).put("razorpay_signature", data.getSignature());
            com.ridepromax.net.ApiClient.call(this, "POST", "subscription/verify", b, true, r -> {
                if (isFinishing() || isDestroyed()) return;
                if (!r.ok) {
                    payStatus.setTextColor(Ui.col(this, R.color.red));
                    payStatus.setText(r.status == 0
                            ? "Payment finished but the server could not be reached to confirm it. Do not pay again; check Subscription details in a few minutes."
                            : "The server could not confirm this payment: " + r.message);
                    return;
                }
                com.ridepromax.net.ApiClient.call(this, "GET", "subscription", null, true, s -> {
                    if (isFinishing() || isDestroyed()) return;
                    boolean active = s.ok && "active".equals(s.obj().optString("status"));
                    payStatus.setTextColor(Ui.col(this, active ? R.color.green : R.color.yellow));
                    payStatus.setText(active ? "Payment confirmed. " + s.obj().optString("plan_name") + " is active until " + s.obj().optString("ends_at") + " (UTC)."
                            : "Payment received; your plan will show as active shortly.");
                });
            });
        } catch (Exception e) {
            payStatus.setText("Could not confirm the payment. Check Subscription details later.");
        }
    }

    @Override
    public void onPaymentError(int code, String response, com.razorpay.PaymentData data) {
        if (payStatus == null) return;
        payStatus.setTextColor(Ui.col(this, R.color.red));
        payStatus.setText("Payment was cancelled or failed. Nothing was charged for this attempt and no plan was activated.");
    }

    public void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4402);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (store != null) com.ridepromax.net.RulesSync.pushRules(this, store);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_ACCOUNT && res == RESULT_OK && data != null && emailCallback != null) {
            String n = data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME);
            if (n != null) emailCallback.accept(n);
        }
    }

    public static final String EXTRA_ID = "screen_id";
    public static final int HOME = 10;

    public DemoStore store;
    public int screenId;
    public LinearLayout content;

    public String arg = "";

    public static void open(Context c, int id, String arg) {
        c.startActivity(new Intent(c, ScreenActivity.class).putExtra(EXTRA_ID, id).putExtra("arg", arg));
    }

    public static void open(Context c, int id) {
        c.startActivity(new Intent(c, ScreenActivity.class).putExtra(EXTRA_ID, id));
    }

    @Override
    protected void onCreate(Bundle b) {
        store = new DemoStore(this);
        applyTheme(store.theme());
        super.onCreate(b);
        screenId = getIntent().getIntExtra(EXTRA_ID, 1);
        String ag = getIntent().getStringExtra("arg");
        arg = ag == null ? "" : ag;
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        render();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (screenId != 1) render();
    }

    public static void applyTheme(String t) {
        int mode = "dark".equals(t) ? AppCompatDelegate.MODE_NIGHT_YES
                : "light".equals(t) ? AppCompatDelegate.MODE_NIGHT_NO
                : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    static boolean isMain(int id) {
        for (int m : ScreensMain.MAIN) if (m == id) return true;
        return false;
    }

    @Override protected void onResume() {
        super.onResume();
        com.ridepromax.assist.MonitorService.sync(this);   // restart/stop to match state + current permissions
        if (screenId == 5 && content != null) render();
        if (screenId == 10 && content != null && !store.guidePending()) PermissionPopup.refresh(this);   // permission dashboard: show what Android says now
    }

    /** Rebuild the current screen (used after state changes). */
    public void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.col(this, R.color.bg));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // container = scrollable content + (for signed-in main screens) a fixed bottom navigation bar
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Ui.col(this, R.color.bg));
        container.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (isMain(screenId) && store.loggedIn()) container.addView(buildBottomNav(),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ViewCompat.setOnApplyWindowInsetsListener(container, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        if (screenId != 1) addTopBar(root);
        content = root;
        Screens.build(this, screenId, root);
        setContentView(container);
        ViewCompat.requestApplyInsets(container);
        if (!entered) { entered = true; Motion.enter(root); }
    }

    /** Bottom navigation: Home, Refer, Wallet, Rules, Profile (vector icons). */
    private LinearLayout buildBottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(Ui.col(this, R.color.card));
        nav.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        int[][] tabs = {{R.drawable.ic_home, 10}, {R.drawable.ic_gift, 34}, {R.drawable.ic_wallet, 32}, {R.drawable.ic_rules, 14}, {R.drawable.ic_person, 48}};
        String[] names = {"Home", "Refer", "Wallet", "Rules", "Profile"};
        for (int i = 0; i < tabs.length; i++) {
            final int target = tabs[i][1];
            boolean active = target == screenId || (screenId == 39 && target == 14 && false);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            int col = active ? R.color.yellow : R.color.text_dim;
            android.widget.ImageView ic = Ui.icon(this, tabs[i][0], 24, col);
            TextView lb = Ui.text(this, names[i], 11, col, active);
            lb.setGravity(Gravity.CENTER);
            cell.addView(ic);
            cell.addView(lb);
            cell.setOnClickListener(v -> {
                if (target == screenId) return;
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                switchTab(target);
            });
            nav.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return nav;
    }

    /** Move between the main tabs without piling up screens. */
    public void switchTab(int id) {
        reset(id);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void addTopBar(LinearLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        boolean main = isMain(screenId) && store.loggedIn();
        if (main) {
            android.widget.ImageView logo = new android.widget.ImageView(this);
            logo.setImageResource(R.drawable.ridepro_logo);
            logo.setAdjustViewBounds(true);
            bar.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 36)));
            TextView nm = Ui.text(this, "RidePro", 20, R.color.text, true);
            nm.setPadding(Ui.dp(this, 8), 0, 0, 0);
            bar.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.ImageView bell = Ui.icon(this, R.drawable.ic_bell, 26, R.color.text);
            bell.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            bell.setOnClickListener(v -> go(44));
            bar.addView(bell);
            root.addView(bar);
            if (screenId == 10 || screenId == 14 || screenId == 39) root.addView(buildStrip(), Ui.lp(this, 12));
            return;
        }
        if (screenId != HOME) {
            android.widget.ImageView back = Ui.icon(this, R.drawable.ic_back, 26, R.color.text);
            back.setPadding(0, 0, Ui.dp(this, 14), 0);
            back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
            bar.addView(back);
        }
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.title(this, Screens.title(screenId)));
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);
    }

    /** Top strip: Home | Rules | Plans. */
    private LinearLayout buildStrip() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        int[] ids = {10, 14, 39};
        String[] names = {"Home", "Rules", "Plans"};
        for (int i = 0; i < 3; i++) {
            final int target = ids[i];
            boolean on = target == screenId;
            TextView t = Ui.text(this, names[i], 15, on ? R.color.yellow : R.color.text_dim, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            Ui.styleChip(t, on);
            t.setOnClickListener(v -> { if (target != screenId) switchTab(target); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMargins(Ui.dp(this, 8), 0, 0, 0);
            strip.addView(t, lp);
        }
        return strip;
    }

    /** Normal forward navigation (adds to the back stack). */
    public void go(int id) {
        open(this, id);
        overridePendingTransition(R.anim.slide_in_right, R.anim.fade_out_slow);
    }

    /** Navigation that clears the back stack, e.g. after login or logout. */
    public void reset(int id) {
        Intent i = new Intent(this, ScreenActivity.class).putExtra(EXTRA_ID, id);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
