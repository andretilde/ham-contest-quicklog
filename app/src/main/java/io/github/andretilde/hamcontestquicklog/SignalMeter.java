package io.github.andretilde.hamcontestquicklog;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.SeekBar;

final class SignalMeter extends SeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final int activeColor;
    private final int inactiveColor;
    private final float density;

    SignalMeter(Context context, String label, int maximum, int value, int activeColor, int inactiveColor) {
        super(context);
        this.activeColor = activeColor;
        this.inactiveColor = inactiveColor;
        density = getResources().getDisplayMetrics().density;
        setContentDescription(label);
        setMin(1);
        setMax(maximum);
        setProgress(value);
        setPadding(dp(20), 0, dp(20), 0);
        setSplitTrack(false);
        setThumb(null);
        // Keep the scale increasing left to right, like a radio signal meter.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    @Override protected synchronized void onDraw(Canvas canvas) {
        int count = getMax();
        float start = getPaddingLeft();
        float end = getWidth() - getPaddingRight();
        float step = (end - start) / (count - 1);
        float halfWidth = Math.min(dp(13), step * 0.34f);
        float bottom = getHeight() - dp(9);
        float maxHeight = getHeight() - dp(16);
        int level = getProgress();

        for (int i = 0; i < count; i++) {
            float center = start + i * step;
            float fraction = i / (float) (count - 1);
            float height = maxHeight * (0.34f + 0.66f * fraction);
            bar.set(center - halfWidth, bottom - height, center + halfWidth, bottom);
            paint.setColor(i < level ? activeColor : inactiveColor);
            paint.setAlpha(i == level - 1 ? 255 : i < level ? 190 : 255);
            canvas.drawRoundRect(bar, dp(4), dp(4), paint);
        }
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
