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
    private static final java.util.concurrent.locks.ReentrantLock BUILD =
        new java.util.concurrent.locks.ReentrantLock(true);
    static final int CACHE_VERSION = 34;
    private static final int TREE_LIMIT = 1350, TREE_SIDES = 10;
    private static final double SCENERY_MARGIN = 410, LOCAL_VIEW = 450, TERRAIN_STEP = 5.5, TREE_SPACING = 10;
    private static final double PAVED_LIFT = 0.19, UNPAVED_LIFT = 0.08;
    private static final Paint GRASS = Paint.rgb(0x829459), WOODS = Paint.rgb(0x536844);
    private static final Paint FIELD = Paint.rgb(0xa6a16c), WATER = Paint.rgb(0x648b96);
    private static final Paint ASPHALT = Paint.rgb(0x656765), GRAVEL = Paint.rgb(0xb7aa8d), SHOULDER = Paint.rgb(0x918a72);
    private static final Paint EDGE = Paint.rgb(0xd0cec0), CENTER = Paint.rgb(0xe4e1d3);
    private static final Paint[] PLASTER = {
        Paint.rgb(0xe4ddca), Paint.rgb(0xdac6a6), Paint.rgb(0xe1e0d9),
        Paint.rgb(0xc9c5b9), Paint.rgb(0xd8b29a), Paint.rgb(0xc6cebf)
    };
    private static final Paint[] TILES = {
        Paint.rgb(0x984f38), Paint.rgb(0x75463b), Paint.rgb(0x57595b), Paint.rgb(0x975e49)
    };
    private static final Paint PAVING = Paint.rgb(0xc9c6ba), CURB = Paint.rgb(0xd6d2c7);
    private static final Paint HEDGE = Paint.rgb(0x496634);
    private static final Paint FRAME = Paint.rgb(0xeee9da), GLASS = Paint.rgb(0x405667);
    private static final Paint BARK = Paint.rgb(0x675446);
    private static final Paint VERGE = Paint.rgb(0x738346);
    private static final Paint DISTANT_LAND = Paint.rgb(0x7d865d), HAZE = Paint.rgb(0x91a6b0);
    private static final double METERS_PER_DEGREE = 111_320, TEXTURE_REPEAT = 3.2, DISTANT_VIEW = 4_800;
    private static final double[] TERRAIN_RINGS = {35, 80, 145, 235, 350, 500, 700, 950, 1_250, 1_650, 2_150, 2_750, 3_500, 4_400, 5_300};

    static final class LowStorage extends IOException {}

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
    private record RoadStyle(double width, Paint color, int lanes, boolean shoulder, String sidewalk) {
        boolean hasSidewalk(int sign) {
            return sidewalk.equals("both") || sidewalk.equals("yes") || sidewalk.equals(sign > 0 ? "right" : "left");
        }
    }
    private record Road(List<RoadPoint> points, RoadStyle style) {}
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

    private static final Paint BEACH = Paint.rgb(0xe4cc9d), STONE = Paint.rgb(0xb7afa2);
    private static final Paint SHALLOW = Paint.rgb(0x36b6b4), DEEP = Paint.rgb(0x165085);
    private Coastline coast;
    private boolean offshoreCoverage;
    private final LandscapeProfile.Blend region;
    private final Paint meadow, woodland, cropland;
    private final LocalRoadMesh mesh = new LocalRoadMesh();
    private final List<Area> covers = new ArrayList<>();
    private record Building(LocalRoadData.Element element, List<XY> border, double distanceSquared) {}
    private final List<Building> buildings = new ArrayList<>();
    private final List<Area> buildingClearances = new ArrayList<>();
    private final List<XY> trees = new ArrayList<>();
    private final List<Road> roads = new ArrayList<>();
    private final List<Segment> segments = new ArrayList<>();
    private final Projection projection;
    private final Box box;
    private final Box foreground;
    private final Terrain terrain;
    private final boolean distantTerrain;
    private final double textureWidth, textureLon, textureLat;
    private final XY[] patch = new XY[16], clippedPatch = new XY[16], terrainTriangle = new XY[16];
    private final Random vergeRandom = new Random();
    private static final Paint[] JOINERY = {
        Paint.rgb(0x395b50), Paint.rgb(0x485969), Paint.rgb(0x824c3e), Paint.rgb(0x665342)
    };
    private int balconiesRemaining = 96;
    private int shuttersRemaining = 600;
    private int windowsRemaining = 2400;
    private int tuftsRemaining = 1600;

    static List<Route.Location> samples(Route route, double start, double end) {
        int count = 1 + (int) Math.ceil((end - start) / 2);
        var locations = new ArrayList<Route.Location>(count);
        for (int i = 0; i < count; i++) locations.add(route.at(start + i * (end - start) / (count - 1)));
        return locations;
    }

    static String sceneName(List<Route.Location> locations) throws Exception {
        var key = ByteBuffer.allocate(Integer.BYTES + locations.size() * 2 * Double.BYTES).putInt(CACHE_VERSION);
        for (var p : locations) key.putDouble(p.lat()).putDouble(p.lon());
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.array());
        var name = new StringBuilder("road-");
        for (int i = 0; i < 16; i++) {
            int value = Byte.toUnsignedInt(hash[i]);
            name.append(Character.forDigit(value >>> 4, 16)).append(Character.forDigit(value & 15, 16));
        }
        return name + ".glb";
    }

    static RoadView.Model generate(android.content.Context context, Route route, double start, double end,
            java.util.function.BooleanSupplier stillNeeded) throws Exception {
        var locations = samples(route, start, end);
        int count = locations.size();
        double lat = 0, lon = 0;
        for (var p : locations) {
            lat += p.lat();
            lon += p.lon();
        }
        var projection = new Projection(lat / count, lon / count);
        List<XY> points = new ArrayList<>(count);
        for (var point : locations) points.add(projection.project(point.lat(), point.lon()));
        Box routeBounds = Box.of(points);
        Box box = routeBounds.expand(SCENERY_MARGIN);
        if (box.right - box.left > 1600 || box.bottom - box.top > 1600 || Math.abs(projection.lat) > 80
                || projection.lon(box.left) <= -180 || projection.lon(box.right) >= 180) return null;

        File cache = new File(context.getCacheDir(), "road-scenes");
        File offline = new File(context.getFilesDir(), "road-scenes");
        File file = new File(offline, sceneName(locations));
        var saved = LocalRoadMesh.cachedScene(file, count * RoadView.Model.TRACK_STRIDE);
        if (saved == null) {
            // Playback can read completed sections while the job builds another one.
            BUILD.lockInterruptibly();
            try {
                if (!stillNeeded.getAsBoolean()) return null;
                Files.createDirectories(offline.toPath());
                Files.createDirectories(cache.toPath());
                saved = LocalRoadMesh.cachedScene(file, count * RoadView.Model.TRACK_STRIDE);
                File previous = new File(cache, file.getName());
                if (saved == null && LocalRoadMesh.cachedScene(previous, count * RoadView.Model.TRACK_STRIDE) != null) {
                    try {
                        Files.move(previous.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                        saved = LocalRoadMesh.cachedScene(file, count * RoadView.Model.TRACK_STRIDE);
                    } catch (java.nio.file.NoSuchFileException ignored) {
                        // Android may reclaim the temporary cache during migration.
                    }
                }
                if (saved == null) {
                    if (offline.getUsableSpace() < 96L * 1024 * 1024) throw new LowStorage();
                    // Dense cities can exceed the GLB limit. Keep the route and grid resolution intact.
                    for (double margin : new double[]{SCENERY_MARGIN, 240, 100}) {
                        try {
                            var scene = new LocalRoadScene(cache, projection, routeBounds.expand(margin),
                                routeBounds.expand(75), points);
                            saved = new LocalRoadMesh.CachedScene(scene.alignTrack(points), scene.distantTerrain);
                            byte[] bytes = scene.mesh.glb(saved);
                            synchronized (LocalRoadScene.class) {
                                if (!stillNeeded.getAsBoolean()) return null;
                                LocalRoadData.store(file, bytes);
                            }
                            LocalRoadData.trim(cache, file);
                            break;
                        } catch (LocalRoadMesh.TooLarge oversized) {
                            if (margin == 100) throw oversized;
                        }
                    }
                }
            } finally {
                BUILD.unlock();
            }
        }
        double viewDistance = saved.distantTerrain() ? DISTANT_VIEW : LOCAL_VIEW;
        return new RoadView.Model(null, file, projection.lat, projection.lon, start, end, saved.track(), viewDistance);
    }

    private LocalRoadScene(File cache, Projection projection, Box box, Box foreground, List<XY> samples)
            throws Exception {
        this.projection = projection;
        region = LandscapeProfile.at(projection.lat, projection.lon);
        meadow = regionalColor(region.first().grass, region.second().grass);
        woodland = regionalColor(region.first().woods, region.second().woods);
        cropland = regionalColor(region.first().field, region.second().field);
        this.box = box;
        this.foreground = foreground;
        ridePath = samples;
        textureLat = Math.floor(projection.lat);
        textureLon = Math.floor(projection.lon);
        textureWidth = METERS_PER_DEGREE * Math.cos(Math.toRadians(textureLat));
        var data = new LocalRoadData(cache, 14);
        Box margin = box.expand(20);
        var bounds = bounds(margin);
        var elements = data.map(bounds);
        collect(elements);
        coast = shore(elements);
        if (!coast.empty()) {
            try {
                var wider = shore(data.coastline(bounds(box.expand(5500))));
                if (!wider.empty()) {
                    coast = wider;
                    offshoreCoverage = true;
                }
            } catch (Exception unavailable) {
                LocalRoadData.interrupted();
                // Use the local shoreline when the wider island extract is unavailable.
            }
        }
        // Fill gaps in the OSM road network with the original GPX line.
        List<RoadPoint> gap = new ArrayList<>();
        RoadStyle trail = new RoadStyle(3, GRAVEL, 1, false, "");
        for (int i = 0; i < samples.size(); i++) {
            XY sample = samples.get(i);
            if (!nearRoad(sample, 9)) {
                if (gap.isEmpty() && i > 0) gap.add(new RoadPoint(samples.get(i - 1), false));
                gap.add(new RoadPoint(sample, false));
            } else if (!gap.isEmpty()) {
                gap.add(new RoadPoint(sample, false));
                addRoad(gap, trail);
                gap.clear();
            }
        }
        if (!gap.isEmpty()) addRoad(gap, trail);
        // Zoom 13+ exists only in regions with high-resolution terrain coverage.
        try {
            data.loadElevation(bounds);
        } catch (java.io.FileNotFoundException missing) {
            data = new LocalRoadData(cache, 12);
            data.loadElevation(bounds);
        }
        terrain = new Terrain(data, projection, box, TERRAIN_STEP);
        ground();
        // Overpass order covers the whole extract and has no relation to the ride.
        buildings.sort(java.util.Comparator.comparingDouble(Building::distanceSquared));
        for (int i = 0; i < Math.min(650, buildings.size()); i++) building(buildings.get(i));
        buildings.clear();
        roadsideTrees(samples);
        collectVegetation();
        for (var road : roads) furnish(road);
        for (var road : roads) road(road);
        vegetation();
        distantTerrain = distantGround(cache);
    }

    private LocalRoadData.Bounds bounds(Box area) {
        return new LocalRoadData.Bounds(projection.lat(area.bottom), projection.lon(area.left),
            projection.lat(area.top), projection.lon(area.right));
    }

    private Coastline shore(List<LocalRoadData.Element> elements) {
        var result = new Coastline();
        for (var element : elements) {
            if (!"coastline".equals(element.tags().optString("natural"))) continue;
            XY previous = null;
            for (var point : element.points()) {
                XY next = point == null ? null : projection.project(point.lat(), point.lon());
                if (previous != null && next != null) result.add(previous.x, previous.z, next.x, next.z);
                previous = next;
            }
        }
        return result;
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
                boolean shoulder = paint == ASPHALT && !tags.has("sidewalk") && !tags.has("bridge")
                    && List.of("secondary", "tertiary", "unclassified", "track").contains(tags.optString("highway"));
                String sidewalk = tags.optString("sidewalk", "residential".equals(tags.optString("highway")) ? "both" : "no");
                var style = new RoadStyle(width, paint, lanes, shoulder, sidewalk);
                List<RoadPoint> part = new ArrayList<>();
                for (int i = 0; i < element.points().size(); i++) {
                    var p = element.points().get(i);
                    if (p == null) {
                        addRoad(part, style);
                        part = new ArrayList<>();
                    } else {
                        XY point = projection.project(p.lat(), p.lon());
                        if (!Double.isFinite(point.x) || !Double.isFinite(point.z)) continue;
                        if (!part.isEmpty() && point.distance(part.get(part.size() - 1).xy) < 0.15) continue;
                        part.add(new RoadPoint(point, nodeUse.getOrDefault(element.nodes().get(i), 0) > 1));
                    }
                }
                addRoad(part, style);
            } else if (element.points().size() == 1 && "tree".equals(tags.optString("natural"))) {
                var p = element.points().get(0);
                XY point = projection.project(p.lat(), p.lon());
                if (margin.contains(point) && trees.size() < 400) trees.add(point);
            } else if ("coastline".equals(tags.optString("natural"))) {
                continue;
            } else if (tags.has("building")) {
                collectBuilding(element);
            } else {
                var border = polygon(element);
                if (border.size() < 3) continue;
                Paint color = switch (tags.optString("natural")) {
                    case "water" -> WATER;
                    case "beach", "sand" -> BEACH;
                    case "bare_rock" -> STONE;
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

    private void addRoad(List<RoadPoint> points, RoadStyle style) {
        if (points.size() < 2 || segments.size() > 12_000) return;
        Box margin = box.expand(style.width);
        List<RoadPoint> part = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            RoadPoint a = points.get(i - 1), b = points.get(i);
            double[] span = clip(a.xy, b.xy, margin);
            if (span == null) {
                if (part.size() >= 2) roads.add(new Road(part, style));
                part = new ArrayList<>();
                continue;
            }
            RoadPoint left = span[0] == 0 ? a : new RoadPoint(a.xy.interpolate(b.xy, span[0]), false);
            RoadPoint right = span[1] == 1 ? b : new RoadPoint(a.xy.interpolate(b.xy, span[1]), false);
            if (left.xy.distance(right.xy) < 0.1) continue;
            if (!part.isEmpty() && part.get(part.size() - 1).xy.distance(left.xy) > 0.1) {
                if (part.size() >= 2) roads.add(new Road(part, style));
                part = new ArrayList<>();
            }
            if (part.isEmpty()) part.add(left);
            part.add(right);
            segments.add(new Segment(left.xy, right.xy, style.width, roadLift(style.color)));
        }
        if (part.size() >= 2) roads.add(new Road(part, style));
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
            double dx = ahead.x - back.x, dz = ahead.z - back.z;
            double span = Math.hypot(dx, dz);
            if (span > .01) {
                XY right = new XY(-dz / span, dx / span);
                double rise = terrain.height(offset(center, right, 1.5)) - terrain.height(offset(center, right, -1.5));
                track[index + 4] = rise / 3;
            }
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
        if (!coast.empty() && coast.sea(p.x, p.z)) return WATER;
        for (var area : covers) if (area.contains(p)) return area.color;
        return GRASS;
    }

    private void ground() throws IOException {
        int[][] vertices = new int[terrain.rows][terrain.columns];
        boolean[][] sea = new boolean[terrain.rows][terrain.columns];
        for (int row = 0; row < terrain.rows; row++) {
            LocalRoadData.interrupted();
            for (int col = 0; col < terrain.columns; col++) {
                double x = box.left + col * terrain.stepX, z = box.top + row * terrain.stepZ;
                var p = new XY(x, z);
                sea[row][col] = !coast.empty() && coast.sea(x, z);
                Paint paint = groundPaint(p);
                if (sea[row][col]) {
                    vertices[row][col] = seaVertex(p, paint);
                } else {
                    vertices[row][col] = at(p, 0, paint);
                    if (!coast.empty() && coastalEdge(p) && foreground.contains(p) && !nearRoad(p, 1.6)
                            && land(p) != BEACH && mesh.canAdd(36, 12)) shoreRock(p);
                }
            }
        }
        for (int row = 1; row < terrain.rows; row++) {
            for (int col = 1; col < terrain.columns; col++) {
                int nw = vertices[row - 1][col - 1], ne = vertices[row - 1][col];
                int sw = vertices[row][col - 1], se = vertices[row][col];
                boolean a = sea[row - 1][col - 1], b = sea[row][col - 1];
                boolean c = sea[row - 1][col], d = sea[row][col];
                if (!a && !b && !c && !d) {
                    mesh.face(nw, sw, ne);
                    mesh.face(ne, sw, se);
                } else if (a && b && c && d) {
                    mesh.roadFace(nw, sw, ne);
                    mesh.roadFace(ne, sw, se);
                } else {
                    double x = box.left + col * terrain.stepX, z = box.top + row * terrain.stepZ;
                    XY corner = new XY(x - terrain.stepX, z - terrain.stepZ);
                    XY bottom = new XY(corner.x, z), right = new XY(x, corner.z);
                    shoreFace(corner, bottom, right, nw, sw, ne, a, b, c);
                    shoreFace(right, bottom, new XY(x, z), ne, sw, se, c, b, d);
                }
            }
        }
    }

    private int seaVertex(XY p, Paint paint) {
        double east = (projection.lon(p.x) - textureLon) * textureWidth;
        double north = (projection.lat(p.z) - textureLat) * METERS_PER_DEGREE;
        double u = (east + north * .27) / 26;
        double v = (north - east * .27 + .34 * Math.sin(east * .82 + north)) / 5;
        return mesh.vertex(p.x, 0, p.z, 0, 1, 0, paint.shade(1.48), u, v);
    }

    private XY shorePoint(XY a, XY b, boolean seaA) {
        for (int i = 0; i < 7; i++) {
            XY mid = a.interpolate(b, .5);
            if (coast.sea(mid.x, mid.z) == seaA) a = mid;
            else b = mid;
        }
        return a.interpolate(b, .5);
    }

    private void shoreFace(XY a, XY b, XY c, int va, int vb, int vc, boolean sa, boolean sb, boolean sc) {
        if (sa == sb && sb == sc) {
            if (sa) mesh.roadFace(va, vb, vc);
            else mesh.face(va, vb, vc);
            return;
        }
        // Rotate so the single corner on one side of the coastline comes first.
        if (sa == sb) {
            shoreFace(c, a, b, vc, va, vb, sc, sa, sb);
            return;
        }
        if (sa == sc) {
            shoreFace(b, c, a, vb, vc, va, sb, sc, sa);
            return;
        }
        XY left = shorePoint(a, b, sa), right = shorePoint(a, c, sa);
        int waterLeft = seaVertex(left, SHALLOW), waterRight = seaVertex(right, SHALLOW);
        int landLeft = mesh.vertex(left.x, 0, left.z, 0, 1, 0, STONE);
        int landRight = mesh.vertex(right.x, 0, right.z, 0, 1, 0, STONE);
        if (sa) {
            mesh.roadFace(va, waterLeft, waterRight);
            mesh.face(landLeft, vb, vc);
            mesh.face(landLeft, vc, landRight);
        } else {
            mesh.face(va, landLeft, landRight);
            mesh.roadFace(waterLeft, vb, vc);
            mesh.roadFace(waterLeft, vc, waterRight);
        }
    }

    private boolean coastalEdge(XY p) {
        return coast.sea(p.x - 6, p.z) || coast.sea(p.x + 6, p.z)
            || coast.sea(p.x, p.z - 6) || coast.sea(p.x, p.z + 6);
    }

    private void shoreRock(XY p) {
        var random = new Random(plantSeed(p));
        double radius = .28 + random.nextDouble() * .85;
        double y = terrain.height(p);
        Point top = new Point(p.x + radius * .3, y + radius * .59, p.z);
        Paint limestone = STONE.shade(.75 + .35 * random.nextDouble());
        Point first = null, previous = null;
        for (int i = 0; i < 7; i++) {
            double angle = i * 2 * Math.PI / 7;
            double extent = radius * (.76 + random.nextDouble() * .45);
            XY edge = new XY(p.x + Math.cos(angle) * extent, p.z + Math.sin(angle) * extent);
            Point next = atHeight(edge, terrain.height(edge) - .13);
            if (i == 0) first = next;
            else mesh.triangle(next, previous, top, limestone);
            previous = next;
        }
        mesh.triangle(first, previous, top, limestone);
    }

    private Paint regionalColor(int first, int second) {
        return Paint.rgb(first).mix(Paint.rgb(second), region.weight());
    }

    private LandscapeProfile profile(XY point) {
        double sample = Math.floorMod(plantSeed(point), 10007) / 10007.0;
        return region.pick(terrain.height(point), sample);
    }

    private Paint groundPaint(XY p) {
        double x = projection.lon(p.x) * textureWidth;
        double z = projection.lat(p.z) * METERS_PER_DEGREE;
        double shade = 0.90 + 0.12 * Math.sin(x * 0.07 + z * 0.13) * Math.cos(x * 0.15 - z * 0.052)
            + 0.09 * Math.cos(x * 0.38 - z * 0.33) + 0.06 * Math.sin(x * 0.021 - z * 0.015);
        Paint cover = land(p);
        if (cover == WATER) {
            if (coast.empty() || !coast.sea(p.x, p.z)) return WATER.shade(shade);
            // Many elevation tiles flatten the sea to zero. Probe progressively
            // wider rings to approximate shallow water near any surrounding shore.
            double depth = Math.max(0, -terrain.rawHeight(p));
            if (depth < 17) {
                double offshore = 0;
                for (int distance = 10; distance <= 160; distance *= 2) {
                    if (!coast.sea(p.x - distance, p.z) || !coast.sea(p.x + distance, p.z)
                            || !coast.sea(p.x, p.z - distance) || !coast.sea(p.x, p.z + distance)) break;
                    offshore += 2.8;
                }
                depth = Math.max(depth, offshore);
            }
            double ripple = .96 + .06 * Math.sin(x * .33 + z * 1.7) + .035 * Math.cos(x * .42 - z * .61);
            return SHALLOW.mix(DEEP, Math.min(1, .14 + depth / 17)).shade(ripple);
        }
        if (cover == BEACH || cover == STONE) return cover.shade(shade);
        if (!coast.empty() && coastalEdge(p)) return STONE.shade(shade);
        Paint base = cover == WOODS ? woodland : cover == FIELD ? cropland : meadow;
        var alpine = LandscapeProfile.MOUNTAIN;
        int high = cover == WOODS ? alpine.woods : cover == FIELD ? alpine.field : alpine.grass;
        double elevation = terrain.height(p);
        Paint ground = base.mix(Paint.rgb(high), region.mountain(elevation));
        double rock = Math.min(1, Math.max(0, (elevation - 1900) / 650));
        return ground.mix(Paint.rgb(0x918b80), rock).shade(shade);
    }

    private boolean distantGround(File cache) throws IOException {
        int perimeter = 2 * (terrain.columns + terrain.rows - 2);
        int rings = TERRAIN_RINGS.length;
        if (!mesh.canAdd(perimeter * (rings + 1), 2 * perimeter * rings)) return false;
        Box outer = box.expand(TERRAIN_RINGS[TERRAIN_RINGS.length - 1] + 30);
        var bounds = bounds(outer);
        if (bounds.west() <= -180 || bounds.east() >= 180) return false;
        var distant = new LocalRoadData(cache, 10);
        try {
            distant.loadElevation(bounds);
        } catch (IOException e) {
            LocalRoadData.interrupted();
            return false;
        }

        // Start on the exact perimeter of the fine terrain to keep the surface closed.
        var edge = new ArrayList<XY>(perimeter);
        for (int c = 0; c < terrain.columns - 1; c++) edge.add(new XY(box.left + c * terrain.stepX, box.top));
        for (int r = 0; r < terrain.rows - 1; r++) edge.add(new XY(box.right, box.top + r * terrain.stepZ));
        for (int c = terrain.columns - 1; c > 0; c--) edge.add(new XY(box.left + c * terrain.stepX, box.bottom));
        for (int r = terrain.rows - 1; r > 0; r--) edge.add(new XY(box.left, box.top + r * terrain.stepZ));
        int[] previous = new int[edge.size()];
        int[] current = new int[edge.size()];
        var paints = new Paint[edge.size()];
        var heightCorrections = new double[edge.size()];
        for (int i = 0; i < edge.size(); i++) {
            XY p = edge.get(i);
            paints[i] = groundPaint(p);
            previous[i] = at(p, 0, paints[i]);
            heightCorrections[i] = terrain.height(p) - elevationAt(distant, p.x, p.z);
        }
        for (double distance : TERRAIN_RINGS) {
            LocalRoadData.interrupted();
            double blend = Math.min(1, distance / 210);
            double haze = Math.min(0.82, distance / 5_000);
            for (int i = 0; i < edge.size(); i++) {
                XY p = edge.get(i);
                double nx = 2 * (p.x - box.left) / (box.right - box.left) - 1;
                double nz = 2 * (p.z - box.top) / (box.bottom - box.top) - 1;
                double x = p.x + distance * nx, z = p.z + distance * nz;
                double y = elevationAt(distant, x, z) + (1 - blend) * heightCorrections[i];
                double dx = elevationAt(distant, x + 24, z) - elevationAt(distant, x - 24, z);
                double dz = elevationAt(distant, x, z + 24) - elevationAt(distant, x, z - 24);
                Paint paint = paints[i].mix(DISTANT_LAND.mix(meadow, .55), blend).mix(HAZE, haze);
                if (!coast.empty()) {
                    boolean sea = offshoreCoverage ? coast.sea(x, z) : y <= 0;
                    if (sea) {
                        paint = paints[i].mix(DEEP, blend).mix(HAZE, haze * .65);
                        y = dx = dz = 0;
                    } else {
                        y = Math.max(.45, y);
                    }
                }
                current[i] = mesh.vertex(x, y, z, -dx, 48, -dz, paint);
            }
            for (int i = 0; i < edge.size(); i++) {
                int next = (i + 1) % edge.size();
                mesh.face(previous[i], previous[next], current[i]);
                mesh.face(previous[next], current[next], current[i]);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return true;
    }

    private double elevationAt(LocalRoadData data, double x, double z) {
        return data.height(projection.lat(z), projection.lon(x));
    }

    private int at(XY p, double offset, Paint paint) {
        double y = terrain.height(p);
        if (offset == 0 && !coast.empty() && coast.sea(p.x, p.z)) {
            return mesh.vertex(p.x, 0, p.z, 0, 1, 0, paint);
        }
        double dx = terrain.height(new XY(p.x + 2, p.z)) - terrain.height(new XY(p.x - 2, p.z));
        double dz = terrain.height(new XY(p.x, p.z + 2)) - terrain.height(new XY(p.x, p.z - 2));
        if (textured(paint)) {
            double u = (projection.lon(p.x) - textureLon) * textureWidth / TEXTURE_REPEAT;
            double v = (textureLat - projection.lat(p.z)) * METERS_PER_DEGREE / TEXTURE_REPEAT;
            return mesh.vertex(p.x, y + offset, p.z, -dx, 4, -dz, paint, u, v);
        }
        return mesh.vertex(p.x, y + offset, p.z, -dx, 4, -dz, paint);
    }

    private static boolean textured(Paint paint) { return paint == ASPHALT || paint == GRAVEL || paint == SHOULDER || paint == PAVING; }

    private void road(Road road) throws IOException {
        LocalRoadData.interrupted();
        List<RoadPoint> points = road.points;
        RoadStyle style = road.style;
        XY lastLeft = null, lastRight = null;
        XY lastOuterLeft = null, lastOuterRight = null;
        double lift = roadLift(style.color);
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
                double half = style.width / 2;
                XY left = offset(p, side, half);
                XY right = offset(p, side, -half);
                if (style.shoulder) {
                    XY outerLeft = offset(p, side, half + 0.50);
                    XY outerRight = offset(p, side, -half - 0.50);
                    if (lastOuterLeft != null && foreground.contains(p)) {
                        surface(lastOuterLeft, outerLeft, left, lastLeft, 0.045, SHOULDER);
                        surface(lastRight, right, outerRight, lastOuterRight, 0.045, SHOULDER);
                        verge(lastOuterLeft, outerLeft, side);
                        verge(lastOuterRight, outerRight, new XY(-side.x, -side.z));
                    }
                    lastOuterLeft = outerLeft;
                    lastOuterRight = outerRight;
                }
                if (lastLeft != null) surface(lastLeft, left, right, lastRight, lift, style.color);
                lastLeft = left;
                lastRight = right;
            }
            if (style.color == ASPHALT && !style.shoulder && !style.sidewalk.equals("no")) {
                for (int sign : new int[]{1, -1}) {
                    if (style.hasSidewalk(sign)) {
                        sidewalk(a, b, start, end, length, sign, style.width / 2);
                    }
                }
            }
            if (style.lanes >= 2 && style.width >= 5 && style.color == ASPHALT) {
                double from = points.get(i - 1).junction ? Math.min(length, 6) : 0;
                double to = points.get(i).junction ? Math.max(0, length - 6) : length;
                for (double dash = Math.floor((traveled + from) / 9) * 9 - traveled; dash < to; dash += 9) {
                    line(a, b, start, end, Math.max(from, dash), Math.min(to, dash + 3.2), length, 0, 0.1, CENTER);
                }
                double edge = style.width / 2 - 0.22;
                line(a, b, start, end, from, to, length, edge, 0.075, EDGE);
                line(a, b, start, end, from, to, length, -edge, 0.075, EDGE);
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

    private record Fixture(XY point, double radius) {}
    private final List<Fixture> fixtures = new ArrayList<>();
    private int carsRemaining = 12;

    private boolean occupied(XY p, double radius) {
        for (Fixture fixture : fixtures) {
            if (fixture.point.distance(p) < radius + fixture.radius) return true;
        }
        return false;
    }

    private void furnish(Road road) {
        var style = road.style;
        if (style.color != ASPHALT || style.shoulder || style.width < 3.5) return;
        for (int i = 1; i < road.points.size(); i++) {
            XY a = road.points.get(i - 1).xy, b = road.points.get(i).xy;
            double length = a.distance(b);
            for (double at = 6; at <= length - 5; at += 11) {
                if (fixtures.size() >= 60 || !mesh.canAdd(1300, 480)) return;
                XY p = a.interpolate(b, at / length);
                if (!foreground.contains(p) || ridePath.stream().noneMatch(sample -> sample.distance(p) < 24)) continue;
                long seed = plantSeed(p);
                for (int sign : new int[]{1, -1}) {
                    if (!style.hasSidewalk(sign)) continue;
                    XY out = new XY(sign * (a.z - b.z) / length, sign * (b.x - a.x) / length);
                    XY along = new XY(out.z, -out.x);
                    XY lamp = offset(p, out, style.width / 2 + 2.12);
                    if (nearRoad(lamp, 1.8) || occupied(lamp, 4) || trees.stream().anyMatch(tree -> tree.distance(lamp) < 3)
                            || land(lamp) != GRASS || !clearForTree(lamp)) continue;
                    boolean park = carsRemaining > 0 && (seed & 1) == (sign == 1 ? 1 : 0);
                    XY car = offset(p, out, style.width / 2 + 3.22);
                    if (park && parkingSpace(car, along, out)) {
                        XY back = offset(car, along, -2.35), front = offset(car, along, 2.35);
                        double slope = (terrain.height(front) - terrain.height(back)) / 4.7;
                        surface(offset(back, out, -1.26), offset(front, out, -1.26),
                            offset(front, out, 1.26), offset(back, out, 1.26), .09, ASPHALT);
                        new StreetFurniture(mesh, car, out, terrain.height(car) + .09, slope).car(seed);
                        fixtures.add(new Fixture(car, 2.45));
                        carsRemaining--;
                        XY post = offset(lamp, along, -2.25);
                        if (!nearRoad(post, 1.75) && clearForTree(post) && trees.stream().noneMatch(tree -> tree.distance(post) < 2)) {
                            new StreetFurniture(mesh, post, out, terrain.height(post), 0).parkingSign();
                            fixtures.add(new Fixture(post, .4));
                        }
                    } else if (!occupied(lamp, 15)) {
                        new StreetFurniture(mesh, lamp, out, terrain.height(lamp), 0).lamp();
                        fixtures.add(new Fixture(lamp, .55));
                    }
                }
            }
        }
    }

    private boolean parkingSpace(XY car, XY along, XY out) {
        if (occupied(car, 3) || trees.stream().anyMatch(tree -> tree.distance(car) < 4)) return false;
        for (int i = -2; i <= 2; i++) {
            XY p = offset(car, along, i * 1.17);
            if (!clearForShrub(p) || !clearForTree(p) || land(p) != GRASS
                    || Math.abs(terrain.height(offset(p, out, 1)) - terrain.height(offset(p, out, -1))) > .22) return false;
        }
        return true;
    }

    private boolean clearForShrub(XY p) {
        for (Segment segment : segments) {
            double limit = segment.width / 2 + (segment.width >= 3.5 ? 2.6 : .9);
            if (segment.withinBounds(p, limit) && segment.distanceSquared(p) <= limit * limit) return false;
        }
        return true;
    }

    private int pavingBudget = 900;
    private int shrubBudget = 320;
    private final List<XY> ridePath;

    private void sidewalk(XY a, XY b, XY start, XY end, double length, int sign, double half) {
        int count = 1 + (int) (length / 4);
        for (int i = 0; i < count && pavingBudget > 0; i++) {
            double from = (double) i / count, to = (double) (i + 1) / count;
            XY p = a.interpolate(b, from), q = a.interpolate(b, to);
            if (!foreground.contains(p) || !mesh.canAdd(300, 240)) continue;
            XY u = start.interpolate(end, from), v = start.interpolate(end, to);
            XY inner = offset(p, u, sign * (half + .18));
            XY next = offset(q, v, sign * (half + .18));
            // Keep crossings clear by laying paving below the asphalt.
            surface(offset(p, u, sign * half), offset(q, v, sign * half), next, inner, .15, CURB);
            surface(inner, next, offset(q, v, sign * (half + 1.75)),
                offset(p, u, sign * (half + 1.75)), .12, PAVING);
            pavingBudget--;
            if (shrubBudget < 5 || !mesh.canAdd(310, 300) || ridePath.stream().noneMatch(sample -> sample.distance(p) < 18)) continue;
            XY garden = offset(p, u, sign * (half + 3.8));
            XY gardenEnd = offset(q, v, sign * (half + 3.8));
            var random = new Random(plantSeed(garden));
            if (random.nextDouble() < .18) continue;
            for (int j = 0; j < 5; j++) {
                XY bush = garden.interpolate(gardenEnd, j / 5.0);
                if (occupied(bush, .8) || !clearForShrub(bush) || land(bush) != GRASS || !clearForTree(bush)) continue;
                crown(bush, terrain.height(bush) - .46, 1.32 + random.nextDouble() * .24,
                    .46, HEDGE.shade(.8 + random.nextDouble() * .45), random);
                leafSprays(bush, terrain.height(bush) + .56, .62, .62, HEDGE, 10, random);
                shrubBudget--;
            }
        }
    }

    private void line(XY a, XY b, XY startSide, XY endSide, double from, double to,
            double length, double offset, double width, Paint paint) {
        if (to - from < 0.1) return;
        int steps = 1 + (int) ((to - from) / 6);
        XY start = a.interpolate(b, from / length);
        XY side = startSide.interpolate(endSide, from / length);
        for (int i = 1; i <= steps; i++) {
            double t = (from + (to - from) * i / steps) / length;
            XY end = a.interpolate(b, t);
            XY nextSide = startSide.interpolate(endSide, t);
            surface(offset(start, side, offset + width / 2), offset(end, nextSide, offset + width / 2),
                offset(end, nextSide, offset - width / 2), offset(start, side, offset - width / 2),
                PAVED_LIFT + 0.035, paint);
            start = end;
            side = nextSide;
        }
    }

    private void verge(XY start, XY end, XY side) {
        int count = Math.min(tuftsRemaining, (int) (start.distance(end) / 1.3));
        if (count < 1) return;
        vergeRandom.setSeed(plantSeed(start));
        for (int i = 0; i < count; i++) {
            double t = (i + vergeRandom.nextDouble()) / count;
            XY p = offset(start.interpolate(end, t), side, 0.10 + 0.55 * vergeRandom.nextDouble());
            if (nearRoad(p, 0.25) || !coast.empty() && (coast.sea(p.x, p.z) || coastalEdge(p))) continue;
            tuftsRemaining--;
            Paint paint = VERGE.mix(meadow, .75).shade(0.65 + 0.48 * vergeRandom.nextDouble());
            double y = terrain.height(p);
            for (int blade = 0; blade < 4; blade++) {
                double angle = blade * 2.4 + vergeRandom.nextDouble();
                double dx = 0.075 * Math.cos(angle), dz = 0.075 * Math.sin(angle);
                Point a = new Point(p.x + dx, y - 0.04, p.z + dz);
                Point b = new Point(p.x - dx, y - 0.04, p.z - dz);
                Point tip = new Point(p.x + 2 * dz, y + 0.12 + 0.20 * vergeRandom.nextDouble(), p.z - 2 * dx);
                mesh.triangle(a, b, tip, paint);
            }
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
        boolean textured = textured(paint);
        for (int i = 2; i < count; i++) {
            int next = at(terrainTriangle[i], lift, paint);
            if (textured) mesh.roadFace(root, previous, next);
            else mesh.face(root, previous, next);
            previous = next;
        }
    }

    private void collectBuilding(LocalRoadData.Element element) {
        var border = polygon(element);
        if (border.size() < 3) return;
        for (XY p : border) if (!box.contains(p)) return;

        Box bounds = Box.of(border);
        double x = (bounds.left + bounds.right) / 2;
        double z = (bounds.top + bounds.bottom) / 2;
        double nearest = Double.POSITIVE_INFINITY;
        for (XY sample : ridePath) {
            double dx = sample.x - x, dz = sample.z - z;
            nearest = Math.min(nearest, dx * dx + dz * dz);
        }
        buildings.add(new Building(element, border, nearest));
    }

    private void building(Building building) {
        var element = building.element;
        var border = building.border;
        double x = 0, z = 0, y = Double.NEGATIVE_INFINITY, winding = 0;
        for (int i = 0; i < border.size(); i++) {
            XY p = border.get(i), q = border.get((i + 1) % border.size());
            x += p.x;
            z += p.z;
            y = Math.max(y, terrain.height(p));
            winding += p.x * q.z - p.z * q.x;
        }
        double height = element.tags().optDouble("height", 3 * element.tags().optInt("building:levels", 2));
        double roofY = y + Math.max(2.5, Math.min(45, height));
        XY center = new XY(x / border.size(), z / border.size());
        Box bounds = Box.of(border);
        buildingClearances.add(new Area(border, bounds.expand(2), null));
        Random style = new Random(plantSeed(center));
        Paint wall = PLASTER[style.nextInt(PLASTER.length)];
        String use = element.tags().optString("building");
        String shape = element.tags().optString("roof:shape");
        boolean flat = shape.equals("flat") || shape.isEmpty() &&
            (height > 13 || use.equals("industrial") || use.equals("commercial") || use.equals("garage"));
        Paint roofColor = flat ? TILES[2] : TILES[style.nextInt(TILES.length)];
        var profile = profile(center);
        double span = Math.min(bounds.right - bounds.left, bounds.bottom - bounds.top);
        double rise = flat ? 0 : Math.min(3.8, span * 0.28);
        Point roof = new Point(center.x, roofY + rise, center.z);
        boolean facade = foreground.contains(center);
        boolean residential = switch (use) {
            case "yes", "house", "detached", "apartments", "residential", "terrace", "semidetached_house" -> true;
            default -> false;
        };
        if (residential) {
            switch (profile) {
                case MEDITERRANEAN, DRY_INLAND -> {
                    wall = wall.mix(Paint.rgb(0xffefd5), .64);
                    if (!flat) roofColor = roofColor.mix(Paint.rgb(0xc16b41), .78);
                }
                case NORDIC -> {
                    if (height < 10) wall = style.nextBoolean() ? Paint.rgb(0x924637) : Paint.rgb(0xe4cf99);
                    roofColor = TILES[2];
                }
                case MOUNTAIN -> {
                    if (height < 10 && style.nextBoolean()) wall = Paint.rgb(0x966d50);
                    roofColor = TILES[1];
                }
                case ATLANTIC -> {
                    wall = wall.mix(Paint.rgb(0xa38f79), .42);
                    roofColor = TILES[2];
                }
                case CENTRAL -> { }
            }
        }
        boolean gabled = !flat && (shape.equals("gabled") || shape.isEmpty() && residential)
            && gableRoof(border, roofY, wall, roofColor);
        Paint trim = JOINERY[style.nextInt(JOINERY.length)];
        boolean balconies = residential && height >= 8.4;
        boolean shutters = residential && profile != LandscapeProfile.NORDIC
            && profile != LandscapeProfile.ATLANTIC && (profile.southern() || !balconies || style.nextBoolean());
        for (int i = 0; i < border.size(); i++) {
            XY a = border.get(i), b = border.get((i + (winding < 0 ? 1 : border.size() - 1)) % border.size());
            Point baseA = new Point(a.x, terrain.height(a) - 0.2, a.z), baseB = new Point(b.x, terrain.height(b) - 0.2, b.z);
            Point topA = new Point(a.x, roofY, a.z), topB = new Point(b.x, roofY, b.z);
            if (facade) {
                plaster(baseA, baseB, roofY, wall);
            } else {
                mesh.triangle(baseB, baseA, topA, wall);
                mesh.triangle(baseB, topA, topB, wall);
            }
            if (!gabled) mesh.triangle(topA, topB, roof, roofColor);
            if (facade && a.distance(b) > .5 && mesh.canAdd(12, 4)) {
                double width = a.distance(b);
                double dx = (a.z - b.z) / width, dz = (b.x - a.x) / width;
                panel(a, b, dx * .02, dz * .02, y - .12, y + .44, wall.shade(.56));
                panel(a, b, dx * .06, dz * .06, roofY - .22, roofY, roofColor.shade(.65));
                windows(a, b, y, roofY - y, trim, shutters, balconies);
            }
        }
    }

    // Reuse the grayscale grain at a finer scale for rough plaster.
    private void plaster(Point a, Point b, double top, Paint wall) {
        double nx = b.z() - a.z(), nz = a.x() - b.x();
        double repeat = 3.5;
        double u = Math.hypot(nx, nz) / repeat;
        Paint tint = wall.shade(1.35);
        int left = mesh.vertex(a.x(), a.y(), a.z(), nx, 0, nz, tint, 0, (top - a.y()) / repeat);
        int right = mesh.vertex(b.x(), b.y(), b.z(), nx, 0, nz, tint, u, (top - b.y()) / repeat);
        int upperLeft = mesh.vertex(a.x(), top, a.z(), nx, 0, nz, tint, 0, 0);
        int upperRight = mesh.vertex(b.x(), top, b.z(), nx, 0, nz, tint, u, 0);
        mesh.roadFace(right, left, upperLeft);
        mesh.roadFace(right, upperLeft, upperRight);
    }

    private boolean gableRoof(List<XY> border, double eaves, Paint wall, Paint tiles) {
        if (border.size() != 4 || !mesh.canAdd(18, 6)) return false;
        for (int i = 0; i < 4; i++) {
            XY a = border.get(i), b = border.get((i + 1) % 4), c = border.get((i + 2) % 4);
            double dot = (a.x - b.x) * (c.x - b.x) + (a.z - b.z) * (c.z - b.z);
            if (a.distance(b) < 3 || Math.abs(dot) > .18 * a.distance(b) * c.distance(b)) return false;
        }
        int first = border.get(0).distance(border.get(1)) < border.get(1).distance(border.get(2)) ? 0 : 1;
        XY a = border.get(first), b = border.get(first + 1);
        XY c = border.get(first + 2), d = border.get((first + 3) % 4);
        double span = a.distance(b);
        double ridge = eaves + Math.min(4, span * .32);
        XY start = a.interpolate(b, .5), end = d.interpolate(c, .5);
        mesh.triangle(atHeight(a, eaves), atHeight(b, eaves), atHeight(start, ridge), wall);
        mesh.triangle(atHeight(c, eaves), atHeight(d, eaves), atHeight(end, ridge), wall);
        double extension = .32 / span;
        double edge = eaves - 2 * extension * (ridge - eaves);
        for (double fraction : new double[]{-extension, 1 + extension}) {
            Point left = atHeight(a.interpolate(b, fraction), edge);
            Point right = atHeight(d.interpolate(c, fraction), edge);
            mesh.triangle(left, right, atHeight(end, ridge), tiles);
            mesh.triangle(left, atHeight(end, ridge), atHeight(start, ridge), tiles);
        }
        return true;
    }

    private static Point atHeight(XY p, double height) {
        return new Point(p.x, height, p.z);
    }

    private void balcony(XY left, XY right, XY normal, double floor, Paint trim) {
        XY frontLeft = offset(left, normal, 1.15), frontRight = offset(right, normal, 1.15);
        Point a = atHeight(left, floor), b = atHeight(right, floor);
        Point c = atHeight(frontRight, floor), d = atHeight(frontLeft, floor);
        mesh.triangle(a, b, c, FRAME);
        mesh.triangle(a, c, d, FRAME);
        panel(frontLeft, frontRight, 0, 0, floor - .17, floor, FRAME);
        panel(left, frontLeft, 0, 0, floor - .17, floor + .98, trim);
        panel(frontRight, right, 0, 0, floor - .17, floor + .98, trim);
        panel(frontLeft, frontRight, 0, 0, floor, floor + .58, trim);
        panel(frontLeft, frontRight, 0, 0, floor + .91, floor + .98, trim);
        for (int i = 0; i <= 4; i++) {
            double position = i / 4.0;
            XY postLeft = frontLeft.interpolate(frontRight, Math.max(0, position - .014));
            XY postRight = frontLeft.interpolate(frontRight, Math.min(1, position + .014));
            panel(postLeft, postRight, 0, 0, floor + .58, floor + .91, trim);
        }
    }

    private void windows(XY a, XY b, double base, double height, Paint trim, boolean shutters, boolean balconies) {
        double width = a.distance(b);
        int columns = Math.min(8, (int) (width / 2.8));
        int rows = Math.min(5, (int) (height / 2.8));
        if (columns == 0 || rows == 0 || windowsRemaining == 0) return;
        XY normal = new XY((a.z - b.z) / width, (b.x - a.x) / width);
        double dx = normal.x * .03, dz = normal.z * .03;
        double step = height / rows;
        for (int col = 0; col < columns; col++) {
            XY left = a.interpolate(b, (col + 0.3) / columns);
            XY right = a.interpolate(b, (col + 0.7) / columns);
            for (int row = 0; row < rows && windowsRemaining > 0; row++, windowsRemaining--) {
                double lower = base + (row + 0.32) * step;
                double upper = lower + Math.min(1.7, step * 0.45);
                if (!mesh.canAdd(18, 6)) return;
                if (row == 0 && columns >= 3 && col == columns / 2) {
                    double sill = Math.min(terrain.height(left), terrain.height(right));
                    panel(left, right, dx, dz, sill - .1, sill + 2.25, BARK);
                    panel(left.interpolate(right, .16), right.interpolate(left, .16),
                        dx * 1.6, dz * 1.6, sill + 1.12, sill + 2.07, GLASS);
                    continue;
                }
                if (balconies && row > 0 && columns >= 3 && col % 3 == 1
                        && balconiesRemaining > 0 && mesh.canAdd(90, 30)) {
                    double floor = base + row * step + .05;
                    XY middle = left.interpolate(right, .5);
                    double extent = Math.min(1.6, width / columns * .45) / width;
                    double position = (col + .5) / columns;
                    if (!nearRoad(offset(middle, normal, 1.15), 1.6)) {
                        balcony(a.interpolate(b, position - extent), a.interpolate(b, position + extent),
                            normal, floor, trim);
                        balconiesRemaining--;
                        lower = floor;
                    }
                } else if (shutters && shuttersRemaining > 0 && mesh.canAdd(30, 10)) {
                    double extent = Math.min(.49 / width, .18 / columns);
                    panel(a.interpolate(b, (col + .3) / columns - extent), left,
                        dx, dz, lower, upper, trim);
                    panel(right, a.interpolate(b, (col + .7) / columns + extent),
                        dx, dz, lower, upper, trim);
                    shuttersRemaining--;
                }
                panel(left, right, dx, dz, lower, upper, FRAME);
                panel(left.interpolate(right, .075), right.interpolate(left, .075),
                    dx * 1.6, dz * 1.6, lower + .09, upper - .09, GLASS.shade(.8 + .12 * row));
                panel(left.interpolate(right, .46), left.interpolate(right, .54),
                    dx * 2, dz * 2, lower, upper, FRAME);
            }
        }
    }

    private void panel(XY left, XY right, double dx, double dz, double low, double high, Paint paint) {
        Point a = new Point(left.x + dx, low, left.z + dz);
        Point b = new Point(right.x + dx, low, right.z + dz);
        Point c = new Point(right.x + dx, high, right.z + dz);
        Point d = new Point(left.x + dx, high, left.z + dz);
        mesh.triangle(a, b, c, paint);
        mesh.triangle(a, c, d, paint);
    }

    private boolean clearForTree(XY p) {
        for (Area building : buildingClearances) {
            if (!building.bounds.contains(p)) continue;
            if (building.contains(p)) return false;
            var border = building.border;
            for (int i = 0; i < border.size(); i++) {
                var edge = new Segment(border.get(i), border.get((i + 1) % border.size()), 0, 0);
                if (edge.distanceSquared(p) < 4) return false;
            }
        }
        return true;
    }

    private void roadsideTrees(List<XY> samples) {
        double next = 9;
        for (int i = 1; i < samples.size(); i++) {
            XY a = samples.get(i - 1), b = samples.get(i);
            double length = a.distance(b);
            if (length < .01) continue;
            XY normal = new XY((a.z - b.z) / length, (b.x - a.x) / length);
            while (next <= length) {
                if (trees.size() >= 520) return;
                XY center = a.interpolate(b, next / length);
                var random = new Random(plantSeed(center));
                next += 10 + random.nextDouble() * 12;
                int side = random.nextBoolean() ? 1 : -1;
                for (int sign : new int[]{side, -side}) {
                    XY p = offset(center, normal, sign * (5.8 + random.nextDouble() * 2.8));
                    if (land(p) != GRASS || nearRoad(p, 2.5) || !nearRoad(p, 7) || !clearForTree(p)) continue;
                    if (trees.stream().anyMatch(other -> other.distance(p) < 6)) continue;
                    trees.add(p);
                    break;
                }
            }
            next -= length;
        }
    }

    private void collectVegetation() throws IOException {
        var random = new Random();
        var extent = bounds(box);
        double latitudeStep = TREE_SPACING / METERS_PER_DEGREE;
        // Use the same geographic cells in overlapping sections.
        int firstRow = (int) Math.floor(extent.south() / latitudeStep);
        int lastRow = (int) Math.floor(extent.north() / latitudeStep);
        // Reserve space for roadside trees even where dense woodland fills the model.
        var woodland = new ArrayList<XY>();
        int roadsideLimit = trees.size() + 120;
        for (int row = firstRow; row <= lastRow; row++) {
            LocalRoadData.interrupted();
            double latitude = row * latitudeStep;
            double longitudeStep = latitudeStep / Math.cos(Math.toRadians(latitude));
            int firstCol = (int) Math.floor(extent.west() / longitudeStep);
            int lastCol = (int) Math.floor(extent.east() / longitudeStep);
            for (int col = firstCol; col <= lastCol; col++) {
                random.setSeed(plantSeed(Math.floorDiv(row, 4), Math.floorDiv(col, 4)));
                double density = 0.43 + 0.50 * random.nextDouble();
                random.setSeed(plantSeed(row, col));
                XY p = projection.project(latitude + random.nextDouble() * latitudeStep,
                    (col + random.nextDouble()) * longitudeStep);
                if (!box.contains(p)) continue;
                Paint cover = land(p);
                if (cover == WOODS) {
                    if (woodland.size() < TREE_LIMIT && random.nextDouble() < density) woodland.add(p);
                } else if (cover == GRASS && foreground.contains(p) && trees.size() < roadsideLimit
                        && random.nextDouble() < density * profile(p).roadsideDensity && nearRoad(p, 8) && !nearRoad(p, 2.5)
                        && clearForTree(p) && trees.stream().noneMatch(tree -> tree.distance(p) < 5)) {
                    trees.add(p);
                }
            }
        }
        trees.addAll(woodland.subList(0, Math.min(woodland.size(), TREE_LIMIT - trees.size())));
    }

    private void vegetation() {
        var random = new Random();
        for (XY p : trees) {
            if (!mesh.canAdd(100, 100)) break;
            if (nearRoad(p, 2.5) || !clearForTree(p) || land(p) == WATER || !coast.empty() && coastalEdge(p)) continue;
            random.setSeed(plantSeed(p));
            double y = terrain.height(p), height = 4 + random.nextDouble() * 8;
            double radius = height * (0.15 + random.nextDouble() * 0.10);
            LandscapeProfile climate = profile(p);
            if (climate == LandscapeProfile.MOUNTAIN && y > 2080 + random.nextDouble() * 170) continue;
            Paint leaf = Paint.rgb(climate.darkLeaf).mix(Paint.rgb(climate.lightLeaf), random.nextDouble())
                .shade(.81 + .29 * random.nextDouble());
            if (climate.southern()) {
                southernTree(p, y, height, radius, leaf, random);
                continue;
            }
            cone(p, y, height * 0.68, 0.14 + height * 0.013, BARK);
            if (random.nextDouble() < climate.coniferShare) {
                if (foreground.contains(p) && mesh.canAdd(240, 150)) {
                    conifer(p, y, height, radius, random);
                } else {
                    cone(p, y + height * .27, height * .63, radius, leaf);
                    cone(p, y + height * .48, height * .52, radius * .70, leaf.shade(1.09));
                }
            } else {
                boolean detailed = foreground.contains(p) && mesh.canAdd(200, 190);
                crown(p, y, height, detailed ? radius * .85 : radius, leaf, random);
                if (detailed) {
                    double angle = random.nextDouble() * Math.PI * 2;
                    for (int side : new int[]{-1, 1}) {
                        XY branch = new XY(p.x + side * radius * .62 * Math.cos(angle),
                            p.z + side * radius * .62 * Math.sin(angle));
                        crown(branch, y + height * .12, height * (.68 + .12 * random.nextDouble()),
                            radius * .48, leaf.shade(.86 + .24 * random.nextDouble()), random);
                    }
                    leafSprays(p, y + height * .68, radius * 1.18, height * .33, leaf, 32, random);
                }
            }
        }
    }

    private void leafSprays(XY center, double y, double radius, double vertical,
            Paint tint, int count, Random random) {
        if (!mesh.canAdd(4 * count, 2 * count)) return;
        double phase = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            // Golden-angle spacing avoids obvious rings around the crown.
            double angle = phase + i * 2.399963;
            double level = 1 - 2 * (i + .5) / count;
            double reach = radius * Math.sqrt(1 - level * level);
            double nx = Math.cos(angle), nz = Math.sin(angle);
            double x = center.x + nx * reach, z = center.z + nz * reach;
            double middle = y + level * vertical * .85;
            double size = radius * (.52 + .24 * random.nextDouble());
            Paint color = tint.shade(1.48 + .45 * level + .55 * random.nextDouble());
            double dx = -nz * size, dz = nx * size;
            double tilt = size * level * .65;
            double topX = x - nx * tilt, topZ = z - nz * tilt;
            double lowX = x + nx * tilt, lowZ = z + nz * tilt;
            int a = mesh.vertex(topX - dx, middle + size, topZ - dz, nx, level + .5, nz, color, 0, 0);
            int b = mesh.vertex(topX + dx, middle + size, topZ + dz, nx, level + .5, nz, color, 1, 0);
            int c = mesh.vertex(lowX + dx, middle - size, lowZ + dz, nx, level, nz, color, 1, 1);
            int d = mesh.vertex(lowX - dx, middle - size, lowZ - dz, nx, level, nz, color, 0, 1);
            mesh.foliageQuad(a, b, c, d);
        }
    }

    private long plantSeed(XY p) {
        return plantSeed(Math.round(projection.lat(p.z) * 1_000_000), Math.round(projection.lon(p.x) * 1_000_000));
    }

    private static long plantSeed(long row, long col) {
        return (row * 73_856_093L) ^ (col * 19_349_663L);
    }

    private void crown(XY p, double ground, double height, double radius, Paint paint, Random random) {
        int top = mesh.vertex(p.x + (random.nextDouble() - 0.5) * radius, ground + height,
            p.z + (random.nextDouble() - 0.5) * radius, 0, 1, 0, paint);
        Paint lower = paint.shade(0.56);
        int bottom = mesh.vertex(p.x, ground + height * 0.34, p.z, 0, -1, 0, lower);
        int[] lowerRim = new int[TREE_SIDES], upperRim = new int[TREE_SIDES];
        for (int i = 0; i < TREE_SIDES; i++) {
            double angle = i * 2 * Math.PI / TREE_SIDES;
            double dx = Math.cos(angle), dz = Math.sin(angle);
            double width = radius * (0.86 + 0.24 * random.nextDouble());
            lowerRim[i] = mesh.vertex(p.x + dx * width, ground + height * 0.52, p.z + dz * width,
                dx, -0.40, dz, lower.shade(.78 + .45 * random.nextDouble()));
            upperRim[i] = mesh.vertex(p.x + dx * width * 0.88, ground + height * (0.73 + 0.17 * random.nextDouble()),
                p.z + dz * width * 0.88, dx, 0.30, dz, paint.shade(.78 + .53 * random.nextDouble()));
        }
        for (int i = 0; i < TREE_SIDES; i++) {
            int next = (i + 1) % TREE_SIDES;
            mesh.face(upperRim[next], upperRim[i], top);
            mesh.face(lowerRim[next], lowerRim[i], upperRim[i]);
            mesh.face(lowerRim[next], upperRim[i], upperRim[next]);
            mesh.face(lowerRim[i], lowerRim[next], bottom);
        }
    }

    private void southernTree(XY p, double ground, double height, double radius, Paint leaf, Random random) {
        double kind = random.nextDouble();
        if (kind < .26) {
            // Narrow cypress with a low skirt and a tapered tip.
            cone(p, ground, height * .42, .16, BARK);
            crown(p, ground - height * .28, height * 1.18, radius * .4, leaf.shade(.6), random);
            return;
        }
        boolean pine = kind < .63;
        double scale = pine ? .58 : .65;
        double base = ground + height * (pine ? .39 : -.06);
        double width = radius * (pine ? 1.26 : .95);
        if (!pine) leaf = leaf.mix(Paint.rgb(0x909a72), .5);
        cone(p, ground, height * (pine ? .86 : .43), .21, BARK);
        crown(p, base, height * scale, width, leaf, random);
        if (foreground.contains(p)) {
            leafSprays(p, base + height * scale * .67, width, height * scale * .33, leaf, 18, random);
        }
    }

    private void conifer(XY p, double ground, double height, double radius, Random random) {
        Paint needles = Paint.rgb(0x305846).mix(Paint.rgb(0x50724d), random.nextDouble());
        for (int tier = 0; tier < 7; tier++) {
            double level = tier / 7.0;
            double width = radius * (1 - .87 * level);
            double base = ground + height * (.20 + level * .73);
            double tip = Math.min(ground + height, base + height * (.31 - .13 * level));
            Paint color = needles.shade(.74 + level * .55);
            int peak = mesh.vertex(p.x, tip, p.z, 0, 1, 0, color);
            int first = 0, previous = 0;
            for (int i = 0; i < 20; i++) {
                double angle = i * Math.PI / 10 + tier * .73;
                double x = Math.cos(angle), z = Math.sin(angle);
                double reach = width * ((i % 2 == 0 ? .87 : .54) + random.nextDouble() * .23);
                double y = base + width * (i % 2 == 0 ? -.14 : .18);
                int vertex = mesh.vertex(p.x + x * reach, y, p.z + z * reach,
                    x, .34, z, color.shade(.65 + random.nextDouble() * .53));
                if (i == 0) first = vertex;
                else mesh.face(vertex, previous, peak);
                previous = vertex;
            }
            mesh.face(first, previous, peak);
        }
    }

    private void cone(XY p, double ground, double height, double radius, Paint paint) {
        Point tip = new Point(p.x, ground + height, p.z);
        for (int i = 0; i < TREE_SIDES; i++) {
            double a = i * 2 * Math.PI / TREE_SIDES, b = (i + 1) * 2 * Math.PI / TREE_SIDES;
            var first = new Point(p.x + Math.cos(a) * radius, ground, p.z + Math.sin(a) * radius);
            var second = new Point(p.x + Math.cos(b) * radius, ground, p.z + Math.sin(b) * radius);
            mesh.triangle(second, first, tip, paint);
        }
    }

    private final class Terrain {
        private final Box box;
        private final int rows, columns;
        private final double stepX, stepZ;
        private final double[][] heights;
        private final double[][] raw;

        Terrain(LocalRoadData data, Projection projection, Box box, double gridStep) throws IOException {
            this.box = box;
            columns = 1 + (int) Math.ceil((box.right - box.left) / gridStep);
            rows = 1 + (int) Math.ceil((box.bottom - box.top) / gridStep);
            stepX = (box.right - box.left) / (columns - 1);
            stepZ = (box.bottom - box.top) / (rows - 1);
            heights = new double[rows][columns];
            raw = coast.empty() ? heights : new double[rows][columns];
            for (int r = 0; r < rows; r++) {
                LocalRoadData.interrupted();
                double lat = projection.lat(box.top + r * stepZ);
                for (int c = 0; c < columns; c++) {
                    double x = box.left + c * stepX;
                    double height = data.height(lat, projection.lon(x));
                    raw[r][c] = height;
                    if (!coast.empty()) {
                        heights[r][c] = coast.sea(x, box.top + r * stepZ) ? 0 : Math.max(.45, height);
                    }
                }
            }
        }

        double rawHeight(XY p) {
            return raw[row(p.z)][column(p.x)];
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
