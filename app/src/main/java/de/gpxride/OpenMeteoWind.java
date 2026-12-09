package de.gpxride;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.StringJoiner;

final class OpenMeteoWind {
    static RouteWind fetch(Route route) throws IOException, JSONException {
        int count = Math.max(2, Math.min(16, 1 + (int) Math.ceil(route.length / 10_000)));
        double[] distances = new double[count];
        StringJoiner latitudes = new StringJoiner(",");
        StringJoiner longitudes = new StringJoiner(",");
        for (int i = 0; i < count; i++) {
            distances[i] = route.length * i / (count - 1);
            var point = route.at(distances[i]);
            latitudes.add(String.format(Locale.ROOT, "%.5f", point.lat()));
            longitudes.add(String.format(Locale.ROOT, "%.5f", point.lon()));
        }

        URL url = new URL("https://api.open-meteo.com/v1/forecast?latitude=" + latitudes + "&longitude=" + longitudes
            + "&current=wind_speed_10m,wind_direction_10m&wind_speed_unit=ms");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(5_000);
        connection.setReadTimeout(5_000);
        connection.setRequestProperty("Accept", "application/json");
        try (var input = connection.getInputStream()) {
            String json = new String(input.readNBytes(65_536), StandardCharsets.UTF_8);
            return decode(json, distances);
        } finally {
            connection.disconnect();
        }
    }

    private static RouteWind decode(String json, double[] distances) throws JSONException, IOException {
        Object response = new JSONTokener(json).nextValue();
        if (!(response instanceof JSONArray locations) || locations.length() != distances.length) {
            throw new IOException("Unexpected number of wind forecasts.");
        }
        var samples = new ArrayList<RouteWind.Sample>(distances.length);
        for (int i = 0; i < distances.length; i++) {
            JSONObject location = locations.optJSONObject(i);
            JSONObject current = location == null ? null : location.optJSONObject("current");
            if (current == null) continue;
            double speed = current.optDouble("wind_speed_10m");
            double direction = current.optDouble("wind_direction_10m");
            if (Double.isFinite(speed) && speed >= 0 && speed <= 100 && direction >= 0 && direction <= 360) {
                samples.add(new RouteWind.Sample(distances[i], RouteWind.Wind.fromForecast(speed, direction)));
            }
        }
        if (samples.isEmpty()) throw new IOException("No wind forecasts available.");
        return new RouteWind(samples);
    }
}
