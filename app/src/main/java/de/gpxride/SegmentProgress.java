package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class SegmentProgress extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress, ghost;
    private int color;

    SegmentProgress(Context context) {
        super(context);
    }

    void update(Segments.Section s, double distance, double comparison) {
        progress = (float) Math.max(0, Math.min(1, (distance - s.start()) / s.length()));
        ghost = (float) ((comparison - s.start()) / s.length());
        color = s.type().color;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float h = getHeight(), r = h / 2, width = getWidth() - h;
        paint.setColor(RideColors.OUTLINE);
        canvas.drawRoundRect(r, h / 4, r + width, h * 0.75f, r, r, paint);
        paint.setColor(color);
        canvas.drawRoundRect(r, h / 4, r + progress * width, h * 0.75f, r, r, paint);
        canvas.drawCircle(r + progress * width, r, r * 0.8f, paint);
        if (Float.isFinite(ghost)) {
            float x = r + ghost * width;
            paint.setColor(RideColors.BACKGROUND);
            canvas.drawCircle(x, r, r, paint);
            paint.setColor(RideColors.GHOST);
            canvas.drawCircle(x, r, r * 0.72f, paint);
        }
    }
}
