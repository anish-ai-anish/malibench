package com.maliturbo.bench;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Thin color-coded frame-time bar: green >= 55 fps, yellow 35-54, red < 35. */
public class FrameBarView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint fgPaint = new Paint();
    private float fps = 60f;

    public FrameBarView(Context context) {
        super(context);
        init();
    }

    public FrameBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        bgPaint.setColor(Color.argb(70, 255, 255, 255));
        fgPaint.setAntiAlias(false);
    }

    public void setFps(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            value = 0f;
        }
        fps = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint);
        float frac = fps / 60f;
        if (frac < 0f) frac = 0f;
        if (frac > 1f) frac = 1f;
        int color;
        if (fps >= 55f) {
            color = Color.rgb(74, 222, 128);
        } else if (fps >= 35f) {
            color = Color.rgb(250, 204, 21);
        } else {
            color = Color.rgb(248, 113, 113);
        }
        fgPaint.setColor(color);
        float fw = Math.max(2f, w * frac);
        canvas.drawRect(0f, 0f, fw, h, fgPaint);
    }
}
