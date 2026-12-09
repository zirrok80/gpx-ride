package de.gpxride;

import java.util.Arrays;
import java.util.List;

final class PowerZones {
    record Zone(String name, int color) {}

    static final int DEFAULT_COUNT = 6;
    static final List<Integer> COUNTS = List.of(5, 6, 7);
    private static final int[] FTP_PERCENT = {56, 76, 91, 106, 121, 151};
    private static final List<Zone> ZONES = List.of(
        new Zone("Aktive Erholung", 0xffc0c0c0),
        new Zone("Aerobe Schwelle", 0xff92b4ff),
        new Zone("Tempo", 0xff68cee8),
        new Zone("Laktatschwelle", 0xff79de8b),
        new Zone("Aerobe Kapazität", 0xfff6d85b),
        new Zone("Anaerobe Kapazität", 0xffffae70),
        new Zone("Sprint", 0xffff8085)
    );
    private static final Zone HIGH_INTENSITY = new Zone("Hohe Intensität", ZONES.get(4).color());

    final int ftp;
    private final int[] boundaries;

    private PowerZones(int ftp, int[] boundaries) {
        if (ftp <= 0 || !COUNTS.contains(boundaries.length + 1)) {
            throw new IllegalArgumentException("Invalid FTP or zone count.");
        }
        int previous = 0;
        for (int boundary : boundaries) {
            if (boundary <= previous) throw new IllegalArgumentException("Zone boundaries must increase.");
            previous = boundary;
        }
        this.ftp = ftp;
        this.boundaries = boundaries.clone();
    }

    static PowerZones automatic(int ftp, int count) {
        if (!COUNTS.contains(count)) throw new IllegalArgumentException("Invalid zone count.");
        int[] boundaries = new int[count - 1];
        for (int i = 0; i < boundaries.length; i++) {
            // Round each lower bound up to the first whole watt at its FTP percentage.
            boundaries[i] = Math.toIntExact((ftp * (long) FTP_PERCENT[i] + 99) / 100);
        }
        return new PowerZones(ftp, boundaries);
    }

    static PowerZones manual(int ftp, int[] boundaries) {
        return new PowerZones(ftp, boundaries);
    }

    static Zone zone(int count, int index) {
        return count == 5 && index == 4 ? HIGH_INTENSITY : ZONES.get(index);
    }

    int count() {
        return boundaries.length + 1;
    }

    int lower(int zone) {
        return zone == 0 ? 0 : boundaries[zone - 1];
    }

    int indexFor(int watts) {
        for (int i = boundaries.length - 1; i >= 0; i--) {
            if (watts >= boundaries[i]) return i + 1;
        }
        return 0;
    }

    boolean matchesAutomatic() {
        try {
            return Arrays.equals(boundaries, automatic(ftp, count()).boundaries);
        } catch (IllegalArgumentException | ArithmeticException e) {
            return false;
        }
    }

    String serialize() {
        StringBuilder values = new StringBuilder().append(ftp);
        for (int boundary : boundaries) values.append(',').append(boundary);
        return values.toString();
    }

    static PowerZones restore(String saved) {
        if (saved == null) return null;
        String[] parts = saved.split(",", -1);
        if (!COUNTS.contains(parts.length)) return null;
        int[] boundaries = new int[parts.length - 1];
        try {
            for (int i = 0; i < boundaries.length; i++) boundaries[i] = Integer.parseInt(parts[i + 1]);
            return new PowerZones(Integer.parseInt(parts[0]), boundaries);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
