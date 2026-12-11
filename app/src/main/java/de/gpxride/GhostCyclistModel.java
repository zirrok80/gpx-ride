package de.gpxride;

import java.nio.ByteBuffer;

import static de.gpxride.LocalRoadMesh.Paint;
import static de.gpxride.LocalRoadMesh.Point;

/** A small road cyclist model with its origin between the tires, facing local negative Z. */
final class GhostCyclistModel {
    static final double HALF_WHEELBASE = 0.51;
    private static final double AXLE_HEIGHT = 0.34;
    private static final Paint JERSEY = Paint.rgb(RideColors.GHOST);
    private static final Paint HELMET = Paint.rgb(0xbb8bee);
    private static final Paint SHORTS = Paint.rgb(0x513a6d);
    private static final Paint FRAME = Paint.rgb(0xa46adf);
    private static final Paint SKIN = Paint.rgb(0xd0b7e5);
    private static final Paint RUBBER = Paint.rgb(0x302a3b);
    private static final Paint METAL = Paint.rgb(0x82758e);
    private static final Paint TRIM = Paint.rgb(0x634982);

    private static ByteBuffer asset;
    private final LocalRoadMesh mesh = new LocalRoadMesh();

    static synchronized ByteBuffer data() throws Exception {
        if (asset == null) {
            var cyclist = new GhostCyclistModel();
            cyclist.bicycle();
            cyclist.rider();
            byte[] bytes = cyclist.mesh.glb(new double[0]);
            asset = ByteBuffer.allocateDirect(bytes.length);
            asset.put(bytes).flip();
        }
        return asset.asReadOnlyBuffer();
    }

    private void bicycle() {
        Point rear = point(0, AXLE_HEIGHT, HALF_WHEELBASE), front = point(0, AXLE_HEIGHT, -HALF_WHEELBASE);
        wheel(rear);
        wheel(front);

        Point crank = point(0, 0.29, 0.09), seat = point(0, 0.88, 0.21);
        Point headTop = point(0, 0.90, -0.37), headBottom = point(0, 0.75, -0.41);
        tube(crank, headBottom, 0.025, FRAME);
        tube(crank, seat, 0.021, FRAME);
        tube(seat, headTop, 0.018, FRAME);
        tube(headBottom, headTop, 0.025, FRAME);
        tube(headTop, point(0, 0.95, -0.48), 0.018, RUBBER);
        tube(point(-0.19, 0.95, -0.48), point(0.19, 0.95, -0.48), 0.014, RUBBER);
        oval(point(0, 0.91, 0.08), point(0, 0.91, 0.32), 0.072, 0.024, RUBBER);
        for (int side : new int[]{-1, 1}) {
            Point rearStay = point(side * 0.045, rear.y(), rear.z());
            Point frontStay = point(side * 0.042, front.y(), front.z());
            tube(crank, rearStay, 0.013, FRAME);
            tube(seat, rearStay, 0.012, FRAME);
            tube(headBottom, frontStay, 0.016, FRAME);
            Point hood = point(side * 0.19, 0.95, -0.48);
            Point drop = point(side * 0.20, 0.82, -0.53);
            tube(hood, drop, 0.015, RUBBER);
            tube(drop, point(side * 0.20, 0.83, -0.43), 0.014, RUBBER);
            Point pedal = point(side * 0.153, side > 0 ? 0.39 : 0.19, side > 0 ? -0.02 : 0.18);
            tube(point(side * 0.07, crank.y(), crank.z()), pedal, 0.012, METAL);
        }
        tube(point(-0.08, crank.y(), crank.z()), point(0.08, crank.y(), crank.z()), 0.047, METAL);
        oval(point(0, 0.865, 0.296), point(0, 0.865, 0.323), 0.026, 0.023, Paint.rgb(0xe86a8b));
    }

    private void rider() {
        Point hips = point(0, 1.01, 0.20), shoulders = point(0, 1.275, -0.19);
        oval(point(0, 0.93, 0.14), point(0, 1.11, 0.23), 0.141, 0.108, SHORTS);
        oval(hips, point(0, 1.323, -0.262), 0.183, 0.105, JERSEY);
        tube(point(0, 1.26, -0.235), point(0, 1.34, -0.323), 0.055, SKIN);
        oval(point(0, 1.27, -0.358), point(0, 1.462, -0.362), 0.075, 0.091, SKIN);
        oval(point(0, 1.398, -0.23), point(0, 1.432, -0.49), 0.094, 0.085, HELMET);

        for (int side : new int[]{-1, 1}) {
            Point upperArm = point(side * 0.133, shoulders.y(), shoulders.z());
            Point elbow = point(side * 0.212, 1.086, -0.295);
            Point hand = point(side * 0.189, 0.963, -0.484);
            Point sleeve = between(upperArm, elbow, 0.52);
            tube(upperArm, sleeve, 0.057, JERSEY);
            tube(sleeve, elbow, 0.039, SKIN);
            tube(elbow, hand, 0.029, SKIN);
            oval(point(side * 0.189, 0.962, -0.534), point(side * 0.189, 0.965, -0.435), 0.035, 0.030, TRIM);

            Point hip = point(side * 0.106, 1.01, 0.208);
            Point knee = point(side * 0.119, side > 0 ? 0.72 : 0.58, side > 0 ? -0.14 : -0.075);
            Point foot = point(side * 0.147, side > 0 ? 0.436 : 0.228, side > 0 ? 0.003 : 0.21);
            Point hem = between(hip, knee, 0.83);
            tube(hip, hem, 0.074, SHORTS);
            tube(hem, knee, 0.053, SKIN);
            tube(knee, foot, 0.043, SKIN);
            oval(point(foot.x(), foot.y() - 0.02, foot.z() + 0.06),
                point(foot.x(), foot.y() - 0.04, foot.z() - 0.14), 0.047, 0.035, RUBBER);
        }
    }

    private void wheel(Point axle) {
        torus(axle, 0.316, 0.024, RUBBER);
        torus(axle, 0.292, 0.009, METAL);
        Point left = point(-0.051, axle.y(), axle.z()), right = point(0.051, axle.y(), axle.z());
        tube(left, right, 0.020, METAL);
        for (int spoke = 0; spoke < 10; spoke++) {
            double angle = 2 * Math.PI * spoke / 10;
            Point rim = point(0, axle.y() + Math.cos(angle) * 0.296, axle.z() + Math.sin(angle) * 0.296);
            tube(spoke % 2 == 0 ? left : right, rim, 0.0035, METAL);
        }
    }

    private void torus(Point center, double radius, double thickness, Paint paint) {
        for (int row = 0; row < 24; row++) {
            for (int col = 0; col < 6; col++) {
                quad(torusPoint(center, radius, thickness, row, col),
                    torusPoint(center, radius, thickness, row + 1, col),
                    torusPoint(center, radius, thickness, row + 1, col + 1),
                    torusPoint(center, radius, thickness, row, col + 1), paint);
            }
        }
    }

    private static Point torusPoint(Point center, double radius, double thickness, int row, int col) {
        double turn = row * Math.PI / 12, section = col * Math.PI / 3;
        double offset = radius + thickness * Math.cos(section);
        return point(thickness * Math.sin(section), center.y() + offset * Math.cos(turn), center.z() + offset * Math.sin(turn));
    }

    private void tube(Point a, Point b, double radius, Paint paint) {
        Axes axes = Axes.forSegment(a, b);
        for (int i = 0; i < 8; i++) {
            double current = i * Math.PI / 4, next = (i + 1) * Math.PI / 4;
            quad(axes.ring(a, radius, radius, current), axes.ring(a, radius, radius, next),
                axes.ring(b, radius, radius, next), axes.ring(b, radius, radius, current), paint);
        }
    }

    private void oval(Point a, Point b, double width, double depth, Paint paint) {
        Axes axes = Axes.forSegment(a, b);
        for (int row = 0; row < 6; row++) {
            double latitude = row * Math.PI / 6, nextLatitude = (row + 1) * Math.PI / 6;
            Point current = between(a, b, (1 - Math.cos(latitude)) / 2);
            Point next = between(a, b, (1 - Math.cos(nextLatitude)) / 2);
            for (int col = 0; col < 10; col++) {
                double angle = col * Math.PI / 5, nextAngle = (col + 1) * Math.PI / 5;
                quad(axes.ring(current, width * Math.sin(latitude), depth * Math.sin(latitude), angle),
                    axes.ring(current, width * Math.sin(latitude), depth * Math.sin(latitude), nextAngle),
                    axes.ring(next, width * Math.sin(nextLatitude), depth * Math.sin(nextLatitude), nextAngle),
                    axes.ring(next, width * Math.sin(nextLatitude), depth * Math.sin(nextLatitude), angle), paint);
            }
        }
    }

    private void quad(Point a, Point b, Point c, Point d, Paint paint) {
        mesh.triangle(a, b, c, paint);
        mesh.triangle(a, c, d, paint);
    }

    private record Axes(Point first, Point second) {
        static Axes forSegment(Point a, Point b) {
            Point axis = unit(point(b.x() - a.x(), b.y() - a.y(), b.z() - a.z()));
            Point reference = Math.abs(axis.x()) < 0.85 ? point(1, 0, 0) : point(0, 1, 0);
            Point second = unit(cross(axis, reference));
            return new Axes(cross(second, axis), second);
        }

        Point ring(Point center, double radius, double depth, double angle) {
            double a = radius * Math.cos(angle), b = depth * Math.sin(angle);
            return point(center.x() + first.x() * a + second.x() * b,
                center.y() + first.y() * a + second.y() * b, center.z() + first.z() * a + second.z() * b);
        }
    }

    private static Point point(double x, double y, double z) { return new Point(x, y, z); }

    private static Point between(Point a, Point b, double fraction) {
        return point(a.x() + (b.x() - a.x()) * fraction, a.y() + (b.y() - a.y()) * fraction, a.z() + (b.z() - a.z()) * fraction);
    }

    private static Point cross(Point a, Point b) {
        return point(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }

    private static Point unit(Point p) {
        double length = Math.sqrt(p.x() * p.x() + p.y() * p.y() + p.z() * p.z());
        return point(p.x() / length, p.y() / length, p.z() / length);
    }
}
