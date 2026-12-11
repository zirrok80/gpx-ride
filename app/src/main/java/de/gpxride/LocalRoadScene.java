package de.gpxride;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static de.gpxride.LocalRoadMesh.Paint;
import static de.gpxride.LocalRoadMesh.Point;

/** Builds only the scenery in view near a short, overlapping interval of an imported route. */
final class LocalRoadScene {
    private static final double PAVED_LIFT = 0.19, UNPAVED_LIFT = 0.08;
    private static final Paint GRASS = Paint.rgb(0x788b51), WOODS = Paint.rgb(0x66764a);
    private static final Paint FIELD = Paint.rgb(0xa6a16c), WATER = Paint.rgb(0x648b96);
    private static final Paint ASPHALT = Paint.rgb(0x555756), GRAVEL = Paint.rgb(0x9c906f);
    private static final Paint EDGE = Paint.rgb(0xd0cec0), CENTER = Paint.rgb(0xe4e1d3);
    private static final Paint WALL = Paint.rgb(0xbcad98), ROOF = Paint.rgb(0x796762), WINDOW = Paint.rgb(0x586365);
    private static final Paint BARK = Paint.rgb(0x675446), LEAF = Paint.rgb(0x4c6037);

    enum Detail {
        STANDARD(3, 300, 340, 8, 13, 950, 6),
        DETAILED(4, 410, 450, 5.5, 10, 1350, 10);

        final int cacheVersion, treeLimit, treeSides;
        final double sceneryMargin, viewDistance, terrainStep, treeSpacing;

        Detail(int cacheVersion, double sceneryMargin, double viewDistance, double terrainStep,
                double treeSpacing, int treeLimit, int treeSides) {
            this.cacheVersion = cacheVersion;
            this.sceneryMargin = sceneryMargin;
            this.viewDistance = viewDistance;
            this.terrainStep = terrainStep;
            this.treeSpacing = treeSpacing;
            this.treeLimit = treeLimit;
            this.treeSides = treeSides;
        }
    }

    static final class UnmappedSection extends IOException {}

    record XY(double x, double z) {
        XY interpolate(XY b, double t) { return new XY(x + (b.x - x) * t, z + (b.z - z) * t); }
        double distance(XY b) { return Math.hypot(x - b.x, z - b.z); }
    }

    static final class Projection {
        final double lat, lon;
        private final double y, circumference;

        Projection(double lat, double lon) {
            this.lat = lat;
            this.lon = lon;
            y = LocalRoadData.mercator(lat);
            circumference = 40_075_016.686 * Math.cos(Math.toRadians(lat));
        }

        XY project(double lat, double lon) {
            return new XY(circumference * (lon - this.lon) / 360, circumference * (y - LocalRoadData.mercator(lat)));
        }

        double lat(double z) { return Math.toDegrees(Math.atan(Math.sinh(2 * Math.PI * (y - z / circumference)))); }
        double lon(double x) { return lon + 360 * x / circumference; }
    }

    private record Box(double left, double top, double right, double bottom) {
        boolean contains(XY p) { return p.x >= left && p.x <= right && p.z >= top && p.z <= bottom; }
        Box expand(double meters) { return new Box(left - meters, top - meters, right + meters, bottom + meters); }

        static Box of(List<XY> points) {
            double left = Double.POSITIVE_INFINITY, top = left, right = -left, bottom = -left;
            for (XY p : points) {
                left = Math.min(left, p.x);
                right = Math.max(right, p.x);
                top = Math.min(top, p.z);
                bottom = Math.max(bottom, p.z);
            }
            return new Box(left, top, right, bottom);
        }
    }

    private record Area(List<XY> border, Box bounds, Paint color) {
        boolean contains(XY p) {
            if (!bounds.contains(p)) return false;
            boolean inside = false;
            for (int i = 0, j = border.size() - 1; i < border.size(); j = i++) {
                XY a = border.get(i), b = border.get(j);
                if ((a.z > p.z) != (b.z > p.z) && p.x < (b.x - a.x) * (p.z - a.z) / (b.z - a.z) + a.x) inside = !inside;
            }
            return inside;
        }
    }

    private record RoadPoint(XY xy, boolean junction) {}
    private record Road(List<RoadPoint> points, double width, Paint color, int lanes) {}
    private record Segment(XY a, XY b, double width, double lift) {
        XY closestPoint(XY p) {
            double dx = b.x - a.x, dz = b.z - a.z;
            double t = Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.z - a.z) * dz) / (dx * dx + dz * dz)));
            return a.interpolate(b, t);
        }

        double distanceSquared(XY p) {
            XY closest = closestPoint(p);
            double x = p.x - closest.x, z = p.z - closest.z;
            return x * x + z * z;
        }

        boolean withinBounds(XY p, double margin) {
            return p.x >= Math.min(a.x, b.x) - margin && p.x <= Math.max(a.x, b.x) + margin
                && p.z >= Math.min(a.z, b.z) - margin && p.z <= Math.max(a.z, b.z) + margin;
        }
    }

    private record Match(XY position, Segment road) {}

    private final LocalRoadMesh mesh = new LocalRoadMesh();
    private final List<Area> covers = new ArrayList<>();
    private final List<LocalRoadData.Element> buildings = new ArrayList<>();
    private final List<XY> trees = new ArrayList<>();
    private final List<Road> roads = new ArrayList<>();
    private final List<Segment> segments = new ArrayList<>();
    private final Projection projection;
    private final Box box;
    private final Box foreground;
    private final Terrain terrain;
    private final Detail detail;
    private final XY[] patch = new XY[16], clippedPatch = new XY[16], terrainTriangle = new XY[16];
    private int windowsRemaining = 2400;

    static RoadView.Model generate(File cache, Route route, double start, double end, Detail detail) throws Exception {
        int count = 1 + (int) Math.ceil((end - start) / 2);
        var locations = new ArrayList<Route.Location>(count);
        var key = ByteBuffer.allocate(Integer.BYTES + count * 2 * Double.BYTES).putInt(detail.cacheVersion);
        double lat = 0, lon = 0;
        for (int i = 0; i < count; i++) {
            var p = route.at(start + i * (end - start) / (count - 1));
            locations.add(p);
            lat += p.lat();
            lon += p.lon();
            key.putDouble(p.lat()).putDouble(p.lon());
        }
        var projection = new Projection(lat / count, lon / count);
        List<XY> points = new ArrayList<>(count);
        for (var point : locations) points.add(projection.project(point.lat(), point.lon()));
        Box routeBounds = Box.of(points);
        Box box = routeBounds.expand(detail.sceneryMargin);
        if (box.right - box.left > 1600 || box.bottom - box.top > 1600 || Math.abs(projection.lat) > 80
                || projection.lon(box.left) <= -180 || projection.lon(box.right) >= 180) return null;

        Files.createDirectories(cache.toPath());
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.array());
        var name = new StringBuilder("road-");
        for (int i = 0; i < 16; i++) {
            int value = Byte.toUnsignedInt(hash[i]);
            name.append(Character.forDigit(value >>> 4, 16)).append(Character.forDigit(value & 15, 16));
        }
        File file = new File(cache, name + ".glb");
        double[] track = LocalRoadMesh.cachedTrack(file, count * RoadView.Model.TRACK_STRIDE);
        if (track == null) {
            var scene = new LocalRoadScene(cache, projection, box, routeBounds.expand(75), points, detail);
            track = scene.alignTrack(points);
            LocalRoadData.store(file, scene.mesh.glb(track));
            LocalRoadData.trim(cache, file);
        }
        return new RoadView.Model(null, file, projection.lat, projection.lon, start, end, track, detail.viewDistance);
    }

    private LocalRoadScene(File cache, Projection projection, Box box, Box foreground, List<XY> samples,
            Detail detail) throws Exception {
        this.projection = projection;
        this.box = box;
        this.foreground = foreground;
        this.detail = detail;
        var data = new LocalRoadData(cache);
        Box margin = box.expand(20);
        var bounds = new LocalRoadData.Bounds(projection.lat(margin.bottom), projection.lon(margin.left),
            projection.lat(margin.top), projection.lon(margin.right));
        collect(data.map(bounds));
        long matching = samples.stream().filter(p -> nearRoad(p, 9)).count();
        if (matching * 3 < samples.size() * 2L) throw new UnmappedSection();
        data.loadElevation(bounds);
        terrain = new Terrain(data, projection, box, detail.terrainStep);
        ground();
        for (var road : roads) road(road);
        for (var building : buildings) building(building);
        vegetation();
    }

    private void collect(List<LocalRoadData.Element> elements) {
        Map<Long, Integer> nodeUse = new HashMap<>();
        for (var element : elements) {
            if (!usableRoad(element)) continue;
            for (long id : element.nodes()) if (id != 0) nodeUse.merge(id, 1, Integer::sum);
        }
        Box margin = box.expand(10);
        for (var element : elements) {
            var tags = element.tags();
            if (usableRoad(element)) {
                double width = roadWidth(element);
                Paint paint = roadPaint(element);
                int lanes = tags.optInt("lanes", width >= 5 ? 2 : 1);
                List<RoadPoint> part = new ArrayList<>();
                for (int i = 0; i < element.points().size(); i++) {
                    var p = element.points().get(i);
                    if (p == null) {
                        addRoad(part, width, paint, lanes);
                        part = new ArrayList<>();
                    } else {
                        XY point = projection.project(p.lat(), p.lon());
                        if (!Double.isFinite(point.x) || !Double.isFinite(point.z)) continue;
                        if (!part.isEmpty() && point.distance(part.get(part.size() - 1).xy) < 0.15) continue;
                        part.add(new RoadPoint(point, nodeUse.getOrDefault(element.nodes().get(i), 0) > 1));
                    }
                }
                addRoad(part, width, paint, lanes);
            } else if (element.points().size() == 1 && "tree".equals(tags.optString("natural"))) {
                var p = element.points().get(0);
                XY point = projection.project(p.lat(), p.lon());
                if (margin.contains(point) && trees.size() < 400) trees.add(point);
            } else if (tags.has("building")) {
                if (buildings.size() < 650) buildings.add(element);
            } else {
                var border = polygon(element);
                if (border.size() < 3) continue;
                Paint color = switch (tags.optString("natural")) {
                    case "water" -> WATER;
                    case "wood", "scrub" -> WOODS;
                    default -> switch (tags.optString("landuse")) {
                        case "forest", "orchard" -> WOODS;
                        case "farmland", "vineyard" -> FIELD;
                        default -> GRASS;
                    };
                };
                if (covers.size() < 160) covers.add(new Area(border, Box.of(border), color));
            }
        }
    }

    private static boolean usableRoad(LocalRoadData.Element element) {
        String highway = element.tags().optString("highway");
        return !highway.isEmpty() && !List.of("construction", "proposed", "steps", "bus_guideway", "platform").contains(highway)
            && !"yes".equals(element.tags().optString("tunnel"));
    }

    private static double roadWidth(LocalRoadData.Element element) {
        var tags = element.tags();
        double width = tags.optDouble("width");
        if (Double.isFinite(width) && width >= 0.8 && width <= 30) return width;
        return switch (tags.optString("highway")) {
            case "motorway", "trunk" -> 9;
            case "primary", "secondary" -> 6.7;
            case "tertiary", "unclassified" -> 5.6;
            case "residential", "living_street" -> 4.7;
            case "service", "track" -> 3.2;
            case "cycleway", "pedestrian" -> 2.8;
            default -> 1.8;
        };
    }

    private static Paint roadPaint(LocalRoadData.Element element) {
        return switch (element.tags().optString("surface")) {
            case "asphalt", "concrete", "paving_stones", "paved" -> ASPHALT;
            case "", "unknown" -> switch (element.tags().optString("highway")) {
                case "path", "track", "footway", "bridleway" -> GRAVEL;
                default -> ASPHALT;
            };
            default -> GRAVEL;
        };
    }

    private void addRoad(List<RoadPoint> points, double width, Paint paint, int lanes) {
        if (points.size() < 2 || segments.size() > 12_000) return;
        Box margin = box.expand(width);
        List<RoadPoint> part = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            RoadPoint a = points.get(i - 1), b = points.get(i);
            double[] span = clip(a.xy, b.xy, margin);
            if (span == null) {
                if (part.size() >= 2) roads.add(new Road(part, width, paint, lanes));
                part = new ArrayList<>();
                continue;
            }
            RoadPoint left = span[0] == 0 ? a : new RoadPoint(a.xy.interpolate(b.xy, span[0]), false);
            RoadPoint right = span[1] == 1 ? b : new RoadPoint(a.xy.interpolate(b.xy, span[1]), false);
            if (left.xy.distance(right.xy) < 0.1) continue;
            if (!part.isEmpty() && part.get(part.size() - 1).xy.distance(left.xy) > 0.1) {
                if (part.size() >= 2) roads.add(new Road(part, width, paint, lanes));
                part = new ArrayList<>();
            }
            if (part.isEmpty()) part.add(left);
            part.add(right);
            segments.add(new Segment(left.xy, right.xy, width, roadLift(paint)));
        }
        if (part.size() >= 2) roads.add(new Road(part, width, paint, lanes));
    }

    private static double[] clip(XY a, XY b, Box rect) {
        double low = 0, high = 1;
        double dx = b.x - a.x, dz = b.z - a.z;
        double[] direction = {-dx, dx, -dz, dz};
        double[] edge = {a.x - rect.left, rect.right - a.x, a.z - rect.top, rect.bottom - a.z};
        for (int i = 0; i < 4; i++) {
            if (direction[i] < 0) low = Math.max(low, edge[i] / direction[i]);
            else if (direction[i] > 0) high = Math.min(high, edge[i] / direction[i]);
            else if (edge[i] < 0) return null;
            if (low >= high) return null;
        }
        return new double[]{low, high};
    }

    private boolean nearRoad(XY p, double distance) {
        for (var segment : segments) {
            double limit = segment.width / 2 + distance;
            if (segment.withinBounds(p, limit) && segment.distanceSquared(p) <= limit * limit) return true;
        }
        return false;
    }

    private double[] alignTrack(List<XY> samples) throws IOException {
        int stride = RoadView.Model.TRACK_STRIDE;
        double[] track = new double[samples.size() * stride];
        Match previous = null;
        for (int i = 0; i < samples.size(); i++) {
            LocalRoadData.interrupted();
            XY point = samples.get(i);
            XY back = samples.get(Math.max(0, i - 2)), ahead = samples.get(Math.min(samples.size() - 1, i + 2));
            double step = i == 0 ? 0 : point.distance(samples.get(i - 1));
            Match match = matchRoad(point, back, ahead, previous, step);
            XY center = match == null ? point : match.position;
            double lift = match == null ? 0 : match.road.lift;
            int index = i * stride;
            track[index] = center.x;
            track[index + 1] = terrain.height(center) + lift;
            track[index + 2] = center.z;
            track[index + 3] = match == null ? 0 : match.road.width;
            previous = match;
        }
        return track;
    }

    private Match matchRoad(XY point, XY back, XY ahead, Match previous, double step) {
        double directionX = ahead.x - back.x, directionZ = ahead.z - back.z;
        double directionLength = Math.hypot(directionX, directionZ);
        double best = Double.POSITIVE_INFINITY;
        Match match = null;
        for (var segment : segments) {
            double limit = Math.min(8, segment.width / 2 + 5);
            if (!segment.withinBounds(point, limit)) continue;
            XY nearest = segment.closestPoint(point);
            double distance = point.distance(nearest);
            if (distance > limit) continue;
            double sx = segment.b.x - segment.a.x, sz = segment.b.z - segment.a.z;
            double alignment = directionLength < 0.1 ? 1
                : Math.abs((sx * directionX + sz * directionZ) / (Math.hypot(sx, sz) * directionLength));
            double jump = previous == null ? 0 : Math.max(0, previous.position.distance(nearest) - step - 0.6);
            double score = distance * distance + 14 * (1 - alignment) + 2 * jump * jump;
            if (score < best) {
                best = score;
                match = new Match(nearest, segment);
            }
        }
        return match;
    }

    private static double roadLift(Paint paint) { return paint == ASPHALT ? PAVED_LIFT : UNPAVED_LIFT; }

    private List<XY> polygon(LocalRoadData.Element element) {
        var points = element.points();
        if (points.size() < 4 || points.size() > 600 || points.get(0) == null
                || !points.get(0).equals(points.get(points.size() - 1))) return List.of();
        List<XY> border = new ArrayList<>();
        for (int i = 0; i < points.size() - 1; i++) {
            var p = points.get(i);
            if (p == null) return List.of();
            var xy = projection.project(p.lat(), p.lon());
            if (!Double.isFinite(xy.x) || !Double.isFinite(xy.z)) return List.of();
            border.add(xy);
        }
        return border;
    }

    private Paint land(XY p) {
        for (var area : covers) if (area.contains(p)) return area.color;
        return GRASS;
    }

    private void ground() throws IOException {
        int[][] vertices = new int[terrain.rows][terrain.columns];
        for (int row = 0; row < terrain.rows; row++) {
            LocalRoadData.interrupted();
            for (int col = 0; col < terrain.columns; col++) {
                double x = box.left + col * terrain.stepX, z = box.top + row * terrain.stepZ;
                var p = new XY(x, z);
                double shade = 0.92 + 0.06 * Math.sin(x * 0.09 + z * 0.14) + 0.045 * Math.cos(x * 0.4 - z * 0.37);
                vertices[row][col] = at(p, 0, land(p).shade(shade));
            }
        }
        for (int row = 1; row < terrain.rows; row++) {
            for (int col = 1; col < terrain.columns; col++) {
                int nw = vertices[row - 1][col - 1], ne = vertices[row - 1][col];
                int sw = vertices[row][col - 1], se = vertices[row][col];
                mesh.face(nw, sw, ne);
                mesh.face(ne, sw, se);
            }
        }
    }

    private int at(XY p, double offset, Paint paint) {
        double y = terrain.height(p);
        double dx = terrain.height(new XY(p.x + 2, p.z)) - terrain.height(new XY(p.x - 2, p.z));
        double dz = terrain.height(new XY(p.x, p.z + 2)) - terrain.height(new XY(p.x, p.z - 2));
        return mesh.vertex(p.x, y + offset, p.z, -dx, 4, -dz, paint);
    }

    private void road(Road road) throws IOException {
        LocalRoadData.interrupted();
        List<RoadPoint> points = road.points;
        XY lastLeft = null, lastRight = null;
        double lift = roadLift(road.color);
        double traveled = 0;
        for (int i = 1; i < points.size(); i++) {
            XY a = points.get(i - 1).xy, b = points.get(i).xy;
            double length = a.distance(b);
            if (length < 0.1) continue;
            XY normal = new XY(-(b.z - a.z) / length, (b.x - a.x) / length);
            XY start = i == 1 ? normal : miter(points.get(i - 2).xy, a, normal);
            XY end = i == points.size() - 1 ? normal : miter(points.get(i + 1).xy, b, normal);
            int slices = 1 + (int) (length / 6);
            for (int j = lastLeft == null ? 0 : 1; j <= slices; j++) {
                double t = j / (double) slices;
                XY p = a.interpolate(b, t);
                XY side = start.interpolate(end, t);
                double half = road.width / 2;
                XY left = offset(p, side, half);
                XY right = offset(p, side, -half);
                if (lastLeft != null) surface(lastLeft, left, right, lastRight, lift, road.color);
                lastLeft = left;
                lastRight = right;
            }
            if (road.lanes >= 2 && road.width >= 5 && road.color == ASPHALT) {
                double from = points.get(i - 1).junction ? Math.min(length, 6) : 0;
                double to = points.get(i).junction ? Math.max(0, length - 6) : length;
                for (double dash = Math.floor((traveled + from) / 9) * 9 - traveled; dash < to; dash += 9) {
                    line(a, b, normal, Math.max(from, dash), Math.min(to, dash + 3.2), length, 0, 0.1, CENTER);
                }
                double edge = road.width / 2 - 0.22;
                line(a, b, normal, from, to, length, edge, 0.075, EDGE);
                line(a, b, normal, from, to, length, -edge, 0.075, EDGE);
            }
            traveled += length;
        }
    }

    private static XY miter(XY neighbor, XY point, XY normal) {
        double dx = point.x - neighbor.x, dz = point.z - neighbor.z;
        double length = Math.hypot(dx, dz);
        if (length < 0.1) return normal;
        XY alternate = new XY(-dz / length, dx / length);
        if (alternate.x * normal.x + alternate.z * normal.z < 0) alternate = new XY(-alternate.x, -alternate.z);
        double dot = alternate.x * normal.x + alternate.z * normal.z;
        return new XY((normal.x + alternate.x) / (1 + dot), (normal.z + alternate.z) / (1 + dot));
    }

    private static XY offset(XY p, XY normal, double distance) {
        return new XY(p.x + distance * normal.x, p.z + distance * normal.z);
    }

    private void line(XY a, XY b, XY normal, double from, double to, double length, double offset, double width, Paint paint) {
        if (to - from < 0.1) return;
        int steps = 1 + (int) ((to - from) / 6);
        XY start = a.interpolate(b, from / length);
        for (int i = 1; i <= steps; i++) {
            XY end = a.interpolate(b, (from + (to - from) * i / steps) / length);
            surface(offset(start, normal, offset + width / 2), offset(end, normal, offset + width / 2),
                offset(end, normal, offset - width / 2), offset(start, normal, offset - width / 2),
                PAVED_LIFT + 0.035, paint);
            start = end;
        }
    }

    /** Subdivide the road at the same edges as the terrain so its triangles stay above the ground. */
    private void surface(XY a, XY b, XY c, XY d, double lift, Paint paint) {
        Box bounds = Box.of(List.of(a, b, c, d));
        int firstCol = terrain.column(bounds.left), lastCol = terrain.column(bounds.right);
        int firstRow = terrain.row(bounds.top), lastRow = terrain.row(bounds.bottom);
        for (int row = firstRow; row <= lastRow; row++) {
            double top = box.top + row * terrain.stepZ;
            for (int col = firstCol; col <= lastCol; col++) {
                double left = box.left + col * terrain.stepX;
                patch[0] = a;
                patch[1] = b;
                patch[2] = c;
                patch[3] = d;
                int count = clipPolygon(patch, 4, clippedPatch, -1, 0, -left);
                count = clipPolygon(clippedPatch, count, patch, 1, 0, left + terrain.stepX);
                count = clipPolygon(patch, count, clippedPatch, 0, -1, -top);
                count = clipPolygon(clippedPatch, count, patch, 0, 1, top + terrain.stepZ);
                if (count < 3) continue;

                double nx = terrain.stepZ, nz = terrain.stepX;
                double limit = nx * left + nz * (top + terrain.stepZ);
                int half = clipPolygon(patch, count, terrainTriangle, nx, nz, limit);
                surfaceTriangles(half, lift, paint);
                half = clipPolygon(patch, count, terrainTriangle, -nx, -nz, -limit);
                surfaceTriangles(half, lift, paint);
            }
        }
    }

    private static int clipPolygon(XY[] input, int count, XY[] output, double nx, double nz, double limit) {
        if (count == 0) return 0;
        int next = 0;
        XY previous = input[count - 1];
        double before = nx * previous.x + nz * previous.z - limit;
        for (int i = 0; i < count; i++) {
            XY point = input[i];
            double after = nx * point.x + nz * point.z - limit;
            if ((before < 0) != (after < 0)) output[next++] = previous.interpolate(point, before / (before - after));
            if (after < 0) output[next++] = point;
            previous = point;
            before = after;
        }
        return next;
    }

    private void surfaceTriangles(int count, double lift, Paint paint) {
        if (count < 3) return;
        int root = at(terrainTriangle[0], lift, paint), previous = at(terrainTriangle[1], lift, paint);
        for (int i = 2; i < count; i++) {
            int next = at(terrainTriangle[i], lift, paint);
            mesh.face(root, previous, next);
            previous = next;
        }
    }

    private void building(LocalRoadData.Element element) {
        var border = polygon(element);
        if (border.size() < 3) return;
        double x = 0, z = 0, y = Double.NEGATIVE_INFINITY, winding = 0;
        for (int i = 0; i < border.size(); i++) {
            XY p = border.get(i), q = border.get((i + 1) % border.size());
            if (!box.contains(p)) return;
            x += p.x;
            z += p.z;
            y = Math.max(y, terrain.height(p));
            winding += p.x * q.z - p.z * q.x;
        }
        double height = element.tags().optDouble("height", 3 * element.tags().optInt("building:levels", 2));
        double roofY = y + Math.max(2.5, Math.min(45, height));
        XY center = new XY(x / border.size(), z / border.size());
        Point roof = new Point(center.x, roofY + 1.1, center.z);
        boolean facade = detail == Detail.DETAILED && foreground.contains(center);
        for (int i = 0; i < border.size(); i++) {
            XY a = border.get(i), b = border.get((i + (winding < 0 ? 1 : border.size() - 1)) % border.size());
            Point baseA = new Point(a.x, terrain.height(a) - 0.2, a.z), baseB = new Point(b.x, terrain.height(b) - 0.2, b.z);
            Point topA = new Point(a.x, roofY, a.z), topB = new Point(b.x, roofY, b.z);
            mesh.triangle(baseB, baseA, topA, WALL);
            mesh.triangle(baseB, topA, topB, WALL);
            mesh.triangle(topA, topB, roof, ROOF);
            if (facade) windows(a, b, y, roofY - y);
        }
    }

    private void windows(XY a, XY b, double base, double height) {
        double width = a.distance(b);
        int columns = Math.min(8, (int) (width / 2.8));
        int rows = Math.min(5, (int) (height / 2.8));
        if (columns == 0 || rows == 0 || windowsRemaining == 0) return;
        double dx = (a.z - b.z) * 0.03 / width, dz = (b.x - a.x) * 0.03 / width;
        double step = height / rows;
        for (int col = 0; col < columns; col++) {
            XY left = a.interpolate(b, (col + 0.3) / columns);
            XY right = a.interpolate(b, (col + 0.7) / columns);
            for (int row = 0; row < rows && windowsRemaining > 0; row++, windowsRemaining--) {
                double lower = base + (row + 0.32) * step;
                double upper = lower + Math.min(1.7, step * 0.45);
                Point first = new Point(left.x + dx, lower, left.z + dz);
                Point second = new Point(right.x + dx, lower, right.z + dz);
                Point third = new Point(right.x + dx, upper, right.z + dz);
                Point fourth = new Point(left.x + dx, upper, left.z + dz);
                mesh.triangle(first, second, third, WINDOW);
                mesh.triangle(first, third, fourth, WINDOW);
            }
        }
    }

    private void vegetation() throws IOException {
        var random = new Random(21595);
        for (double z = box.top + 10; z < box.bottom; z += detail.treeSpacing) {
            LocalRoadData.interrupted();
            for (double x = box.left + 10; x < box.right; x += detail.treeSpacing) {
                XY p = new XY(x + random.nextDouble() * 8, z + random.nextDouble() * 8);
                if (land(p) == WOODS && random.nextDouble() < 0.77 && trees.size() < detail.treeLimit) trees.add(p);
            }
        }
        for (XY p : trees) {
            if (nearRoad(p, 2.5)) continue;
            double y = terrain.height(p), height = 4 + random.nextDouble() * 7;
            double radius = height * (0.16 + random.nextDouble() * 0.10);
            cone(p, y, height * 0.7, 0.14 + height * 0.013, BARK);
            cone(p, y + height * 0.28, height * 0.60, radius, LEAF.shade(0.75 + random.nextDouble() * 0.4));
            cone(p, y + height * 0.52, height * 0.53, radius * 0.76, LEAF.shade(0.85 + random.nextDouble() * 0.4));
        }
    }

    private void cone(XY p, double ground, double height, double radius, Paint paint) {
        Point tip = new Point(p.x, ground + height, p.z);
        for (int i = 0; i < detail.treeSides; i++) {
            double a = i * 2 * Math.PI / detail.treeSides, b = (i + 1) * 2 * Math.PI / detail.treeSides;
            var first = new Point(p.x + Math.cos(a) * radius, ground, p.z + Math.sin(a) * radius);
            var second = new Point(p.x + Math.cos(b) * radius, ground, p.z + Math.sin(b) * radius);
            mesh.triangle(second, first, tip, paint);
        }
    }

    private static final class Terrain {
        private final Box box;
        private final int rows, columns;
        private final double stepX, stepZ;
        private final double[][] heights;

        Terrain(LocalRoadData data, Projection projection, Box box, double gridStep) throws IOException {
            this.box = box;
            columns = 1 + (int) Math.ceil((box.right - box.left) / gridStep);
            rows = 1 + (int) Math.ceil((box.bottom - box.top) / gridStep);
            stepX = (box.right - box.left) / (columns - 1);
            stepZ = (box.bottom - box.top) / (rows - 1);
            heights = new double[rows][columns];
            for (int r = 0; r < rows; r++) {
                LocalRoadData.interrupted();
                double lat = projection.lat(box.top + r * stepZ);
                for (int c = 0; c < columns; c++) heights[r][c] = data.height(lat, projection.lon(box.left + c * stepX));
            }
        }

        double height(XY p) {
            double x = Math.max(0, Math.min(columns - 1, (p.x - box.left) / stepX));
            double z = Math.max(0, Math.min(rows - 1, (p.z - box.top) / stepZ));
            int c = Math.min(columns - 2, (int) x), r = Math.min(rows - 2, (int) z);
            double a = x - c, b = z - r;
            double nw = heights[r][c], ne = heights[r][c + 1], sw = heights[r + 1][c], se = heights[r + 1][c + 1];
            if (a + b <= 1) return nw + a * (ne - nw) + b * (sw - nw);
            return se + (1 - a) * (sw - se) + (1 - b) * (ne - se);
        }

        int column(double x) { return Math.max(0, Math.min(columns - 2, (int) ((x - box.left) / stepX))); }
        int row(double z) { return Math.max(0, Math.min(rows - 2, (int) ((z - box.top) / stepZ))); }
    }
}
