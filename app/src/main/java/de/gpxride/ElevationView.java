package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.function.Consumer;

final class ElevationView extends View {
    private static final double MODERATE_GRADE = 5;
    private static final double STEEP_GRADE = 10;
    private static final int[] GRADE_COLORS = {RideColors.ACCENT, 0xfff4cc4e, 0xffff676c};

    private static int gradeBand(double grade) {
        return grade >= STEEP_GRADE ? 2 : grade >= MODERATE_GRADE ? 1 : 0;
    }

    static int gradeColor(double grade) {
        return GRADE_COLORS[gradeBand(grade)];
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] lines = {new Path(), new Path(), new Path()};
    private final Path[] fills = {new Path(), new Path(), new Path()};
    private final double[] heights = new double[381];
    private Route route;
    private java.util.List<Segments.Section> sections = java.util.List.of();

    void segments(java.util.List<Segments.Section> value) {
        sections = value;
        invalidate();
    }
    private double min;
    private double max;
    private double distance;
    private boolean detail;
    private record Pin(Segments.Section section, float x, float y, float radius) {}
    private final ArrayList<Pin> pins = new ArrayList<>();
    private final Path pinShape = new Path();
    private Consumer<Segments.Section> onPin;
    private Segments.Section pressed;

    void startPins(Consumer<Segments.Section> listener) {
        onPin = listener;
        setClickable(true);
        invalidate();
    }

    private Segments.Section pinAt(float x, float y) {
        double nearest = 22 * getResources().getDisplayMetrics().density;
        Segments.Section result = null;
        for (Pin pin : pins) {
            double delta = Math.hypot(pin.x - x, pin.y - y);
            if (delta < nearest) {
                nearest = delta;
                result = pin.section;
            }
        }
        return result;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (onPin == null) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                pressed = pinAt(event.getX(), event.getY());
                return pressed != null;
            }
            case MotionEvent.ACTION_UP -> {
                if (pressed != null && pressed == pinAt(event.getX(), event.getY())) performClick();
                pressed = null;
            }
            case MotionEvent.ACTION_CANCEL -> pressed = null;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (onPin == null || pins.isEmpty()) return false;
        onPin.accept(pressed != null ? pressed : pins.get(0).section);
        return true;
    }

    ElevationView(Context context) {
        super(context);
        detail(false);
    }

    void route(Route value) {
        route = value;
        distance = 0;
        if (value == null) {
            pins.clear();
            invalidate();
            return;
        }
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
        pins.clear();
        float margin = (onPin == null ? 4 : 9) * density;
        float headroom = onPin == null ? 0 : 13 * density;
        float height = getHeight() - margin - 4 * density - headroom;
        float width = getWidth() - 2 * margin;
        if (width <= 0 || height <= 0) return;
        canvas.save();
        canvas.translate(0, headroom);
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
        for (var section : sections) {
            if (section.end() < from || section.start() > to) continue;
            float left = margin + (float) ((section.start() - from) / (to - from) * width);
            if (onPin != null) {
                if (section.start() < distance) continue;
                // Interpolate on the drawn line, even when the profile is heavily sampled.
                double index = (section.start() - from) / step;
                int i = Math.min(count - 1, (int) index);
                double level = heights[i] + (index - i) * (heights[i + 1] - heights[i]);
                float tip = headroom + y(level, low, high, height, margin);
                float radius = (pins.isEmpty() ? 7.5f : 5.7f) * density;
                pins.add(new Pin(section, left, tip - 1.65f * radius, radius));
                continue;
            }
            // The editor still needs both boundaries of the selected interval.
            float right = margin + (float) ((section.end() - from) / (to - from) * width);
            paint.setColor(section.type().color);
            canvas.drawRect(Math.max(margin, left), 0, Math.min(margin + width, right), density * 3, paint);
            if (left >= margin) canvas.drawLine(left, 0, left, height + margin, paint);
            paint.setColor(RideColors.INK);
            if (right <= width + margin) canvas.drawLine(right, 0, right, height + margin, paint);
        }
        paint.setColor(RideColors.ACCENT);
        float x = (float) (margin + Math.min(1, (distance - from) / (to - from)) * width);
        canvas.drawCircle(x, y(route.at(distance).elevation(), low, high, height, margin), 3.5f * density, paint);
        canvas.restore();
        // Draw the next start last so it remains visible on dense routes.
        for (int i = pins.size() - 1; i >= 0; i--) drawPin(canvas, pins.get(i), density);
    }

    private void drawPin(Canvas canvas, Pin pin, float density) {
        float r = pin.radius;
        canvas.save();
        canvas.translate(pin.x, pin.y);
        pinShape.rewind();
        pinShape.moveTo(0, 1.65f * r);
        pinShape.cubicTo(-0.4f * r, r, -r, 0.65f * r, -r, 0);
        pinShape.arcTo(-r, -r, r, r, 180, 180, false);
        pinShape.cubicTo(r, 0.65f * r, 0.4f * r, r, 0, 1.65f * r);
        pinShape.close();
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(1.8f * density);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(RideColors.SURFACE);
        canvas.drawPath(pinShape, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pin.section.type().color);
        canvas.drawPath(pinShape, paint);
        paint.setColor(RideColors.SURFACE);
        canvas.drawCircle(0, 0, 0.39f * r, paint);
        canvas.restore();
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
            int band = gradeBand(grade);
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
