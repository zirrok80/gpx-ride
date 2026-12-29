package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;

final class WorkoutProfile extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Workout.Plan plan;
    private Workout.Summary result;
    private PowerZones zones;
    private long elapsed = -1;

    WorkoutProfile(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void show(Workout.Plan plan, Workout.Summary result, PowerZones zones) {
        this.plan = plan;
        this.result = result;
        this.zones = zones;
        progress(-1);
    }

    void progress(long elapsed) {
        this.elapsed = elapsed;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (plan == null) return;
        float width = getWidth();
        float bottom = getHeight() - dp(3);
        float scale = (bottom - dp(5)) / ceiling();
        float millisToPixels = width / plan.duration();
        long start = 0;
        for (int i = 0; i < plan.blocks().size(); i++) {
            var block = plan.blocks().get(i);
            long end = start + block.millis();
            float left = start * millisToPixels;
            float right = end * millisToPixels;
            float inset = Math.min(dp(1), (right - left) / 4);
            var summary = result == null ? null : result.blocks().get(i);
            int goal = summary == null
                ? (zones == null ? block.percentFtp() : block.watts(zones.ftp))
                : summary.target();
            boolean current = elapsed >= start && elapsed < end;
            paint.setColor(zones == null
                ? (current ? RideColors.ACCENT : 0xff376b51)
                : PowerZones.zone(zones.count(), zones.indexFor(goal)).color());
            canvas.drawRoundRect(left + inset, bottom - goal * scale, right - inset, bottom, dp(3), dp(3), paint);
            if (summary != null && summary.average() != null) {
                paint.setColor(RideColors.INK);
                float actual = bottom - summary.average() * scale;
                canvas.drawRect(left + inset, actual - dp(1), right - inset, actual + dp(1), paint);
            }
            start = end;
        }
        if (elapsed >= 0) {
            float x = Math.min(width - dp(1), Math.max(dp(1), elapsed * millisToPixels));
            paint.setColor(RideColors.INK);
            canvas.drawRect(x - dp(1), 0, x + dp(1), bottom, paint);
        }
    }

    private int ceiling() {
        int max = 1;
        for (int i = 0; i < plan.blocks().size(); i++) {
            if (result == null) {
                var block = plan.blocks().get(i);
                max = Math.max(max, zones == null ? block.percentFtp() : block.watts(zones.ftp));
            } else {
                var block = result.blocks().get(i);
                max = Math.max(max, block.target());
                if (block.average() != null) max = Math.max(max, block.average());
            }
        }
        return max;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    static final class Circuit extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path track = new Path();
        private final PathMeasure course = new PathMeasure();
        private final float[] position = new float[2];
        private double meters;
        private RoadView.Model model;

        Circuit(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void progress(double meters) {
            this.meters = meters;
            invalidate();
        }

        void course(RoadView.Model model) {
            this.model = model;
            rebuildPath();
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            rebuildPath();
        }

        private void rebuildPath() {
            int width = getWidth(), height = getHeight();
            float inset = getResources().getDisplayMetrics().density * 9;
            float halfWidth = Math.min(width / 2f - inset, height * 1.65f);
            track.reset();
            if (model != null && halfWidth > 0 && height > 2 * inset) {
                makeCircuitPath(width, height, inset);
            } else if (halfWidth > 0 && height > 2 * inset) {
                var bounds = new RectF(width / 2f - halfWidth, inset, width / 2f + halfWidth, height - inset);
                float radius = Math.min(bounds.height(), bounds.width()) / 2;
                track.addRoundRect(bounds, radius, radius, Path.Direction.CW);
            }
            course.setPath(track, true);
            invalidate();
        }

        private void makeCircuitPath(int width, int height, float inset) {
            double[] points = model.track();
            int stride = RoadView.Model.TRACK_STRIDE;
            double minX = points[0], maxX = points[0], minZ = points[2], maxZ = points[2];
            for (int i = stride; i < points.length; i += stride) {
                minX = Math.min(minX, points[i]);
                maxX = Math.max(maxX, points[i]);
                minZ = Math.min(minZ, points[i + 2]);
                maxZ = Math.max(maxZ, points[i + 2]);
            }
            double scale = Math.min((width - 2*inset) / (maxX - minX), (height - 2*inset) / (maxZ - minZ));
            double centerX = (minX + maxX) / 2, centerZ = (minZ + maxZ) / 2;
            for (int i = 0; i < points.length; i += stride) {
                float x = (float) (width / 2.0 + scale * (points[i] - centerX));
                float y = (float) (height / 2.0 + scale * (points[i+2] - centerZ));
                if (i == 0) track.moveTo(x, y);
                else track.lineTo(x, y);
            }
            track.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            float density = getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * density);
            paint.setColor(RideColors.OUTLINE);
            canvas.drawPath(track, paint);
            double length = model == null ? 1_000 : model.end();
            float progress = (float) (Workout.lapPosition(meters, length) / length);
            if (course.getPosTan(course.getLength() * progress, position, null)) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(RideColors.ACCENT);
                canvas.drawCircle(position[0], position[1], 5 * density, paint);
            }
        }
    }
}
