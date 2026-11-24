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
        c.startForegroundService(new Intent(c, FloatingBubbleService.class));
    }

    public static void stop(Context c) { c.stopService(new Intent(c, FloatingBubbleService.class)); }

    public static void refresh(Context c) {
        if (new DemoStore(c).floatingOn() && canDraw(c)) c.startForegroundService(new Intent(c, FloatingBubbleService.class).setAction(ACTION_REFRESH));
    }

    public static void startIfEnabled(Context c) {
        if (new DemoStore(c).floatingOn() && canDraw(c)) start(c);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Floating icon", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, ScreenActivity.class)
                .putExtra(ScreenActivity.EXTRA_ID, 10).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_bolt)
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
        if (panel != null) { closePanel(); return; }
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
        p.addView(Ui.text(this, "Today", 16, R.color.text, true), Ui.lp(this, 6));
        statChecked = statRow(p, "Rides checked", R.color.text);
        statOk = statRow(p, "Accepted", R.color.green);
        statNo = statRow(p, "Rejected", R.color.red);

        DemoStore s = new DemoStore(this);
        engineBtn = Ui.primary(this, "", () -> {
            if (com.ridepromax.data.TripMode.isActive(this)) com.ridepromax.data.TripMode.end(this);   // End trip: engine back ON
            else if (s.engineRunning()) s.setEngineState(DemoStore.ENGINE_STOPPED);
            else if (!s.canRunEngine()) {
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

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.max(0, bubbleLp.x); lp.y = bubbleLp.y + Ui.dp(this, 62);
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
        bubble.setOnTouchListener(new View.OnTouchListener() {
            int startX, startY; float touchX, touchY; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x; startY = lp.y; touchX = e.getRawX(); touchY = e.getRawY(); moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - touchX, dy = e.getRawY() - touchY;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true;
                        lp.x = startX + (int) dx; lp.y = startY + (int) dy;
                        try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) togglePanel(lp);
                        return true;
                    default: return false;
                }
            }
        });
        try { wm.addView(bubble, lp); h.removeCallbacks(ringTick); h.postDelayed(ringTick, 2000); } catch (Exception e) { bubble = null; stopSelf(); }
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(ringTick);
        if (bubble != null && wm != null) { try { wm.removeView(bubble); } catch (Exception ignored) { } }
        closePanel();
        bubble = null;
        super.onDestroy();
    }
}
