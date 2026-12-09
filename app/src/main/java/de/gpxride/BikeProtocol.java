package de.gpxride;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

final class BikeProtocol {
    static final byte[] RIDE_HELLO = {'R', 'i', 'd', 'e', 'O', 'n'};
    static final byte[] TRAINER_HELLO = {'R', 'i', 'd', 'e', 'O', 'n', 2, 1};
    private static final int EASIER = 0x0100 | 0x0200; // Upper and lower left shifters.
    private static final int HARDER = 0x1000 | 0x2000; // Upper and lower right shifters.
    private static final int SHIFT_BITS = EASIER | HARDER;

    record Metrics(int watts, double cadence, boolean hasPower) {
        Metrics(int watts, double cadence) {
            this(watts, cadence, true);
        }
    }

    static Integer heartRate(byte[] packet) {
        if (packet.length < 2) return null;
        int flags = Byte.toUnsignedInt(packet[0]);
        boolean wide = (flags & 1) != 0;
        if (wide && packet.length < 3) return null;
        // Zero marks a valid report without usable skin contact or a pulse value.
        if ((flags & 0x06) == 0x04) return 0;
        int low = Byte.toUnsignedInt(packet[1]);
        return wide ? low | (Byte.toUnsignedInt(packet[2]) << 8) : low;
    }

    static boolean rideHello(byte[] packet) {
        return packet.length >= RIDE_HELLO.length
            && Arrays.equals(packet, 0, RIDE_HELLO.length, RIDE_HELLO, 0, RIDE_HELLO.length);
    }

    static Metrics zwiftMetrics(byte[] packet) {
        if (packet.length < 2 || packet[0] != 3) return null;
        long[] values = readFields(packet, 1, 2);
        if (values == null || values[1] > 4_000 || values[2] > 300) return null;
        return new Metrics((int) values[1], values[2]);
    }

    static Metrics ftmsMetrics(byte[] packet, Metrics previous) {
        if (packet.length < 2) return null;
        var data = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        int flags = Short.toUnsignedInt(data.getShort());
        int watts = previous.watts();
        double cadence = previous.cadence();
        try {
            if ((flags & 1) == 0) data.getShort();           // Instantaneous speed
            if ((flags & (1 << 1)) != 0) data.getShort();    // Average speed
            if ((flags & (1 << 2)) != 0) cadence = Short.toUnsignedInt(data.getShort()) / 2.0;
            if ((flags & (1 << 3)) != 0) data.getShort();    // Average cadence
            if ((flags & (1 << 4)) != 0) {
                data.get();
                data.getShort();                           // 24-bit distance
            }
            if ((flags & (1 << 5)) != 0) data.getShort();    // Resistance
            if ((flags & (1 << 6)) != 0) watts = data.getShort();
            if ((flags & 0x44) == 0 || watts > 4_000 || cadence > 300) return null;
            return new Metrics(Math.max(0, watts), cadence, (flags & (1 << 6)) != 0);
        } catch (java.nio.BufferUnderflowException e) {
            return null;
        }
    }

    static byte[] ftmsGrade(double grade) {
        int scaled = (int) Math.round(100 * grade);
        return new byte[] {0x11, 0, 0, (byte) scaled, (byte) (scaled >> 8), 40, 34};
    }

    static byte[] simulation(double grade) {
        int scaled = (int) Math.round(100 * grade);
        return envelope(4, fields(1, 0, 2, (scaled << 1) ^ (scaled >> 31), 3, 5100, 4, 400));
    }

    static byte[] physical(int gear, double mass) {
        return envelope(5, fields(2, (int) Math.round(RidePhysics.ratio(gear) * 10_000),
            4, 1_000, 5, (int) Math.round((mass - 10) * 100)));
    }

    private static byte[] envelope(int field, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(4);
        out.write(field << 3 | 2);
        out.write(payload.length);
        out.writeBytes(payload);
        return out.toByteArray();
    }

    private static byte[] fields(int... pairs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < pairs.length; i += 2) {
            out.write(pairs[i] << 3);
            int value = pairs[i + 1];
            while (value > 127) {
                out.write((value & 127) | 128);
                value >>>= 7;
            }
            out.write(value);
        }
        return out.toByteArray();
    }

    private static long[] readFields(byte[] packet, int offset, int lastField) {
        long[] values = new long[lastField + 1];
        long[] position = {offset};
        while (position[0] < packet.length) {
            long tag = varint(packet, position);
            if (tag <= 0) return null;
            int field = (int) (tag >>> 3);
            switch ((int) (tag & 7)) {
                case 0 -> {
                    long value = varint(packet, position);
                    if (value < 0) return null;
                    if (field <= lastField) values[field] = value;
                }
                case 1 -> position[0] += 8;
                case 2 -> {
                    long length = varint(packet, position);
                    if (length < 0 || length > packet.length) return null;
                    position[0] += length;
                }
                case 5 -> position[0] += 4;
                default -> { return null; }
            }
            if (position[0] > packet.length) return null;
        }
        return values;
    }

    private static long varint(byte[] packet, long[] position) {
        long value = 0;
        for (int shift = 0; shift <= 63 && position[0] < packet.length; shift += 7) {
            int b = Byte.toUnsignedInt(packet[(int) position[0]++]);
            if (shift == 63 && b > 1) return -1;
            value |= (long) (b & 127) << shift;
            if ((b & 128) == 0) return value;
        }
        return -1;
    }

    static final class ShiftButtons {
        private int down;

        int update(byte[] packet) {
            if (packet.length == 0) return 0;
            if (packet[0] == 0x15 || packet.length == 1 && packet[0] == 0x19) {
                down = 0;
                return 0;
            }
            if (packet.length < 2 || packet[0] != 0x23 || packet[1] != 0x08) return 0;
            long[] fields = readFields(packet, 1, 1);
            if (fields == null || fields[1] > 0xffff_ffffL) return 0;
            int pressed = ~(int) fields[1] & SHIFT_BITS;
            int newlyPressed = pressed & ~down;
            down = pressed;
            boolean easier = (newlyPressed & EASIER) != 0;
            boolean harder = (newlyPressed & HARDER) != 0;
            return (harder ? 1 : 0) - (easier ? 1 : 0);
        }
    }
}
