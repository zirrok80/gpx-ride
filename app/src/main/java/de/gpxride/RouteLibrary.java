package de.gpxride;

import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class RouteLibrary extends SQLiteOpenHelper {
    private static final long MAX_GPX_BYTES = 20 * 1024 * 1024;
    private static final Pattern ROUTE_ID = Pattern.compile("[0-9a-f]{64}");
    private static final String DEMO_ID = "demo";
    private final File routesDirectory;
    private final AssetManager assets;

    record Entry(String id, String name, double meters, double climb, boolean elevation,
                 boolean favorite, long lastRidden, byte[] preview) {}
    record Imported(String id, Route route) {}
    record SavedRide(long savedAt, boolean completed, long duration, double meters,
                     Integer watts, Integer pulse, Double kilojoules, RideRecording.PowerZoneTimes powerZoneTimes,
                     PeakPower.Bests peakPower, long id, PowerDistribution powerDistribution,
                     RideRecording.HeartRateData heartRate) {}
    record Statistics(long rides, double meters, long duration, double climb, long ridesWithClimb,
                      double kilojoules, long ridesWithPower, PeakPower.Bests peaks) {}

    RouteLibrary(Context context, int riderId) {
        super(context.getApplicationContext(), "routes-" + riderId + ".db", null, 9);
        routesDirectory = new File(context.getFilesDir(), "routes-" + riderId);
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
                favorite INTEGER NOT NULL DEFAULT 0,
                last_ridden INTEGER NOT NULL DEFAULT 0,
                preview BLOB
            )
            """);
        createRideHistory(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 9) db.execSQL("ALTER TABLE routes ADD COLUMN preview BLOB");
        if (oldVersion < 3) createRideHistory(db);
        else {
            if (oldVersion < 4) db.execSQL("ALTER TABLE rides ADD COLUMN power_zone_times TEXT");
            if (oldVersion < 5) {
                db.execSQL("ALTER TABLE rides ADD COLUMN peak_5s INTEGER");
                db.execSQL("ALTER TABLE rides ADD COLUMN peak_1m INTEGER");
                db.execSQL("ALTER TABLE rides ADD COLUMN peak_5m INTEGER");
                db.execSQL("ALTER TABLE rides ADD COLUMN peak_20m INTEGER");
            }
            if (oldVersion < 6) db.execSQL("ALTER TABLE rides ADD COLUMN climb_meters REAL");
            if (oldVersion < 7) db.execSQL("ALTER TABLE rides ADD COLUMN power_distribution BLOB");
            if (oldVersion < 8) {
                db.execSQL("ALTER TABLE rides ADD COLUMN heart_rate_distribution BLOB");
                db.execSQL("ALTER TABLE rides ADD COLUMN heart_rate_zones TEXT");
            }
        }
        if (oldVersion == 2) {
            db.execSQL("""
                INSERT INTO rides (route_id, completed, duration, meters, watts, pulse, trace)
                SELECT last_rides.id, 1, duration, COALESCE(routes.meters, 0), watts, pulse, trace
                FROM last_rides LEFT JOIN routes ON routes.id = last_rides.id
                """);
        }
    }

    private static void createRideHistory(SQLiteDatabase db) {
        db.execSQL("""
            CREATE TABLE rides (
                id INTEGER PRIMARY KEY,
                route_id TEXT NOT NULL,
                saved_at INTEGER,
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
                trace BLOB NOT NULL
            )
            """);
        db.execSQL("CREATE INDEX rides_by_route ON rides (route_id, id DESC)");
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

            var values = new ContentValues();
            values.put("id", id);
            values.put("name", route.name);
            values.put("preview", RoutePreview.sample(route));
            values.put("meters", route.length);
            values.put("climb", route.climb);
            values.put("elevation", route.hasElevation ? 1 : 0);
            getWritableDatabase().insertWithOnConflict("routes", null, values, SQLiteDatabase.CONFLICT_IGNORE);
            return new Imported(id, route);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    Route load(String id) throws Exception {
        File file = routeFile(id);
        String title;
        try (var result = getReadableDatabase().rawQuery("SELECT name FROM routes WHERE id = ?", new String[] {id})) {
            if (!result.moveToFirst()) throw new IOException("Route not in library.");
            title = result.getString(0);
        }
        try (InputStream input = Files.newInputStream(file.toPath())) {
            return Route.read(input, title);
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
                SELECT id, name, meters, climb, elevation, favorite, last_ridden, preview
                FROM routes ORDER BY favorite DESC, last_ridden DESC, name COLLATE NOCASE
                """, null)) {
            while (result.moveToNext()) {
                entries.add(new Entry(result.getString(0), result.getString(1), result.getDouble(2),
                    result.getDouble(3), result.getInt(4) != 0, result.getInt(5) != 0, result.getLong(6), result.getBlob(7)));
            }
        }
        // Generate missing previews once for routes imported before the preview column existed.
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.preview() != null) continue;
            try {
                byte[] preview = RoutePreview.sample(load(entry.id()));
                ContentValues values = new ContentValues();
                values.put("preview", preview);
                getWritableDatabase().update("routes", values, "id = ?", new String[]{entry.id()});
                entries.set(i, new Entry(entry.id(), entry.name(), entry.meters(), entry.climb(),
                    entry.elevation(), entry.favorite(), entry.lastRidden(), preview));
            } catch (Exception e) {
                android.util.Log.w("GPXRide", "Route preview unavailable", e);
            }
        }
        return entries;
    }

    void setFavorite(String id, boolean favorite) {
        var values = new ContentValues();
        values.put("favorite", favorite ? 1 : 0);
        getWritableDatabase().update("routes", values, "id = ?", new String[] {id});
    }

    RideRecording.Result rideTrace(long id) {
        try (var row = getReadableDatabase().rawQuery("SELECT duration, trace FROM rides WHERE id = ?",
                new String[]{Long.toString(id)})) {
            return row.moveToFirst() && !row.isNull(1)
                ? RideRecording.Result.fromTrace(row.getLong(0), null, null, row.getBlob(1)) : null;
        }
    }

    Segments.History segmentHistory(String id, java.util.List<Segments.Section> sections) {
        var history = new Segments.History();
        if (sections.isEmpty()) return history;
        try (var rows = getReadableDatabase().rawQuery(
                "SELECT duration, trace FROM rides WHERE route_id = ? AND trace IS NOT NULL ORDER BY id",
                new String[]{rideRouteId(id)})) {
            while (rows.moveToNext()) {
                var ride = RideRecording.Result.fromTrace(rows.getLong(0), null, null, rows.getBlob(1));
                if (ride != null) history.add(sections, ride);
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
                    SELECT id FROM rides WHERE route_id = ? AND completed = 1 ORDER BY %s LIMIT 1
                )
                """.formatted(order), new String[] {key})) {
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
                    peak_5s, peak_1m, peak_5m, peak_20m, id, power_distribution, heart_rate_distribution, heart_rate_zones
                FROM rides WHERE route_id = ? ORDER BY id DESC
                """, new String[] {rideRouteId(id)})) {
            while (row.moveToNext()) {
                long duration = row.getLong(2);
                var pulse = HeartRateDistribution.restore(row.getBlob(14), duration);
                var heartRate = pulse == null ? null : new RideRecording.HeartRateData(pulse, HeartRateZones.restore(row.getString(15)));
                rides.add(new SavedRide(row.getLong(0), row.getInt(1) != 0, duration, row.getDouble(3),
                    row.isNull(4) ? null : row.getInt(4), row.isNull(5) ? null : row.getInt(5),
                    row.isNull(6) ? null : row.getDouble(6),
                    RideRecording.PowerZoneTimes.restore(row.getString(7), duration),
                    readPeaks(row, 8), row.getLong(12), PowerDistribution.restore(row.getBlob(13), duration), heartRate));
            }
        }
        return rides;
    }

    PeakPower.Bests bestPowerBefore(Long rideId) {
        String selection = rideId == null ? "" : " WHERE id < ?";
        String[] args = rideId == null ? null : new String[] {Long.toString(rideId)};
        try (var row = getReadableDatabase().rawQuery(
            "SELECT MAX(peak_5s), MAX(peak_1m), MAX(peak_5m), MAX(peak_20m) FROM rides" + selection, args)) {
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
                    COALESCE(SUM(kilojoules), 0), COUNT(kilojoules),
                    MAX(peak_5s), MAX(peak_1m), MAX(peak_5m), MAX(peak_20m),
                    COALESCE(SUM(COALESCE(climb_meters, CASE WHEN completed = 1 AND elevation = 1 THEN climb END)), 0),
                    COUNT(COALESCE(climb_meters, CASE WHEN completed = 1 AND elevation = 1 THEN climb END))
                FROM rides LEFT JOIN routes ON routes.id = rides.route_id
                """, null)) {
            row.moveToFirst();
            var peaks = readPeaks(row, 5);
            double climb = row.getDouble(9);
            long ridesWithClimb = row.getLong(10);
            // Older partial rides only stored the endpoint. Read each route once to recover its ridden ascent.
            try (var legacy = db.rawQuery("""
                    SELECT rides.route_id, rides.meters FROM rides
                    LEFT JOIN routes ON routes.id = rides.route_id
                    WHERE climb_meters IS NULL AND (rides.route_id = ? OR (completed = 0 AND elevation = 1))
                    ORDER BY rides.route_id
                    """, new String[] {DEMO_ID})) {
                String previous = null;
                Route route = null;
                while (legacy.moveToNext()) {
                    String id = legacy.getString(0);
                    if (!id.equals(previous)) {
                        previous = id;
                        route = loadHistoricalRoute(id);
                    }
                    if (route != null && route.hasElevation) {
                        climb += route.climbTo(legacy.getDouble(1));
                        ridesWithClimb++;
                    }
                }
            }
            return new Statistics(row.getLong(0), row.getDouble(1), row.getLong(2), climb, ridesWithClimb,
                row.getDouble(3), row.getLong(4), peaks);
        }
    }

    private Route loadHistoricalRoute(String id) {
        try {
            return id.equals(DEMO_ID) ? loadDemo() : load(id);
        } catch (Exception e) {
            android.util.Log.w("GPXRide", "Could not read historical ride elevations", e);
            return null;
        }
    }

    long saveRide(String id, Route riddenRoute, RideRecording.Result result, boolean completed, Double kilojoules) {
        long savedAt = System.currentTimeMillis();
        var values = new ContentValues();
        values.put("route_id", rideRouteId(id));
        values.put("saved_at", savedAt);
        values.put("completed", completed);
        values.put("duration", result.duration());
        double meters = result.distanceAt(result.duration());
        values.put("meters", meters);
        if (riddenRoute.hasElevation) values.put("climb_meters", riddenRoute.climbTo(meters));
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
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long rowId = db.insertOrThrow("rides", null, values);
            if (id != null) {
                var route = new ContentValues();
                route.put("last_ridden", savedAt);
                db.update("routes", route, "id = ?", new String[] {id});
            }
            db.setTransactionSuccessful();
            return rowId;
        } finally {
            db.endTransaction();
        }
    }

    private static String rideRouteId(String id) {
        return id == null ? DEMO_ID : id;
    }

    private File routeFile(String id) throws IOException {
        if (!ROUTE_ID.matcher(id).matches()) throw new IOException("Invalid route ID.");
        return new File(routesDirectory, id + ".gpx");
    }

    private static String hex(byte[] bytes) {
        String digits = "0123456789abcdef";
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            text.append(digits.charAt((b >>> 4) & 15));
            text.append(digits.charAt(b & 15));
        }
        return text.toString();
    }
}
