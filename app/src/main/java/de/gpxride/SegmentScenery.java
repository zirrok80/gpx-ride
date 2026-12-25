package de.gpxride;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Locale;

import de.gpxride.LocalRoadMesh.Paint;
import de.gpxride.LocalRoadMesh.Point;
import de.gpxride.Segments.Marker;

/** Standalone geometry in the same coordinates as the current road and rider. */
final class SegmentScenery {
    private static final Paint DARK = Paint.rgb(0x151b26);
    private static final Paint WHITE = Paint.rgb(0xffffff);
    private static final Paint STEEL = Paint.rgb(0x89949f);
    private static final int TILE = 512, ROW = 128;
    private final LocalRoadMesh mesh = new LocalRoadMesh();
    private final RoadView.Track track;
    private final Bitmap atlas;
    private final Canvas canvas;
    private final android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final int columns;
    private int tile;
    private Paint accent;
    private RoadView.TrackPoint origin;
    private double sin, cos, half, bank, station;
    private double[] preparedSlope;

    static ByteBuffer build(RoadView.Track track, List<Segments.Section> sections,
                            android.content.res.AssetManager files) throws Exception {
        var model = track.model();
        var markers = Segments.markers(track.route(), sections, model.start(), model.end());
        if (markers.isEmpty()) return null;
        var scenery = new SegmentScenery(track, markers.size());
        try {
            if (model.track() == null) {
                String file = model.asset().replace("model.glb", "crossfall.txt");
                try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(files.open(file)))) {
                    scenery.preparedSlope = reader.lines().mapToDouble(s -> Double.parseDouble(s) / 1000).toArray();
                }
            }
            for (var marker : markers) {
                if (Thread.currentThread().isInterrupted()) return null;
                scenery.place(marker);
            }
            var output = new ByteArrayOutputStream();
            if (!scenery.atlas.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Marker texture");
            byte[] binary = scenery.mesh.glb(new LocalRoadMesh.CachedScene(new double[0], false), output.toByteArray());
            ByteBuffer data = ByteBuffer.allocateDirect(binary.length);
            data.put(binary).flip();
            return data;
        } finally {
            scenery.atlas.recycle();
        }
    }

    private SegmentScenery(RoadView.Track track, int count) {
        this.track = track;
        columns = Math.min(4, count);
        atlas = Bitmap.createBitmap(columns * TILE, ((count + columns - 1) / columns) * ROW, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(atlas);
        canvas.drawColor(0xff101521);
        ink.setTextAlign(android.graphics.Paint.Align.CENTER);
        ink.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));
    }

    private void frame(double meters) {
        station = meters;
        origin = track.point(meters);
        if (preparedSlope == null) {
            bank = track.model().crossfall(meters);
        } else {
            double index = meters / track.route().length * (preparedSlope.length - 1);
            int i = Math.min((int) index, preparedSlope.length - 2);
            bank = preparedSlope[i] + (index - i) * (preparedSlope[i + 1] - preparedSlope[i]);
        }
        half = origin.width() > 0 ? Math.max(1.3, origin.width() / 2) : 2;
        double heading = track.heading(meters);
        if (!Double.isFinite(heading)) heading = 0;
        sin = Math.sin(heading);
        cos = Math.cos(heading);
    }

    private void place(Marker m) {
        frame(m.meters());
        accent = m.routeFinish() ? WHITE : Paint.rgb(m.section().type().color);
        if (m.gate()) gate(m);
        else {
            double x = half + 0.62;
            box(x, 0.2, 0, 0.08, 3.4, 0.08, STEEL);
            box(x, 1.63, 0, 1.37, 1.15, 0.11, DARK);
            label(m, x, 1.63, 0.062, 1.32, 1.10);
        }
        tile++;
    }

    private void gate(Marker m) {
        double span = Math.max(2.35, half + 0.5);
        for (int side : new int[]{-1, 1}) {
            double x = span * side;
            box(x, -0.5, 0, 0.84, 1.82, 1.15, DARK);
            box(x, 2.35, 0, 0.56, 4.65, 0.68, accent);
            box(x, 0.81, 0, 0.59, 0.82, 0.71, DARK);
            box(x, 1.28, 0, 0.6, 0.09, 0.72, WHITE);
            for (int i = 0; i < 3; i++) {
                double y = 2.2 + i * 0.38;
                quad(p(x - .23, y, .35), p(x + .23, y + .17, .35),
                    p(x + .23, y + .3, .35), p(x - .23, y + .13, .35), WHITE);
            }
        }
        double w = 2 * span + 0.68;
        box(0, 4.23, 0, w, 1.48, .82, DARK);
        box(0, 4.99, 0, w + .06, .12, .86, accent);
        box(0, 3.48, 0, w + .06, .1, .86, accent);
        label(m, 0, 4.23, .42, w - .05, 1.42);

        // Paint across the actual road, following the profile on either side of the timing line.
        int cells = m.finish() ? Math.max(8, 2 * (int) Math.round(half / .31)) : 1;
        for (int row = 0; row < 3; row++) {
            double z = (row - 1) * .31;
            for (int col = 0; col < cells; col++) {
                double x = half * (2.0 * col / cells - 1);
                double right = x + 2 * half / cells;
                Paint color = m.finish() ? ((row + col) % 2 == 0 ? WHITE : DARK) : row == 1 ? WHITE : accent;
                quad(asphalt(x, z - .155), asphalt(x, z + .155),
                    asphalt(right, z + .155), asphalt(right, z - .155), color);
            }
        }
        for (int d : new int[]{6, 12, 18, 24}) {
            double at = m.meters() - d;
            if (!track.model().covers(at) || (m.finish() && !m.routeFinish() && at <= m.section().start() + 2)
                    || track.route().at(at).segment() != track.route().at(m.meters()).segment()) continue;
            frame(at);
            for (int side : new int[]{-1, 1}) {
                double x = side * (half + .32);
                if (m.finish()) {
                    box(x, .42 + x * bank, 0, .1, 1.55, .1, STEEL);
                    box(x, .73 + x * bank, 0, .09, .78, 2.6, d % 12 == 0 ? accent : DARK);
                    box(x, 1.14 + x * bank, 0, .1, .055, 2.6, WHITE);
                } else {
                    double base = x * bank;
                    box(x, 1.2 + base, 0, .05, 3.2, .05, STEEL);
                    double edge = x + side * .52;
                    quad(p(x, base + 1, 0), p(edge, base + 1.18, 0),
                        p(edge, base + 2.55, 0), p(x, base + 2.82, 0), accent);
                    for (int i = 0; i < 3; i++) {
                        double y = base + 1.3 + i * .24;
                        quad(p(x, y, .01), p(edge, y + .18, .01),
                            p(edge, y + .26, .01), p(x, y + .08, .01), WHITE);
                    }
                }
                double edge = side * (half - .14);
                quad(asphalt(edge, 0), asphalt(edge, .48),
                    asphalt(edge - side * .64, 1.2), asphalt(edge - side * .64, .72), accent);
            }
        }
    }

    private Point asphalt(double x, double z) {
        return p(x, .065 + x * bank + track.point(station - z).y() - origin.y(), z);
    }

    // Local +X points right and +Z faces the approaching rider.
    private Point p(double x, double y, double z) {
        return new Point(origin.x() + x * cos - z * sin, origin.y() + y, origin.z() + x * sin + z * cos);
    }

    private void quad(Point a, Point b, Point c, Point d, Paint color) {
        mesh.triangle(a, b, c, color);
        mesh.triangle(a, c, d, color);
    }

    private void box(double x, double y, double z, double w, double h, double depth, Paint color) {
        double l = x - w / 2, r = x + w / 2, b = y - h / 2, t = y + h / 2;
        double near = z + depth / 2, far = z - depth / 2;
        Point a = p(l,b,near), c = p(r,b,near), e = p(r,t,near), g = p(l,t,near);
        Point j = p(l,b,far), k = p(r,b,far), n = p(r,t,far), q = p(l,t,far);
        quad(a,c,e,g,color);
        quad(k,j,q,n,color);
        quad(c,k,n,e,color);
        quad(j,a,g,q,color);
        quad(g,e,n,q,color);
        quad(j,k,c,a,color);
    }

    private void label(Marker m, double x, double y, double z, double w, double h) {
        int left = tile % columns * TILE, top = tile / columns * ROW;
        int width = m.gate() ? TILE : 156;
        canvas.save();
        canvas.translate(left, top);
        canvas.clipRect(0, 0, width, ROW);
        var s = m.section();
        int color = m.routeFinish() ? 0xffffffff : s.type().color;
        String kind = m.routeFinish() ? "" : s.type().label.toUpperCase(Locale.GERMANY);
        if (m.gate()) {
            for (int side : new int[]{0, TILE - 64}) {
                ink.setColor(color);
                canvas.drawRect(side, 0, side + 64, ROW, ink);
                if (m.finish()) {
                    for (int i = 0; i < 32; i++) {
                        int a = side + i % 4 * 16, b = i / 4 * 16;
                        ink.setColor((i + i / 4) % 2 == 0 ? 0xff101521 : 0xffffffff);
                        canvas.drawRect(a, b, a + 16, b + 16, ink);
                    }
                } else {
                    ink.setColor(0xff101521);
                    for (int i = 0; i < 3; i++) {
                        int b = 24 + 32 * i;
                        canvas.drawRect(side + 10, b, side + 54, b + 10, ink);
                    }
                }
            }
            if (m.routeFinish()) {
                text("ZIEL", 256, 90, 72, 356, 0xffffffff);
            } else {
                String info = s.length() + " m";
                if (s.type() == Segments.Type.KOM && track.route().hasElevation) {
                    info += String.format(Locale.GERMANY, "   /   %.1f %%", track.route().gradeBetween(s.start(), s.end()));
                }
                text(kind + (m.finish() ? "   ZIEL" : "   START"), 256, 58, 52, 356, 0xffffffff);
                text(s.name() + "   /   " + info, 256, 104, 34, 354, color);
            }
        } else {
            ink.setColor(color);
            canvas.drawRect(0, 0, width, 45, ink);
            text(m.finish() ? "ZIEL" : kind, width / 2, 35, 34, width - 18, 0xff101521);
            text(m.remaining() + " m", width / 2, 105, 50, width - 16, 0xffffffff);
        }
        canvas.restore();
        double l = x - w / 2, r = x + w / 2, t = y + h / 2, b = y - h / 2;
        int a = uv(p(l,t,z), left + 2, top + 2);
        int c = uv(p(l,b,z), left + 2, top + ROW - 2);
        int e = uv(p(r,b,z), left + width - 2, top + ROW - 2);
        int g = uv(p(r,t,z), left + width - 2, top + 2);
        mesh.roadFace(a,c,e);
        mesh.roadFace(a,e,g);
    }

    private void text(String value, int x, int baseline, int size, int width, int color) {
        ink.setTextSize(size);
        ink.setColor(color);
        ink.setTextScaleX(1);
        ink.setTextScaleX(Math.min(1, width / ink.measureText(value)));
        canvas.drawText(value, x, baseline, ink);
    }

    private int uv(Point p, double u, double v) {
        return mesh.vertex(p.x(), p.y(), p.z(), -sin, 0, cos, WHITE, u / atlas.getWidth(), v / atlas.getHeight());
    }
}
