package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class ElevationView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path fill = new Path();
    private final double[] heights = new double[381];
    private Route route;
    private double min;
    private double max;
    private double distance;
    private boolean detail;

    ElevationView(Context context) {
        super(context);
        setContentDescription("Höhenprofil");
    }

    void route(Route value) {
        route = value;
        distance = 0;
        min = Double.POSITIVE_INFINITY;
        max = Double.NEGATIVE_INFINITY;
        for (Route.Point point : route.points) {
            min = Math.min(min, point.elevation());
            max = Math.max(max, point.elevation());
        }
        if (max - min < 5) { max += 2.5; min -= 2.5; }
        invalidate();
    }

    void progress(double meters) {
        distance = meters;
        invalidate();
    }

    void detail(boolean enabled) {
        detail = enabled;
        setContentDescription(enabled ? "Höhenprofil für den nächsten Kilometer" : "Höhenprofil der ganzen Strecke");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (route == null) return;
        float density = getResources().getDisplayMetrics().density;
        float margin = 4 * density;
        float height = getHeight() - margin * 2;
        float width = getWidth() - 2 * margin;
        if (width <= 0 || height <= 0) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(RideColors.OUTLINE);
        for (int i = 1; i < 4; i++) {
            float y = margin + height * i / 3;
            canvas.drawRect(margin, y, width + margin, y + density, paint);
        }
        line.rewind();
        int count = Math.max(2, Math.min(380, (int) (width / 2)));
        double from = detail ? Math.min(distance, Math.max(0, route.length - 1)) : 0;
        double to = detail ? Math.min(route.length, from + 1_000) : route.length;
        double low = detail ? Double.POSITIVE_INFINITY : min;
        double high = detail ? Double.NEGATIVE_INFINITY : max;
        for (int i = 0; i <= count; i++) {
            heights[i] = route.at(from + (to - from) * i / count).elevation();
            if (detail) {
                low = Math.min(low, heights[i]);
                high = Math.max(high, heights[i]);
            }
        }
        if (high - low < 5) { high += 2.5; low -= 2.5; }
        for (int i = 0; i <= count; i++) {
            double fraction = i / (double) count;
            float x = (float) (margin + fraction * width);
            float y = y(heights[i], low, high, height, margin);
            if (i == 0) line.moveTo(x, y);
            else line.lineTo(x, y);
        }
        fill.set(line);
        fill.lineTo(width + margin, height + margin);
        fill.lineTo(margin, height + margin);
        fill.close();
        paint.setColor(0x39e5e5e5);
        canvas.drawPath(fill, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(RideColors.ACCENT);
        paint.setStrokeWidth(1.7f * density);
        canvas.drawPath(line, paint);
        paint.setStyle(Paint.Style.FILL);
        float x = (float) (margin + Math.min(1, (distance - from) / (to - from)) * width);
        canvas.drawCircle(x, y(route.at(distance).elevation(), low, high, height, margin), 3.5f * density, paint);
    }

    private static float y(double elevation, double min, double max, float height, float margin) {
        return (float) (margin + height * (1 - (elevation - min) / (max - min)));
    }
}
