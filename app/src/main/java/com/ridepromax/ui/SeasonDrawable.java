package com.ridepromax.ui;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

import java.util.Random;

/** RidePro's animated city. Sky follows the hour, effects follow the season, lights follow the month. */
final class SeasonDrawable extends Drawable {
    private static final int N = 60;
    private static final int[] MONTH_LIGHT = {0xFFFFE29A, 0xFFFF9EC4, 0xFF9CF6C1, 0xFFFFC46B, 0xFFFFE066, 0xFF8FE3FF,
            0xFF7FF0D8, 0xFFFFB27A, 0xFFC9B6FF, 0xFFFFA94D, 0xFFFFD27A, 0xFFBFE6FF};
    private final Season season;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] x = new float[N], y = new float[N], z = new float[N];
    private final int hour = java.time.LocalTime.now().getHour();
    private final int light = MONTH_LIGHT[java.time.LocalDate.now().getMonthValue() - 1];
    private float t;

    SeasonDrawable(Season season, float density) {
        this.season = season;
        this.dp = density;
        Random r = new Random(java.time.LocalDate.now().getMonthValue() * 7919L);   // a new skyline each month
        for (int i = 0; i < N; i++) {
            x[i] = r.nextFloat();
            y[i] = r.nextFloat();
            z[i] = 0.4f + r.nextFloat() * 0.6f;
        }
    }

    void start() {
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(3600);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidateSelf(); });
        anim.start();
    }

    private void fill(int color) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color); }

    private void glow(Canvas c, float cx, float cy, float r, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(cx, cy, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
    }

    @Override
    public void draw(Canvas c) {
        float w = getBounds().width(), h = getBounds().height(), ground = h - 54 * dp;
        boolean night = hour >= 19 || hour < 5, day = hour >= 8 && hour < 16;
        int[] sky = night ? new int[]{0xFF070A1E, 0xFF1C1650, 0xFF6E3A78, 0xFFE08A5A}
                : day ? new int[]{0xFF0E3C7A, 0xFF1E6BB0, 0xFF5CA9D8, 0xFFBFE3EE}
                : new int[]{0xFF14163F, 0xFF4B2B6B, 0xFFC0566F, 0xFFFFB067};
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, 0, 0, h, sky, new float[]{0f, 0.45f, 0.72f, 0.92f}, Shader.TileMode.CLAMP));
        c.drawRect(getBounds(), p);
        p.setShader(null);
        if (night) {
            for (int i = 0; i < N; i++) {
                fill(0xFFFFFFFF);
                p.setAlpha((int) (120 + 110 * Math.sin(t * 16 + i)));
                c.drawCircle(x[i] * w, y[i] * h * 0.55f, 1.6f * dp * z[i], p);
            }
        }
        float ox = w * 0.82f, oy = h * 0.11f;
        glow(c, ox, oy, 80 * dp, night ? 0x66DDE4FF : 0x99FFD27A);
        fill(night ? 0xFFF4F1D0 : 0xFFFFE08A);
        c.drawCircle(ox, oy, 20 * dp, p);

        boolean tiranga = season == Season.REPUBLIC || season == Season.INDEPENDENCE;
        boolean holi = season == Season.HOLI;
        boolean shots = tiranga || holi || season == Season.DIWALI || season == Season.NEW_YEAR || season == Season.CHRISTMAS;
        if (!shots || season == Season.CHRISTMAS) effects(c, w, h);   // Christmas keeps its snow
        buildings(c, w, ground, 0x996B4A7E, 190, 54, 0, t * 10 * dp, false);
        palace(c, w / 2, ground);
        buildings(c, w, ground, 0xFF1D1842, 118, 62, 23, t * 26 * dp, true);
        festoon(c, w, ground - 128 * dp);
        lamp(c, w * 0.09f, ground);
        lamp(c, w * 0.91f, ground);

        if (shots) skyShots(c, w, h, ground, tiranga, holi);
        if (tiranga) flag(c, w / 2, h * 0.06f);
        fill(0xFF12132B);
        c.drawRect(0, ground, w, h, p);
        fill(season.accent);
        float shift = (t * 10 % 1f) * 74 * dp;
        for (float lx = -shift; lx < w; lx += 74 * dp) c.drawRoundRect(lx, h - 29 * dp, lx + 38 * dp, h - 24 * dp, 3 * dp, 3 * dp, p);
        if (season == Season.DIWALI) {
            for (int i = 0; i < 7; i++) {
                float cx = w * (i + 0.5f) / 7, cy = ground + 8 * dp;
                glow(c, cx, cy - 10 * dp, 26 * dp, 0x99FFB300);
                fill(0xFFB8561F);
                c.drawArc(cx - 14 * dp, cy - 10 * dp, cx + 14 * dp, cy + 12 * dp, 0, 180, true, p);
                fill(0xFFFFD54A);
                c.drawOval(cx - 4 * dp, cy - (14 + 3 * (float) Math.sin(t * 40 + i)) * dp, cx + 4 * dp, cy + dp, p);
            }
        }
    }

    /** One skyline layer with rounded roofs and windows that switch on as the screen opens. */
    private void buildings(Canvas c, float w, float ground, int color, int tall, int wide, int seed, float shift, boolean windows) {
        float bw = wide * dp;
        for (int i = 0; i * bw - shift < w; i++) {
            int k = (i + seed) % N;
            float left = i * bw - shift, top = ground - tall * dp * z[k];
            fill(color);
            c.drawRect(left, top, left + bw - 5 * dp, ground, p);
            if (y[k] > 0.66f) c.drawArc(left + 6 * dp, top - 18 * dp, left + bw - 11 * dp, top + 18 * dp, 180, 180, true, p);
            else if (y[k] > 0.4f) c.drawRect(left + bw / 2 - 2 * dp, top - 22 * dp, left + bw / 2 + dp, top, p);
            if (!windows) continue;
            for (int row = 0; top + (12 + row * 17) * dp < ground - 14 * dp; row++) {
                for (int col = 0; col < 3; col++) {
                    int n = (k * 5 + row * 3 + col * 7) % 11;
                    if (n > 5) continue;
                    fill(light);
                    p.setAlpha(t * 3 > n * 0.2f ? 120 + n * 22 : 25);
                    float wx = left + (9 + col * 15) * dp, wy = top + (12 + row * 17) * dp;
                    c.drawRect(wx, wy, wx + 6 * dp, wy + 8 * dp, p);
                }
            }
        }
    }

    /** Our own landmark: a pink-city style palace front with arched windows and domes. */
    private void palace(Canvas c, float cx, float ground) {
        for (int tier = 0; tier < 4; tier++) {
            float half = (112 - tier * 24) * dp, base = ground - (100 + tier * 30) * dp, top = base - 30 * dp;
            fill(0xFF3A2358);
            c.drawRect(cx - half, top, cx + half, tier == 0 ? ground : base, p);
            int arches = 7 - tier * 2 + 1;
            float gap = half * 2 / arches;
            for (int a = 0; a < arches; a++) {
                float ax = cx - half + gap * (a + 0.5f);
                fill(0xFF3A2358);
                c.drawArc(ax - gap * 0.4f, top - 9 * dp, ax + gap * 0.4f, top + 9 * dp, 180, 180, true, p);
                fill(light);
                p.setAlpha(200);
                c.drawRoundRect(ax - 5 * dp, top + 7 * dp, ax + 5 * dp, base - 4 * dp, 5 * dp, 5 * dp, p);
            }
        }
        float peak = ground - 220 * dp;
        fill(0xFF3A2358);
        c.drawArc(cx - 20 * dp, peak - 20 * dp, cx + 20 * dp, peak + 20 * dp, 180, 180, true, p);
        c.drawRect(cx - dp, peak - 38 * dp, cx + dp, peak - 18 * dp, p);
        fill(season.accent);
        path.reset();
        path.moveTo(cx + dp, peak - 38 * dp);
        path.lineTo(cx + (22 + 4 * (float) Math.sin(t * 20)) * dp, peak - 32 * dp);
        path.lineTo(cx + dp, peak - 26 * dp);
        path.close();
        c.drawPath(path, p);
    }

    /** Hanging light strings; bulbs glow in this month's colour. */
    private void festoon(Canvas c, float w, float yTop) {
        float span = w / 3;
        for (int s = 0; s < 3; s++) {
            for (int i = 0; i <= 8; i++) {
                float q = i / 8f, cx = s * span + q * span, cy = yTop + 4 * q * (1 - q) * 30 * dp;
                glow(c, cx, cy, (9 + 3 * (float) Math.sin(t * 18 + i + s)) * dp, (light & 0x00FFFFFF) | 0x88000000);
                fill(0xFFFFFFFF);
                c.drawCircle(cx, cy, 2.2f * dp, p);
            }
        }
    }

    private void lamp(Canvas c, float cx, float ground) {
        fill(0xFF55498A);
        c.drawRect(cx - 2 * dp, ground - 92 * dp, cx + 2 * dp, ground, p);
        glow(c, cx, ground - 94 * dp, 34 * dp, 0xAAFFD27A);
        fill(0xFFFFE8B0);
        c.drawOval(cx - 9 * dp, ground - 98 * dp, cx + 9 * dp, ground - 90 * dp, p);
    }

    private void effects(Canvas c, float w, float h) {
        int[] party = {0xFFFF4FA3, 0xFFFFD60A, 0xFF35D0FF, 0xFF6BE675, 0xFFFF9933};
        switch (season.effect) {
            case Season.BURST:
                for (int b = 0; b < 6; b++) {
                    float q = t * 1.9f - b * 0.16f;
                    if (q < 0 || q > 1) continue;
                    float cx = w * (0.15f + 0.7f * x[b]), cy = h * (0.08f + 0.28f * y[b]);
                    float rad = (float) Math.sin(q * Math.PI / 2) * 95 * dp;
                    glow(c, cx, cy, rad, (party[b % 5] & 0x00FFFFFF) | ((int) (90 * (1 - q)) << 24));
                    fill(party[b % 5]);
                    p.setAlpha((int) (255 * (1 - q)));
                    for (int k = 0; k < 28; k++) {
                        double a = k * Math.PI / 14;
                        c.drawCircle(cx + rad * (float) Math.cos(a), cy + rad * (float) Math.sin(a) + q * q * 30 * dp, 3 * dp, p);
                    }
                }
                break;
            case Season.KITE:
                for (int i = 0; i < 7; i++) {
                    float cx = w * x[i] + (float) Math.sin(t * 6 + i) * 18 * dp, cy = h * (0.1f + 0.45f * y[i]) - t * 70 * dp, s = 30 * dp * z[i];
                    fill(party[i % 5]);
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
                for (int i = 0; i < 18; i++) {
                    float q = Math.max(0f, Math.min(1f, t * 2.2f - y[i]));
                    glow(c, w * x[i], h * 0.6f * y[(i + 23) % N], 70 * dp * z[i] * q + 1, (party[i % 5] & 0x00FFFFFF) | 0xCC000000);
                }
                break;
            case Season.SUN:
            case Season.CHARKHA:
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3 * dp);
                p.setColor(season.accent);
                p.setAlpha(150);
                float cx = season.effect == Season.SUN ? w * 0.82f : w / 2, cy = h * 0.11f;
                c.drawCircle(cx, cy, 40 * dp, p);
                for (int k = 0; k < 12; k++) {
                    double a = k * Math.PI / 6 + t * 3;
                    c.drawLine(cx + 26 * dp * (float) Math.cos(a), cy + 26 * dp * (float) Math.sin(a),
                            cx + 54 * dp * (float) Math.cos(a), cy + 54 * dp * (float) Math.sin(a), p);
                }
                break;
            default:
                boolean rain = season.effect == Season.RAIN;
                int color = season == Season.REPUBLIC || season == Season.INDEPENDENCE ? 0 :
                        season == Season.WINTER || season == Season.CHRISTMAS ? 0xFFFFFFFF : season.accent;
                int[] flag = {0xFFFF9933, 0xFFFFFFFF, 0xFF33B54A};
                p.setStrokeWidth(2 * dp);
                for (int i = 0; i < N; i++) {
                    float py = ((y[i] + t * (rain ? 2f : 0.6f) * z[i]) % 1f) * h;
                    float px = x[i] * w + (rain ? 0 : (float) Math.sin(t * 6 + i) * 12 * dp);
                    fill(color == 0 ? flag[i % 3] : color);
                    p.setAlpha((int) (210 * z[i]));
                    if (rain) c.drawLine(px, py, px - 4 * dp, py + 18 * dp * z[i], p);
                    else c.drawCircle(px, py, 3.5f * dp * z[i], p);
                }
        }
    }

    /** Rockets climb from the city and burst. Holi bursts are gulal clouds; national days use the tricolour. */
    private void skyShots(Canvas c, float w, float h, float ground, boolean tiranga, boolean holi) {
        int[] colors = tiranga ? new int[]{0xFFFF9933, 0xFFFFFFFF, 0xFF1FA84A}
                : new int[]{0xFFFF4FA3, 0xFFFFD60A, 0xFF35D0FF, 0xFF6BE675, 0xFFB57CFF, 0xFFFF6B3D};
        for (int i = 0; i < 9; i++) {
            float u = (t - i * 0.075f) / 0.4f;
            if (u < 0 || u > 1) continue;
            int color = colors[i % colors.length];
            float tx = w * (0.1f + 0.8f * x[i + 10]), ty = h * (0.09f + 0.34f * y[i + 10]);
            if (u < 0.35f) {                                   // rocket going up with a tail
                float q = u / 0.35f, e = 1 - (1 - q) * (1 - q);
                float py = ground + (ty - ground) * e;
                p.setStrokeWidth(3 * dp);
                p.setStrokeCap(Paint.Cap.ROUND);
                fill(color);
                for (int k = 0; k < 6; k++) {
                    p.setAlpha(200 - k * 32);
                    c.drawCircle(tx, py + k * 9 * dp, (3.5f - k * 0.45f) * dp, p);
                }
                continue;
            }
            float q = (u - 0.35f) / 0.65f, e = 1 - (1 - q) * (1 - q) * (1 - q);
            float rad = (70 + 50 * z[i]) * dp * e;
            int alpha = (int) (255 * (1 - q));
            glow(c, tx, ty, rad * 1.1f + 1, (color & 0x00FFFFFF) | ((alpha / (holi ? 1 : 3)) << 24));
            for (int k = 0; k < 36; k++) {
                double a = k * Math.PI / 18;
                float r = rad * (k % 2 == 0 ? 1f : 0.65f) * (holi ? 0.7f + z[k] * 0.5f : 1f);
                float px = tx + r * (float) Math.cos(a), py = ty + r * (float) Math.sin(a) + q * q * 46 * dp;
                fill(color);
                p.setAlpha(alpha);
                if (holi) {
                    c.drawCircle(px, py, (3 + 9 * z[(k + i) % N]) * dp * e, p);
                } else {
                    p.setStrokeWidth(2 * dp);
                    c.drawLine(tx + (px - tx) * 0.78f, ty + (py - ty) * 0.78f, px, py, p);
                    c.drawCircle(px, py, 2.6f * dp, p);
                }
            }
        }
    }

    /** The national flag (3:2) with its 24-spoke chakra, waving on a pole. */
    private void flag(Canvas c, float cx, float top) {
        float fw = 150 * dp, fh = 100 * dp, left = cx - fw / 2, band = fh / 3;
        fill(0xFFD9DDE8);
        c.drawRect(left - 5 * dp, top - 8 * dp, left, top + fh + 60 * dp, p);
        int[] bands = {0xFFFF9933, 0xFFFFFFFF, 0xFF138808};
        int strips = 40;
        float sw = fw / strips;
        for (int s = 0; s < strips; s++) {
            float dy = wave(s / (float) strips);
            for (int b = 0; b < 3; b++) {
                fill(bands[b]);
                c.drawRect(left + s * sw, top + b * band + dy, left + (s + 1) * sw + 1, top + (b + 1) * band + dy, p);
            }
        }
        float ky = top + fh / 2 + wave(0.5f), r = band * 0.44f;
        fill(0xFF000080);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        c.drawCircle(cx, ky, r, p);
        p.setStrokeWidth(0.7f * dp);
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12;
            c.drawLine(cx, ky, cx + r * (float) Math.cos(a), ky + r * (float) Math.sin(a), p);
        }
    }

    private float wave(float f) {
        return (float) Math.sin(f * 6 - t * 18) * 5 * dp * f;
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
