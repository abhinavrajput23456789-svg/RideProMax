package com.ridepromax.ui;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

import java.util.Random;

/** Animated splash background for the current season or festival. */
final class SeasonDrawable extends Drawable {
    private static final int N = 60;
    private final Season season;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] x = new float[N], y = new float[N], z = new float[N];
    private float t;
    private ValueAnimator anim;

    SeasonDrawable(Season season, float density) {
        this.season = season;
        this.dp = density;
        Random r = new Random();
        for (int i = 0; i < N; i++) {
            x[i] = r.nextFloat();
            y[i] = r.nextFloat();
            z[i] = 0.4f + r.nextFloat() * 0.6f;
        }
    }

    void start() {
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(2800);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        anim.start();
    }

    private int color(int i) {
        switch (season) {
            case HOLI: case NEW_YEAR:
                int[] c = {0xFFFF4FA3, 0xFFFFD60A, 0xFF35D0FF, 0xFF6BE675, 0xFFB57CFF};
                return c[i % c.length];
            case REPUBLIC: case INDEPENDENCE:
                int[] f = {0xFFFF9933, 0xFFFFFFFF, 0xFF33B54A};
                return f[i % f.length];
            case WINTER: case CHRISTMAS: return 0xFFFFFFFF;
            default: return season.accent;
        }
    }

    private void paint(int i, float alpha) {
        p.setColor(color(i));
        p.setAlpha((int) (255 * Math.max(0f, Math.min(1f, alpha))));
    }

    @Override
    public void draw(Canvas c) {
        float w = getBounds().width(), h = getBounds().height();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, 0, h, season.sky, 0xFF0A0F24, Shader.TileMode.CLAMP));
        p.setAlpha(255);
        c.drawRect(getBounds(), p);
        p.setShader(null);

        skyTime(c, w, h);
        switch (season.effect) {
            case Season.BURST:
                for (int b = 0; b < 5; b++) {
                    float q = (t * 1.8f - b * 0.17f);
                    if (q < 0 || q > 1) continue;
                    float cx = w * (0.15f + 0.7f * x[b]), cy = h * (0.08f + 0.3f * y[b]);
                    float rad = (float) Math.sin(q * Math.PI / 2) * 90 * dp;
                    paint(b, 1 - q);
                    for (int k = 0; k < 24; k++) {
                        double a = k * Math.PI / 12;
                        c.drawCircle(cx + rad * (float) Math.cos(a),
                                cy + rad * (float) Math.sin(a) + q * q * 30 * dp, 3 * dp, p);
                    }
                }
                break;
            case Season.KITE:
                for (int i = 0; i < 7; i++) {
                    float cx = w * x[i] + (float) Math.sin(t * 5 + i) * 18 * dp;
                    float cy = h * (0.1f + 0.8f * y[i]) - t * 90 * dp * z[i];
                    float s = 28 * dp * z[i];
                    int[] kc = {0xFFFF5252, 0xFFFFD60A, 0xFF40C4FF, 0xFF69F0AE};
                    p.setColor(kc[i % kc.length]);
                    path.reset();
                    path.moveTo(cx, cy - s);
                    path.lineTo(cx + s * 0.75f, cy);
                    path.lineTo(cx, cy + s);
                    path.lineTo(cx - s * 0.75f, cy);
                    path.close();
                    c.drawPath(path, p);
                    p.setStrokeWidth(dp);
                    c.drawLine(cx, cy + s, cx - 12 * dp, cy + s * 2.6f, p);
                }
                break;
            case Season.SPLASH:
                for (int i = 0; i < 22; i++) {
                    float q = Math.max(0f, Math.min(1f, t * 2.2f - y[i]));
                    paint(i, 0.55f * q);
                    float cx = w * x[i], cy = h * y[(i + 23) % N];
                    float rad = 46 * dp * z[i] * q;
                    c.drawCircle(cx, cy, rad, p);
                    for (int k = 0; k < 6; k++) {
                        c.drawCircle(cx + rad * 1.4f * (float) Math.cos(k + i),
                                cy + rad * 1.4f * (float) Math.sin(k + i), rad * 0.16f, p);
                    }
                }
                break;
            case Season.CHARKHA: {
                float cx = w / 2, cy = h * 0.82f, rad = 62 * dp;
                paint(0, 0.8f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3 * dp);
                c.drawCircle(cx, cy, rad, p);
                c.drawCircle(cx, cy, 8 * dp, p);
                for (int k = 0; k < 12; k++) {
                    double a = k * Math.PI / 6 + t * Math.PI;
                    c.drawLine(cx, cy, cx + rad * (float) Math.cos(a), cy + rad * (float) Math.sin(a), p);
                }
                break;
            }
            case Season.SUN: {
                float cx = w * 0.8f, cy = h * 0.14f;
                paint(0, 0.9f);
                c.drawCircle(cx, cy, 34 * dp, p);
                p.setStrokeWidth(4 * dp);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int k = 0; k < 12; k++) {
                    double a = k * Math.PI / 6 + t;
                    float r1 = 46 * dp, r2 = (62 + 10 * (float) Math.sin(t * 12 + k)) * dp;
                    c.drawLine(cx + r1 * (float) Math.cos(a), cy + r1 * (float) Math.sin(a),
                            cx + r2 * (float) Math.cos(a), cy + r2 * (float) Math.sin(a), p);
                }
                break;
            }
            case Season.RAIN:
                p.setStrokeWidth(2 * dp);
                for (int i = 0; i < N; i++) {
                    float cy = ((y[i] + t * 2 * z[i]) % 1f) * h, cx = x[i] * w;
                    paint(i, z[i] * 0.7f);
                    c.drawLine(cx, cy, cx - 4 * dp, cy + 18 * dp * z[i], p);
                }
                break;
            default:
                for (int i = 0; i < N; i++) {
                    float cy = ((y[i] + t * 0.6f * z[i]) % 1f) * h;
                    float cx = x[i] * w + (float) Math.sin(t * 6 + i) * 12 * dp;
                    paint(i, z[i] * 0.85f);
                    c.drawOval(cx, cy, cx + 8 * dp * z[i],
                            cy + (season == Season.WINTER || season == Season.CHRISTMAS ? 8 : 5) * dp * z[i], p);
                }
        }
        scene(c, w, h);
    }

    /** Road with moving lane marks for every season, plus festival objects beside it. */
    private void scene(Canvas c, float w, float h) {
        city(c, w, h, 0xFF131A38, 150, 58, 14);
        city(c, w, h, 0xFF090D20, 95, 46, 40);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCC05070F);
        c.drawRect(0, h - 70 * dp, w, h, p);
        p.setColor(season.accent);
        float shift = (t * 8 % 1f) * 80 * dp;
        for (float lx = -shift; lx < w; lx += 80 * dp) c.drawRect(lx, h - 37 * dp, lx + 42 * dp, h - 32 * dp, p);
        if (season == Season.DIWALI) {
            for (int i = 0; i < 6; i++) {
                float cx = w * (i + 0.5f) / 6, cy = h - 88 * dp;
                p.setColor(0xFFB8561F);
                c.drawArc(cx - 20 * dp, cy - 14 * dp, cx + 20 * dp, cy + 16 * dp, 0, 180, true, p);
                float f = 1f + 0.25f * (float) Math.sin(t * 40 + i);
                p.setColor(0xFFFFC233);
                c.drawOval(cx - 5 * dp, cy - 18 * dp * f, cx + 5 * dp, cy, p);
            }
        } else if (season == Season.CHRISTMAS) {
            float cx = w * 0.14f, base = h - 70 * dp;
            p.setColor(0xFF1F8A4C);
            for (int k = 0; k < 3; k++) {
                float top = base - (120 - k * 28) * dp - 20 * dp, half = (24 + k * 11) * dp;
                path.reset();
                path.moveTo(cx, top);
                path.lineTo(cx + half, top + 52 * dp);
                path.lineTo(cx - half, top + 52 * dp);
                path.close();
                c.drawPath(path, p);
            }
        }
    }

    private final int hour = java.time.LocalTime.now().getHour();

    /** Night: stars and moon. Sunrise and sunset: warm horizon. Also the arrival light streaks and ring. */
    private void skyTime(Canvas c, float w, float h) {
        p.setStyle(Paint.Style.FILL);
        if (hour >= 19 || hour < 5) {
            for (int i = 0; i < 40; i++) {
                p.setColor(0xFFFFFFFF);
                p.setAlpha((int) (90 + 80 * Math.sin(t * 14 + i)));
                c.drawCircle(x[i] * w, y[(i + 11) % N] * h * 0.5f, 1.4f * dp * z[i], p);
            }
            p.setColor(0xFFF4F1D0);
            c.drawCircle(w * 0.16f, h * 0.12f, 22 * dp, p);
            p.setColor(season.sky);
            c.drawCircle(w * 0.16f + 10 * dp, h * 0.12f - 6 * dp, 20 * dp, p);
        } else if (hour < 8 || hour >= 16) {
            p.setShader(new LinearGradient(0, h * 0.5f, 0, h, 0x00FF7A3D, 0x99FF7A3D, Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.5f, w, h, p);
            p.setShader(null);
        }
        if (t < 0.4f) {
            p.setStrokeWidth(3 * dp);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 14; i++) {
                float head = w * (t * 4 - y[i] * 0.6f), ly = h * (0.3f + 0.25f * x[i]);
                p.setColor(season.accent);
                p.setAlpha((int) (220 * (1 - t / 0.4f)));
                c.drawLine(head - 120 * dp * z[i], ly, head, ly, p);
            }
        }
        float q = (t - 0.34f) / 0.3f;
        if (q > 0 && q < 1) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5 * dp * (1 - q));
            p.setColor(season.accent);
            p.setAlpha((int) (200 * (1 - q)));
            c.drawCircle(w / 2, h * 0.42f, 60 * dp + 220 * dp * q, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** One layer of skyline that slides slowly, with lit windows. */
    private void city(Canvas c, float w, float h, int fill, int tall, int wide, int speed) {
        float bw = wide * dp, shift = t * speed * dp;
        for (int i = 0; i * bw - shift < w; i++) {
            float left = i * bw - shift;
            float top = h - 70 * dp - tall * dp * z[(i + tall) % N];
            p.setColor(fill);
            c.drawRect(left, top, left + bw - 4 * dp, h - 70 * dp, p);
            p.setColor(0x88FFD27A);
            for (int k = 0; top + (10 + k * 18) * dp < h - 85 * dp; k++) {
                if ((i + k) % 3 == 0) c.drawRect(left + 9 * dp, top + (10 + k * 18) * dp,
                        left + 15 * dp, top + (17 + k * 18) * dp, p);
            }
        }
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
