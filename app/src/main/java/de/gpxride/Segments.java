package de.gpxride;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Segments {
    /** Monotonic cue cursor, independent of repaints and pause/resume. */
    static final class Cues {
        private int index;
        private boolean approaching;
        private int countdown = 4;
        private boolean started;

        interface Listener {
            void beep();
            void start();
            void finish(Section section, Section next);
            void approaching();
        }

        void advance(List<Section> sections, double meters, double speed, Listener listener) {
            while (index < sections.size()) {
                var section = sections.get(index);
                if (meters < section.start()) {
                    if (speed <= 0) return;
                    int seconds = (int) Math.ceil((section.start() - meters) / speed);
                    if (seconds <= 5 && !approaching) {
                        approaching = true;
                        listener.approaching();
                    }
                    if (seconds < countdown) {
                        countdown = seconds;
                        listener.beep();
                    }
                    return;
                }
                if (!started) {
                    started = true;
                    listener.start();
                }
                if (meters < section.end()) return;
                index++;
                listener.finish(section, index < sections.size() ? sections.get(index) : null);
                started = false;
                approaching = false;
                countdown = 4;
            }
        }
    }

    static final class Approach {
        private double pace;
        private Section visible;

        void advance(double speed, double seconds) {
            if (speed <= 0) {
                pace = 0;
                visible = null;
                return;
            }
            // Three-second smoothing, independent of the frame rate.
            pace = pace == 0 ? speed : pace + (speed - pace) * (1 - Math.exp(-seconds / 3));
        }

        int secondsToStart(Section next, double distance) {
            // A small buffer keeps the preview from flickering around two minutes.
            double eta = next == null || pace <= 0 ? -1 : (next.start() - distance) / pace;
            if (eta <= 0 || eta > (visible == next ? 130 : 120)) {
                visible = null;
                return -1;
            }
            visible = next;
            return (int) Math.ceil(eta);
        }
    }

    enum Type {
        SPRINT("Sprint", 0xff65e695), KOM("KOM", 0xffff606b), TIME("Zeitfahren", 0xff81caff);
        final String label;
        final int color;
        Type(String label, int color) { this.label = label; this.color = color; }
    }

    record Section(Type type, String name, int start, int end) {
        int length() { return end - start; }
        String title() { return name.startsWith(type.label) ? name : type.label + " · " + name; }

        String error(Route route, List<Section> others) {
            if (start < 0 || end > route.length || end <= start) return "Start und Ziel müssen auf der Strecke liegen, das Ziel nach dem Start.";
            if (length() < 20) return "Die Wertung muss mindestens 20 m lang sein.";
            if (route.at(start).segment() != route.at(end).segment()) return "Die Wertung überquert eine GPX-Lücke.";
            for (Section other : others) {
                if (start < other.end && end > other.start) return "Überschneidung mit „" + other.name + "“.";
            }
            return null;
        }

        Attempt attempt(RideRecording.Result ride) {
            long finish = timeAt(ride.samples(), end);
            if (finish < 0) return null;
            long beginning = timeAt(ride.samples(), start);
            return finish > beginning ? new Attempt(ride, beginning, finish - beginning) : null;
        }
    }

    record Marker(Section section, double meters, boolean finish, int remaining) {
        boolean routeFinish() { return section == null; }
        boolean gate() { return remaining == 0; }
    }

    // Signs belong to the run-up or to the timed stretch, never to an adjacent effort.
    static List<Marker> markers(Route route, List<Section> sections, double from, double to) {
        var result = new ArrayList<Marker>();
        int previousEnd = -1;
        int[] distances = {1000, 500, 300, 200, 100, 50, 0};
        for (Section s : sections) {
            if (s.start() > to + 300) break;
            if (s.end() >= from) {
                for (int target : new int[]{s.start(), s.end()}) {
                    boolean finish = target == s.end();
                    for (int remaining : distances) {
                        int at = target - remaining;
                        if (at < from || at > to) continue;
                        if (remaining > 0) {
                            if (!finish && remaining > 300) continue;
                            if (at < (finish ? s.start() : previousEnd) + 15) continue;
                            if (route.at(at).segment() != route.at(target).segment()) continue;
                        } else if (!finish && at == previousEnd) {
                            // One finish arch serves both efforts on a shared line.
                            continue;
                        }
                        result.add(new Marker(s, at, finish, remaining));
                    }
                }
            }
            previousEnd = s.end();
        }
        if (route.length >= from && route.length <= to) {
            result.removeIf(m -> m.gate() && m.finish() && Math.abs(route.length - m.meters()) < 1);
            result.add(new Marker(null, route.length, true, 0));
        }
        return result;
    }

    static List<Section> suggest(Route route) {
        List<Section> result = new ArrayList<>();
        int kom = 0, sprint = 0, lastEnd = -500;
        for (Route.Climb c : route.climbs) {
            int start = (int) Math.ceil(c.start()), end = (int) Math.floor(c.end());
            if (start - lastEnd < 400 || end - start < 300 || c.averageGrade() < 3.5
                    || route.at(start).segment() != route.at(end).segment()) continue;
            result.add(new Section(Type.KOM, "KOM " + (++kom), start, end));
            lastEnd = end;
        }
        // Keep a run-up and space to recover before the next climb.
        if (route.hasElevation) {
            int next = 2500; // Five minutes of warm-up at 30 km/h, fixed for comparable efforts.
            for (int i = 0, climbs = result.size(); i <= climbs; i++) {
                double limit = i == climbs ? route.length - 100 : result.get(i).start - 300;
                while (next + 250 <= limit) {
                    int start = next;
                    next += Math.max(50, (int) (route.length / 50000));
                    if (route.at(start).segment() != route.at(start + 250).segment()) continue;
                    boolean flat = true;
                    for (int m = start; m < start + 250; m += 50) {
                        if (Math.abs(route.gradeBetween(m, m + 50)) > 2) { flat = false; break; }
                    }
                    if (!flat) continue;
                    result.add(new Section(Type.SPRINT, "Sprint " + (++sprint), start, start + 250));
                    next = start + 5000;
                }
                if (i < climbs) next = Math.max(next, result.get(i).end + 300);
            }
        }
        result.sort(Comparator.comparingInt(Section::start));
        return List.copyOf(result);
    }

    // First crossing, including an exact match followed by stationary samples.
    static long timeAt(List<RideRecording.Sample> samples, double meters) {
        int lo = 0, hi = samples.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (samples.get(mid).meters() < meters) lo = mid + 1;
            else hi = mid;
        }
        if (lo == samples.size()) return -1;
        var b = samples.get(lo);
        if (lo == 0 || b.meters() == meters) return b.elapsed();
        var a = samples.get(lo - 1);
        return a.elapsed() + Math.round((b.elapsed() - a.elapsed()) * (meters - a.meters()) / (b.meters() - a.meters()));
    }

    record Attempt(RideRecording.Result ride, long startTime, long duration) {
        double ghost(long elapsed) { return ride.distanceAt(startTime + Math.min(elapsed, duration)); }
        long gap(long elapsed, double meters) { return elapsed - (timeAt(ride.samples(), meters) - startTime); }
    }

    static class History {
        final Map<Section, Attempt> best = new HashMap<>(), last = new HashMap<>();
        private final Map<Section, List<SegmentRanking.Time>> times = new HashMap<>();

        SegmentRanking.Result rank(Section section, long duration, long now) {
            return SegmentRanking.compare(times.getOrDefault(section, List.of()), duration, now);
        }

        void add(List<Section> sections, RideRecording.Result ride, long savedAt) {
            for (Section section : sections) {
                Attempt a = section.attempt(ride);
                if (a == null) break;
                last.put(section, a);
                times.computeIfAbsent(section, ignored -> new ArrayList<>())
                    .add(new SegmentRanking.Time(a.duration(), savedAt));
                best.merge(section, a, (old, current) -> old.duration < current.duration ? old : current);
            }
        }
    }

    static String clock(long millis) {
        long tenths = Math.round(millis / 100.0);
        return String.format(Locale.GERMANY, "%d:%02d,%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }
}
