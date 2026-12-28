package de.gpxride;

import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

final class RouteLibrary extends SQLiteOpenHelper {
    private static final long MAX_GPX_BYTES = 20 * 1024 * 1024;
    private static final Pattern ROUTE_ID = Pattern.compile("[0-9a-f]{64}");
    private static final String DEMO_ID = "demo";
    private final Context context;
    private final File routesDirectory;
    private final AssetManager assets;
    private final String rider;

    record Entry(String id, String name, double meters, double climb, boolean elevation,
                 boolean favorite, long lastRidden, byte[] preview, Long worldBytes) {}
    record Imported(String id, Route route, RoadView.PreparedScene scene) {
        Imported(String id, Route route) { this(id, route, null); }
        boolean inLibrary() { return id != null && (scene == null || scene.folder != null); }
    }
    record SavedRide(long savedAt, boolean completed, long duration, double meters,
                     Integer watts, Integer pulse, Double kilojoules, RideRecording.PowerZoneTimes powerZoneTimes,
                     PeakPower.Bests peakPower, long id, PowerDistribution powerDistribution,
                     RideRecording.HeartRateData heartRate, String workoutSummary) {}
    record Statistics(long rides, double meters, long duration, double climb, long ridesWithClimb,
                      double kilojoules, long ridesWithPower, PeakPower.Bests peaks) {}

    RouteLibrary(Context context, int riderId) {
        super(context.getApplicationContext(), "gpx-ride.db", null, 3);
        this.context = context.getApplicationContext();
        rider = Integer.toString(riderId);
        routesDirectory = new File(context.getFilesDir(), "shared-routes");
        assets = context.getAssets();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("""
            CREATE TABLE routes (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                meters REAL NOT NULL,
                climb REAL NOT NULL,
                elevation INTEGER NOT NULL,
                preview BLOB NOT NULL,
                world_folder TEXT,
                world_bytes INTEGER
            )
            """);
        db.execSQL("""
            CREATE TABLE favorites (
                rider_id INTEGER NOT NULL,
                route_id TEXT NOT NULL,
                PRIMARY KEY (rider_id, route_id)
            )
            """);
        db.execSQL("""
            CREATE TABLE rides (
                rider_id INTEGER NOT NULL,
                id INTEGER PRIMARY KEY,
                route_id TEXT NOT NULL,
                saved_at INTEGER NOT NULL,
                completed INTEGER NOT NULL,
                duration INTEGER NOT NULL,
                meters REAL NOT NULL,
                climb_meters REAL,
                watts INTEGER,
                pulse INTEGER,
                kilojoules REAL,
                power_zone_times TEXT,
                peak_5s INTEGER,
                peak_1m INTEGER,
                peak_5m INTEGER,
                peak_20m INTEGER,
                power_distribution BLOB,
                heart_rate_distribution BLOB,
                heart_rate_zones TEXT,
                trace BLOB NOT NULL,
                workout_summary TEXT
            )
            """);
        db.execSQL("CREATE INDEX rides_by_route ON rides (rider_id, route_id, id DESC)");
        migrateLegacyWorlds(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE routes ADD COLUMN world_folder TEXT");
            db.execSQL("ALTER TABLE routes ADD COLUMN world_bytes INTEGER");
            migrateLegacyWorlds(db);
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE rides ADD COLUMN workout_summary TEXT");
    }

    private void migrateLegacyWorlds(SQLiteDatabase db) {
        File[] folders = StudioPackage.root(context).listFiles((dir, name) -> ROUTE_ID.matcher(name).matches());
        if (folders == null) return;
        Arrays.sort(folders, Comparator.comparingLong(File::lastModified));
        var segments = context.getSharedPreferences("shared-segments", Context.MODE_PRIVATE);
        var migratedSegments = segments.edit();
        for (File folder : folders) {
            StudioPackage.Installed world;
            try {
                world = StudioPackage.readLegacy(context, folder);
            } catch (Exception error) {
                Log.w("GPXRide", "Could not migrate Studio package", error);
                continue;
            }
            saveWorld(db, world);
            StudioPackage.markMigrated(folder);
            String previous = world.scene().rideId();
            db.execSQL("UPDATE rides SET route_id = ? WHERE route_id = ?", new String[]{world.routeId(), previous});
            String saved = segments.getString(previous, null);
            if (saved != null && !segments.contains(world.routeId())) migratedSegments.putString(world.routeId(), saved);
        }
        migratedSegments.apply();
    }

    Imported importGpx(InputStream source, String fallbackName) throws Exception {
        Files.createDirectories(routesDirectory.toPath());
        File temporary = File.createTempFile("gpx-", ".tmp", routesDirectory);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var copy = new DigestOutputStream(Files.newOutputStream(temporary.toPath()), digest)) {
                byte[] buffer = new byte[16_384];
                long total = 0;
                int count;
                while ((count = source.read(buffer)) != -1) {
                    if ((total += count) > MAX_GPX_BYTES) throw new IOException("GPX exceeds 20 MiB.");
                    copy.write(buffer, 0, count);
                }
            }
            Route route;
            try (InputStream input = Files.newInputStream(temporary.toPath())) {
                route = Route.read(input, fallbackName);
            }
            String id = hex(digest.digest());
            File target = routeFile(id);
            if (!target.isFile()) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            }

            getWritableDatabase().insertWithOnConflict("routes", null,
                routeValues(id, route.name, route), SQLiteDatabase.CONFLICT_IGNORE);
            return new Imported(id, route);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    Imported importWorld(Uri uri) throws Exception {
        synchronized (StudioPackage.class) {
            SQLiteDatabase db = getWritableDatabase();
            var world = StudioPackage.install(context, uri);
            saveWorld(db, world);
            return new Imported(world.routeId(), world.route(), world.scene());
        }
    }

    private static ContentValues routeValues(String id, String title, Route route) {
        var values = new ContentValues();
        values.put("id", id);
        values.put("name", title);
        values.put("preview", RoutePreview.sample(route));
        values.put("meters", route.length);
        values.put("climb", route.climb);
        values.put("elevation", route.hasElevation ? 1 : 0);
        return values;
    }

    private static void saveWorld(SQLiteDatabase db, StudioPackage.Installed world) {
        var values = routeValues(world.routeId(), world.scene().title, world.route());
        values.put("world_folder", world.scene().directory);
        values.put("world_bytes", world.bytes());
        // Favorites and rides reference the stable route ID across package versions.
        db.replaceOrThrow("routes", null, values);
    }

    Imported open(String id) throws Exception {
        String title, folder;
        try (var result = getReadableDatabase().rawQuery("SELECT name, world_folder FROM routes WHERE id = ?", new String[] {id})) {
            if (!result.moveToFirst()) throw new IOException("Route not in library.");
            title = result.getString(0);
            folder = result.getString(1);
        }
        var scene = folder == null ? null : StudioPackage.scene(context, folder, title);
        try (InputStream input = scene == null ? Files.newInputStream(routeFile(id).toPath()) : scene.openRoute(context)) {
            return new Imported(id, Route.read(input, title), scene);
        }
    }

    void removeUnusedWorlds() {
        synchronized (StudioPackage.class) {
            var used = new HashSet<String>();
            try (var rows = getReadableDatabase().rawQuery("SELECT world_folder FROM routes WHERE world_folder IS NOT NULL", null)) {
                while (rows.moveToNext()) used.add(rows.getString(0));
            }
            StudioPackage.removeUnused(context, used);
        }
    }

    Route loadDemo() throws Exception {
        try (InputStream source = assets.open("demo.gpx")) {
            return Route.read(source, "Teststrecke");
        }
    }

    List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        try (var result = getReadableDatabase().rawQuery("""
                SELECT r.id, r.name, r.meters, r.climb, r.elevation,
                       f.route_id IS NOT NULL AS favorite,
                       (SELECT MAX(saved_at) FROM rides WHERE rider_id = ? AND route_id = r.id) AS last_ridden,
                       r.preview, r.world_bytes
                FROM routes r LEFT JOIN favorites f ON f.route_id = r.id AND f.rider_id = ?
                ORDER BY favorite DESC, last_ridden DESC, r.name COLLATE NOCASE
                """, new String[]{rider, rider})) {
            while (result.moveToNext()) {
                entries.add(new Entry(result.getString(0), result.getString(1), result.getDouble(2),
                    result.getDouble(3), result.getInt(4) != 0, result.getInt(5) != 0, result.getLong(6),
                    result.getBlob(7), result.isNull(8) ? null : result.getLong(8)));
            }
        }
        return entries;
    }

    boolean hasRoute(String id) {
        try (Cursor row = getReadableDatabase().rawQuery("SELECT 1 FROM routes WHERE id = ?", new String[]{id})) {
            return row.moveToFirst();
        }
    }

    void deleteRoute(Entry entry) throws IOException {
        String id = entry.id();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            // Activities remain available after reimporting the same route.
            db.delete("favorites", "route_id = ?", new String[]{id});
            db.delete("routes", "id = ?", new String[]{id});
            if (entry.worldBytes() == null) Files.deleteIfExists(routeFile(id).toPath());
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void setFavorite(String id, boolean favorite) {
        SQLiteDatabase db = getWritableDatabase();
        if (favorite) {
            db.execSQL("INSERT OR IGNORE INTO favorites (rider_id, route_id) VALUES (?, ?)", new Object[]{rider, id});
        } else {
            db.delete("favorites", "rider_id = ? AND route_id = ?", new String[]{rider, id});
        }
    }

    RideRecording.Result rideTrace(long id) {
        try (var row = getReadableDatabase().rawQuery("SELECT duration, trace FROM rides WHERE rider_id = ? AND id = ?",
                new String[]{rider, Long.toString(id)})) {
            return row.moveToFirst() && !row.isNull(1)
                ? RideRecording.Result.fromTrace(row.getLong(0), null, null, row.getBlob(1)) : null;
        }
    }

    Segments.History segmentHistory(String id, java.util.List<Segments.Section> sections) {
        var history = new Segments.History();
        if (sections.isEmpty()) return history;
        try (var rows = getReadableDatabase().rawQuery(
                "SELECT duration, trace, saved_at FROM rides WHERE rider_id = ? AND route_id = ? AND trace IS NOT NULL ORDER BY id",
                new String[]{rider, rideRouteId(id)})) {
            while (rows.moveToNext()) {
                var ride = RideRecording.Result.fromTrace(rows.getLong(0), null, null, rows.getBlob(1));
                if (ride != null) history.add(sections, ride, rows.getLong(2));
            }
        }
        return history;
    }

    RideRecording.PreviousRides previousRides(String id) {
        SQLiteDatabase db = getReadableDatabase();
        String key = rideRouteId(id);
        return new RideRecording.PreviousRides(completedRide(db, key, "id DESC"),
            completedRide(db, key, "duration ASC, id DESC"));
    }

    private RideRecording.Result completedRide(SQLiteDatabase db, String key, String order) {
        try (var row = db.rawQuery("""
                SELECT duration, watts, pulse, trace FROM rides
                WHERE id = (
                    SELECT id FROM rides WHERE rider_id = ? AND route_id = ? AND completed = 1 ORDER BY %s LIMIT 1
                )
                """.formatted(order), new String[] {rider, key})) {
            if (!row.moveToFirst()) return null;
            Integer watts = row.isNull(1) ? null : row.getInt(1);
            Integer pulse = row.isNull(2) ? null : row.getInt(2);
            return RideRecording.Result.fromTrace(row.getLong(0), watts, pulse, row.getBlob(3));
        }
    }

    List<SavedRide> savedRides(String id) {
        List<SavedRide> rides = new ArrayList<>();
        try (var row = getReadableDatabase().rawQuery("""
                SELECT saved_at, completed, duration, meters, watts, pulse, kilojoules, power_zone_times,
                    peak_5s, peak_1m, peak_5m, peak_20m, id, power_distribution, heart_rate_distribution, heart_rate_zones,
                    workout_summary
                FROM rides WHERE rider_id = ? AND route_id = ? ORDER BY id DESC
                """, new String[] {rider, rideRouteId(id)})) {
            while (row.moveToNext()) {
                long duration = row.getLong(2);
                var pulse = HeartRateDistribution.restore(row.getBlob(14), duration);
                var heartRate = pulse == null ? null : new RideRecording.HeartRateData(pulse, HeartRateZones.restore(row.getString(15)));
                rides.add(new SavedRide(row.getLong(0), row.getInt(1) != 0, duration, row.getDouble(3),
                    row.isNull(4) ? null : row.getInt(4), row.isNull(5) ? null : row.getInt(5),
                    row.isNull(6) ? null : row.getDouble(6),
                    RideRecording.PowerZoneTimes.restore(row.getString(7), duration),
                    readPeaks(row, 8), row.getLong(12), PowerDistribution.restore(row.getBlob(13), duration), heartRate,
                    row.getString(16)));
            }
        }
        return rides;
    }

    PeakPower.Bests bestPowerBefore(Long rideId) {
        String selection = rideId == null ? "" : " AND id < ?";
        String[] args = rideId == null ? new String[]{rider} : new String[]{rider, Long.toString(rideId)};
        try (var row = getReadableDatabase().rawQuery(
            "SELECT MAX(peak_5s), MAX(peak_1m), MAX(peak_5m), MAX(peak_20m) FROM rides WHERE rider_id = ?" + selection, args)) {
            row.moveToFirst();
            return readPeaks(row, 0);
        }
    }

    private static PeakPower.Bests readPeaks(Cursor row, int start) {
        return new PeakPower.Bests(row.isNull(start) ? null : row.getInt(start),
            row.isNull(start + 1) ? null : row.getInt(start + 1),
            row.isNull(start + 2) ? null : row.getInt(start + 2),
            row.isNull(start + 3) ? null : row.getInt(start + 3));
    }

    Statistics statistics() {
        SQLiteDatabase db = getReadableDatabase();
        try (var row = db.rawQuery("""
                SELECT COUNT(*), COALESCE(SUM(rides.meters), 0), COALESCE(SUM(duration), 0),
                    COALESCE(SUM(climb_meters), 0), COUNT(climb_meters),
                    COALESCE(SUM(kilojoules), 0), COUNT(kilojoules),
                    MAX(peak_5s), MAX(peak_1m), MAX(peak_5m), MAX(peak_20m)
                FROM rides WHERE rider_id = ?
                """, new String[]{rider})) {
            row.moveToFirst();
            return new Statistics(row.getLong(0), row.getDouble(1), row.getLong(2), row.getDouble(3),
                row.getLong(4), row.getDouble(5), row.getLong(6), readPeaks(row, 7));
        }
    }

    long saveRide(String id, Route riddenRoute, RideRecording.Result result, boolean completed, Double kilojoules,
                  Workout.Summary workoutSummary) {
        long savedAt = System.currentTimeMillis();
        var values = new ContentValues();
        values.put("rider_id", rider);
        values.put("route_id", rideRouteId(id));
        values.put("saved_at", savedAt);
        values.put("completed", completed);
        values.put("duration", result.duration());
        double meters = result.distanceAt(result.duration());
        values.put("meters", meters);
        if (workoutSummary != null) {
            values.put("workout_summary", workoutSummary.encode());
            values.put("climb_meters", 0);
        } else if (riddenRoute != null && riddenRoute.hasElevation) {
            values.put("climb_meters", riddenRoute.climbTo(meters));
        }
        values.put("watts", result.watts());
        values.put("pulse", result.pulse());
        values.put("kilojoules", kilojoules);
        if (result.powerZoneTimes() != null) values.put("power_zone_times", result.powerZoneTimes().serialize());
        var peaks = result.peakPower();
        values.put("peak_5s", peaks.fiveSeconds());
        values.put("peak_1m", peaks.oneMinute());
        values.put("peak_5m", peaks.fiveMinutes());
        values.put("peak_20m", peaks.twentyMinutes());
        if (result.powerDistribution() != null) values.put("power_distribution", result.powerDistribution().encode());
        var heartRate = result.heartRate();
        if (heartRate != null) {
            values.put("heart_rate_distribution", heartRate.distribution().encode());
            if (heartRate.zones() != null) values.put("heart_rate_zones", heartRate.zones().serialize());
        }
        values.put("trace", result.trace());
        return getWritableDatabase().insertOrThrow("rides", null, values);
    }

    private static String rideRouteId(String id) {
        return id == null ? DEMO_ID : id;
    }

    private File routeFile(String id) throws IOException {
        if (!ROUTE_ID.matcher(id).matches()) throw new IOException("Invalid route ID.");
        return new File(routesDirectory, id + ".gpx");
    }

    static String hex(byte[] bytes) {
        String digits = "0123456789abcdef";
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            text.append(digits.charAt((b >>> 4) & 15));
            text.append(digits.charAt(b & 15));
        }
        return text.toString();
    }
}
