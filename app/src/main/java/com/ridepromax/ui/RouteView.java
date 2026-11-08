package com.ridepromax.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.ridepromax.R;

/** Tiny schematic route drawing (pickup → drop). It is a sketch, not a real map. */
public class RouteView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);

    public RouteView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 4));
        line.setColor(Ui.col(c, R.color.blue));
        bg.setColor(Ui.col(c, R.color.card_alt));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        cv.drawRoundRect(0, 0, w, h, 24, 24, bg);
        float x1 = w * 0.15f, y1 = h * 0.75f, x2 = w * 0.85f, y2 = h * 0.25f;
        Path p = new Path();
        p.moveTo(x1, y1);
        p.cubicTo(w * 0.35f, h * 0.2f, w * 0.6f, h * 0.9f, x2, y2);
        cv.drawPath(p, line);
        dot.setColor(Ui.col(getContext(), R.color.green));
        cv.drawCircle(x1, y1, Ui.dp(getContext(), 8), dot);
        dot.setColor(Ui.col(getContext(), R.color.red));
        cv.drawCircle(x2, y2, Ui.dp(getContext(), 8), dot);
    }
}
