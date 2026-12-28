package com.ridepromax.ui;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;

/**
 * Optional floating RidePro icon (needs "Display over other apps"). Drag moves it; tap shows today's checked / accepted / rejected rides and the engine switch.
 * Ring colour: green = engine running, yellow = paused/stopped, red = emergency stop. It only draws
 * its own icon; it never reads or taps other apps.
 */
public class FloatingBubbleService extends Service {
    private static final String CHANNEL = "floating_icon";
    private static final String ACTION_REFRESH = "refresh";
    private WindowManager wm;
    private ImageView bubble;

    public static boolean canDraw(Context c) { return Settings.canDrawOverlays(c); }

    public static void start(Context c) {
        c.getSharedPreferences("ridepro_bubble", Context.MODE_PRIVATE).edit().putBoolean("hidden", false).apply();
        c.startForegroundService(new Intent(c, FloatingBubbleService.class));
    }

    public static void stop(Context c) { c.stopService(new Intent(c, FloatingBubbleService.class)); }

    /** True when the rider hid the icon with the red X while the engine was OFF. Switching the engine ON brings it back. */
    private static boolean hiddenWhileOff(Context c, DemoStore s) {
        android.content.SharedPreferences p = c.getSharedPreferences("ridepro_bubble", Context.MODE_PRIVATE);
        if (!p.getBoolean("hidden", false)) return false;
        if (s.engineRunning()) { p.edit().putBoolean("hidden", false).apply(); return false; }
        return true;
    }

    public static void refresh(Context c) {
        DemoStore s = new DemoStore(c);
        if (s.floatingOn() && canDraw(c) && !hiddenWhileOff(c, s)) c.startForegroundService(new Intent(c, FloatingBubbleService.class).setAction(ACTION_REFRESH));
    }

    public static void startIfEnabled(Context c) {
        DemoStore s = new DemoStore(c);
        if (s.floatingOn() && canDraw(c) && !hiddenWhileOff(c, s)) start(c);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Floating icon", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, ScreenActivity.class)
                .putExtra(ScreenActivity.EXTRA_ID, 10).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_rider).setColor(0xFF14204A)
                .setContentTitle("RidePro floating icon is on").setContentText("Tap to open RidePro.")
                .setContentIntent(open).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(7001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7001, n);
        if (!canDraw(this)) { stopSelf(); return START_NOT_STICKY; }
        if (bubble == null) addBubble();
        paint();
        return START_STICKY;
    }

    private android.widget.LinearLayout panel;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private android.widget.Button engineBtn;
    private TextView statChecked, statOk, statNo;
    private int lastRing = -1;
    private View closeTarget;
    private WindowManager.LayoutParams bubbleLpRef;
    private boolean overClose;
    private android.widget.Button tripBtn;
    private TextView tripLabel;
    private static final int TRIP_ORANGE = 0xFFFF8A00;

    /** Keeps the ring colour right even while the panel is closed (turns orange when a trip starts). */
    private final Runnable ringTick = new Runnable() {
        @Override public void run() {
            if (bubble == null) return;
            paint();
            h.postDelayed(this, 2000);
        }
    };

    /** While the panel is open the numbers refresh every 2 seconds; when it is closed nothing runs. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (panel == null) return;
            fillPanel();
            h.postDelayed(this, 2000);
        }
    };

    private TextView statRow(android.widget.LinearLayout parent, String label, int colorRes) {
        android.widget.LinearLayout r = new android.widget.LinearLayout(this);
        r.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        TextView l = Ui.text(this, label, 14, R.color.text_dim, false);
        TextView v = Ui.text(this, "0", 16, colorRes, true);
        v.setGravity(Gravity.END);
        r.addView(l, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(v, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(r, Ui.lp(this, 6));
        return v;
    }

    private void togglePanel(WindowManager.LayoutParams bubbleLp) {
        if (panel != null) { closePanel(); bringToFront(); return; }
        int w = Ui.dp(this, 220);
        android.widget.LinearLayout p = new android.widget.LinearLayout(this);
        p.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 14);
        p.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.card)); bg.setCornerRadius(Ui.dp(this, 16)); bg.setStroke(Ui.dp(this, 1), getColor(R.color.stroke));
        p.setBackground(bg);

        tripLabel = Ui.text(this, "Trip mode - new rides paused", 14, R.color.yellow, true);
        tripLabel.setTextColor(TRIP_ORANGE);
        tripLabel.setVisibility(android.view.View.GONE);
        p.addView(tripLabel);
        android.widget.LinearLayout head = new android.widget.LinearLayout(this);
        head.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(this, "Today", 16, R.color.text, true), new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeX = Ui.text(this, "✕", 18, R.color.text_dim, true);
        closeX.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        closeX.setOnClickListener(v -> { closePanel(); bringToFront(); });
        head.addView(closeX);
        p.addView(head, Ui.lp(this, 6));
        statChecked = statRow(p, "Rides checked", R.color.text);
        statOk = statRow(p, "Accepted", R.color.green);
        statNo = statRow(p, "Rejected", R.color.red);

        DemoStore s = new DemoStore(this);
        engineBtn = Ui.primary(this, "", () -> {
            if (com.ridepromax.data.TripMode.isActive(this)) com.ridepromax.data.TripMode.end(this);   // End trip: engine back ON
            else if (s.engineRunning()) s.setEngineState(DemoStore.ENGINE_STOPPED);
            else if (!com.ridepromax.data.FreeRides.canRun(this, s)) {
                Ui.toast(this, "Buy a plan to turn the engine on.");
                closePanel();
                startActivity(new Intent(this, ScreenActivity.class).putExtra(ScreenActivity.EXTRA_ID, 39).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } else { s.setConsent("monitoring", true); s.setConsent("alerts", true); s.setEngineState(DemoStore.ENGINE_RUNNING); }
            fillPanel();
        });
        p.addView(engineBtn, Ui.lp(this, 12));
        tripBtn = Ui.secondary(this, "Start trip mode", () -> { com.ridepromax.data.TripMode.start(this); fillPanel(); });
        p.addView(tripBtn, Ui.lp(this, 8));
        java.util.List<String> todo = Gate.issues(this);
        if (!todo.isEmpty()) {
            p.removeView(engineBtn); p.removeView(tripBtn); engineBtn = null; tripBtn = null;
            for (String t : todo) {
                final int screen = t.equals("Buy a plan") ? 39 : 10;
                p.addView(Ui.primary(this, t, () -> {
                    closePanel(); PermissionPopup.reset();
                    startActivity(new Intent(this, ScreenActivity.class).putExtra(ScreenActivity.EXTRA_ID, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }), Ui.lp(this, 8));
            }
        }
        Lang.translate(this, p);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        // Place the panel under the icon; if there is no room (icon low on the screen) put it above the icon, and
        // always keep it fully on the screen so every button can be reached.
        p.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        int ph = p.getMeasuredHeight();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int bsz = Ui.dp(this, 56), gap = Ui.dp(this, 8), edge = Ui.dp(this, 8);
        int topSafe = Ui.dp(this, 32), bottomSafe = Ui.dp(this, 56);
        lp.x = Math.max(edge, Math.min(bubbleLp.x, dm.widthPixels - w - edge));
        int below = bubbleLp.y + bsz + gap;
        if (below + ph <= dm.heightPixels - bottomSafe) {
            lp.y = below;
        } else {
            int above = bubbleLp.y - ph - gap;
            lp.y = above >= topSafe ? above : Math.max(topSafe, dm.heightPixels - bottomSafe - ph);
        }
        try {
            wm.addView(p, lp);
            panel = p;
            fillPanel();
            h.postDelayed(tick, 2000);
        } catch (Exception e) { panel = null; }
    }

    private void closePanel() {
        h.removeCallbacks(tick);
        if (panel != null) { try { wm.removeView(panel); } catch (Exception ignored) { } }
        panel = null;
        engineBtn = null; tripBtn = null; tripLabel = null; statChecked = null; statOk = null; statNo = null;
    }

    private void fillPanel() {
        DemoStore s = new DemoStore(this);
        boolean trip = com.ridepromax.data.TripMode.isActive(this);
        if (engineBtn != null) engineBtn.setText(trip ? "End trip" : s.engineRunning() ? "Turn OFF" : "Turn ON");
        if (tripBtn != null) tripBtn.setVisibility(trip ? android.view.View.GONE : android.view.View.VISIBLE);
        if (tripLabel != null) tripLabel.setVisibility(trip ? android.view.View.VISIBLE : android.view.View.GONE);
        com.ridepromax.data.RideStats st = com.ridepromax.data.RideStats.today(this);
        if (statChecked != null) statChecked.setText(String.valueOf(st.checked));
        if (statOk != null) statOk.setText(String.valueOf(st.accepted));
        if (statNo != null) statNo.setText(String.valueOf(st.rejected));
        if (panel != null) Lang.translate(this, panel);
        paint();
    }

    private void paint() {
        if (bubble == null) return;
        int ring;
        if (com.ridepromax.data.TripMode.isActive(this)) {
            ring = TRIP_ORANGE;                                   // trip running: orange
        } else {
            DemoStore s = new DemoStore(this);
            ring = getColor(s.engineRunning() ? R.color.green : DemoStore.ENGINE_EMERGENCY.equals(s.engineState()) ? R.color.red : R.color.yellow);
        }
        if (ring == lastRing) return;          // nothing changed: do not rebuild the drawable
        lastRing = ring;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(getColor(R.color.card));
        d.setStroke(Ui.dp(this, 3), ring);
        bubble.setBackground(d);
    }

    /** Re-adds the icon so it sits above other floating windows (the newest overlay is on top). */
    private void bringToFront() {
        h.post(() -> {
            if (bubble == null || bubbleLpRef == null || closeTarget != null) return;
            try {
                wm.removeView(bubble);
                wm.addView(bubble, bubbleLpRef);
            } catch (Exception ignored) { }
        });
    }

    private void showClose() {
        if (closeTarget != null) return;
        int size = Ui.dp(this, 64);
        TextView x = new TextView(this);
        x.setText("✕");
        x.setTextColor(0xFFFFFFFF);
        x.setTextSize(24);
        x.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFFE53935);
        x.setBackground(g);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = Ui.dp(this, 56);
        x.setAlpha(0f);
        x.setScaleX(0.6f);
        x.setScaleY(0.6f);
        try {
            wm.addView(x, lp);
            closeTarget = x;
            x.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        } catch (Exception e) { closeTarget = null; }
    }

    private void hideClose() {
        if (closeTarget != null) { try { wm.removeView(closeTarget); } catch (Exception ignored) { } }
        closeTarget = null;
        overClose = false;
    }

    private boolean isOverClose(WindowManager.LayoutParams lp) {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int half = Ui.dp(this, 28);
        int bx = lp.x + half, by = lp.y + half;
        int cx = dm.widthPixels / 2, cy = dm.heightPixels - Ui.dp(this, 56) - Ui.dp(this, 32);
        int r = Ui.dp(this, 80);
        return (bx - cx) * (bx - cx) + (by - cy) * (by - cy) <= r * r;
    }

    /** Dropped on the red X: hide the icon, but only while the engine is OFF (it must stay for Trip mode and the engine switch). */
    private void dismissByX() {
        DemoStore s = new DemoStore(this);
        if (s.engineRunning() || com.ridepromax.data.TripMode.isActive(this)) {
            Ui.toast(this, "Turn the engine OFF to hide the icon.");
            return;
        }
        getSharedPreferences("ridepro_bubble", Context.MODE_PRIVATE).edit().putBoolean("hidden", true).apply();
        closePanel();
        if (bubble != null) bubble.animate().scaleX(0f).scaleY(0f).alpha(0f).setDuration(160).withEndAction(this::stopSelf).start();
        else stopSelf();
    }

    private void addBubble() {
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        lastRing = -1;
        bubble = new ImageView(this);
        bubble.setImageResource(R.drawable.ridepro_logo);
        int pad = Ui.dp(this, 8);
        bubble.setPadding(pad, pad, pad, pad);
        bubble.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int size = Ui.dp(this, 56);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = Ui.dp(this, 200);
        bubbleLpRef = lp;
        bubble.setOnTouchListener(new View.OnTouchListener() {
            int startX, startY; float touchX, touchY; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x; startY = lp.y; touchX = e.getRawX(); touchY = e.getRawY(); moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - touchX, dy = e.getRawY() - touchY;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true;
                        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                        int bs = Ui.dp(FloatingBubbleService.this, 56);
                        lp.x = Math.max(0, Math.min(startX + (int) dx, dm.widthPixels - bs));
                        lp.y = Math.max(0, Math.min(startY + (int) dy, dm.heightPixels - bs - Ui.dp(FloatingBubbleService.this, 24)));
                        try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
                        if (moved) {
                            showClose();
                            boolean over = isOverClose(lp);
                            if (over != overClose) {
                                overClose = over;
                                if (closeTarget != null) closeTarget.animate().scaleX(over ? 1.25f : 1f).scaleY(over ? 1.25f : 1f).setDuration(100).start();
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP: {
                        boolean drop = moved && overClose;
                        hideClose();
                        if (drop) dismissByX();
                        else if (!moved) togglePanel(lp);
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        hideClose();
                        return true;
                    default: return false;
                }
            }
        });
        try {
            wm.addView(bubble, lp);
            h.postDelayed(new Runnable() { public void run() { if (panel == null) bringToFront(); h.postDelayed(this, 5000); } }, 5000);
            bubble.setScaleX(0f); bubble.setScaleY(0f);
            bubble.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(new android.view.animation.OvershootInterpolator()).start();
            h.removeCallbacks(ringTick); h.postDelayed(ringTick, 2000);
        } catch (Exception e) { bubble = null; stopSelf(); }
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        h.removeCallbacks(ringTick);
        hideClose();
        if (bubble != null && wm != null) { try { wm.removeView(bubble); } catch (Exception ignored) { } }
        closePanel();
        bubble = null;
        super.onDestroy();
    }
}
