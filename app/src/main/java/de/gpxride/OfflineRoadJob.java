package de.gpxride;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.util.Log;

import java.util.Base64;
import java.util.BitSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** One persisted queue shared by all riders, independent of the currently displayed route. */
public final class OfflineRoadJob extends JobService {
    private static final int JOB = 420;
    private static final String COMPLETE = "3D offline verfügbar";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Future<?> running;
    private JobParameters current;

    static SharedPreferences status(Context context) {
        return context.getSharedPreferences("offline-roads-" + LocalRoadScene.CACHE_VERSION, MODE_PRIVATE);
    }

    static void schedule(Context context, String priority) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (priority == null && scheduler.getPendingJob(JOB) != null) return;
        PersistableBundle extras = new PersistableBundle();
        if (priority != null) extras.putString("route", priority);
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(context, OfflineRoadJob.class))
            .setExtras(extras).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setRequiresStorageNotLow(true).setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build();
        if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS) Log.w("GPXRide", "Offline job deferred");
    }

    @Override public boolean onStartJob(JobParameters params) {
        current = params;
        running = worker.submit(() -> {
            boolean retry = true;
            try (var library = new RouteLibrary(this, 0)) {
                retry = prepare(library, params.getExtras().getString("route"));
            } catch (Exception error) {
                if (!Thread.currentThread().isInterrupted()) Log.w("GPXRide", "Offline preparation paused", error);
            }
            boolean reschedule = retry;
            main.post(() -> {
                if (current != params) return;
                current = null;
                jobFinished(params, reschedule);
            });
        });
        return true;
    }

    private boolean prepare(RouteLibrary library, String priority) throws Exception {
        var entries = library.entries();
        entries.sort(java.util.Comparator.comparing(entry -> !entry.id().equals(priority)));
        SharedPreferences progress = status(this);
        boolean retry = false;
        routes: for (var entry : entries) {
            if (entry.worldBytes() != null) continue;
            LocalRoadData.interrupted();
            String id = entry.id();
            String key = "saved-" + id;
            BitSet saved = BitSet.valueOf(Base64.getDecoder().decode(progress.getString(key, "")));
            int total = GeneratedRoadScenes.sections(entry.meters());
            if (saved.cardinality() == total) continue;
            Route route;
            try {
                route = library.open(id).route();
            } catch (Exception error) {
                publish(library, id, progress.edit().putString(id, "3D · GPX nicht lesbar"));
                continue;
            }
            boolean unavailable = false;
            for (int i = saved.nextClearBit(0); i < total; i = saved.nextClearBit(i + 1)) {
                LocalRoadData.interrupted();
                try {
                    if (!library.hasRoute(id)) continue routes;
                    if (GeneratedRoadScenes.section(this, route, i, () -> library.hasRoute(id)) != null) saved.set(i);
                    else unavailable = true;
                } catch (LocalRoadScene.LowStorage full) {
                    publish(library, id, progress.edit().putString(id, "3D · Speicherplatz fehlt"));
                    return true;
                } catch (Exception error) {
                    LocalRoadData.interrupted();
                    Log.w("GPXRide", "Offline section " + i + " deferred", error);
                    retry = true;
                }
                int count = saved.cardinality();
                String label = count == total ? COMPLETE : "3D offline · " + count + "/" + total;
                if (saved.nextClearBit(i + 1) >= total) {
                    if (unavailable) label += " · Kartendaten fehlen";
                    else if (count < total) label += " · erneuter Versuch";
                }
                publish(library, id, progress.edit().putString(key, Base64.getEncoder().encodeToString(saved.toByteArray()))
                    .putString(id, label));
            }
        }
        return retry;
    }

    private static synchronized void publish(RouteLibrary library, String id, SharedPreferences.Editor update) {
        if (library.hasRoute(id)) update.apply();
    }

    static synchronized void forget(Context context, String id) {
        status(context).edit().remove(id).remove("saved-" + id).apply();
    }

    @Override public boolean onStopJob(JobParameters params) {
        current = null;
        if (running != null) running.cancel(true);
        return true;
    }

    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
