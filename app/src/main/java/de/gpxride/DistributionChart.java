package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

final class DistributionChart extends View {
    private record Band(int lower, int color) {}
    private interface Ranges { long timeBetween(int from, int to); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Band> bands;
    private final String unit;
    private final long[] bars;
    private final int start, end, barSize, tickSize;
    private final long tickTime, maxTime;
    private final BiConsumer<DistributionChart, Integer> onSelection;
    private final GestureDetector gestures;
    private final float density;
    private final float labelSize;
    private int selected;
    private float left, right, top, bottom;

    static DistributionChart power(Context context, PowerDistribution distribution, PowerZones zones,
                                   BiConsumer<DistributionChart, Integer> onSelection) {
        List<Band> bands = new ArrayList<>();
        if (zones != null) {
            for (int i = 0; i < zones.count(); i++) bands.add(new Band(zones.lower(i), PowerZones.zone(zones.count(), i).color()));
        }
        int bin = PowerDistribution.BIN_WATTS;
        return new DistributionChart(context, 0, distribution.bins() * bin, bin, 50, "W",
            "Leistungsverteilung nach Watt", bands, (from, to) -> distribution.timeInBins(from / bin, to / bin), onSelection);
    }

    static DistributionChart heartRate(Context context, HeartRateDistribution distribution, HeartRateZones zones,
                                       BiConsumer<DistributionChart, Integer> onSelection) {
        List<Band> bands = new ArrayList<>();
        if (zones != null) {
            for (int i = 0; i < HeartRateZones.ZONES.size(); i++) {
                bands.add(new Band(zones.lower(i), HeartRateZones.ZONES.get(i).color()));
            }
        }
        int from = Math.max(0, (distribution.minimum() - 10) / 10 * 10);
        int max = distribution.maximum();
        int to = zones == null ? max + 10 : Math.max(max + 10, Math.min(zones.maximum, max + 80));
        return new DistributionChart(context, from, to, 5, 10, "bpm",
            "Herzfrequenzverteilung nach Schlägen pro Minute", bands, distribution::timeBetween, onSelection);
    }

    private DistributionChart(Context context, int start, int upper, int binSize, int minTick, String unit,
                              String description, List<Band> bands, Ranges ranges,
                              BiConsumer<DistributionChart, Integer> onSelection) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        labelSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics());
        this.bands = bands;
        this.unit = unit;
        this.start = start;
        this.onSelection = onSelection;
        setFocusable(true);
        setContentDescription(description);
        int observedRange = upper - start;
        int group = 1;
        while (observedRange > group * binSize * 24) group *= 2;
        barSize = group * binSize;
        int step = Math.max(minTick, barSize);
        while (observedRange > step * 5) step *= 2;
        tickSize = step;
        end = start + (observedRange + step - 1) / step * step;
        bars = new long[(end - start) / barSize];
        for (int i = 0; i < bars.length; i++) {
            bars[i] = ranges.timeBetween(lower(i), lower(i) + barSize);
            if (bars[i] > bars[selected]) selected = i;
        }
        tickTime = timeStep(bars[selected]);
        maxTime = (bars[selected] + tickTime - 1) / tickTime * tickTime;
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent event) {
                if (right <= left || event.getX() < left || event.getX() >= right
                    || event.getY() < top || event.getY() > bottom) return false;
                select((int) ((event.getX() - left) * bars.length / (right - left)));
                performClick();
                return true;
            }
        });
    }

    int selectedBar() { return selected; }
    int lower(int bar) { return start + bar * barSize; }
    int upper(int bar) { return lower(bar) + barSize - 1; }
    long timeInBar(int bar) { return bars[bar]; }

    @Override public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int step = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            select(Math.max(0, Math.min(bars.length - 1, selected + step)));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setScrollable(bars.length > 1);
        if (selected > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (selected + 1 < bars.length) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && selected + 1 < bars.length) {
            select(selected + 1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && selected > 0) {
            select(selected - 1);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    private void select(int bar) {
        selected = bar;
        onSelection.accept(this, bar);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setTextSize(labelSize);
        String endLabel = end + " " + unit;
        left = paint.measureText(timeLabel(maxTime)) + 8 * density;
        right = getWidth() - paint.measureText(endLabel) / 2 - 2 * density;
        top = paint.getTextSize();
        bottom = getHeight() - 2 * paint.getTextSize();
        if (right <= left || bottom <= top) return;

        for (int i = 0; i < bands.size(); i++) {
            Band band = bands.get(i);
            if (band.lower() >= end) break;
            int upper = i + 1 == bands.size() ? end : Math.min(bands.get(i + 1).lower(), end);
            if (upper <= start) continue;
            paint.setColor((band.color() & 0x00ffffff) | 0x38000000);
            canvas.drawRect(x(Math.max(start, band.lower())), top, x(upper), bottom, paint);
        }
        paint.setTextAlign(Paint.Align.RIGHT);
        for (long time = 0; time <= maxTime; time += tickTime) {
            float y = bottom - (bottom - top) * (time / (float) maxTime);
            paint.setColor(RideColors.OUTLINE);
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(RideColors.DIM);
            canvas.drawText(timeLabel(time), left - 5 * density, y + paint.getTextSize() / 3, paint);
        }
        float barInset = Math.min(density, (right - left) / bars.length / 4);
        for (int i = 0; i < bars.length; i++) {
            if (bars[i] == 0) continue;
            paint.setColor(i == selected ? 0xffffae70 : RideColors.INK);
            float y = bottom - (bottom - top) * (bars[i] / (float) maxTime);
            canvas.drawRect(x(lower(i)) + barInset, y, x(lower(i) + barSize) - barInset, bottom, paint);
        }
        paint.setColor(RideColors.DIM);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int value = start; value <= end; value += tickSize) {
            canvas.drawText(value == end ? endLabel : String.valueOf(value),
                x(value), bottom + 1.4f * paint.getTextSize(), paint);
        }
    }

    private float x(int value) {
        return left + (right - left) * (value - start) / (end - start);
    }

    private static long timeStep(long max) {
        double target = max / 4_000.0;
        long base = 1;
        while (target > 10 * base) base *= 10;
        return 1_000 * base * (target <= base ? 1 : target <= 2 * base ? 2 : target <= 5 * base ? 5 : 10);
    }

    private static String timeLabel(long milliseconds) {
        long seconds = milliseconds / 1_000;
        return String.format(Locale.GERMANY, "%d:%02d", seconds / 60, seconds % 60);
    }
}
