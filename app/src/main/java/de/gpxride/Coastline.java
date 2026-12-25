package de.gpxride;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** OSM coastlines run with land on the left. Projected z increases southwards. */
final class Coastline {
    private record Edge(double x, double z, double dx, double dz) {}
    private final Map<Integer, List<Edge>> rows = new HashMap<>();
    private final Map<Integer, List<Edge>> columns = new HashMap<>();
    private double referenceX;

    private static int band(double position) {
        return (int) Math.floor(position / 32);
    }

    private static void index(Map<Integer, List<Edge>> bands, double a, double b, Edge edge) {
        for (int i = band(Math.min(a, b)); i <= band(Math.max(a, b)); i++) {
            bands.computeIfAbsent(i, ignored -> new ArrayList<>()).add(edge);
        }
    }

    void add(double ax, double az, double bx, double bz) {
        if (!Double.isFinite(ax + az + bx + bz) || Math.hypot(ax - bx, az - bz) > 50000) return;
        var edge = new Edge(ax, az, bx - ax, bz - az);
        if (az != bz) index(rows, az, bz, edge);
        if (ax != bx) {
            referenceX = (ax + bx) / 2;
            index(columns, ax, bx, edge);
        }
    }

    boolean empty() { return rows.isEmpty() && columns.isEmpty(); }

    // The closest crossing on either side handles open ways, islands and holes.
    // A row without crossings has a single classification across the entire extract.
    boolean sea(double x, double z) {
        double nearest = Double.POSITIVE_INFINITY;
        boolean water = false;
        var row = rows.get(band(z));
        if (row != null) {
            for (Edge e : row) {
                if ((e.z > z) == (e.z + e.dz > z)) continue;
                double delta = x - (e.x + (z - e.z) * e.dx / e.dz);
                if (Math.abs(delta) < nearest) {
                    nearest = Math.abs(delta);
                    water = delta * e.dz < 0;
                }
            }
        }
        if (Double.isFinite(nearest)) return water;
        var column = columns.get(band(referenceX));
        if (column != null) {
            for (Edge e : column) {
                if ((e.x > referenceX) == (e.x + e.dx > referenceX)) continue;
                double delta = z - (e.z + (referenceX - e.x) * e.dz / e.dx);
                if (Math.abs(delta) < nearest) {
                    nearest = Math.abs(delta);
                    water = delta * e.dx > 0;
                }
            }
        }
        return water;
    }
}
