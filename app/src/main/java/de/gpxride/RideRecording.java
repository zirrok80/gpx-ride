package de.gpxride;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

final class RideRecording {
    private static final int MAX_SAMPLES = 4_096;
    private static final int BYTES_PER_SAMPLE = Long.BYTES + Double.BYTES;

    record Sample(long elapsed, double meters) {}
    record Result(long duration, Integer watts, Integer pulse, List<Sample> samples) {
        double distanceAt(long elapsed) {
            int low = 0, high = samples.size() - 1;
            while (low < high) {
                int middle = (low + high + 1) >>> 1;
                if (samples.get(middle).elapsed() <= elapsed) low = middle;
                else high = middle - 1;
            }
            Sample a = samples.get(low);
            if (low == samples.size() - 1 || elapsed <= a.elapsed()) return a.meters();
            Sample b = samples.get(low + 1);
            double fraction = (elapsed - a.elapsed()) / (double) (b.elapsed() - a.elapsed());
            return a.meters() + fraction * (b.meters() - a.meters());
        }

        byte[] trace() {
            var data = ByteBuffer.allocate(samples.size() * BYTES_PER_SAMPLE);
            for (Sample sample : samples) data.putLong(sample.elapsed()).putDouble(sample.meters());
            return data.array();
        }

        static Result fromTrace(long duration, Integer watts, Integer pulse, byte[] trace) {
            if (trace.length < 2 * BYTES_PER_SAMPLE || trace.length > (MAX_SAMPLES + 1) * BYTES_PER_SAMPLE
                    || trace.length % BYTES_PER_SAMPLE != 0) return null;
            var data = ByteBuffer.wrap(trace);
            List<Sample> values = new ArrayList<>();
            long latestTime = -1;
            double latestDistance = 0;
            while (data.hasRemaining()) {
                long time = data.getLong();
                double meters = data.getDouble();
                if (time <= latestTime || !Double.isFinite(meters) || meters < latestDistance) return null;
                values.add(new Sample(time, meters));
                latestTime = time;
                latestDistance = meters;
            }
            if (values.get(0).elapsed() != 0 || values.get(0).meters() != 0 || latestTime != duration) return null;
            return new Result(duration, watts, pulse, List.copyOf(values));
        }
    }

    private final List<Sample> samples = new ArrayList<>(List.of(new Sample(0, 0)));
    private long sampleInterval = 1_000;
    private long powerTime, pulseTime;
    private double powerTotal, pulseTotal;

    void update(long elapsed, long interval, double meters, Integer watts, int pulse) {
        if (watts != null) {
            powerTotal += watts * (double) interval;
            powerTime += interval;
        }
        if (pulse > 0) {
            pulseTotal += pulse * (double) interval;
            pulseTime += interval;
        }
        if (elapsed - samples.get(samples.size() - 1).elapsed() >= sampleInterval) {
            if (samples.size() >= MAX_SAMPLES) {
                int kept = 1;
                for (int i = 2; i < samples.size(); i += 2) samples.set(kept++, samples.get(i));
                samples.subList(kept, samples.size()).clear();
                sampleInterval *= 2;
            }
            samples.add(new Sample(elapsed, meters));
        }
    }

    Integer averageWatts() {
        return average(powerTotal, powerTime);
    }

    double kilojoules() {
        return powerTotal / 1_000_000;
    }

    Result finish(long elapsed, double meters) {
        List<Sample> finished = new ArrayList<>(samples);
        Sample end = new Sample(elapsed, meters);
        int last = finished.size() - 1;
        if (finished.get(last).elapsed() == elapsed) finished.set(last, end);
        else finished.add(end);
        return new Result(elapsed, averageWatts(), average(pulseTotal, pulseTime), List.copyOf(finished));
    }

    private static Integer average(double total, long time) {
        return time == 0 ? null : (int) Math.round(total / time);
    }
}
