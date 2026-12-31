package de.gpxride;

final class AppRelease {
    static final String DOWNLOAD = "https://github.com/zirrok80/gpx-ride/releases/download/";

    static boolean newer(String tag, String installed) {
        if (!tag.startsWith("v")) throw new IllegalArgumentException();
        int[] remote = parts(tag.substring(1));
        int[] local = parts(installed);
        for (int i = 0; i < 3; i++) {
            if (remote[i] != local[i]) return remote[i] > local[i];
        }
        return false;
    }

    private static int[] parts(String version) {
        if (!version.matches("[0-9]+[.][0-9]+[.][0-9]+")) throw new IllegalArgumentException();
        String[] parts = version.split("[.]");
        return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
    }
}
