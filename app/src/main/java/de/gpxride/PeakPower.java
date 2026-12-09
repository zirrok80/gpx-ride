package de.gpxride;

import java.util.ArrayDeque;

final class PeakPower {
    record Bests(Integer fiveSeconds, Integer oneMinute, Integer fiveMinutes, Integer twentyMinutes) {
        static final Bests EMPTY = new Bests(null, null, null, null);
    }

    private final Window fiveSeconds = new Window(5_000);
    private final Window oneMinute = new Window(60_000);
    private final Window fiveMinutes = new Window(300_000);
    private final Window twentyMinutes = new Window(1_200_000);
    private final Window[] windows = {fiveSeconds, oneMinute, fiveMinutes, twentyMinutes};
    private long previousEnd;

    void update(long elapsed, long interval, Integer watts) {
        if (watts == null || elapsed - interval > previousEnd) breakInterval();
        previousEnd = elapsed;
        if (watts != null && interval > 0) {
            for (Window window : windows) window.add(interval, watts);
        }
    }

    void breakInterval() {
        for (Window window : windows) window.clear();
    }

    Bests bests() {
        return new Bests(fiveSeconds.watts(), oneMinute.watts(), fiveMinutes.watts(), twentyMinutes.watts());
    }

    static boolean isNewBest(Integer watts, Integer previous) {
        return watts != null && (previous == null || watts > previous);
    }

    private static final class Segment {
        final int watts;
        long length;

        Segment(long length, int watts) {
            this.length = length;
            this.watts = watts;
        }
    }

    private static final class Window {
        private final long duration;
        private final ArrayDeque<Segment> segments = new ArrayDeque<>();
        private long covered, energy;
        private long best = -1;

        Window(long duration) {
            this.duration = duration;
        }

        void add(long length, int watts) {
            if (covered < duration) {
                long fill = Math.min(length, duration - covered);
                append(fill, watts);
                covered += fill;
                length -= fill;
                if (covered == duration) best = Math.max(best, energy);
            }
            // While both ends stay within their respective samples, the window's energy changes linearly.
            while (length > 0) {
                Segment first = segments.getFirst();
                long shift = Math.min(length, first.length);
                if (shift == first.length) segments.removeFirst();
                else first.length -= shift;
                energy -= shift * first.watts;
                append(shift, watts);
                best = Math.max(best, energy);
                length -= shift;
            }
        }

        private void append(long length, int watts) {
            Segment last = segments.peekLast();
            if (last != null && last.watts == watts) last.length += length;
            else segments.addLast(new Segment(length, watts));
            energy += length * watts;
        }

        Integer watts() {
            return best < 0 ? null : (int) Math.round(best / (double) duration);
        }

        void clear() {
            covered = 0;
            energy = 0;
            segments.clear();
        }
    }
}
