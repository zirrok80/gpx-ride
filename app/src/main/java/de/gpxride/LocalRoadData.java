package de.gpxride;

import android.graphics.BitmapFactory;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Downloads raw map and elevation data and keeps a bounded on-device cache. */
final class LocalRoadData {
    private static final String OVERPASS = "https://ovp.dresel.systems/api/interpreter?data=";
    private static final String TERRAIN = "https://tiles.mapterhorn.com/";
    private static final int TILE_SIZE = 512;
    private static final int TILE_LIMIT = 1024 * 1024;
    private static final long CACHE_LIMIT = 512L * 1024 * 1024;

    record Point(double lat, double lon) {}
    record Bounds(double south, double west, double north, double east) {
        String query() { return String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f", south, west, north, east); }
    }
    record Element(List<Point> points, List<Long> nodes, JSONObject tags) {}

    private final File cache;
    private final int zoom, worldSize;
    private final Map<Long, int[]> elevation = new HashMap<>();

    LocalRoadData(File cache, int zoom) {
        this.cache = cache;
        this.zoom = zoom;
        worldSize = (1 << zoom) * TILE_SIZE;
    }

    List<Element> map(Bounds bounds) throws Exception {
        // Quantize the extract so nearby and overlapping ride sections can reuse the same data.
        var area = new Bounds(Math.floor(bounds.south * 100) / 100, Math.floor(bounds.west * 100) / 100,
            Math.ceil(bounds.north * 100) / 100, Math.ceil(bounds.east * 100) / 100);
        String b = area.query();
        String query = "[out:json][timeout:20][maxsize:33554432];(way[highway][area!=yes](" + b + ");"
            + "way[building](" + b + ");way[natural~\"^(wood|scrub|grassland|water|coastline|beach|bare_rock|sand)$\"](" + b + ");"
            + "way[landuse~\"^(forest|meadow|farmland|grass|vineyard|orchard)$\"](" + b + ");"
            + "node[natural=tree](" + b + "););out geom(" + b + ");";
        String suffix = b.replace(',', '_') + ".json";
        try {
            return elements(query, "map-v2-" + suffix);
        } catch (IOException error) {
            interrupted();
            String legacy = "map-v1-" + suffix;
            if (!new File(cache, legacy).isFile()) throw error;
            return elements(query, legacy);
        }
    }

    List<Element> coastline(Bounds bounds) throws Exception {
        String b = bounds.query();
        String query = "[out:json][timeout:15];way[natural=coastline](" + b + ");out geom(" + b + ");";
        return elements(query, "coast-" + b.replace(',', '_') + ".json");
    }

    private List<Element> elements(String query, String key) throws Exception {
        File file = new File(cache, key);
        byte[] bytes = read(file, 5 * 1024 * 1024);
        boolean downloaded = bytes == null;
        if (downloaded) bytes = download(OVERPASS + URLEncoder.encode(query, "UTF-8"), 5 * 1024 * 1024);
        var data = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        if (data.has("remark")) throw new IOException("Incomplete OpenStreetMap extract.");
        var elements = data.getJSONArray("elements");
        List<Element> result = new ArrayList<>();
        for (int i = 0; i < elements.length(); i++) {
            var value = elements.getJSONObject(i);
            var tags = value.optJSONObject("tags");
            if (tags == null) continue;
            if ("node".equals(value.optString("type"))) {
                result.add(new Element(List.of(point(value)), List.of(), tags));
                continue;
            }
            var coords = value.optJSONArray("geometry");
            var ids = value.optJSONArray("nodes");
            if (coords == null) continue;
            List<Point> points = new ArrayList<>();
            List<Long> nodes = new ArrayList<>();
            for (int j = 0; j < coords.length(); j++) {
                var coord = coords.optJSONObject(j);
                points.add(coord == null ? null : point(coord));
                nodes.add(ids == null ? 0L : ids.optLong(j));
            }
            result.add(new Element(points, nodes, tags));
        }
        if (downloaded) store(file, bytes);
        return result;
    }

    private static Point point(JSONObject value) {
        return new Point(value.optDouble("lat"), value.optDouble("lon"));
    }

    void loadElevation(Bounds bounds) throws IOException {
        int left = (int) Math.floor(pixelX(bounds.west) - 0.5);
        int right = (int) Math.floor(pixelX(bounds.east) - 0.5) + 1;
        int top = (int) Math.floor(pixelY(bounds.north) - 0.5);
        int bottom = (int) Math.floor(pixelY(bounds.south) - 0.5) + 1;
        for (int x = left / TILE_SIZE; x <= right / TILE_SIZE; x++) {
            for (int y = top / TILE_SIZE; y <= bottom / TILE_SIZE; y++) {
                File file = new File(cache, "mapterhorn-" + zoom + "-" + x + "-" + y + ".webp");
                byte[] bytes = read(file, TILE_LIMIT);
                boolean downloaded = bytes == null;
                if (downloaded) bytes = download(TERRAIN + zoom + "/" + x + "/" + y + ".webp", TILE_LIMIT);
                var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap == null) throw new IOException("Invalid elevation tile.");
                try {
                    if (bitmap.getWidth() != TILE_SIZE || bitmap.getHeight() != TILE_SIZE) {
                        throw new IOException("Unexpected elevation tile size.");
                    }
                    int[] colors = new int[TILE_SIZE * TILE_SIZE];
                    bitmap.getPixels(colors, 0, TILE_SIZE, 0, 0, TILE_SIZE, TILE_SIZE);
                    elevation.put(tileKey(x, y), colors);
                } finally {
                    bitmap.recycle();
                }
                if (downloaded) store(file, bytes);
            }
        }
    }

    double height(double lat, double lon) {
        double x = pixelX(lon) - 0.5, y = pixelY(lat) - 0.5;
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        double north = pixelHeight(left, top) * (1 - x + left) + pixelHeight(left + 1, top) * (x - left);
        double south = pixelHeight(left, top + 1) * (1 - x + left) + pixelHeight(left + 1, top + 1) * (x - left);
        return north + (south - north) * (y - top);
    }

    private double pixelHeight(int x, int y) {
        int[] tile = elevation.get(tileKey(x / TILE_SIZE, y / TILE_SIZE));
        int rgb = tile[(y % TILE_SIZE) * TILE_SIZE + x % TILE_SIZE];
        return ((rgb >> 16) & 255) * 256 + ((rgb >> 8) & 255) + (rgb & 255) / 256.0 - 32768;
    }

    static double mercator(double lat) { return Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / (2 * Math.PI); }
    private double pixelX(double lon) { return worldSize * (0.5 + lon / 360); }
    private double pixelY(double lat) { return worldSize * (0.5 - mercator(lat)); }
    private static long tileKey(int x, int y) { return ((long) x << 32) | y; }

    static void interrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("3D calculation cancelled.");
    }

    private static byte[] download(String address, int limit) throws IOException {
        interrupted();
        var connection = (HttpURLConnection) URI.create(address).toURL().openConnection();
        try {
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(24_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "GPX Ride Android/0.1 (local cycle route scenery)");
            int status = connection.getResponseCode();
            if (status == 404) throw new java.io.FileNotFoundException("Map source returned HTTP 404.");
            if (status != 200) throw new IOException("Map source returned HTTP " + status + ".");
            try (var stream = connection.getInputStream(); var bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    interrupted();
                    if (bytes.size() + count > limit) throw new IOException("Map response too large.");
                    bytes.write(buffer, 0, count);
                }
                return bytes.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] read(File file, int maximum) throws IOException {
        if (!file.isFile() || file.length() > maximum) return null;
        byte[] bytes = Files.readAllBytes(file.toPath());
        file.setLastModified(System.currentTimeMillis());
        return bytes;
    }

    static void store(File file, byte[] bytes) throws IOException {
        File temporary = File.createTempFile("cache-", ".tmp", file.getParentFile());
        try {
            Files.write(temporary.toPath(), bytes);
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    static void trim(File cache, File current) {
        File[] entries = cache.listFiles(file -> file.isFile() && !file.getName().endsWith(".tmp"));
        if (entries == null) return;
        Arrays.sort(entries, Comparator.comparingLong(File::lastModified));
        long bytes = Arrays.stream(entries).mapToLong(File::length).sum();
        for (File entry : entries) {
            if (bytes <= CACHE_LIMIT) break;
            if (entry.equals(current)) continue;
            long size = entry.length();
            if (entry.delete()) bytes -= size;
        }
    }
}
