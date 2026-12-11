package de.gpxride;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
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

    private final File cache;
    private final Consumer<RoadView.Model> onChange;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<Integer, RoadView.Model> models = new HashMap<>();
    private final Set<Integer> unavailable = new HashSet<>();
    private final Map<Integer, Long> retryAt = new HashMap<>();
    private Route route;
    private LocalRoadScene.Detail detail;
    private Future<?> pending;
    private int generation;
    private RoadView.Model selected;
    private double distance;
    private final Runnable retry = () -> progress(distance);

    GeneratedRoadScenes(Context context, LocalRoadScene.Detail detail, Consumer<RoadView.Model> onChange) {
        cache = new File(context.getCacheDir(), "road-scenes");
        this.detail = detail;
        this.onChange = onChange;
    }

    void route(Route next) {
        generation++;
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

    void detail(LocalRoadScene.Detail next) {
        if (detail == next) return;
        detail = next;
        RoadView.Model fallback = selected;
        route(route);
        selected = fallback;
        progress(distance);
    }

    void progress(double meters) {
        if (route == null) return;
        distance = meters;
        int last = Math.max(0, (int) Math.ceil(route.length / SECTION_METERS) - 1);
        int current = Math.min(last, (int) (meters / SECTION_METERS));
        RoadView.Model candidate = models.get(current);
        if (candidate == null && selected != null && meters >= selected.start() && meters <= selected.end()) {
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

    private void request(int index) {
        double start = Math.max(0, index * SECTION_METERS - OVERLAP_METERS);
        double end = Math.min(route.length, (index + 1) * SECTION_METERS + OVERLAP_METERS);
        Route requestedRoute = route;
        LocalRoadScene.Detail requestedDetail = detail;
        int requestedGeneration = generation;
        pending = worker.submit(() -> {
            try {
                RoadView.Model result = LocalRoadScene.generate(cache, requestedRoute, start, end, requestedDetail);
                ui.post(() -> complete(requestedGeneration, index, result, false));
            } catch (LocalRoadScene.UnmappedSection e) {
                ui.post(() -> complete(requestedGeneration, index, null, false));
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
