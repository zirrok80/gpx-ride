package de.gpxride;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;

/** An indexed triangle mesh exported as a self-contained glTF binary for Filament. */
final class LocalRoadMesh {
    private static final int GLB = 0x46546c67;
    private static final int JSON_CHUNK = 0x4e4f534a;
    private static final int BINARY_CHUNK = 0x004e4942;
    private static final int STRIDE = 9;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int MAX_GEOMETRY_WORDS = (MAX_BYTES - 16_384) / Integer.BYTES;

    record Point(double x, double y, double z) {}
    record Paint(float red, float green, float blue) {
        static Paint rgb(int rgb) { return new Paint(linear(rgb >> 16), linear(rgb >> 8), linear(rgb)); }
        Paint shade(double factor) { return new Paint((float) (red * factor), (float) (green * factor), (float) (blue * factor)); }
        private static float linear(int channel) {
            double srgb = (channel & 255) / 255.0;
            return (float) (srgb <= 0.04045 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4));
        }
    }

    private float[] vertices = new float[STRIDE * 4096];
    private int[] indices = new int[24_576];
    private int verticesUsed, indicesUsed;
    private final float[] minimum = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
    private final float[] maximum = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

    int vertex(double x, double y, double z, double nx, double ny, double nz, Paint color) {
        checkSize(STRIDE);
        if (verticesUsed + STRIDE > vertices.length) vertices = Arrays.copyOf(vertices, vertices.length * 2);
        int index = verticesUsed / STRIDE;
        vertices[verticesUsed] = (float) x;
        vertices[verticesUsed + 1] = (float) y;
        vertices[verticesUsed + 2] = (float) z;
        for (int i = 0; i < 3; i++) {
            minimum[i] = Math.min(minimum[i], vertices[verticesUsed + i]);
            maximum[i] = Math.max(maximum[i], vertices[verticesUsed + i]);
        }
        double norm = Math.sqrt(nx * nx + ny * ny + nz * nz);
        vertices[verticesUsed + 3] = norm == 0 ? 0 : (float) (nx / norm);
        vertices[verticesUsed + 4] = norm == 0 ? 1 : (float) (ny / norm);
        vertices[verticesUsed + 5] = norm == 0 ? 0 : (float) (nz / norm);
        vertices[verticesUsed + 6] = color.red;
        vertices[verticesUsed + 7] = color.green;
        vertices[verticesUsed + 8] = color.blue;
        verticesUsed += STRIDE;
        return index;
    }

    void face(int a, int b, int c) {
        checkSize(3);
        if (indicesUsed + 3 > indices.length) indices = Arrays.copyOf(indices, indices.length * 2);
        indices[indicesUsed++] = a;
        indices[indicesUsed++] = b;
        indices[indicesUsed++] = c;
    }

    private void checkSize(int additionalWords) {
        if (verticesUsed + indicesUsed + additionalWords > MAX_GEOMETRY_WORDS) {
            throw new IllegalStateException("Local road mesh is too large.");
        }
    }

    void triangle(Point a, Point b, Point c, Paint paint) {
        double ux = b.x - a.x, uy = b.y - a.y, uz = b.z - a.z;
        double vx = c.x - a.x, vy = c.y - a.y, vz = c.z - a.z;
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        face(vertex(a.x, a.y, a.z, nx, ny, nz, paint), vertex(b.x, b.y, b.z, nx, ny, nz, paint),
            vertex(c.x, c.y, c.z, nx, ny, nz, paint));
    }

    byte[] glb(double[] track) throws Exception {
        int vertexBytes = verticesUsed * Float.BYTES;
        int indexBytes = indicesUsed * Integer.BYTES;
        int binaryBytes = vertexBytes + indexBytes;
        int vertexCount = verticesUsed / STRIDE;
        var metadata = new JSONArray();
        for (double coordinate : track) metadata.put(Math.round(coordinate * 100) / 100.0);
        var bounds = new JSONObject().put("min", new JSONArray(minimum)).put("max", new JSONArray(maximum));
        String header = String.format(Locale.ROOT, """
            {"asset":{"version":"2.0","generator":"GPX Ride"},"scene":0,"scenes":[{"nodes":[0]}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2},
            "indices":3,"material":0}]}],"materials":[{"doubleSided":true,
            "pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.92}}],
            "buffers":[{"byteLength":%d}],"bufferViews":[
            {"buffer":0,"byteOffset":0,"byteLength":%d,"byteStride":36,"target":34962},
            {"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34963}],
            "accessors":[{"bufferView":0,"byteOffset":0,"componentType":5126,"count":%d,"type":"VEC3","min":%s,"max":%s},
            {"bufferView":0,"byteOffset":12,"componentType":5126,"count":%d,"type":"VEC3"},
            {"bufferView":0,"byteOffset":24,"componentType":5126,"count":%d,"type":"VEC3"},
            {"bufferView":1,"componentType":5125,"count":%d,"type":"SCALAR"}],"extras":{"track":%s}}
            """, binaryBytes, vertexBytes, vertexBytes, indexBytes, vertexCount, bounds.getJSONArray("min"),
                bounds.getJSONArray("max"), vertexCount, vertexCount, indicesUsed, metadata);
        byte[] json = header.getBytes(StandardCharsets.UTF_8);
        int jsonBytes = (json.length + 3) & ~3;
        int bytes = 28 + jsonBytes + binaryBytes;
        if (bytes > MAX_BYTES) throw new IOException("Local road mesh is too large.");
        var glb = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(GLB).putInt(2).putInt(bytes).putInt(jsonBytes).putInt(JSON_CHUNK).put(json);
        while (glb.position() < 20 + jsonBytes) glb.put((byte) ' ');
        glb.putInt(binaryBytes).putInt(BINARY_CHUNK);
        glb.asFloatBuffer().put(vertices, 0, verticesUsed);
        glb.position(glb.position() + vertexBytes);
        glb.asIntBuffer().put(indices, 0, indicesUsed);
        return glb.array();
    }

    static double[] cachedTrack(File file, int count) {
        if (!file.isFile() || file.length() > MAX_BYTES) return null;
        try (var stream = new DataInputStream(Files.newInputStream(file.toPath()))) {
            if (readInt(stream) != GLB || readInt(stream) != 2 || readInt(stream) != file.length()) return null;
            int length = readInt(stream);
            if (length <= 0 || length > 16_384 || readInt(stream) != JSON_CHUNK) return null;
            byte[] header = new byte[length];
            stream.readFully(header);
            var track = new JSONObject(new String(header, StandardCharsets.UTF_8)).getJSONObject("extras").getJSONArray("track");
            if (track.length() != count) return null;
            double[] values = new double[count];
            for (int i = 0; i < count; i++) {
                values[i] = track.getDouble(i);
                if (!Double.isFinite(values[i])) return null;
            }
            file.setLastModified(System.currentTimeMillis());
            return values;
        } catch (Exception e) {
            return null;
        }
    }

    private static int readInt(DataInputStream stream) throws IOException { return Integer.reverseBytes(stream.readInt()); }
}
