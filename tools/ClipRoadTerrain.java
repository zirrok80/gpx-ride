import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.locationtech.jts.index.strtree.STRtree;
import org.locationtech.jts.operation.distance.IndexedFacetDistance;
import org.locationtech.jts.operation.overlayng.OverlayNG;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;
import org.locationtech.jts.triangulate.polygon.PolygonTriangulator;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Cuts ground surfaces along the asphalt outline of the Ebringen OSM2World export. */
final class ClipRoadTerrain {
    private static final Set<String> ASPHALT = Set.of("ASPHALT", "Asphalt010");
    private static final Set<String> GROUND = Set.of("TERRAIN_DEFAULT", "GRASS", "EARTH", "SCRUB", "GRASS_PAVER");
    private static final GeometryFactory GEOMETRY = new GeometryFactory();
    private static final double EDGE_TOLERANCE = 0.005;
    private static final int GLB = 0x46546c67;
    private static final int JSON = 0x4e4f534a;
    private static final int BIN = 0x004e4942;

    private final JsonObject model;
    private final ByteBuffer input;
    private final ByteArrayOutputStream appended = new ByteArrayOutputStream();
    private final JsonArray accessors, views, materials;

    private record RoadFace(Polygon outline, float y1, float y2, float y3) {
        double height(Coordinate point) {
            Coordinate[] corners = outline.getCoordinates();
            double cross = area(corners[0], corners[1], corners[2]);
            double a = area(point, corners[1], corners[2]) / cross;
            double b = area(corners[0], point, corners[2]) / cross;
            return a * y1 + b * y2 + (1 - a - b) * y3;
        }
    }

    private ClipRoadTerrain(byte[] bytes) {
        var file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (file.getInt() != GLB || file.getInt() != 2 || file.getInt() != bytes.length) {
            throw new IllegalArgumentException("Expected a binary glTF 2.0 file.");
        }
        byte[] json = new byte[file.getInt()];
        if (file.getInt() != JSON) throw new IllegalArgumentException("Missing glTF JSON chunk.");
        file.get(json);
        model = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
        int bufferLength = file.getInt();
        if (file.getInt() != BIN || file.remaining() != bufferLength) {
            throw new IllegalArgumentException("Expected one embedded glTF buffer.");
        }
        input = file.slice().order(ByteOrder.LITTLE_ENDIAN);
        accessors = model.getAsJsonArray("accessors");
        views = model.getAsJsonArray("bufferViews");
        materials = model.getAsJsonArray("materials");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Usage: ClipRoadTerrain IN.glb OUT.glb");
        var clipper = new ClipRoadTerrain(Files.readAllBytes(Path.of(args[0])));
        clipper.clip();
        clipper.useMatteMaterials();
        Files.write(Path.of(args[1]), clipper.encoded());
    }

    private void clip() {
        var meshes = model.getAsJsonArray("meshes");
        List<Geometry> roads = new ArrayList<>();
        var roadFaces = new STRtree();
        for (var mesh : meshes) {
            for (var element : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                var primitive = element.getAsJsonObject();
                if (!ASPHALT.contains(material(primitive))) continue;
                var positions = vertices(primitive, "POSITION", 3);
                for (int i = 0; i < positions.length; i += 3) {
                    Polygon triangle = triangle(positions, i);
                    if (triangle.getArea() <= 1e-8) continue;
                    roads.add(triangle);
                    roadFaces.insert(triangle.getEnvelopeInternal(),
                        new RoadFace(triangle, positions[i][1], positions[i + 1][1], positions[i + 2][1]));
                }
            }
        }
        if (roads.isEmpty()) throw new IllegalArgumentException("No asphalt triangles in the export.");
        Geometry footprint = OverlayNGRobust.union(roads, GEOMETRY);
        var prepared = PreparedGeometryFactory.prepare(footprint);
        var roadEdge = new IndexedFacetDistance(footprint.getBoundary());
        int joined = 0;
        var remainingMeshes = new JsonArray();
        int[] meshIndices = new int[meshes.size()];
        int trimmed = 0;
        double removed = 0;
        for (int i = 0; i < meshes.size(); i++) {
            var mesh = meshes.get(i).getAsJsonObject();
            var kept = new JsonArray();
            for (var element : mesh.getAsJsonArray("primitives")) {
                var primitive = element.getAsJsonObject();
                if (!GROUND.contains(material(primitive))) {
                    kept.add(primitive);
                    continue;
                }
                float[][] positions = vertices(primitive, "POSITION", 3);
                float[][] normals = vertices(primitive, "NORMAL", 3);
                float[][] uv = vertices(primitive, "TEXCOORD_0", 2);
                List<float[]> clippedPositions = new ArrayList<>();
                List<float[]> clippedNormals = new ArrayList<>();
                List<float[]> clippedUv = new ArrayList<>();
                boolean changed = false;
                for (int at = 0; at < positions.length; at += 3) {
                    Polygon original = triangle(positions, at);
                    if (original.getArea() < 1e-8 || !prepared.intersects(original)) {
                        for (int j = at; j < at + 3; j++) {
                            clippedPositions.add(positions[j]);
                            clippedNormals.add(normals[j]);
                            clippedUv.add(uv[j]);
                        }
                        continue;
                    }
                    var outside = OverlayNGRobust.overlay(original, footprint, OverlayNG.DIFFERENCE);
                    removed += original.getArea() - outside.getArea();
                    changed = true;
                    var triangles = PolygonTriangulator.triangulate(outside);
                    for (int j = 0; j < triangles.getNumGeometries(); j++) {
                        Coordinate[] points = triangles.getGeometryN(j).getCoordinates();
                        Coordinate[] before = original.getCoordinates();
                        double cross = area(before[0], before[1], before[2]);
                        if (cross * area(points[0], points[1], points[2]) < 0) {
                            Coordinate swap = points[1];
                            points[1] = points[2];
                            points[2] = swap;
                        }
                        for (int k = 0; k < 3; k++) {
                            double a = area(points[k], before[1], before[2]) / cross;
                            double b = area(before[0], points[k], before[2]) / cross;
                            float[] vertex = interpolate(positions, at, a, b);
                            if (joinToRoad(vertex, points[k], roadEdge, roadFaces)) joined++;
                            clippedPositions.add(vertex);
                            clippedNormals.add(normalize(interpolate(normals, at, a, b)));
                            clippedUv.add(interpolate(uv, at, a, b));
                        }
                    }
                }
                if (changed) {
                    trimmed++;
                    if (clippedPositions.isEmpty()) continue;
                    var attributes = primitive.getAsJsonObject("attributes");
                    attributes.addProperty("POSITION", store(clippedPositions, true));
                    attributes.addProperty("NORMAL", store(clippedNormals, false));
                    attributes.addProperty("TEXCOORD_0", store(clippedUv, false));
                }
                kept.add(primitive);
            }
            meshIndices[i] = kept.isEmpty() ? -1 : remainingMeshes.size();
            if (!kept.isEmpty()) {
                mesh.add("primitives", kept);
                remainingMeshes.add(mesh);
            }
        }
        for (var element : model.getAsJsonArray("nodes")) {
            var node = element.getAsJsonObject();
            if (!node.has("mesh")) continue;
            int replacement = meshIndices[node.get("mesh").getAsInt()];
            if (replacement < 0) node.remove("mesh");
            else node.addProperty("mesh", replacement);
        }
        model.add("meshes", remainingMeshes);
        System.out.printf(java.util.Locale.ROOT,
            "Terrain clipped in %d meshes, %.2f m² removed, %d edge vertices joined to the road.%n",
            trimmed, removed, joined);
    }

    private static boolean joinToRoad(float[] vertex, Coordinate coordinate, IndexedFacetDistance edge,
            STRtree roadFaces) {
        var point = GEOMETRY.createPoint(coordinate);
        if (!edge.isWithinDistance(point, EDGE_TOLERANCE)) return false;
        var search = new Envelope(coordinate);
        search.expandBy(EDGE_TOLERANCE);
        double height = Double.NEGATIVE_INFINITY;
        for (Object candidate : roadFaces.query(search)) {
            var face = (RoadFace) candidate;
            if (face.outline().isWithinDistance(point, EDGE_TOLERANCE)) {
                height = Math.max(height, face.height(coordinate));
            }
        }
        if (!Double.isFinite(height)) return false;
        vertex[1] = (float) height;
        return true;
    }

    private void useMatteMaterials() {
        for (var element : materials) {
            var material = element.getAsJsonObject();
            String name = material.has("name") ? material.get("name").getAsString() : "";
            boolean foliage = name.startsWith("TextureAtlas ") && material.has("alphaMode")
                && "MASK".equals(material.get("alphaMode").getAsString()) && material.get("doubleSided").getAsBoolean();
            if (!foliage && !name.startsWith("road_marking")) continue;
            var surface = material.getAsJsonObject("pbrMetallicRoughness");
            if (surface != null && !surface.has("metallicRoughnessTexture") && !surface.has("metallicFactor")) {
                // glTF defaults to fully metallic when a material omits the metallic factor.
                surface.addProperty("metallicFactor", 0);
            }
        }
    }

    private String material(JsonObject primitive) {
        var material = materials.get(primitive.get("material").getAsInt()).getAsJsonObject();
        return material.has("name") ? material.get("name").getAsString() : "";
    }

    private float[][] vertices(JsonObject primitive, String name, int components) {
        if (primitive.has("indices") || property(primitive, "mode", 4) != 4) {
            throw new IllegalArgumentException("Expected non-indexed triangles from OSM2World.");
        }
        int index = primitive.getAsJsonObject("attributes").get(name).getAsInt();
        var accessor = accessors.get(index).getAsJsonObject();
        var buffer = views.get(accessor.get("bufferView").getAsInt()).getAsJsonObject();
        int offset = property(accessor, "byteOffset", 0) + property(buffer, "byteOffset", 0);
        int stride = property(buffer, "byteStride", components * 4);
        int count = accessor.get("count").getAsInt();
        if (accessor.get("componentType").getAsInt() != 5126 || count % 3 != 0) {
            throw new IllegalArgumentException("Unexpected vertex format.");
        }
        var values = new float[count][components];
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < components; j++) values[i][j] = input.getFloat(offset + i * stride + j * 4);
        }
        return values;
    }

    private int store(List<float[]> values, boolean position) {
        int components = values.get(0).length;
        var buffer = ByteBuffer.allocate(values.size() * components * 4).order(ByteOrder.LITTLE_ENDIAN);
        var min = new JsonArray();
        var max = new JsonArray();
        for (int i = 0; i < components && position; i++) {
            float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
            for (float[] vertex : values) {
                low = Math.min(low, vertex[i]);
                high = Math.max(high, vertex[i]);
            }
            min.add(low);
            max.add(high);
        }
        for (float[] vertex : values) for (float value : vertex) buffer.putFloat(value);
        var view = new JsonObject();
        view.addProperty("buffer", 0);
        view.addProperty("byteOffset", input.capacity() + appended.size());
        view.addProperty("byteLength", buffer.capacity());
        view.addProperty("target", 34962);
        var accessor = new JsonObject();
        accessor.addProperty("bufferView", views.size());
        accessor.addProperty("componentType", 5126);
        accessor.addProperty("count", values.size());
        accessor.addProperty("type", "VEC" + components);
        if (position) {
            accessor.add("min", min);
            accessor.add("max", max);
        }
        views.add(view);
        int index = accessors.size();
        accessors.add(accessor);
        appended.writeBytes(buffer.array());
        return index;
    }

    private byte[] encoded() {
        int length = input.capacity() + appended.size();
        model.getAsJsonArray("buffers").get(0).getAsJsonObject().addProperty("byteLength", length);
        byte[] json = model.toString().getBytes(StandardCharsets.UTF_8);
        int padded = (json.length + 3) & ~3;
        var file = ByteBuffer.allocate(28 + padded + length).order(ByteOrder.LITTLE_ENDIAN);
        file.putInt(GLB).putInt(2).putInt(file.capacity()).putInt(padded).putInt(JSON).put(json);
        while (file.position() < 20 + padded) file.put((byte) ' ');
        file.putInt(length).putInt(BIN).put(input.duplicate()).put(appended.toByteArray());
        return file.array();
    }

    private static Polygon triangle(float[][] vertices, int at) {
        var a = new Coordinate(vertices[at][0], vertices[at][2]);
        var b = new Coordinate(vertices[at + 1][0], vertices[at + 1][2]);
        var c = new Coordinate(vertices[at + 2][0], vertices[at + 2][2]);
        return GEOMETRY.createPolygon(new Coordinate[] {a, b, c, a});
    }

    private static double area(Coordinate a, Coordinate b, Coordinate c) {
        return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    }

    private static float[] interpolate(float[][] values, int index, double a, double b) {
        var result = new float[values[index].length];
        for (int j = 0; j < result.length; j++) {
            result[j] = (float) (a * values[index][j] + b * values[index + 1][j] + (1 - a - b) * values[index + 2][j]);
        }
        return result;
    }

    private static float[] normalize(float[] vector) {
        double length = Math.sqrt(vector[0] * vector[0] + vector[1] * vector[1] + vector[2] * vector[2]);
        for (int i = 0; i < vector.length; i++) vector[i] /= length;
        return vector;
    }

    private static int property(JsonObject object, String name, int fallback) {
        return object.has(name) ? object.get(name).getAsInt() : fallback;
    }
}
