package de.gpxride;

import java.util.ArrayDeque;

final class LivePowerAverage {
    private static final long WINDOW_MS = 3_000;

    private record Interval(long start, long end, int watts) {}

    private final ArrayDeque<Interval> intervals = new ArrayDeque<>();
    private long latestAt = -1;
    private int latestWatts;

    void add(long at, int watts) {
        if (latestAt >= 0 && at > latestAt) intervals.addLast(new Interval(latestAt, at, latestWatts));
        long cutoff = at - WINDOW_MS;
        while (!intervals.isEmpty() && intervals.getFirst().end() <= cutoff) intervals.removeFirst();
        latestAt = at;
        latestWatts = watts;
    }

    Integer at(long now) {
        if (latestAt < 0) return null;

        long cutoff = now - WINDOW_MS;
        long duration = now - Math.max(cutoff, latestAt);
        long wattMillis = duration * latestWatts;
        for (Interval interval : intervals) {
            long overlap = interval.end() - Math.max(cutoff, interval.start());
            if (overlap <= 0) continue;
            duration += overlap;
            wattMillis += overlap * interval.watts();
        }
        return duration == 0 ? latestWatts : (int) Math.round(wattMillis / (double) duration);
    }

    void clear() {
        intervals.clear();
        latestAt = -1;
    }
}
