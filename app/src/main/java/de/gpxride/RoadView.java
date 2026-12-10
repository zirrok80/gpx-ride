package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import java.util.List;

final class RoadView extends FrameLayout {
    enum PreparedScene {
        FREIBURG("freiburg", "Freiburg in 3D", 47.99535, 7.837275),
        EBRINGEN("ebringen", "Bergstrecke in 3D", 47.9533, 7.7874);

        final String directory, title;
        final double originLat, originLon;

        PreparedScene(String directory, String title, double originLat, double originLon) {
            this.directory = directory;
            this.title = title;
            this.originLat = originLat;
            this.originLon = originLon;
        }

        String asset(String file) { return directory + "/" + file; }
        String rideId() { return directory + "-3d"; }
    }

    interface Scene {
        View view();
        void active(boolean visible);
        boolean ready();
        void close();
    }

    private static final float HORIZON = 0.43f;
    private static final double EYE_HEIGHT = 1.55;
    private static final double HALF_ROAD_WIDTH = 2.7;
    private static final double LANE_OFFSET = 1.05;
    private static final double ELEVATION_SCALE = 1.6;
    private static final double DASH_SPACING = 10;
    private static final double DASH_LENGTH = 3.2;
    private static final long UPDATE_INTERVAL_MS = 200;
    private static final int HAZE = 0xffadbfb9;
    private static final double NEAR_PLANE = 0.75;
    private static final int ASPHALT = 0xff34393d;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path strip = new Path();
    private final RoadProfile profile = new RoadProfile();
    private final RoadCockpit cockpit = new RoadCockpit();
    private final double[] cornersX = new double[4];
    private final double[] cornersY = new double[4];
    private final double[] cornersZ = new double[4];
    private List<RoadJunctions.Junction> junctions = List.of();
    private Shader sky;
    private Shader ground;
    private float focal, horizon, center;
    private Route route;
    private double distance;
    private double previousDistance;
    private boolean running;
    private long updatedAt;
    private PreparedScene preparedScene;
    private boolean attemptedScene;
    private Scene scene;

    RoadView(Context context) {
        super(context);
        setWillNotDraw(false);
        setContentDescription("Straßenansicht aus der Fahrerperspektive");
    }

    void route(Route selected, PreparedScene prepared) {
        close();
        route = selected;
        preparedScene = prepared;
        attemptedScene = false;
        junctions = List.of();
        progress(0, false);
        invalidate();
    }

    void show(boolean visible) {
        setVisibility(visible ? VISIBLE : GONE);
        if (visible && preparedRoute() && !attemptedScene) {
            attemptedScene = true;
            scene = FilamentRoadScene.create(getContext(), route, preparedScene,
                () -> positionAt(SystemClock.uptimeMillis()));
            if (scene != null) {
                addView(scene.view(), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                scene.active(isShown() && getWindowVisibility() == VISIBLE);
            }
        }
    }

    boolean preparedRoute() { return preparedScene != null; }
    boolean hasScene() { return scene != null; }

    void close() {
        if (scene == null) return;
        scene.close();
        removeView(scene.view());
        scene = null;
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (scene != null) scene.active(visible);
    }

    void junctions(List<RoadJunctions.Junction> selected) {
        junctions = selected;
        invalidate();
    }

    void progress(double meters, boolean active) {
        if (!active && !running && meters == distance) return;
        long now = SystemClock.uptimeMillis();
        previousDistance = active && meters >= distance ? positionAt(now) : meters;
        distance = meters;
        updatedAt = now;
        running = active;
        if (isShown()) invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width <= 0 || height <= 0) return;
        focal = Math.min(width, height);
        horizon = height * HORIZON;
        center = width * 0.5f;
        sky = new LinearGradient(0, 0, 0, horizon,
            new int[] {0xff365569, 0xff7796a2, HAZE}, null, Shader.TileMode.CLAMP);
        ground = new LinearGradient(0, horizon, 0, height,
            new int[] {0xff778983, 0xff46534a, 0xff354239}, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (route == null || sky == null || scene != null && scene.ready()) return;
        long now = SystemClock.uptimeMillis();
        double meters = positionAt(now);
        profile.sample(route, meters);
        paint.setShader(sky);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        float groundTop = horizon;
        for (int i = 1; i < profile.count; i++) {
            double depth = profile.depth[i];
            if (depth < 8 || Math.abs(profile.lateral[i]) > depth * getWidth() / (2 * focal) + 4) continue;
            groundTop = Math.min(groundTop, projectY(profile.rise[i], depth));
        }
        paint.setShader(ground);
        canvas.drawRect(0, groundTop, getWidth(), getHeight(), paint);
        paint.setShader(null);
        drawJunctions(canvas, meters);
        drawRoad(canvas, meters);

        if (running && distance != previousDistance && now - updatedAt < UPDATE_INTERVAL_MS) {
            postInvalidateOnAnimation();
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (route != null) cockpit.draw(canvas, getWidth(), getHeight());
    }

    private double positionAt(long now) {
        double fraction = Math.min(1, (now - updatedAt) / (double) UPDATE_INTERVAL_MS);
        return previousDistance + (distance - previousDistance) * fraction;
    }

    private void drawRoad(Canvas canvas, double meters) {
        for (int near = profile.count - 2; near >= 0; near--) {
            int far = near + 1;
            float fog = fogAt(profile.depth[far]);
            double start = meters + profile.offset[near];
            double end = meters + profile.offset[far];
            boolean junction = nearJunction((start + end) / 2);
            if (!junction) band(canvas, near, 0, 1.02, -1.12, 1.12, fogged(0xff85877c, fog));
            band(canvas, near, 0, 1.04, -1, 1, fogged(ASPHALT, fog));
            if (junction) {
                band(canvas, near, 0, 1.02, -0.035, 0.035, fogged(0xffa4c1ae, fog));
                continue;
            }
            int edge = fogged(0xffc7c7b9, fog);
            band(canvas, near, 0, 1.02, -0.96, -0.925, edge);
            band(canvas, near, 0, 1.02, 0.925, 0.96, edge);

            double firstDash = Math.floor(start / DASH_SPACING) * DASH_SPACING;
            for (double dash = firstDash; dash < end; dash += DASH_SPACING) {
                double head = Math.max(start, dash);
                double tail = Math.min(end, dash + DASH_LENGTH);
                if (tail > head) {
                    band(canvas, near, (head - start) / (end - start),
                        (tail - start) / (end - start), -0.024, 0.024, edge);
                }
            }
        }
    }

    private boolean nearJunction(double meters) {
        for (int i = 0; i < junctions.size(); i++) {
            var junction = junctions.get(i);
            if (junction.meters() > meters + 5) break;
            if (junction.segment() == profile.segment && Math.abs(junction.meters() - meters) <= 5) return true;
        }
        return false;
    }

    private void drawJunctions(Canvas canvas, double meters) {
        for (int i = junctions.size() - 1; i >= 0; i--) {
            var junction = junctions.get(i);
            double offset = junction.meters() - meters;
            if (offset < -RoadJunctions.ARM_LENGTH || profile.count < 2) break;
            if (offset > RoadProfile.LOOK_AHEAD || junction.segment() != profile.segment) continue;
            int far = 1;
            while (far < profile.count - 1 && profile.offset[far] < offset) far++;
            int near = far - 1;
            if (offset > profile.offset[far]) continue;
            double fraction = (offset - profile.offset[near]) / (profile.offset[far] - profile.offset[near]);
            double x = lerp(profile.lateral[near], profile.lateral[far], fraction);
            double z = lerp(profile.depth[near], profile.depth[far], fraction);
            double y = lerp(profile.rise[near], profile.rise[far], fraction);
            int color = fogged(ASPHALT, fogAt(z));
            for (var arm : junction.arms()) {
                var points = arm.points();
                for (int end = points.size() - 1; end > 0; end--) {
                    var a = points.get(end - 1);
                    var b = points.get(end);
                    double x1 = x + profile.x(a.east(), a.north());
                    double z1 = z + profile.z(a.east(), a.north());
                    double x2 = x + profile.x(b.east(), b.north());
                    double z2 = z + profile.z(b.east(), b.north());
                    double length = Math.hypot(x2 - x1, z2 - z1);
                    if (length < 0.1) continue;
                    double nx = (z2 - z1) * arm.halfWidth() / length;
                    double nz = (x1 - x2) * arm.halfWidth() / length;
                    crossSection(0, 1, x1, y, z1, nx, nz, -1, 1);
                    crossSection(3, 2, x2 + (x2 - x1) * 0.06, y, z2 + (z2 - z1) * 0.06, nx, nz, -1, 1);
                    polygon(canvas, color);
                }
            }
        }
    }

    private void band(Canvas canvas, int near, double from, double to, double left, double right, int color) {
        roadSection(0, 1, near, from, left, right);
        roadSection(3, 2, near, to, left, right);
        polygon(canvas, color);
    }

    private void roadSection(int leftIndex, int rightIndex, int near, double fraction, double left, double right) {
        int far = near + 1;
        crossSection(leftIndex, rightIndex,
            lerp(profile.lateral[near], profile.lateral[far], fraction),
            lerp(profile.rise[near], profile.rise[far], fraction),
            lerp(profile.depth[near], profile.depth[far], fraction),
            HALF_ROAD_WIDTH * lerp(profile.normalX[near], profile.normalX[far], fraction),
            HALF_ROAD_WIDTH * lerp(profile.normalZ[near], profile.normalZ[far], fraction), left, right);
    }

    private void crossSection(int a, int b, double x, double y, double z, double nx, double nz,
            double left, double right) {
        cornersX[a] = x + nx * left;
        cornersX[b] = x + nx * right;
        cornersY[a] = cornersY[b] = y;
        cornersZ[a] = z + nz * left;
        cornersZ[b] = z + nz * right;
    }

    private void polygon(Canvas canvas, int color) {
        strip.rewind();
        int vertices = 0;
        // Clip each edge at the camera's near plane before applying perspective.
        for (int i = 0, previous = 3; i < 4; previous = i++) {
            boolean visible = cornersZ[i] >= NEAR_PLANE;
            if (visible != (cornersZ[previous] >= NEAR_PLANE)) {
                double f = (NEAR_PLANE - cornersZ[previous]) / (cornersZ[i] - cornersZ[previous]);
                projectedVertex(vertices++, lerp(cornersX[previous], cornersX[i], f),
                    lerp(cornersY[previous], cornersY[i], f), NEAR_PLANE);
            }
            if (visible) projectedVertex(vertices++, cornersX[i], cornersY[i], cornersZ[i]);
        }
        if (vertices < 3) return;
        strip.close();
        paint.setColor(color);
        canvas.drawPath(strip, paint);
    }

    private void projectedVertex(int index, double x, double y, double z) {
        float screenX = (float) (center + focal * (x - LANE_OFFSET) / z);
        float screenY = projectY(y, z);
        if (index == 0) strip.moveTo(screenX, screenY);
        else strip.lineTo(screenX, screenY);
    }

    private float projectY(double y, double z) {
        return (float) (horizon + focal * (EYE_HEIGHT - ELEVATION_SCALE * y) / z);
    }

    private static float fogAt(double depth) {
        double z = Math.max(0, depth);
        return (float) (0.72 * z / (z + 35));
    }

    private static double lerp(double a, double b, double fraction) {
        return a + (b - a) * fraction;
    }

    private static int fogged(int color, float fraction) {
        return Color.rgb((int) lerp(Color.red(color), Color.red(HAZE), fraction),
            (int) lerp(Color.green(color), Color.green(HAZE), fraction),
            (int) lerp(Color.blue(color), Color.blue(HAZE), fraction));
    }
}
