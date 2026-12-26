package de.gpxride;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/** Import a version 1 Studio archive into private storage, never into the APK assets. */
final class StudioPackage {
    private static final int MIB = 1024 * 1024;
    private static final int MAX_PARTS = 256;
    private static final long MAX_BYTES = 2048L * MIB;

    static List<RoadView.PreparedScene> list(Context context) {
        var worlds = new ArrayList<RoadView.PreparedScene>();
        File[] folders = new File(context.getFilesDir(), "worlds").listFiles();
        if (folders == null) return worlds;
        for (var folder : folders) {
            if (!folder.getName().matches("[0-9a-f]{64}")) continue;
            try {
                String title = new String(Files.readAllBytes(new File(folder,"title.txt").toPath()), StandardCharsets.UTF_8);
                worlds.add(new RoadView.PreparedScene(folder, title));
            } catch (IOException ignored) { }
        }
        worlds.sort((a,b) -> a.title.compareToIgnoreCase(b.title));
        return worlds;
    }

    static RoadView.PreparedScene install(Context context, Uri uri) throws Exception {
        if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported source");
        File root = new File(context.getFilesDir(), "worlds");
        Files.createDirectories(root.toPath());
        File tmp = Files.createTempDirectory(root.toPath(), "import-").toFile();
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            var names = new HashSet<String>();
            Files.createDirectory(new File(tmp,"sections").toPath());
            try (var source = context.getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException("Package unavailable");
                try (var stream = new DigestInputStream(new BufferedInputStream(source), hash);
                     var zip = new ZipInputStream(stream)) {
                    byte[] buffer = new byte[65536];
                    long total = 0;
                    for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                        String name = entry.getName();
                        int limit = switch (name) {
                            case "manifest.json", "route.gpx" -> 12*MIB;
                            case "elevation.json", "preview.jpg" -> 4*MIB;
                            default -> name.matches("sections/part-[0-9]{1,3}\\.glb") ? 128*MIB : 0;
                        };
                        if (limit == 0 || !names.add(name) || names.size() > MAX_PARTS+4) {
                            throw new IOException("Unexpected entry");
                        }
                        int count = 0;
                        try (var target = new BufferedOutputStream(new FileOutputStream(new File(tmp,name)))) {
                            for (int n; (n = zip.read(buffer)) != -1;) {
                                if ((count += n) > limit || (total += n) > MAX_BYTES) throw new IOException("Oversized package");
                                target.write(buffer,0,n);
                            }
                        }
                        zip.closeEntry();
                    }
                    // Include the complete ZIP directory in the stable library key.
                    while (stream.read(buffer) != -1) { }
                }
            }
            var json = new JSONObject(new String(Files.readAllBytes(new File(tmp,"manifest.json").toPath()),StandardCharsets.UTF_8));
            String title = json.getString("title").trim();
            if (title.isEmpty() || title.length()>160 || !names.contains("preview.jpg") || !names.contains("elevation.json")
                    || names.size()!=4+json.getJSONArray("sections").length()) throw new IOException("Incomplete archive");
            var staged = new RoadView.PreparedScene(tmp,title);
            try (var gpx = staged.openRoute(context)) {
                StudioWorld.read(context, staged, Route.read(gpx,title));
            }
            Files.write(new File(tmp,"title.txt").toPath(),title.getBytes(StandardCharsets.UTF_8));
            String id = String.format(java.util.Locale.ROOT,"%064x",new java.math.BigInteger(1,hash.digest()));
            File destination = new File(root,id);
            if (!destination.exists()) Files.move(tmp.toPath(),destination.toPath());
            return new RoadView.PreparedScene(destination,title);
        } finally {
            if (tmp.exists()) {
                try (var files = Files.walk(tmp.toPath())) {
                    files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                }
            }
        }
    }
}
