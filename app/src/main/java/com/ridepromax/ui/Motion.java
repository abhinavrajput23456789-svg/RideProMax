package com.ridepromax.ui;

import android.content.Context;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/** Light, GPU-friendly animations (alpha / translation / scale only). Skipped when the user turned animations off. */
final class Motion {
    private Motion() {}

    static boolean enabled(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (Exception e) {
            return true;
        }
    }

    /** Children slide up and fade in one after another. Max 12 children animated so long lists stay snappy. */
    static void enter(ViewGroup root) {
        Context c = root.getContext();
        if (!enabled(c)) return;
        float dy = Ui.dp(c, 24);
        int n = Math.min(root.getChildCount(), 12);
        for (int i = 0; i < n; i++) {
            View v = root.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dy);
            v.animate().alpha(1f).translationY(0f).setStartDelay(40L * i).setDuration(280)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    /** Subtle press feedback; returns false so normal clicks still work. */
    static void pressFeedback(View v) {
        v.setOnTouchListener((view, e) -> {
            if (!enabled(view.getContext())) return false;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    break;
                default: break;
            }
            return false;
        });
    }
}
