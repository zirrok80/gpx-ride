package de.gpxride;

import java.util.Arrays;
import java.util.List;

final class HeartRateZones {
    record Zone(String name, int color) {}

    static final List<Zone> ZONES = List.of(
        new Zone("Leicht", 0xff74caff),
        new Zone("Fettverbrennung", 0xff79de8b),
        new Zone("Kardio", 0xfff6d85b),
        new Zone("Schwierig", 0xffffae70),
        new Zone("Spitze", 0xffff8085)
    );

    final int maximum;
    final int resting;
    private final int[] boundaries;

    private HeartRateZones(int maximum, int resting, int[] boundaries) {
        if (resting <= 0 || maximum <= resting) throw new IllegalArgumentException("Invalid pulse values.");
        if (boundaries.length != ZONES.size() - 1) throw new IllegalArgumentException("Missing zone boundaries.");
        int previous = 0;
        for (int boundary : boundaries) {
            if (boundary <= previous) throw new IllegalArgumentException("Zone boundaries must increase.");
            previous = boundary;
        }
        this.maximum = maximum;
        this.resting = resting;
        this.boundaries = boundaries.clone();
    }

    static HeartRateZones automatic(int maximum, int resting) {
        double reserve = maximum - (double) resting;
        int[] boundaries = new int[ZONES.size() - 1];
        for (int i = 0; i < boundaries.length; i++) {
            double fraction = (60 + i * 10) / 100.0;
            boundaries[i] = (int) Math.round(resting + reserve * fraction);
        }
        return new HeartRateZones(maximum, resting, boundaries);
    }

    static HeartRateZones manual(int maximum, int resting, int[] boundaries) {
        return new HeartRateZones(maximum, resting, boundaries);
    }

    boolean matchesAutomatic() {
        try {
            return Arrays.equals(boundaries, automatic(maximum, resting).boundaries);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    int lower(int zone) {
        return zone == 0 ? 0 : boundaries[zone - 1];
    }

    Zone zoneFor(int bpm) {
        for (int i = boundaries.length - 1; i >= 0; i--) {
            if (bpm >= boundaries[i]) return ZONES.get(i + 1);
        }
        return ZONES.get(0);
    }

    String serialize() {
        StringBuilder values = new StringBuilder().append(maximum).append(',').append(resting);
        for (int bpm : boundaries) values.append(',').append(bpm);
        return values.toString();
    }

    static HeartRateZones restore(String saved) {
        if (saved == null) return null;
        String[] parts = saved.split(",", -1);
        int[] boundaries = new int[ZONES.size() - 1];
        if (parts.length != boundaries.length + 2) return null;
        try {
            for (int i = 0; i < boundaries.length; i++) boundaries[i] = Integer.parseInt(parts[i + 2]);
            return new HeartRateZones(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), boundaries);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
