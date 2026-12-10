package de.gpxride;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class RoadJunctions {
    static final double ARM_LENGTH = 32;
    private static final double TRACK_TOLERANCE = 13;
    private static final double MATCH_ANGLE = Math.toRadians(45);

    record Node(long id, double lat, double lon) {}
    record Way(List<Node> nodes, double halfWidth) {}
    record Offset(double east, double north) {}
    record Arm(double bearing, double halfWidth, List<Offset> points) {}
    record Junction(double meters, int segment, List<Arm> arms) {}
    private record Edge(double start, double end, Route.Location a, Route.Location b) {}

    static List<Junction> match(Route route, double start, double end, List<Way> ways) {
        Map<Long, Map<Long, Arm>> links = new HashMap<>();
        Map<Long, Node> nodes = new HashMap<>();
        for (Way way : ways) {
            for (int i = 0; i < way.nodes().size(); i++) {
                Node node = way.nodes().get(i);
                nodes.put(node.id(), node);
                Map<Long, Arm> arms = links.computeIfAbsent(node.id(), key -> new HashMap<>());
                if (i > 0) arms.putIfAbsent(way.nodes().get(i - 1).id(), null);
                if (i + 1 < way.nodes().size()) arms.putIfAbsent(way.nodes().get(i + 1).id(), null);
            }
        }
        for (Way way : ways) {
            for (int i = 0; i < way.nodes().size(); i++) {
                Map<Long, Arm> arms = links.get(way.nodes().get(i).id());
                if (arms.size() < 3) continue;
                addArm(arms, way, i, 1);
                addArm(arms, way, i, -1);
            }
        }

        List<Edge> edges = trackEdges(route, start, end);
        List<Junction> result = new ArrayList<>();
        for (var entry : links.entrySet()) {
            if (entry.getValue().size() < 3) continue;
            List<Arm> arms = new ArrayList<>();
            for (Arm arm : entry.getValue().values()) {
                if (arm != null) arms.add(arm);
            }
            if (arms.size() < 3) continue;
            Node node = nodes.get(entry.getKey());
            double bestDistance = TRACK_TOLERANCE;
            double bestMeters = 0;
            for (Edge edge : edges) {
                double latitudeA = RoadProfile.northMeters(node.lat(), edge.a().lat());
                double latitudeB = RoadProfile.northMeters(node.lat(), edge.b().lat());
                double t = 0;
                double distance = TRACK_TOLERANCE + 1;
                if (Math.min(latitudeA, latitudeB) <= TRACK_TOLERANCE
                        && Math.max(latitudeA, latitudeB) >= -TRACK_TOLERANCE) {
                    Offset a = offset(node, edge.a().lat(), edge.a().lon());
                    Offset b = offset(node, edge.b().lat(), edge.b().lon());
                    double dx = b.east() - a.east();
                    double dy = b.north() - a.north();
                    double norm = dx * dx + dy * dy;
                    if (norm > 0) t = Math.max(0, Math.min(1, -(a.east() * dx + a.north() * dy) / norm));
                    distance = Math.hypot(a.east() + t * dx, a.north() + t * dy);
                }
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestMeters = edge.start() + t * (edge.end() - edge.start());
                } else if (distance > TRACK_TOLERANCE && bestDistance < TRACK_TOLERANCE) {
                    addJunction(result, route, bestMeters, arms);
                    bestDistance = TRACK_TOLERANCE;
                }
            }
            if (bestDistance < TRACK_TOLERANCE) addJunction(result, route, bestMeters, arms);
        }
        result.sort(Comparator.comparingDouble(Junction::meters));
        return List.copyOf(result);
    }

    private static List<Edge> trackEdges(Route route, double start, double end) {
        List<Edge> edges = new ArrayList<>();
        int first = 0, last = route.points.size() - 1;
        while (first < last) {
            int middle = (first + last + 1) >>> 1;
            if (route.points.get(middle).meters() <= start) first = middle;
            else last = middle - 1;
        }
        for (int i = first; i < route.points.size() - 1; i++) {
            var a = route.points.get(i);
            var b = route.points.get(i + 1);
            if (a.meters() > end) break;
            if (a.segment() != b.segment()) continue;
            double from = Math.max(start, a.meters());
            double to = Math.min(end, b.meters());
            if (from >= to) continue;
            edges.add(new Edge(from, to,
                from == a.meters() ? new Route.Location(a.lat(), a.lon(), a.elevation(), a.segment()) : route.at(from),
                to == b.meters() ? new Route.Location(b.lat(), b.lon(), b.elevation(), b.segment()) : route.at(to)));
        }
        return edges;
    }

    private static void addJunction(List<Junction> result, Route route, double meters, List<Arm> arms) {
        var center = route.at(meters);
        var before = route.at(meters - 11);
        var after = route.at(meters + 11);
        if (center.segment() != before.segment() || center.segment() != after.segment()) return;
        int incoming = closestArm(arms, center, before);
        int outgoing = closestArm(arms, center, after);
        if (incoming < 0 || outgoing < 0 || incoming == outgoing) return;
        List<Arm> branches = new ArrayList<>();
        for (int i = 0; i < arms.size(); i++) {
            if (i != incoming && i != outgoing) branches.add(arms.get(i));
        }
        result.add(new Junction(meters, center.segment(), List.copyOf(branches)));
    }

    private static int closestArm(List<Arm> arms, Route.Location center, Route.Location along) {
        double east = RoadProfile.eastMeters(center.lat(), center.lon(), along.lat(), along.lon());
        double north = RoadProfile.northMeters(center.lat(), along.lat());
        if (Math.hypot(east, north) < 3) return -1;
        double bearing = Math.atan2(east, north);
        double closest = MATCH_ANGLE;
        int index = -1;
        for (int i = 0; i < arms.size(); i++) {
            double difference = bearing - arms.get(i).bearing();
            double angle = Math.abs(Math.atan2(Math.sin(difference), Math.cos(difference)));
            if (angle < closest) {
                closest = angle;
                index = i;
            }
        }
        return index;
    }

    private static void addArm(Map<Long, Arm> arms, Way way, int origin, int direction) {
        List<Node> nodes = way.nodes();
        int next = origin + direction;
        if (next < 0 || next >= nodes.size()) return;
        Node center = nodes.get(origin);
        double length = 0;
        Offset previous = new Offset(0, 0);
        Offset heading = null;
        List<Offset> points = new ArrayList<>();
        points.add(previous);
        for (int i = next; i >= 0 && i < nodes.size() && length < ARM_LENGTH; i += direction) {
            Node node = nodes.get(i);
            Offset point = offset(center, node.lat(), node.lon());
            double dx = point.east() - previous.east();
            double dy = point.north() - previous.north();
            double step = Math.hypot(dx, dy);
            if (step < 0.1) continue;
            if (heading == null && length + step >= 8) {
                double f = (8 - length) / step;
                heading = new Offset(previous.east() + dx * f, previous.north() + dy * f);
            }
            double fraction = Math.min(1, (ARM_LENGTH - length) / step);
            previous = new Offset(previous.east() + dx * fraction, previous.north() + dy * fraction);
            points.add(previous);
            length += step * fraction;
        }
        if (length < 0.5) return;
        if (heading == null) heading = previous;
        long id = nodes.get(next).id();
        Arm existing = arms.get(id);
        if (existing == null || existing.halfWidth() < way.halfWidth()) {
            arms.put(id, new Arm(Math.atan2(heading.east(), heading.north()), way.halfWidth(), List.copyOf(points)));
        }
    }

    private static Offset offset(Node from, double lat, double lon) {
        return new Offset(RoadProfile.eastMeters(from.lat(), from.lon(), lat, lon),
            RoadProfile.northMeters(from.lat(), lat));
    }
}
