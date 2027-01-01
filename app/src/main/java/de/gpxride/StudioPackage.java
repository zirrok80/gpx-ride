package de.gpxride;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/** Import a version 2 Studio archive into private storage, never into the APK assets. */
final class StudioPackage {
    private static final int MIB = 1024 * 1024;
    // 256 sections plus the geometry tiles and textures they share.
    private static final int MAX_ENTRIES = 1600;
    private static final String SHARED = "tiles/[0-9]{1,4}\\.bin|textures/[0-9]{1,3}\\.(jpg|png)";
    private static final long MAX_BYTES = 2048L * MIB;

    record Installed(String routeId, Route route, RoadView.PreparedScene scene, long bytes) {}

    static File root(Context context) {
        return new File(context.getFilesDir(), "worlds");
    }

    static RoadView.PreparedScene scene(Context context, String folder, String title) {
        if (!folder.matches("(package-)?[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid package directory");
        return new RoadView.PreparedScene(new File(root(context), folder), title);
    }

    private static String routeId(Route route) throws Exception {
        // The riding line defines the course. Titles and GLB contents can change between exports.
        var digest = MessageDigest.getInstance("SHA-256");
        var point = ByteBuffer.allocate(3 * Double.BYTES + Integer.BYTES);
        for (Route.Point sample : route.points) {
            point.clear();
            point.putDouble(sample.lat()).putDouble(sample.lon()).putDouble(sample.elevation()).putInt(sample.segment());
            digest.update(point.array());
        }
        return "world-" + RouteLibrary.hex(digest.digest());
    }

    static Installed install(Context context, Uri uri) throws Exception {
        if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported source");
        File root = root(context);
        Files.createDirectories(root.toPath());
        File tmp = Files.createTempDirectory(root.toPath(), "import-").toFile();
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            var names = new HashSet<String>();
            Files.createDirectory(new File(tmp,"tiles").toPath());
            Files.createDirectory(new File(tmp,"textures").toPath());
            long total = 0;
            try (var source = context.getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException("Package unavailable");
                try (var stream = new DigestInputStream(new BufferedInputStream(source), hash);
                     var zip = new ZipInputStream(stream)) {
                    byte[] buffer = new byte[65536];
                    for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                        String name = entry.getName();
                        int limit = switch (name) {
                            case "manifest.json", "route.gpx" -> 12*MIB;
                            case "elevation.json", "preview.jpg" -> 4*MIB;
                            default -> name.matches("part-[0-9]{1,3}\\.gltf") ? 8*MIB
                                : !name.matches(SHARED) ? 0 : name.endsWith(".bin") ? 64*MIB : 8*MIB;
                        };
                        if (limit == 0 || !names.add(name) || names.size() > MAX_ENTRIES) {
                            throw new IOException("Unexpected entry");
                        }
                        int count = 0;
                        boolean tile = name.endsWith(".bin");
                        var packed = new ByteArrayOutputStream();
                        try (var target = tile ? packed : new BufferedOutputStream(new FileOutputStream(new File(tmp,name)))) {
                            for (int n; (n = zip.read(buffer)) != -1;) {
                                if ((count += n) > limit || (tile ? total : (total += n)) > MAX_BYTES) throw new IOException("Oversized package");
                                target.write(buffer,0,n);
                            }
                        }
                        if (tile) {
                            byte[] geometry = TileCodec.decode(packed.toByteArray(), 128*MIB);
                            if ((total += geometry.length) > MAX_BYTES) throw new IOException("Oversized package");
                            Files.write(new File(tmp,name).toPath(), geometry);
                        }
                        zip.closeEntry();
                    }
                    // Hash the full archive to identify this particular rendering.
                    while (stream.read(buffer) != -1) { }
                }
            }
            var json = manifest(tmp);
            if (!names.contains("preview.jpg") || !names.contains("elevation.json")) throw new IOException("Incomplete archive");
            for (int i = 0; i < json.getJSONArray("sections").length(); i++) checkSection(tmp, names, "part-" + i + ".gltf");
            Installed staged = read(context, tmp, json, total);
            String folder = "package-" + RouteLibrary.hex(hash.digest());
            var scene = scene(context, folder, staged.scene().title);
            if (!scene.folder.exists()) Files.move(tmp.toPath(), scene.folder.toPath(), StandardCopyOption.ATOMIC_MOVE);
            return new Installed(staged.routeId(), staged.route(), scene, total);
        } finally {
            if (tmp.exists()) remove(tmp);
        }
    }

    /** Sections may only refer to files of their own package. */
    private static void checkSection(File folder, Set<String> names, String name) throws Exception {
        if (!names.contains(name)) throw new IOException("Missing section");
        var section = new JSONObject(new String(Files.readAllBytes(new File(folder, name).toPath()), StandardCharsets.UTF_8));
        for (String list : new String[] {"buffers", "images"}) {
            var items = section.optJSONArray(list);
            for (int i = 0; items != null && i < items.length(); i++) {
                var item = items.getJSONObject(i);
                String uri = item.getString("uri");
                if (!uri.matches(SHARED) || !names.contains(uri)) throw new IOException("Missing shared file");
                if (list.equals("buffers") && item.getLong("byteLength") != new File(folder, uri).length()) {
                    throw new IOException("Unexpected geometry size");
                }
            }
        }
    }

    private static JSONObject manifest(File folder) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File(folder, "manifest.json").toPath()), StandardCharsets.UTF_8));
    }

    static Installed readLegacy(Context context, File folder) throws Exception {
        long bytes = 0;
        try (var files = Files.walk(folder.toPath())) {
            for (var path : files.filter(Files::isRegularFile).collect(Collectors.toList())) bytes += Files.size(path);
        }
        return read(context, folder, manifest(folder), bytes);
    }

    static void markMigrated(File folder) {
        try {
            new File(folder, "migrated").createNewFile();
        } catch (IOException error) {
            android.util.Log.w("GPXRide", "Could not mark migrated Studio package", error);
        }
    }

    private static Installed read(Context context, File folder, JSONObject manifest, long bytes) throws Exception {
        String title = manifest.getString("title").trim();
        if (title.isEmpty() || title.length() > 160) throw new IOException("Invalid package title");
        var scene = new RoadView.PreparedScene(folder, title);
        try (var gpx = scene.openRoute(context)) {
            Route route = Route.read(gpx, title);
            StudioWorld.read(context, scene, route, manifest);
            return new Installed(routeId(route), route, scene, bytes);
        }
    }

    static void removeUnused(Context context, Set<String> used) {
        File[] folders = root(context).listFiles();
        if (folders == null) return;
        for (File folder : folders) {
            String name = folder.getName();
            boolean newStorage = name.matches("package-[0-9a-f]{64}|import-[0-9]+");
            boolean migrated = name.matches("[0-9a-f]{64}") && new File(folder, "migrated").isFile();
            if ((newStorage || migrated) && !used.contains(name)) {
                try {
                    remove(folder);
                } catch (IOException error) {
                    android.util.Log.w("GPXRide", "Could not remove unused Studio package", error);
                }
            }
        }
    }

    private static void remove(File folder) throws IOException {
        try (var files = Files.walk(folder.toPath())) {
            for (var path : files.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) Files.deleteIfExists(path);
        }
    }
}
