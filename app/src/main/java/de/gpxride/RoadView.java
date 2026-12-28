package de.gpxride;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import java.io.File;

final class RoadView extends FrameLayout {
    static final class PreparedScene {
        static final PreparedScene
        FREIBURG = new PreparedScene("freiburg", "Freiburg in 3D", 47.99535, 7.837275),
        EBRINGEN = new PreparedScene("ebringen", "Bergstrecke in 3D", 47.9533, 7.7874),
        WERNE = new PreparedScene("werne", "Werne in 3D", 51.674508, 7.640546);

        static final java.util.List<PreparedScene> EXAMPLES = java.util.List.of(FREIBURG, EBRINGEN, WERNE);
        final File folder;
        final String directory, title;
        final double originLat, originLon;

        PreparedScene(String directory, String title, double originLat, double originLon) {
            folder = null;
            this.directory = directory;
            this.title = title;
            this.originLat = originLat;
            this.originLon = originLon;
        }

        PreparedScene(File folder, String title) {
            this.folder = folder;
            this.directory = folder.getName();
            this.title = title;
            originLat = originLon = 0;
        }

        boolean studio() { return this == WERNE || folder != null; }
        java.io.InputStream openRoute(Context context) throws java.io.IOException {
            return folder == null ? context.getAssets().open(asset("route.gpx"))
                : new java.io.FileInputStream(new File(folder,"route.gpx"));
        }

        String asset(String file) { return directory + "/" + file; }
        String rideId() { return directory + "-3d"; }
    }

    interface Scene {
        View view();
        void active(boolean visible);
        boolean ready();
        boolean covers(double meters);
        boolean replaceModel(Model replacement);
        void preload(Model upcoming);
        void segments(java.util.List<Segments.Section> sections);
        void close();
    }

    record TrackPoint(double x, double y, double z, double width) {}

    record Track(Route route, Model model, LocalRoadScene.Projection projection) {
        Track(Route route, Model model) {
            this(route, model, new LocalRoadScene.Projection(model.originLat(), model.originLon()));
        }

        TrackPoint point(double meters) {
            var matched = model.pointAt(meters);
            if (matched != null) return matched;
            var p = route.at(meters);
            var projected = projection.project(p.lat(), p.lon());
            return new TrackPoint(projected.x(), p.elevation(), projected.z(), 6);
        }

        double heading(double meters) {
            if (model.track() != null) {
                var before = point(meters - 2);
                var after = point(meters + 5);
                double dx = after.x() - before.x(), dz = before.z() - after.z();
                if (Math.hypot(dx, dz) > 0.2) return Math.atan2(dx, dz);
            }
            return route.headingRadians(meters, 5);
        }
    }

    record Model(String asset, File file, double originLat, double originLon,
            double start, double end, double[] track, double viewDistance, boolean loop) {
        static final int TRACK_STRIDE = 5;

        Model(String asset, File file, double originLat, double originLon,
                double start, double end, double[] track, double viewDistance) {
            this(asset, file, originLat, originLon, start, end, track, viewDistance, false);
        }

        double crossfall(double meters) {
            double sample = fractionAt(meters) * (track.length / TRACK_STRIDE - 1);
            int before = Math.min(track.length / TRACK_STRIDE - 2, (int) sample);
            return coordinateAt(before * TRACK_STRIDE + 4, sample - before);
        }

        boolean covers(double meters) { return meters >= start && (loop ? Double.isFinite(meters) : meters <= end); }

        TrackPoint pointAt(double meters) {
            if (track == null) return null;
            int samples = track.length / TRACK_STRIDE;
            double position = fractionAt(meters) * (samples - 1);
            int before = Math.min(samples - 2, (int) position);
            int index = before * TRACK_STRIDE;
            double fraction = position - before;
            return new TrackPoint(coordinateAt(index, fraction), coordinateAt(index + 1, fraction),
                coordinateAt(index + 2, fraction), coordinateAt(index + 3, fraction));
        }

        private double fractionAt(double meters) {
            double length = end - start;
            if (loop) return Workout.lapPosition(meters - start, length) / length;
            return Math.max(0, Math.min(1, (meters - start) / length));
        }

        private double coordinateAt(int index, double fraction) {
            return track[index] + fraction * (track[index + TRACK_STRIDE] - track[index]);
        }
    }

    private static final long UPDATE_INTERVAL_MS = 200;
    private static final double PREPARED_VIEW_DISTANCE = 340;

    private final RoadCockpit cockpit = new RoadCockpit();
    private final Runnable onReady;
    private final GeneratedRoadScenes generated;
    private Route route;
    private double distance;
    private double previousDistance;
    private boolean running;
    private long updatedAt;
    private double ghostDistance = Double.NaN;
    private double previousGhostDistance = Double.NaN;
    private long ghostUpdatedAt;
    private PreparedScene preparedScene;
    private Model model;
    private Scene scene;
    private java.util.List<Segments.Section> sections = java.util.List.of();

    void segments(java.util.List<Segments.Section> value) {
        sections = value;
        if (scene != null) scene.segments(value);
    }

    RoadView(Context context, Runnable onReady) {
        super(context);
        this.onReady = onReady;
        generated = new GeneratedRoadScenes(context, this::generatedModel);
        setVisibility(GONE);
        setContentDescription("3D-Ansicht aus der Fahrerperspektive");
    }

    void route(Route selected, PreparedScene prepared, boolean generate) {
        closeScene();
        if (prepared != null && prepared.studio()) generated.openStudio(selected, prepared);
        else generated.route(generate ? selected : null);
        route = selected;
        preparedScene = prepared;
        model = prepared != null && !prepared.studio() && FilamentRoadScene.available(getContext(), prepared)
            ? new Model(prepared.asset("model.glb"), null, prepared.originLat,
            prepared.originLon, 0, selected.length, null, PREPARED_VIEW_DISTANCE) : null;
        comparison(Double.NaN);
        progress(0, false);
    }

    void circuit(Model circuit) {
        closeScene();
        generated.route(null);
        route = null;
        preparedScene = null;
        model = circuit;
        comparison(Double.NaN);
        progress(0, false);
    }

    void releaseRenderer() {
        closeScene();
    }

    private void generatedModel(Model replacement) {
        model = replacement;
        if (replacement == null) closeScene();
        refreshScene();
    }

    boolean show(boolean visible) {
        if (!visible) {
            setVisibility(GONE);
            return false;
        }
        if (model != null && scene == null) {
            scene = FilamentRoadScene.create(getContext(), route, model,
                () -> positionAt(SystemClock.uptimeMillis()), () -> ghostAt(SystemClock.uptimeMillis()), this::refreshScene);
            if (scene == null) {
                model = null;
                return false;
            }
            scene.segments(sections);
            addView(scene.view(), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        } else if (model != null && !scene.replaceModel(model)) {
            model = null;
        }
        if (model == null && !ready()) {
            closeScene();
            return true;
        }
        setAlpha(ready() ? 1 : 0);
        setVisibility(VISIBLE);
        scene.active(isShown() && getWindowVisibility() == VISIBLE);
        return true;
    }

    boolean studioRoute() { return preparedScene != null && preparedScene.studio(); }
    boolean preparedRoute() { return preparedScene != null; }
    PreparedScene preparedScene() { return preparedScene; }
    boolean available() { return model != null || ready(); }
    boolean ready() { return scene != null && scene.ready() && scene.covers(distance); }

    void close() {
        closeScene();
        generated.close();
    }

    private void closeScene() {
        setVisibility(GONE);
        if (scene == null) return;
        Scene old = scene;
        scene = null;
        old.close();
        removeView(old.view());
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (scene != null) scene.active(visible);
    }

    private void refreshScene() {
        invalidate();
        onReady.run();
    }

    void progress(double meters, boolean active) {
        if (!active && !running && meters == distance) {
            generated.progress(meters);
            return;
        }
        boolean wasReady = ready();
        long now = SystemClock.uptimeMillis();
        previousDistance = active && meters >= distance ? positionAt(now) : meters;
        distance = meters;
        updatedAt = now;
        running = active;
        generated.progress(meters);
        if (scene != null && isShown()) scene.preload(generated.upcoming());
        if (wasReady != ready()) refreshScene();
    }

    void comparison(double meters) {
        if (Double.compare(ghostDistance, meters) == 0) return;
        long now = SystemClock.uptimeMillis();
        previousGhostDistance = running && meters >= ghostDistance ? ghostAt(now) : meters;
        ghostDistance = meters;
        ghostUpdatedAt = now;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (ready()) cockpit.draw(canvas, getWidth(), getHeight());
    }

    private double positionAt(long now) {
        return interpolate(previousDistance, distance, now - updatedAt);
    }

    private double ghostAt(long now) {
        return interpolate(previousGhostDistance, ghostDistance, now - ghostUpdatedAt);
    }

    private static double interpolate(double from, double to, long age) {
        double fraction = Math.min(1, age / (double) UPDATE_INTERVAL_MS);
        return from + (to - from) * fraction;
    }
}
