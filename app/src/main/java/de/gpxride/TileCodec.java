package de.gpxride;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Restores the glTF buffers of a Studio package. tilecodec.py in GPX World Studio writes them. */
final class TileCodec {
    private static final int MAGIC = 0x31545747; // GWT1
    private static final int FIXED = 0, INTEGER = 1, INDEX = 2, PLANAR = 3;

    private TileCodec() { }

    static byte[] decode(byte[] data, int limit) throws IOException {
        var in = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (in.getInt() != MAGIC) throw new IOException("Unknown tile format");
            int size = in.getInt(), streams = in.getInt();
            if (size < 0 || size > limit) throw new IOException("Oversized tile");
            var out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
            float[] positions = null;
            for (int s = 0; s < streams; s++) {
                int kind = in.get(), comps = in.get(), width = in.get(), coded = in.get(), count = in.getInt();
                float scale = in.getFloat();
                int shiftX = in.getInt(), shiftZ = in.getInt();
                if (comps < 1 || comps > 4 || count < 0 || (long) count * comps * width > out.remaining()) {
                    throw new IOException("Invalid tile stream");
                }
                if (kind == PLANAR) {
                    if (positions == null || positions.length != count * 3) throw new IOException("Missing positions");
                    for (int i = 0; i < count; i++) {
                        out.putFloat(positions[3*i] * scale - shiftX).putFloat(positions[3*i + 2] * scale - shiftZ);
                    }
                    continue;
                }
                long length = (long) count * comps * coded;
                if (coded < 1 || coded > 4 || length > in.remaining()) throw new IOException("Truncated tile");
                int start = in.position();
                in.position(start + (int) length);
                if (kind == FIXED) {
                    float[] values = new float[count * comps];
                    for (int c = 0; c < comps; c++) {
                        int value = 0;
                        for (int i = 0; i < count; i++) {
                            value += difference(data, start + c * coded * count + i, coded, count);
                            values[i * comps + c] = value * scale;
                        }
                    }
                    for (float value : values) out.putFloat(value);
                    if (comps == 3) positions = values;
                } else if (kind == INTEGER && width <= 2) {
                    // A fourth component keeps three-component vertices aligned.
                    int step = comps == 3 ? 4 : comps, base = out.position();
                    if ((long) count * step * width > out.remaining()) throw new IOException("Invalid tile stream");
                    for (int c = 0; c < comps; c++) {
                        int value = 0;
                        for (int i = 0; i < count; i++) {
                            value += difference(data, start + c * coded * count + i, coded, count);
                            put(out, base + (i * step + c) * width, width, value);
                        }
                    }
                    out.position(base + count * step * width);
                } else if (kind == INDEX && (width == 2 || width == 4)) {
                    int next = 0, base = out.position();
                    for (int i = 0; i < count; i++) {
                        int back = difference(data, start + i, coded, count);
                        if (back < 0 || back > next) throw new IOException("Invalid tile index");
                        put(out, base + i * width, width, next - back);
                        if (back == 0) next++;
                    }
                    out.position(base + count * width);
                } else throw new IOException("Unknown tile stream");
                out.position(out.position() + (-out.position() & 3));
            }
            if (in.hasRemaining() || out.hasRemaining()) throw new IOException("Damaged tile");
            return out.array();
        } catch (BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException error) {
            throw new IOException("Damaged tile", error);
        }
    }

    private static int difference(byte[] data, int at, int coded, int stride) {
        int code = 0;
        for (int b = 0; b < coded; b++) code |= (data[at + b * stride] & 0xff) << (8 * b);
        return (code >>> 1) ^ -(code & 1);
    }

    private static void put(ByteBuffer out, int at, int width, int value) {
        if (width == 1) out.put(at, (byte) value);
        else if (width == 2) out.putShort(at, (short) value);
        else out.putInt(at, value);
    }
}
