package de.gpxride;

import com.google.android.filament.Engine;
import com.google.android.filament.Texture;

import java.nio.ByteBuffer;
import java.util.Random;

/** Static daylight cubemap. All faces sample the same cloud layer in world space. */
final class DaylightSky {
    private static final int SIZE = 192;
    private static final float[] NOISE = new float[256 * 256];

    static {
        var random = new Random(1986);
        for (int i = 0; i < NOISE.length; i++) NOISE[i] = random.nextFloat();
    }

    private static double sample(int x, int y) {
        return NOISE[(y & 255) * 256 + (x & 255)];
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double noise(double x, double y) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        double u = smooth(x - i), v = smooth(y - j);
        return (sample(i, j) * (1 - u) + sample(i + 1, j) * u) * (1 - v)
            + (sample(i, j + 1) * (1 - u) + sample(i + 1, j + 1) * u) * v;
    }

    private static void pixel(ByteBuffer data, double x, double y, double z) {
        double altitude = Math.max(0, y / Math.sqrt(x * x + y * y + z * z));
        double blue = Math.sqrt(altitude);
        double cloud = 0;
        if (altitude > .035) {
            double u = x / y * 1.8, v = z / y * 1.8;
            double density = 0;
            for (double weight = .52; weight > .01; weight *= .5) {
                density += weight * noise(u, v);
                u = u * 2.07 + 13;
                v = v * 2.07 - 7;
            }
            cloud = smooth(Math.min(1, Math.max(0, (density - .52) * 4)))
                * Math.min(1, (altitude - .035) * 6);
        }
        data.put((byte) ((147 - 132 * blue) * (1 - cloud) + 243 * cloud));
        data.put((byte) ((193 - 111 * blue) * (1 - cloud) + 246 * cloud));
        data.put((byte) ((224 - 39 * blue) * (1 - cloud) + 249 * cloud));
        data.put((byte) 255);
    }

    static Texture create(Engine engine) {
        var data = ByteBuffer.allocateDirect(6 * SIZE * SIZE * 4);
        for (int face = 0; face < 6; face++) {
            for (int row = 0; row < SIZE; row++) {
                double v = (2.0 * row + 1) / SIZE - 1;
                for (int col = 0; col < SIZE; col++) {
                    double u = (2.0 * col + 1) / SIZE - 1;
                    switch (face) {
                        case 0 -> pixel(data, 1, -v, -u);
                        case 1 -> pixel(data, -1, -v, u);
                        case 2 -> pixel(data, u, 1, v);
                        case 3 -> pixel(data, u, -1, -v);
                        case 4 -> pixel(data, u, -v, 1);
                        case 5 -> pixel(data, -u, -v, -1);
                    }
                }
            }
        }
        data.flip();
        var texture = new Texture.Builder().width(SIZE).height(SIZE).levels(1)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.RGBA8).build(engine);
        texture.setImage(engine, 0, 0, 0, 0, SIZE, SIZE, 6,
            new Texture.PixelBufferDescriptor(data, Texture.Format.RGBA, Texture.Type.UBYTE));
        return texture;
    }
}
