package com.programstec.channeleditor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import java.util.Random;

/**
 * The night sky over the page: faint stars and a small dish in the bottom-left corner.
 * Every position is fixed when the app starts and nothing is allocated while drawing, so a
 * long channel list scrolls as fast as it did on a plain gradient. Decorative only: it holds
 * no text, no focus and nothing a screen reader says.
 */
public class NightSky extends Drawable {

    private static final int STARS = 64;

    private final float[] starX = new float[STARS];
    private final float[] starY = new float[STARS];
    private final float[] starR = new float[STARS];
    private final int[] starAlpha = new int[STARS];

    private final float density;
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public NightSky(Context c, AttributeSet attrs) {
        density = c == null ? 1f : c.getResources().getDisplayMetrics().density;
        Random r = new Random(20261204L);
        for (int i = 0; i < STARS; i++) {
            starX[i] = r.nextFloat();
            starY[i] = r.nextFloat();
            starR[i] = (0.5f + r.nextFloat() * 0.9f) * density;
            starAlpha[i] = 12 + r.nextInt(18);
        }
        starPaint.setStyle(Paint.Style.FILL);
        starPaint.setColor(0xFFFFFFFF);
        artPaint.setColor(0xFFFFFFFF);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 0 || h <= 0) return;

        for (int i = 0; i < STARS; i++) {
            starPaint.setAlpha(starAlpha[i]);
            canvas.drawCircle(b.left + starX[i] * w, b.top + starY[i] * h, starR[i], starPaint);
        }

        float side = Math.min(w * 0.40f, 180f * density);
        // Lifted clear of the tab strip and the gesture bar at the bottom of the window.
        dish(canvas, b.left + side * 0.30f, b.top + h - side * 0.55f - 72f * density, side, 26);
    }

    /** The dish: a bowl with its rim, its feed arm and feed, and two arcs leaving the feed. */
    private void dish(Canvas canvas, float cx, float cy, float side, int alpha) {
        float u = side / 100f;
        artPaint.setAlpha(alpha);
        artPaint.setStyle(Paint.Style.STROKE);
        artPaint.setStrokeCap(Paint.Cap.ROUND);
        canvas.save();
        canvas.rotate(26f, cx, cy);
        artPaint.setStrokeWidth(3.6f * u);
        canvas.drawArc(cx - 22 * u, cy - 22 * u, cx + 22 * u, cy + 22 * u, -158f, -224f, false, artPaint);
        artPaint.setStrokeWidth(2.2f * u);
        canvas.drawLine(cx - 20.4f * u, cy - 8.24f * u, cx + 20.4f * u, cy - 8.24f * u, artPaint);
        float fx = cx;
        float fy = cy - 27 * u;
        artPaint.setStrokeWidth(2.6f * u);
        canvas.drawLine(cx, cy, fx, fy, artPaint);
        artPaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(fx, fy, 2.8f * u, artPaint);
        artPaint.setStyle(Paint.Style.STROKE);
        artPaint.setStrokeWidth(2.2f * u);
        for (int i = 0; i < 2; i++) {
            float rad = (13f + i * 8.5f) * u;
            artPaint.setAlpha(alpha - i * 8);
            canvas.drawArc(fx - rad, fy - rad, fx + rad, fy + rad, -114f, 58f, false, artPaint);
        }
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        // The sky keeps its own faint values; the view's alpha does not change them.
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
