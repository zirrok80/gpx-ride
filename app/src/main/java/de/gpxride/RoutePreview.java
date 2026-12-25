package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.nio.ByteBuffer;

/** A small, distance-sampled route and elevation trace, independent of display density. */
final class RoutePreview extends View {
    private static final int SAMPLES = 192;
    private static final int BYTES = SAMPLES * 4;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final byte[] samples;
    private final boolean elevation;

    static byte[] sample(Route route) {
        double[] x = new double[SAMPLES], y = new double[SAMPLES], z = new double[SAMPLES];
        int[] segment = new int[SAMPLES];
        double minX = 0, maxX = 0, minY = 0, maxY = 0, minZ = 0, maxZ = 0;
        var start = route.at(0);
        double scale = Math.cos(Math.toRadians(start.lat()));
        for (int i = 0; i < SAMPLES; i++) {
            var point = route.at(route.length * i / (SAMPLES - 1));
            x[i] = Math.IEEEremainder(point.lon() - start.lon(), 360) * scale;
            y[i] = start.lat() - point.lat();
            z[i] = start.elevation() - point.elevation();
            segment[i] = point.segment();
            minX = Math.min(minX, x[i]); maxX = Math.max(maxX, x[i]);
            minY = Math.min(minY, y[i]); maxY = Math.max(maxY, y[i]);
            minZ = Math.min(minZ, z[i]); maxZ = Math.max(maxZ, z[i]);
        }
        double size = Math.max(1e-10, Math.max(maxX - minX, maxY - minY));
        ByteBuffer data = ByteBuffer.allocate(BYTES);
        for (int i = 0; i < SAMPLES; i++) {
            data.put((byte) Math.round(254 * (x[i] - (maxX + minX) / 2) / size));
            data.put((byte) Math.round(254 * (y[i] - (maxY + minY) / 2) / size));
            data.put((byte) Math.round(254 * (z[i] - minZ) / Math.max(1, maxZ - minZ)));
            data.put((byte) (i == 0 || segment[i] != segment[i - 1] ? 1 : 0));
        }
        return data.array();
    }

    RoutePreview(Context context, byte[] samples, boolean elevation) {
        super(context);
        this.samples = samples;
        this.elevation = elevation;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(getResources().getDisplayMetrics().density * (elevation ? 1.4f : 2));
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(elevation ? 0xff92baf4 : RideColors.ACCENT);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        path.reset();
        if (samples == null || samples.length != BYTES) return;
        float unit = Math.min(w, h) * 0.76f / 254;
        for (int i = 0; i < SAMPLES; i++) {
            int k = i * 4;
            float x = elevation ? (float) i * w / (SAMPLES - 1) : w / 2f + unit * samples[k];
            float y = elevation ? h * (0.1f + 0.8f * (samples[k + 2] & 255) / 254)
                : h / 2f + unit * samples[k + 1];
            if (samples[k + 3] != 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawPath(path, paint);
    }
}
