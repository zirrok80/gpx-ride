package de.gpxride;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

final class GeneratedRoadScenes {
    private static final double SECTION_METERS = 420;
    private static final double OVERLAP_METERS = 100;
    private static final double PREFETCH_METERS = 180;
    private static final long RETRY_MS = 30_000;

    private final Context context;
    private final Consumer<RoadView.Model> onChange;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<Integer, RoadView.Model> models = new HashMap<>();
    private final Set<Integer> unavailable = new HashSet<>();
    private final Map<Integer, Long> retryAt = new HashMap<>();
    private Route route;
    private StudioWorld studio;
    private boolean studioRoute;

    void openStudio(Route next, RoadView.PreparedScene preview) {
        route(next);
        studioRoute = true;
        int token = generation;
        pending = worker.submit(() -> {
            try {
                StudioWorld result = StudioWorld.read(context, preview, next);
                ui.post(() -> {
                    if (generation != token) return;
                    studio = result;
                    pending = null;
                    progress(distance);
                });
            } catch (Exception error) {
                Log.w("GPXRide", "Studio package unavailable", error);
                ui.post(() -> {
                    if (generation == token) {
                        pending = null;
                        onChange.accept(null);
                    }
                });
            }
        });
    }

    RoadView.Model upcoming() {
        return studio == null ? null : studio.ahead(distance);
    }
    private Future<?> pending;
    private int generation;
    private RoadView.Model selected;
    private double distance;
    private final Runnable retry = () -> progress(distance);

    GeneratedRoadScenes(Context context, Consumer<RoadView.Model> onChange) {
        this.context = context.getApplicationContext();
        this.onChange = onChange;
    }

    void route(Route next) {
        generation++;
        studioRoute = false;
        studio = null;
        ui.removeCallbacks(retry);
        if (pending != null) {
            pending.cancel(true);
            pending = null;
        }
        models.clear();
        unavailable.clear();
        retryAt.clear();
        selected = null;
        route = next;
    }

    void progress(double meters) {
        if (route == null) return;
        distance = meters;
        if (studioRoute) {
            if (studio != null && selected != studio.current(meters)) {
                selected = studio.current(meters);
                onChange.accept(selected);
            }
            return;
        }
        int last = sections(route.length) - 1;
        int current = Math.min(last, (int) (meters / SECTION_METERS));
        RoadView.Model candidate = models.get(current);
        if (candidate == null && selected != null && selected.covers(meters)) {
            candidate = selected;
        }
        if (candidate != selected) {
            selected = candidate;
            onChange.accept(selected);
        }
        models.keySet().removeIf(index -> Math.abs(index - current) > 1);
        retryAt.keySet().removeIf(index -> index < current - 1);

        if (pending != null) return;
        if (shouldBuild(current)) {
            request(current);
        } else if (current < last && shouldBuild(current + 1)
                && (current + 1) * SECTION_METERS - meters <= PREFETCH_METERS) {
            request(current + 1);
        }
    }

    private boolean shouldBuild(int index) {
        return !models.containsKey(index) && !unavailable.contains(index)
            && SystemClock.elapsedRealtime() >= retryAt.getOrDefault(index, 0L);
    }

    static int sections(double length) {
        return Math.max(1, (int) Math.ceil(length / SECTION_METERS));
    }

    private static double start(int index) {
        return Math.max(0, index * SECTION_METERS - OVERLAP_METERS);
    }

    private static double end(Route route, int index) {
        return Math.min(route.length, (index + 1) * SECTION_METERS + OVERLAP_METERS);
    }

    static RoadView.Model section(Context context, Route route, int index,
            java.util.function.BooleanSupplier stillNeeded) throws Exception {
        return LocalRoadScene.generate(context, route, start(index), end(route, index), stillNeeded);
    }

    // Different GPX files can share individual sections or even an entire track.
    static void removeUnused(Context context, RouteLibrary library, Route deleted) throws Exception {
        var folder = new java.io.File(context.getFilesDir(), "road-scenes");
        if (!folder.isDirectory()) return;
        Set<String> obsolete = new HashSet<>();
        for (int i = 0; i < sections(deleted.length); i++) {
            String name = LocalRoadScene.sceneName(LocalRoadScene.samples(deleted, start(i), end(deleted, i)));
            if (new java.io.File(folder, name).isFile()) obsolete.add(name);
        }
        for (var entry : library.entries()) {
            if (obsolete.isEmpty()) return;
            if (entry.worldBytes() != null) continue;
            Route other = library.open(entry.id()).route();
            for (int i = 0; i < sections(other.length) && !obsolete.isEmpty(); i++) {
                obsolete.remove(LocalRoadScene.sceneName(LocalRoadScene.samples(other, start(i), end(other, i))));
            }
        }
        synchronized (LocalRoadScene.class) {
            for (String name : obsolete) java.nio.file.Files.deleteIfExists(new java.io.File(folder, name).toPath());
        }
    }

    private void request(int index) {
        Route requestedRoute = route;
        int requestedGeneration = generation;
        pending = worker.submit(() -> {
            try {
                RoadView.Model result = section(context, requestedRoute, index, () -> !Thread.currentThread().isInterrupted());
                ui.post(() -> complete(requestedGeneration, index, result, false));
            } catch (Exception e) {
                if (!Thread.currentThread().isInterrupted()) Log.w("GPXRide", "Local 3D section unavailable", e);
                ui.post(() -> complete(requestedGeneration, index, null, true));
            }
        });
    }

    private void complete(int requestedGeneration, int index, RoadView.Model result, boolean failed) {
        if (requestedGeneration != generation) return;
        pending = null;
        if (failed) {
            retryAt.put(index, SystemClock.elapsedRealtime() + RETRY_MS);
            ui.postDelayed(retry, RETRY_MS);
        } else if (result != null) {
            models.put(index, result);
        } else {
            unavailable.add(index);
        }
        progress(distance);
    }

    void close() {
        route(null);
        worker.shutdownNow();
    }
}
