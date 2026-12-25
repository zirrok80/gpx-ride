package de.gpxride;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class SegmentRanking {
    enum Award { FIRST, PERSONAL, SEASON, PODIUM, FINISH }
    record Time(long millis, long date) {
        long tenths() { return Math.round(millis / 100.0); }
    }
    record Row(int rank, Time time, boolean current) {}
    record Result(Award award, int rank, int total, List<Row> rows, String hint) {}

    static Result compare(List<Time> prior, long millis, long now) {
        long cutoff = now - TimeUnit.DAYS.toMillis(90);
        Time current = new Time(millis, now);
        List<Time> times = new ArrayList<>();
        Time best = null, recent = null;
        for (Time time : prior) {
            if (best == null || time.millis <= best.millis) best = time;
            if (time.date < cutoff) continue;
            times.add(time);
            if (recent == null || time.millis < recent.millis) recent = time;
        }
        if (best != null && best.date < cutoff) times.add(best);
        times.add(current);
        // Rank at the same precision shown on the clock. Equal times share a place.
        times.sort(Comparator.comparingLong(Time::tenths));
        int index = times.lastIndexOf(current);
        int start = Math.min(Math.max(1, index - 2), Math.max(1, times.size() - 4));
        List<Row> rows = new ArrayList<>();
        int rank = 1, place = 1;
        for (int i = 0; i < times.size(); i++) {
            Time t = times.get(i);
            if (i > 0 && t.tenths() != times.get(i - 1).tenths()) place = i + 1;
            if (i == index) rank = place;
            if (i == 0 || (i >= start && i < start + 4)) rows.add(new Row(place, t, i == index));
        }
        Award award;
        String hint;
        if (best == null) {
            award = Award.FIRST;
            hint = "Deine erste Zeit auf diesem Segment";
        } else if (current.tenths() < best.tenths()) {
            award = Award.PERSONAL;
            hint = seconds(best, current) + " schneller als bisher";
        } else if (recent != null && current.tenths() < recent.tenths()) {
            award = Award.SEASON;
            hint = "90-Tage-Bestzeit um " + seconds(recent, current) + " verbessert";
        } else {
            award = rank <= 3 ? Award.PODIUM : Award.FINISH;
            Time last = prior.get(prior.size() - 1);
            if (rank == 1) hint = "Bestzeit eingestellt";
            else if (last.tenths() > current.tenths()) hint = seconds(last, current) + " schneller als zuletzt";
            else {
                int ahead = rank - 2;
                while (ahead > 0 && times.get(ahead - 1).tenths() == times.get(ahead).tenths()) ahead--;
                hint = seconds(current, times.get(ahead)) + " bis Platz " + (ahead + 1);
            }
        }
        return new Result(award, rank, times.size(), List.copyOf(rows), hint);
    }

    private static String seconds(Time slower, Time faster) {
        return String.format(Locale.GERMANY, "%.1f s", (slower.tenths() - faster.tenths()) / 10.0);
    }
}
