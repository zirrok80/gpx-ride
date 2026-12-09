package de.gpxride;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

final class RideRecording {
    private static final int MAX_SAMPLES = 4_096;
    private static final int BYTES_PER_SAMPLE = Long.BYTES + Double.BYTES;

    record Sample(long elapsed, double meters) {}

    record PreviousRides(Result last, Result fastest) {
        static final PreviousRides EMPTY = new PreviousRides(null, null);

        PreviousRides withCompletedRide(Result ride) {
            Result best = fastest == null || ride.duration() <= fastest.duration() ? ride : fastest;
            return new PreviousRides(ride, best);
        }
    }

    record PowerZoneTimes(PowerZones zones, List<Long> milliseconds) {
        PowerZoneTimes {
            milliseconds = List.copyOf(milliseconds);
        }

        String serialize() {
            StringBuilder values = new StringBuilder(zones.serialize());
            for (long time : milliseconds) values.append(';').append(time);
            return values.toString();
        }

        static PowerZoneTimes restore(String saved, long rideDuration) {
            if (saved == null) return null;
            String[] parts = saved.split(";", -1);
            PowerZones zones = PowerZones.restore(parts[0]);
            if (zones == null || parts.length != zones.count() + 1) return null;
            List<Long> times = new ArrayList<>(zones.count());
            long total = 0;
            try {
                for (int i = 1; i < parts.length; i++) {
                    long time = Long.parseLong(parts[i]);
                    if (time < 0 || time > rideDuration - total) return null;
                    times.add(time);
                    total += time;
                }
            } catch (NumberFormatException e) {
                return null;
            }
            return total == 0 ? null : new PowerZoneTimes(zones, times);
        }
    }

    record Result(long duration, Integer watts, Integer pulse, List<Sample> samples, PowerZoneTimes powerZoneTimes,
                  PeakPower.Bests peakPower) {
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
            return new Result(duration, watts, pulse, List.copyOf(values), null, PeakPower.Bests.EMPTY);
        }
    }

    private final List<Sample> samples = new ArrayList<>(List.of(new Sample(0, 0)));
    private final PeakPower peakPower = new PeakPower();
    final PowerZones powerZones;
    private final long[] powerZoneTime;
    private long sampleInterval = 1_000;
    private long powerTime, pulseTime;
    private double powerTotal, pulseTotal;

    RideRecording() {
        this(null);
    }

    RideRecording(PowerZones powerZones) {
        this.powerZones = powerZones;
        powerZoneTime = powerZones == null ? null : new long[powerZones.count()];
    }

    void update(long elapsed, long interval, double meters, Integer watts, int pulse) {
        peakPower.update(elapsed, interval, watts);
        if (watts != null) {
            powerTotal += watts * (double) interval;
            powerTime += interval;
            if (powerZones != null) powerZoneTime[powerZones.indexFor(watts)] += interval;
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

    long measuredPowerTime() {
        return powerTime;
    }

    long timeInPowerZone(int zone) {
        return powerZoneTime[zone];
    }

    void breakPowerInterval() {
        peakPower.breakInterval();
    }

    Result finish(long elapsed, double meters) {
        List<Sample> finished = new ArrayList<>(samples);
        Sample end = new Sample(elapsed, meters);
        int last = finished.size() - 1;
        if (finished.get(last).elapsed() == elapsed) finished.set(last, end);
        else finished.add(end);
        return new Result(elapsed, averageWatts(), average(pulseTotal, pulseTime), List.copyOf(finished),
            powerZoneTimes(), peakPower.bests());
    }

    private PowerZoneTimes powerZoneTimes() {
        if (powerZones == null || powerTime == 0) return null;
        List<Long> times = new ArrayList<>(powerZoneTime.length);
        for (long time : powerZoneTime) times.add(time);
        return new PowerZoneTimes(powerZones, times);
    }

    private static Integer average(double total, long time) {
        return time == 0 ? null : (int) Math.round(total / time);
    }
}
