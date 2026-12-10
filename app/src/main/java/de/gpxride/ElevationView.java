package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class ElevationView extends View {
    private static final double MODERATE_GRADE = 5;
    private static final double STEEP_GRADE = 10;
    private static final int[] GRADE_COLORS = {RideColors.ACCENT, 0xfff4cc4e, 0xffff676c};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] lines = {new Path(), new Path(), new Path()};
    private final Path[] fills = {new Path(), new Path(), new Path()};
    private final double[] heights = new double[381];
    private Route route;
    private double min;
    private double max;
    private double distance;
    private boolean detail;

    ElevationView(Context context) {
        super(context);
        detail(false);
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
        String scope = enabled ? "Höhenprofil für den nächsten Kilometer" : "Höhenprofil der ganzen Strecke";
        setContentDescription(scope + ". Gelb ab 5 Prozent, rot ab 10 Prozent Steigung.");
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
        int count = Math.max(2, Math.min(380, (int) (width / 2)));
        double from = detail ? Math.min(distance, Math.max(0, route.length - 1)) : 0;
        double to = detail ? Math.min(route.length, from + 1_000) : route.length;
        double step = (to - from) / count;
        double low = detail ? Double.POSITIVE_INFINITY : min;
        double high = detail ? Double.NEGATIVE_INFINITY : max;
        for (int i = 0; i <= count; i++) {
            heights[i] = route.at(from + step * i).elevation();
            if (detail) {
                low = Math.min(low, heights[i]);
                high = Math.max(high, heights[i]);
            }
        }
        if (high - low < 5) { high += 2.5; low -= 2.5; }
        makeProfile(from, step, count, low, high, width, height, margin);
        for (int i = 0; i < GRADE_COLORS.length; i++) {
            paint.setColor((GRADE_COLORS[i] & 0x00ffffff) | 0x39000000);
            canvas.drawPath(fills[i], paint);
        }
        paint.setStrokeWidth(1.7f * density);
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < GRADE_COLORS.length; i++) {
            paint.setColor(GRADE_COLORS[i]);
            canvas.drawPath(lines[i], paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(RideColors.ACCENT);
        float x = (float) (margin + Math.min(1, (distance - from) / (to - from)) * width);
        canvas.drawCircle(x, y(route.at(distance).elevation(), low, high, height, margin), 3.5f * density, paint);
    }

    private void makeProfile(double from, double step, int count, double low, double high,
                             float width, float height, float margin) {
        for (Path line : lines) line.rewind();
        for (Path fill : fills) fill.rewind();
        float bottom = margin + height;
        float previousX = margin;
        float previousY = y(heights[0], low, high, height, margin);
        float bandStart = margin;
        int previousBand = -1;
        for (int i = 1; i <= count; i++) {
            double start = from + step * (i - 1);
            // Use the display interval when it is wider than the usual 35 m grade window.
            double grade = step > 35 ? route.gradeBetween(start, start + step) : route.grade(start + step / 2);
            int band = grade >= STEEP_GRADE ? 2 : grade >= MODERATE_GRADE ? 1 : 0;
            if (band != previousBand) {
                if (previousBand >= 0) closeFill(fills[previousBand], bandStart, previousX, bottom);
                lines[band].moveTo(previousX, previousY);
                fills[band].moveTo(previousX, previousY);
                bandStart = previousX;
                previousBand = band;
            }
            float x = margin + width * i / count;
            float level = y(heights[i], low, high, height, margin);
            lines[band].lineTo(x, level);
            fills[band].lineTo(x, level);
            previousX = x;
            previousY = level;
        }
        closeFill(fills[previousBand], bandStart, previousX, bottom);
    }

    private static void closeFill(Path fill, float start, float end, float bottom) {
        fill.lineTo(end, bottom);
        fill.lineTo(start, bottom);
        fill.close();
    }

    private static float y(double elevation, double min, double max, float height, float margin) {
        return (float) (margin + height * (1 - (elevation - min) / (max - min)));
    }
}
