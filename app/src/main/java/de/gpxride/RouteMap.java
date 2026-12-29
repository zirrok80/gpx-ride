package de.gpxride;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.http.HttpResponseCache;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class RouteMap extends View {
    private static final int LINE = 0xff373737;
    private static final double MAX_LAT = 85.05112878;
    private static final int TILE = 256;
    private static final int MIN_ZOOM = 3;
    private static final int MAX_ZOOM = 18;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path track = new Path();
    private final Path bicycle = bicycleIcon();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> images = new LruCache<>(45);
    private final Map<String, Long> failures = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final GestureDetector drag;
    private final ScaleGestureDetector pinch;
    private final float density;
    private final double tileSize;
    private Route route;
    private Route.Location position;
    private Route.Location comparisonPosition;
    private List<Segments.Section> sections = List.of();

    void segments(List<Segments.Section> value) {
        if (sections == value) return;
        sections = value;
        invalidate();
    }

    private void marker(Canvas canvas, int meters, String label, int color) {
        var p = route.at(meters);
        float x = screenX(p.lon()), y = screenY(p.lat());
        paint.setColor(RideColors.BACKGROUND);
        canvas.drawCircle(x, y, 10 * density, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, 8 * density, paint);
        paint.setColor(RideColors.BACKGROUND);
        paint.setTextSize(11 * density);
        canvas.drawText(label, x - paint.measureText(label) / 2, y + 4 * density, paint);
    }
    private double distance;
    private boolean follow;
    private boolean touched;
    private int zoom = 12;
    private double centerX = worldX(7.86);
    private double centerY = worldY(47.96);
    private double cumulativeScale = 1;

    RouteMap(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        tileSize = TILE * Math.max(1, density * 0.8);
        setContentDescription("Streckenkarte");
        try {
            if (HttpResponseCache.getInstalled() == null) {
                HttpResponseCache.install(new File(context.getCacheDir(), "map-http"), 32L * 1024 * 1024);
            }
        } catch (IOException ignored) {
            // The route overlay remains available if tiles cannot be cached.
        }

        drag = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (!pinch.isInProgress()) {
                    follow = false;
                    touched = true;
                    centerX = normalized(centerX + dx / worldSize());
                    centerY = bound(centerY + dy / worldSize(), 0, 1);
                    invalidate();
                }
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                zoomBy(1, e.getX(), e.getY());
                return true;
            }
        });

        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                cumulativeScale = 1;
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector detector) {
                cumulativeScale *= detector.getScaleFactor();
                if (cumulativeScale > 1.48 || cumulativeScale < 0.68) {
                    zoomBy(cumulativeScale > 1 ? 1 : -1, detector.getFocusX(), detector.getFocusY());
                    cumulativeScale = 1;
                }
                return true;
            }
        });
    }

    void route(Route selected) {
        route = selected;
        distance = 0;
        position = selected == null ? null : selected.at(0);
        sections = List.of();
        invalidate();
        comparisonPosition = null;
        fit();
    }

    void comparison(double meters) {
        Route.Location next = route != null && Double.isFinite(meters) ? route.at(meters) : null;
        if (java.util.Objects.equals(comparisonPosition, next)) return;
        comparisonPosition = next;
        invalidate();
    }

    void progress(double meters) {
        if (route == null) return;
        distance = meters;
        position = route.at(meters);
        if (follow) {
            centerX = worldX(position.lon());
            centerY = worldY(position.lat());
        }
        invalidate();
    }

    void follow() {
        if (position == null) return;
        follow = true;
        touched = false;
        zoom = Math.max(zoom, 15);
        progress(distance);
    }

    void fit() {
        follow = false;
        touched = false;
        if (route == null || getWidth() == 0 || getHeight() == 0) return;
        double origin = worldX(route.points.get(0).lon());
        double minX = 0, maxX = 0, minY = 1, maxY = 0;
        for (Route.Point p : route.points) {
            double px = wrapped(worldX(p.lon()) - origin);
            double py = worldY(p.lat());
            minX = Math.min(minX, px);
            maxX = Math.max(maxX, px);
            minY = Math.min(minY, py);
            maxY = Math.max(maxY, py);
        }
        centerX = normalized(origin + (minX + maxX) / 2);
        centerY = (minY + maxY) / 2;
        zoom = MAX_ZOOM;
        double padding = 70 * density;
        while (zoom > MIN_ZOOM && (worldSize() * (maxX - minX) > Math.max(1, getWidth() - padding)
                                || worldSize() * (maxY - minY) > Math.max(1, getHeight() - padding))) {
            zoom--;
        }
        invalidate();
    }

    private void zoomBy(int steps, double focusX, double focusY) {
        int next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom + steps));
        if (next == zoom) return;
        double offsetX = focusX - getWidth() / 2.0;
        double offsetY = focusY - getHeight() / 2.0;
        double old = worldSize();
        zoom = next;
        follow = false;
        touched = true;
        centerX = normalized(centerX + offsetX / old - offsetX / worldSize());
        centerY = bound(centerY + offsetY / old - offsetY / worldSize(), 0, 1);
        invalidate();
    }

    void zoomBy(int steps) { zoomBy(steps, getWidth() / 2.0, getHeight() / 2.0); }

    @Override public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        drag.onTouchEvent(event);
        return true;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (!follow && !touched) fit();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(RideColors.INSET);
        if (route == null) return;
        paint.setStyle(Paint.Style.FILL);
        double cornerX = centerX * worldSize() - getWidth() / 2.0;
        double cornerY = centerY * worldSize() - getHeight() / 2.0;
        int tileCount = 1 << zoom;
        int startColumn = (int) Math.floor(cornerX / tileSize);
        int startRow = (int) Math.floor(cornerY / tileSize);
        int endColumn = (int) Math.floor((cornerX + getWidth() - 1) / tileSize);
        int endRow = (int) Math.floor((cornerY + getHeight() - 1) / tileSize);
        for (int tileY = Math.max(0, startRow); tileY <= Math.min(tileCount - 1, endRow); tileY++) {
            for (int tileX = startColumn; tileX <= endColumn; tileX++) {
                String key = zoom + "/" + Math.floorMod(tileX, tileCount) + "/" + tileY;
                float px = (float) Math.floor(tileX * tileSize - cornerX);
                float py = (float) Math.floor(tileY * tileSize - cornerY);
                var rect = new RectF(px, py, (float) Math.ceil(px + tileSize), (float) Math.ceil(py + tileSize));
                Bitmap bitmap = images.get(key);
                if (bitmap == null) {
                    requestTile(key);
                    paint.setColor(RideColors.OUTLINE);
                    canvas.drawLine(px, py, rect.right, py, paint);
                    canvas.drawLine(px, py, px, rect.bottom, paint);
                } else {
                    canvas.drawBitmap(bitmap, null, rect, paint);
                }
            }
        }
        track.rewind();
        int lastSegment = -1;
        float previousX = 0, previousY = 0;
        for (Route.Point p : route.points) {
            float px = screenX(p.lon());
            float py = screenY(p.lat());
            if (p.segment() != lastSegment || Math.abs(px - previousX) > worldSize() / 2) {
                track.moveTo(px, py);
            } else if (Math.abs(px - previousX) + Math.abs(py - previousY) > 0.7f || p.meters() == route.length) {
                track.lineTo(px, py);
            } else {
                continue;
            }
            lastSegment = p.segment();
            previousX = px;
            previousY = py;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(RideColors.INK);
        paint.setStrokeWidth(7 * density);
        canvas.drawPath(track, paint);
        paint.setColor(LINE);
        paint.setStrokeWidth(4 * density);
        canvas.drawPath(track, paint);
        paint.setStyle(Paint.Style.FILL);
        Route.Point end = route.points.get(route.points.size() - 1);
        paint.setColor(RideColors.BACKGROUND);
        float finishX = screenX(end.lon());
        float finishY = screenY(end.lat());
        canvas.drawCircle(finishX, finishY, 5 * density, paint);
        paint.setColor(RideColors.INK);
        canvas.drawCircle(finishX, finishY, 2 * density, paint);
        for (var section : sections) {
            marker(canvas, section.start(), "S", section.type().color);
        }
        if (comparisonPosition != null) {
            float comparisonX = screenX(comparisonPosition.lon());
            float comparisonY = screenY(comparisonPosition.lat());
            paint.setColor(0xff362846);
            canvas.drawCircle(comparisonX, comparisonY, 14 * density, paint);
            paint.setColor(RideColors.GHOST);
            canvas.drawCircle(comparisonX, comparisonY, 11 * density, paint);
        }
        if (position != null) {
            drawRider(canvas, screenX(position.lon()), screenY(position.lat()));
        }
    }

    private void drawRider(Canvas canvas, float x, float y) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(density, density);
        paint.setColor(0x44373737);
        canvas.drawCircle(0, 0, 17, paint);
        paint.setColor(RideColors.BACKGROUND);
        canvas.drawCircle(0, 0, 10, paint);
        paint.setColor(RideColors.ACCENT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        canvas.drawPath(bicycle, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private static Path bicycleIcon() {
        Path icon = new Path();
        icon.addCircle(-5.6f, 2.3f, 3.2f, Path.Direction.CW);
        icon.addCircle(5.6f, 2.3f, 3.2f, Path.Direction.CW);

        icon.moveTo(-5.6f, 2.3f);
        icon.lineTo(-2.7f, -2.7f);
        icon.lineTo(3.1f, -2.7f);
        icon.lineTo(-0.5f, 2.3f);
        icon.close();
        icon.moveTo(-0.5f, 2.3f);
        icon.lineTo(-3.5f, -4.7f);
        icon.moveTo(-5, -4.7f);
        icon.lineTo(-2.4f, -4.7f);
        icon.moveTo(5.6f, 2.3f);
        icon.lineTo(2.2f, -5.2f);
        icon.lineTo(4.4f, -5.2f);
        return icon;
    }

    private void requestTile(String key) {
        if (executor.isShutdown() || loading.size() >= 16 || loading.contains(key)) return;
        long now = android.os.SystemClock.elapsedRealtime();
        Long retry = failures.get(key);
        if (retry != null && retry > now) return;
        loading.add(key);
        executor.execute(() -> {
            Bitmap bitmap = download(key);
            post(() -> {
                loading.remove(key);
                if (bitmap == null) {
                    if (failures.size() >= 150) failures.clear();
                    failures.put(key, android.os.SystemClock.elapsedRealtime() + 30_000);
                } else {
                    failures.remove(key);
                    images.put(key, bitmap);
                }
                invalidate();
            });
        });
    }

    private Bitmap download(String key) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL("https://tile.openstreetmap.org/" + key + ".png").openConnection();
            connection.setRequestProperty("User-Agent", "GPX Ride/0.1 (Android; de.gpxride)");
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(6_000);
            try (var stream = connection.getInputStream()) {
                return BitmapFactory.decodeStream(stream);
            }
        } catch (IOException e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    void close() {
        executor.shutdownNow();
        HttpResponseCache cache = HttpResponseCache.getInstalled();
        if (cache != null) cache.flush();
    }

    private double worldSize() { return tileSize * (1 << zoom); }
    private float screenX(double longitude) {
        return (float) (getWidth() / 2.0 + wrapped(worldX(longitude) - centerX) * worldSize());
    }
    private float screenY(double latitude) {
        return (float) (getHeight() / 2.0 + (worldY(latitude) - centerY) * worldSize());
    }
    private static double worldX(double longitude) { return normalized((longitude + 180) / 360); }
    private static double worldY(double latitude) {
        double lat = Math.toRadians(bound(latitude, -MAX_LAT, MAX_LAT));
        return (1 - Math.log(Math.tan(lat) + 1 / Math.cos(lat)) / Math.PI) / 2;
    }
    private static double bound(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
    private static double normalized(double x) { return x - Math.floor(x); }
    private static double wrapped(double x) { return x - Math.floor(x + 0.5); }
}
