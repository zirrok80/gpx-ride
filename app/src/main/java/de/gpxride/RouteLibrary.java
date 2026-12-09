package de.gpxride;

import android.content.ContentValues;
import android.content.Context;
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
    private final File routesDirectory;

    record Entry(String id, String name, double meters, double climb, boolean elevation,
                 boolean favorite, long lastRidden) {}
    record Imported(String id, Route route) {}
    record SavedRide(long savedAt, boolean completed, long duration, double meters,
                     Integer watts, Integer pulse, Double kilojoules, RideRecording.PowerZoneTimes powerZoneTimes) {}

    RouteLibrary(Context context) {
        super(context.getApplicationContext(), "routes.db", null, 4);
        routesDirectory = new File(context.getFilesDir(), "routes");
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
                last_ridden INTEGER NOT NULL DEFAULT 0
            )
            """);
        createRideHistory(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 3) createRideHistory(db);
        else if (oldVersion < 4) db.execSQL("ALTER TABLE rides ADD COLUMN power_zone_times TEXT");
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
                watts INTEGER,
                pulse INTEGER,
                kilojoules REAL,
                power_zone_times TEXT,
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

    List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        try (var result = getReadableDatabase().rawQuery("""
                SELECT id, name, meters, climb, elevation, favorite, last_ridden
                FROM routes ORDER BY favorite DESC, last_ridden DESC, name COLLATE NOCASE
                """, null)) {
            while (result.moveToNext()) {
                entries.add(new Entry(result.getString(0), result.getString(1), result.getDouble(2),
                    result.getDouble(3), result.getInt(4) != 0, result.getInt(5) != 0, result.getLong(6)));
            }
        }
        return entries;
    }

    void setFavorite(String id, boolean favorite) {
        var values = new ContentValues();
        values.put("favorite", favorite ? 1 : 0);
        getWritableDatabase().update("routes", values, "id = ?", new String[] {id});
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
                SELECT saved_at, completed, duration, meters, watts, pulse, kilojoules, power_zone_times
                FROM rides WHERE route_id = ? ORDER BY id DESC
                """, new String[] {rideRouteId(id)})) {
            while (row.moveToNext()) {
                long duration = row.getLong(2);
                rides.add(new SavedRide(row.getLong(0), row.getInt(1) != 0, duration, row.getDouble(3),
                    row.isNull(4) ? null : row.getInt(4), row.isNull(5) ? null : row.getInt(5),
                    row.isNull(6) ? null : row.getDouble(6),
                    RideRecording.PowerZoneTimes.restore(row.getString(7), duration)));
            }
        }
        return rides;
    }

    void saveRide(String id, RideRecording.Result result, boolean completed, Double kilojoules) {
        long savedAt = System.currentTimeMillis();
        var values = new ContentValues();
        values.put("route_id", rideRouteId(id));
        values.put("saved_at", savedAt);
        values.put("completed", completed);
        values.put("duration", result.duration());
        values.put("meters", result.distanceAt(result.duration()));
        values.put("watts", result.watts());
        values.put("pulse", result.pulse());
        values.put("kilojoules", kilojoules);
        if (result.powerZoneTimes() != null) values.put("power_zone_times", result.powerZoneTimes().serialize());
        values.put("trace", result.trace());
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.insertOrThrow("rides", null, values);
            if (id != null) {
                var route = new ContentValues();
                route.put("last_ridden", savedAt);
                db.update("routes", route, "id = ?", new String[] {id});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static String rideRouteId(String id) {
        return id == null ? "demo" : id;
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
