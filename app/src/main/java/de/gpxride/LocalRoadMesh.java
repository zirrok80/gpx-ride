package de.gpxride;

import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** An indexed triangle mesh exported as a self-contained glTF binary for Filament. */
final class LocalRoadMesh {
    private static final int GLB = 0x46546c67;
    private static final int JSON_CHUNK = 0x4e4f534a;
    private static final int BINARY_CHUNK = 0x004e4942;
    private static final int STRIDE = 9;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int MAX_GEOMETRY_WORDS = (MAX_BYTES - 320 * 1024) / Integer.BYTES;

    record Point(double x, double y, double z) {}
    record CachedScene(double[] track, boolean distantTerrain) {}
    record Paint(float red, float green, float blue) {
        static Paint rgb(int rgb) { return new Paint(linear(rgb >> 16), linear(rgb >> 8), linear(rgb)); }
        Paint shade(double factor) { return new Paint((float) (red * factor), (float) (green * factor), (float) (blue * factor)); }
        Paint mix(Paint other, double amount) {
            return new Paint((float) (red + (other.red - red) * amount),
                (float) (green + (other.green - green) * amount), (float) (blue + (other.blue - blue) * amount));
        }
        int packed() {
            return 0xff000000 | colorByte(red) | colorByte(green) << 8 | colorByte(blue) << 16;
        }
        private static int colorByte(float value) { return Math.round(Math.max(0, Math.min(1, value)) * 255); }
        private static float linear(int channel) {
            double srgb = (channel & 255) / 255.0;
            return (float) (srgb <= 0.04045 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4));
        }
    }

    private int[] vertices = new int[STRIDE * 4096];
    private int[] indices = new int[24_576];
    private int[] roadIndices = new int[8192];
    private int verticesUsed, indicesUsed, roadIndicesUsed;
    private final float[] minimum = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
    private final float[] maximum = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

    int vertex(double x, double y, double z, double nx, double ny, double nz, Paint color) {
        return vertex(x, y, z, nx, ny, nz, color, 0, 0);
    }

    int vertex(double x, double y, double z, double nx, double ny, double nz, Paint color, double u, double v) {
        checkSize(STRIDE);
        if (verticesUsed + STRIDE > vertices.length) vertices = Arrays.copyOf(vertices, vertices.length * 2);
        int index = verticesUsed / STRIDE;
        position(0, (float) x);
        position(1, (float) y);
        position(2, (float) z);
        double norm = Math.sqrt(nx * nx + ny * ny + nz * nz);
        vertices[verticesUsed + 3] = bits(norm == 0 ? 0 : nx / norm);
        vertices[verticesUsed + 4] = bits(norm == 0 ? 1 : ny / norm);
        vertices[verticesUsed + 5] = bits(norm == 0 ? 0 : nz / norm);
        vertices[verticesUsed + 6] = color.packed();
        vertices[verticesUsed + 7] = bits(u);
        vertices[verticesUsed + 8] = bits(v);
        verticesUsed += STRIDE;
        return index;
    }

    private void position(int axis, float value) {
        vertices[verticesUsed + axis] = Float.floatToRawIntBits(value);
        minimum[axis] = Math.min(minimum[axis], value);
        maximum[axis] = Math.max(maximum[axis], value);
    }

    private static int bits(double value) { return Float.floatToRawIntBits((float) value); }

    void face(int a, int b, int c) {
        checkSize(3);
        if (indicesUsed + 3 > indices.length) indices = Arrays.copyOf(indices, indices.length * 2);
        indices[indicesUsed++] = a;
        indices[indicesUsed++] = b;
        indices[indicesUsed++] = c;
    }

    void roadFace(int a, int b, int c) {
        checkSize(3);
        if (roadIndicesUsed + 3 > roadIndices.length) roadIndices = Arrays.copyOf(roadIndices, roadIndices.length * 2);
        roadIndices[roadIndicesUsed++] = a;
        roadIndices[roadIndicesUsed++] = b;
        roadIndices[roadIndicesUsed++] = c;
    }

    private void checkSize(int additionalWords) {
        if (additionalWords > remainingWords()) {
            throw new IllegalStateException("Local road mesh is too large.");
        }
    }

    boolean canAdd(int vertexCount, int faceCount) {
        return vertexCount * STRIDE + faceCount * 3 <= remainingWords();
    }

    private int[] foliage = new int[1536];
    private int foliageUsed;

    void foliageQuad(int a, int b, int c, int d) {
        checkSize(6);
        if (foliageUsed + 6 > foliage.length) foliage = Arrays.copyOf(foliage, foliage.length * 2);
        foliage[foliageUsed++] = a;
        foliage[foliageUsed++] = b;
        foliage[foliageUsed++] = c;
        foliage[foliageUsed++] = a;
        foliage[foliageUsed++] = c;
        foliage[foliageUsed++] = d;
    }

    private int remainingWords() {
        return MAX_GEOMETRY_WORDS - verticesUsed - indicesUsed - roadIndicesUsed - foliageUsed;
    }

    void triangle(Point a, Point b, Point c, Paint paint) {
        double ux = b.x - a.x, uy = b.y - a.y, uz = b.z - a.z;
        double vx = c.x - a.x, vy = c.y - a.y, vz = c.z - a.z;
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        face(vertex(a.x, a.y, a.z, nx, ny, nz, paint), vertex(b.x, b.y, b.z, nx, ny, nz, paint),
            vertex(c.x, c.y, c.z, nx, ny, nz, paint));
    }

    byte[] glb(double[] track) throws Exception {
        return glb(new CachedScene(track, false));
    }

    byte[] glb(CachedScene scene) throws Exception {
        return glb(scene, null);
    }

    byte[] glb(CachedScene scene, byte[] labels) throws Exception {
        int vertexBytes = verticesUsed * Float.BYTES;
        int indexBytes = indicesUsed * Integer.BYTES;
        int roadIndexBytes = roadIndicesUsed * Integer.BYTES;
        int imageStart = vertexBytes + indexBytes + roadIndexBytes;
        boolean textured = roadIndicesUsed > 0;
        byte[] image = labels != null ? labels : textured ? RoadTexture.PNG : new byte[0];
        int binaryBytes = (imageStart + image.length + 3) & ~3;
        int foliageStart = binaryBytes;
        int leavesStart = foliageStart + foliageUsed * Integer.BYTES;
        if (foliageUsed > 0) binaryBytes = (leavesStart + LeafTexture.PNG.length + 3) & ~3;
        int vertexCount = verticesUsed / STRIDE;
        var metadata = new JSONArray();
        for (double coordinate : scene.track) metadata.put(Math.round(coordinate * 100) / 100.0);
        var bounds = new JSONObject().put("min", new JSONArray(minimum)).put("max", new JSONArray(maximum));
        String roadPrimitive = textured ? """
            ,{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2,"TEXCOORD_0":3},"indices":5,"material":1}
            """ : "";
        String roadMaterial = textured ? """
            ,{"doubleSided":true,"pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.96,"baseColorTexture":{"index":0}}}
            """ : "";
        String textures = textured ? """
            "textures":[{"sampler":0,"source":0}],"samplers":[{"magFilter":9729,"minFilter":9987}],
            "images":[{"mimeType":"image/png","bufferView":3}],
            """ : "";
        String roadBuffers = textured ? String.format(Locale.ROOT, """
            ,{"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34963},{"buffer":0,"byteOffset":%d,"byteLength":%d}
            """, vertexBytes + indexBytes, roadIndexBytes, imageStart, image.length) : "";
        String roadAccessor = textured ? String.format(Locale.ROOT, """
            ,{"bufferView":2,"componentType":5125,"count":%d,"type":"SCALAR"}
            """, roadIndicesUsed) : "";
        String header = String.format(Locale.ROOT, """
            {"asset":{"version":"2.0","generator":"GPX Ride"},"scene":0,"scenes":[{"nodes":[0]}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2},
            "indices":4,"material":0}%s]}],"materials":[{"doubleSided":true,
            "pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.92}}%s],%s
            "buffers":[{"byteLength":%d}],"bufferViews":[
            {"buffer":0,"byteOffset":0,"byteLength":%d,"byteStride":36,"target":34962},
            {"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34963}%s],
            "accessors":[{"bufferView":0,"byteOffset":0,"componentType":5126,"count":%d,"type":"VEC3","min":%s,"max":%s},
            {"bufferView":0,"byteOffset":12,"componentType":5126,"count":%d,"type":"VEC3"},
            {"bufferView":0,"byteOffset":24,"componentType":5121,"normalized":true,"count":%d,"type":"VEC4"},
            {"bufferView":0,"byteOffset":28,"componentType":5126,"count":%d,"type":"VEC2"},
            {"bufferView":1,"componentType":5125,"count":%d,"type":"SCALAR"}%s],
            "extras":{"track":%s,"distantTerrain":%b}}
            """, roadPrimitive, roadMaterial, textures, binaryBytes, vertexBytes, vertexBytes, indexBytes,
                roadBuffers, vertexCount, bounds.getJSONArray("min"), bounds.getJSONArray("max"),
                vertexCount, vertexCount, vertexCount, indicesUsed, roadAccessor, metadata, scene.distantTerrain);
        if (foliageUsed > 0) header = addFoliage(header, foliageStart, leavesStart);
        byte[] json = header.getBytes(StandardCharsets.UTF_8);
        int jsonBytes = (json.length + 3) & ~3;
        int bytes = 28 + jsonBytes + binaryBytes;
        if (bytes > MAX_BYTES) throw new IOException("Local road mesh is too large.");
        var glb = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(GLB).putInt(2).putInt(bytes).putInt(jsonBytes).putInt(JSON_CHUNK).put(json);
        while (glb.position() < 20 + jsonBytes) glb.put((byte) ' ');
        glb.putInt(binaryBytes).putInt(BINARY_CHUNK);
        glb.asIntBuffer().put(vertices, 0, verticesUsed);
        glb.position(glb.position() + vertexBytes);
        glb.asIntBuffer().put(indices, 0, indicesUsed);
        glb.position(glb.position() + indexBytes);
        glb.asIntBuffer().put(roadIndices, 0, roadIndicesUsed);
        glb.position(glb.position() + roadIndexBytes);
        glb.put(image);
        if (foliageUsed > 0) {
            glb.position(28 + jsonBytes + foliageStart);
            glb.asIntBuffer().put(foliage, 0, foliageUsed);
            glb.position(28 + jsonBytes + leavesStart);
            glb.put(LeafTexture.PNG);
        }
        return glb.array();
    }

    private String addFoliage(String header, int indexOffset, int imageOffset) throws Exception {
        var root = new JSONObject(header);
        var views = root.getJSONArray("bufferViews");
        var accessors = root.getJSONArray("accessors");
        var materials = root.getJSONArray("materials");
        var primitives = root.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives");
        var attributes = new JSONObject().put("POSITION", 0).put("NORMAL", 1).put("COLOR_0", 2).put("TEXCOORD_0", 3);
        primitives.put(new JSONObject().put("attributes", attributes)
            .put("indices", accessors.length()).put("material", materials.length()));
        accessors.put(new JSONObject().put("bufferView", views.length()).put("componentType", 5125)
            .put("count", foliageUsed).put("type", "SCALAR"));
        views.put(new JSONObject().put("buffer", 0).put("byteOffset", indexOffset)
            .put("byteLength", imageOffset - indexOffset).put("target", 34963));
        if (!root.has("images")) {
            root.put("images", new JSONArray()).put("textures", new JSONArray()).put("samplers", new JSONArray());
        }
        var textures = root.getJSONArray("textures");
        var images = root.getJSONArray("images");
        var samplers = root.getJSONArray("samplers");
        var surface = new JSONObject().put("metallicFactor", 0).put("roughnessFactor", 1)
            .put("baseColorTexture", new JSONObject().put("index", textures.length()));
        materials.put(new JSONObject().put("doubleSided", true).put("alphaMode", "MASK")
            .put("alphaCutoff", .36).put("pbrMetallicRoughness", surface));
        textures.put(new JSONObject().put("sampler", samplers.length()).put("source", images.length()));
        samplers.put(new JSONObject().put("wrapS", 33071).put("wrapT", 33071).put("minFilter", 9987));
        images.put(new JSONObject().put("mimeType", "image/png").put("bufferView", views.length()));
        views.put(new JSONObject().put("buffer", 0).put("byteOffset", imageOffset)
            .put("byteLength", LeafTexture.PNG.length));
        // Filament uses the raw MIME token, while Android's JSON writer escapes slashes.
        return root.toString().replace("image\\/png", "image/png");
    }

    private static final class RoadTexture {
        private static final byte[] PNG = create();

        /** A repeating stone surface in grayscale. The road and shoulder colors supply the tint. */
        private static byte[] create() {
            int size = 256;
            var random = new Random(2178);
            int[] coarse = new int[16 * 16];
            int[] fine = new int[64 * 64];
            Arrays.setAll(coarse, i -> random.nextInt(14));
            Arrays.setAll(fine, i -> random.nextInt(29));
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int gray = (int) (171 + noise(coarse, 16, x / 16.0, y / 16.0)
                        + noise(fine, 64, x / 4.0, y / 4.0) + random.nextInt(25));
                    pixels[y * size + x] = 0xff000000 | gray * 0x010101;
                }
            }
            Bitmap bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
            try {
                var bytes = new ByteArrayOutputStream();
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)) {
                    throw new IllegalStateException("Could not create the road texture.");
                }
                return bytes.toByteArray();
            } finally {
                bitmap.recycle();
            }
        }

        private static double noise(int[] values, int side, double x, double y) {
            int left = (int) x, top = (int) y;
            int right = (left + 1) % side, bottom = (top + 1) % side;
            double u = x - left, v = y - top;
            double north = values[top * side + left] * (1 - u) + values[top * side + right] * u;
            double south = values[bottom * side + left] * (1 - u) + values[bottom * side + right] * u;
            return north * (1 - v) + south * v;
        }
    }

    static CachedScene cachedScene(File file, int count) {
        if (!file.isFile() || file.length() > MAX_BYTES) return null;
        try (var stream = new DataInputStream(Files.newInputStream(file.toPath()))) {
            if (readInt(stream) != GLB || readInt(stream) != 2 || readInt(stream) != file.length()) return null;
            int length = readInt(stream);
            if (length <= 0 || length > 32_768 || readInt(stream) != JSON_CHUNK) return null;
            byte[] header = new byte[length];
            stream.readFully(header);
            var extras = new JSONObject(new String(header, StandardCharsets.UTF_8)).getJSONObject("extras");
            var track = extras.getJSONArray("track");
            // Older cached roads have no lateral slope. Keep their geometry usable offline.
            int stride = RoadView.Model.TRACK_STRIDE;
            boolean legacy = track.length() == count / stride * (stride - 1);
            if (track.length() != count && !legacy) return null;
            double[] values = new double[count];
            for (int i = 0, j = 0; i < count; i++) {
                if (legacy && i % stride == stride - 1) continue;
                values[i] = track.getDouble(j++);
                if (!Double.isFinite(values[i])) return null;
            }
            file.setLastModified(System.currentTimeMillis());
            return new CachedScene(values, extras.optBoolean("distantTerrain"));
        } catch (Exception e) {
            return null;
        }
    }

    private static int readInt(DataInputStream stream) throws IOException { return Integer.reverseBytes(stream.readInt()); }
}
