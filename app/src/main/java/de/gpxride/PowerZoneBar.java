package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class PowerZoneBar extends View {
    private final Paint paint = new Paint();
    private RideRecording recording;

    PowerZoneBar(Context context) {
        super(context);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void update(RideRecording activeRide) {
        if (activeRide == null || activeRide.powerZones == null || activeRide.measuredPowerTime() == 0) {
            recording = null;
            setVisibility(GONE);
            return;
        }
        recording = activeRide;
        setVisibility(VISIBLE);
        describeDistribution();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (recording == null) return;
        long total = recording.measuredPowerTime();
        long elapsed = 0;
        int left = 0;
        int count = recording.powerZones.count();
        for (int i = 0; i < count; i++) {
            elapsed += recording.timeInPowerZone(i);
            int right = (int) Math.round(getWidth() * (elapsed / (double) total));
            if (right > left) {
                paint.setColor(PowerZones.zone(count, i).color());
                canvas.drawRect(left, 0, right, getHeight(), paint);
            }
            left = right;
        }
    }

    private void describeDistribution() {
        StringBuilder description = new StringBuilder("Zeit in Leistungszonen");
        long total = recording.measuredPowerTime();
        int count = recording.powerZones.count();
        for (int i = 0; i < count; i++) {
            long time = recording.timeInPowerZone(i);
            if (time == 0) continue;
            description.append(", ").append(PowerZones.zone(count, i).name());
            description.append(' ').append(Math.round(100.0 * time / total)).append(" Prozent");
        }
        String value = description.toString();
        if (!value.equals(getContentDescription())) setContentDescription(value);
    }
}
