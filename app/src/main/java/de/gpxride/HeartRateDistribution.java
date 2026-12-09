package de.gpxride;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.NavigableMap;
import java.util.TreeMap;

final class HeartRateDistribution {
    private static final int MAX_BPM = 65_535;
    private static final int SAMPLE_BYTES = Integer.BYTES + Long.BYTES;
    private final NavigableMap<Integer, Long> times;
    final long total;

    private HeartRateDistribution(NavigableMap<Integer, Long> times, long total) {
        this.times = Collections.unmodifiableNavigableMap(times);
        this.total = total;
    }

    static void record(NavigableMap<Integer, Long> times, int bpm, long milliseconds) {
        if (bpm > 0 && bpm <= MAX_BPM && milliseconds > 0) times.merge(bpm, milliseconds, Long::sum);
    }

    static HeartRateDistribution snapshot(NavigableMap<Integer, Long> times) {
        if (times.isEmpty()) return null;
        long total = 0;
        for (long time : times.values()) total += time;
        return new HeartRateDistribution(new TreeMap<>(times), total);
    }

    int minimum() { return times.firstKey(); }
    int maximum() { return times.lastKey(); }

    long timeBetween(int start, int end) {
        long total = 0;
        for (long time : times.subMap(start, true, end, false).values()) total += time;
        return total;
    }

    byte[] encode() {
        ByteBuffer data = ByteBuffer.allocate(times.size() * SAMPLE_BYTES);
        times.forEach((bpm, time) -> data.putInt(bpm).putLong(time));
        return data.array();
    }

    static HeartRateDistribution restore(byte[] saved, long duration) {
        if (saved == null || saved.length > MAX_BPM * SAMPLE_BYTES || saved.length % SAMPLE_BYTES != 0) return null;
        ByteBuffer data = ByteBuffer.wrap(saved);
        var times = new TreeMap<Integer, Long>();
        long total = 0;
        int previous = 0;
        while (data.hasRemaining()) {
            int bpm = data.getInt();
            long time = data.getLong();
            if (bpm <= previous || bpm > MAX_BPM || time <= 0 || time > duration - total) return null;
            times.put(bpm, time);
            total += time;
            previous = bpm;
        }
        return times.isEmpty() ? null : new HeartRateDistribution(times, total);
    }
}
