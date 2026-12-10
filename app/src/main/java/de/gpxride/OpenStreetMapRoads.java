package de.gpxride;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

final class OpenStreetMapRoads {
    static final double WINDOW_METERS = 2400;
    private static final double OVERLAP_METERS = RoadProfile.LOOK_AHEAD + 50;
    private static final int MAX_BYTES = 2_000_000;
    private static final String HIGHWAYS = "primary|secondary|tertiary|unclassified|residential|living_street"
        + "|service|pedestrian|track|cycleway|path|trunk|(primary|secondary|tertiary|trunk)_link";

    static int windowAt(double meters) {
        return (int) ((meters + RoadProfile.LOOK_AHEAD) / WINDOW_METERS);
    }

    static List<RoadJunctions.Junction> fetch(Route route, int window) throws IOException, JSONException {
        double start = Math.max(0, window * WINDOW_METERS - OVERLAP_METERS);
        double end = Math.min(route.length, (window + 1) * WINDOW_METERS + OVERLAP_METERS);
        String query = corridorQuery(route, start, end);
        var center = route.at((start + end) / 2);
        String endpoint = center.lat() >= 34 && center.lat() <= 72 && center.lon() >= -32 && center.lon() <= 45
            ? "https://ovp.dresel.systems/api/interpreter"
            : "https://overpass.private.coffee/api/interpreter";
        URL url = new URL(endpoint + "?data="
            + URLEncoder.encode(query, StandardCharsets.UTF_8.name()));
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(5_000);
        connection.setReadTimeout(12_000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "GPX-Ride Android (road preview)");
        try (var input = connection.getInputStream()) {
            var json = new JSONObject(readResponse(input));
            if (json.has("remark")) throw new IOException("Incomplete street data.");
            return RoadJunctions.match(route, start, end, decodeWays(json));
        } finally {
            connection.disconnect();
        }
    }

    private static String readResponse(InputStream input) throws IOException {
        var response = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = input.read(buffer)) != -1;) {
            if (response.size() + count > MAX_BYTES) throw new IOException("Street data exceeds size limit.");
            response.write(buffer, 0, count);
        }
        return new String(response.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String corridorQuery(Route route, double start, double end) {
        StringBuilder query = new StringBuilder("[out:json][timeout:9];(");
        StringJoiner coordinates = new StringJoiner(",");
        int segment = route.at(start).segment();
        for (double meters = start; ; meters = Math.min(end, meters + 45)) {
            var point = route.at(meters);
            if (point.segment() != segment) {
                appendCorridor(query, coordinates);
                coordinates = new StringJoiner(",");
                segment = point.segment();
            }
            coordinates.add(String.format(Locale.ROOT, "%.5f,%.5f", point.lat(), point.lon()));
            if (meters == end) break;
        }
        appendCorridor(query, coordinates);
        return query.append(");out geom;").toString();
    }

    private static void appendCorridor(StringBuilder query, StringJoiner coordinates) {
        query.append("way(around:65,").append(coordinates).append(")[highway~\"^(")
            .append(HIGHWAYS).append(")$\"];");
    }

    private static List<RoadJunctions.Way> decodeWays(JSONObject json) throws JSONException {
        var elements = json.getJSONArray("elements");
        List<RoadJunctions.Way> ways = new ArrayList<>();
        for (int i = 0; i < elements.length(); i++) {
            JSONObject way = elements.getJSONObject(i);
            var ids = way.getJSONArray("nodes");
            var geometry = way.getJSONArray("geometry");
            if (ids.length() != geometry.length()) continue;
            List<RoadJunctions.Node> points = new ArrayList<>(ids.length());
            for (int j = 0; j < ids.length(); j++) {
                JSONObject point = geometry.getJSONObject(j);
                points.add(new RoadJunctions.Node(ids.getLong(j), point.getDouble("lat"), point.getDouble("lon")));
            }
            String highway = way.getJSONObject("tags").optString("highway");
            double width = switch (highway) {
                case "path", "cycleway" -> 0.9;
                case "track", "service" -> 1.65;
                default -> 2.5;
            };
            ways.add(new RoadJunctions.Way(points, width));
        }
        return ways;
    }
}
