package de.gpxride;

import java.nio.ByteBuffer;
import java.util.Arrays;

final class PowerDistribution {
    static final int BIN_WATTS = 25;
    private static final int MAX_WATTS = 4_000;
    private static final int BIN_COUNT = MAX_WATTS / BIN_WATTS + 1;
    private final long[] times;
    final long total;

    private PowerDistribution(long[] times, long total) {
        this.times = times;
        this.total = total;
    }

    static long[] counters() {
        return new long[BIN_COUNT];
    }

    static void record(long[] counts, int watts, long milliseconds) {
        if (watts >= 0 && watts <= MAX_WATTS) counts[watts / BIN_WATTS] += milliseconds;
    }

    static PowerDistribution snapshot(long[] counts) {
        int end = counts.length;
        while (end > 0 && counts[end - 1] == 0) end--;
        if (end == 0) return null;
        long total = 0;
        for (int i = 0; i < end; i++) total += counts[i];
        return new PowerDistribution(Arrays.copyOf(counts, end), total);
    }

    int bins() {
        return times.length;
    }

    long timeInBins(int start, int end) {
        long total = 0;
        for (int i = start; i < Math.min(end, times.length); i++) total += times[i];
        return total;
    }

    byte[] encode() {
        ByteBuffer data = ByteBuffer.allocate(times.length * Long.BYTES);
        for (long time : times) data.putLong(time);
        return data.array();
    }

    static PowerDistribution restore(byte[] saved, long duration) {
        if (saved == null || saved.length > BIN_COUNT * Long.BYTES || saved.length % Long.BYTES != 0) return null;
        ByteBuffer data = ByteBuffer.wrap(saved);
        long[] times = new long[saved.length / Long.BYTES];
        long total = 0;
        for (int i = 0; i < times.length; i++) {
            long time = data.getLong();
            if (time < 0 || time > duration - total) return null;
            times[i] = time;
            total += time;
        }
        return snapshot(times);
    }
}
