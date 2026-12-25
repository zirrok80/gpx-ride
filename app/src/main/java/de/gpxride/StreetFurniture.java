package de.gpxride;

import de.gpxride.LocalRoadMesh.Paint;
import de.gpxride.LocalRoadMesh.Point;
import de.gpxride.LocalRoadScene.XY;

/** Local axes are across the street, up and along the kerb, in metres. */
record StreetFurniture(LocalRoadMesh mesh, XY center, XY outward, double ground, double slope) {
    private static final Paint STEEL = Paint.rgb(0x596068);
    private static final Paint SILVER = Paint.rgb(0xacb1af);
    private static final Paint WHITE = Paint.rgb(0xfaf8ea);
    private static final Paint RUBBER = Paint.rgb(0x202126);
    private static final Paint GLASS = Paint.rgb(0x354956);
    private static final Paint[] BODY = {
        Paint.rgb(0x45638a), Paint.rgb(0x94332b), Paint.rgb(0xd8d7ce),
        Paint.rgb(0x43504f), Paint.rgb(0x8c979e)
    };

    private Point point(double x, double y, double z) {
        return new Point(center.x() + outward.x() * x + outward.z() * z, ground + y + slope * z,
            center.z() + outward.z() * x - outward.x() * z);
    }

    private void face(Point a, Point b, Point c, Point d, Paint color) {
        mesh.triangle(a, b, c, color);
        mesh.triangle(a, c, d, color);
    }

    private void box(double x, double y, double z, double width, double height, double length, Paint color) {
        double left = x - width / 2, right = x + width / 2;
        double front = z + length / 2, back = z - length / 2;
        Point a = point(left, y, back), b = point(right, y, back);
        Point c = point(right, y, front), d = point(left, y, front);
        Point e = point(left, y + height, back), f = point(right, y + height, back);
        Point g = point(right, y + height, front), h = point(left, y + height, front);
        face(a, b, f, e, color);
        face(b, c, g, f, color);
        face(c, d, h, g, color);
        face(d, a, e, h, color);
        face(e, f, g, h, color);
        face(d, c, b, a, color);
    }

    void lamp() {
        box(0, -.18, 0, .17, 1, .17, STEEL);
        box(0, .82, 0, .105, 5.3, .105, SILVER);
        box(-.91, 6, 0, 1.94, .12, .12, STEEL);
        box(-1.85, 5.9, 0, .86, .17, .4, STEEL);
        box(-1.85, 5.86, 0, .7, .04, .32, WHITE);
    }

    void parkingSign() {
        box(0, -.1, 0, .068, 2.45, .068, SILVER);
        box(0, 1.94, 0, .63, .73, .055, WHITE);
        box(0, 1.97, -.032, .57, .67, .012, Paint.rgb(0x1654a3));
        box(-.12, 2.08, -.043, .075, .46, .012, WHITE);
        box(.02, 2.47, -.043, .22, .07, .012, WHITE);
        box(.02, 2.26, -.043, .22, .07, .012, WHITE);
        box(.135, 2.31, -.043, .065, .18, .012, WHITE);
    }

    void car(long seed) {
        Paint body = BODY[Math.floorMod(seed, BODY.length)];
        box(0, .22, 0, 1.76, .64, 4.12, body);
        box(0, .16, 0, 1.68, .12, 4.16, RUBBER);
        for (int side : new int[]{-1, 1}) {
            double x = side * .86;
            Point a = point(x, .86, -1.6), b = point(x, .86, 1.32);
            Point c = point(side * .68, 1.42, .61), d = point(side * .68, 1.42, -1);
            face(a, b, c, d, GLASS);
            for (double t : new double[]{.04, .5, .96}) {
                double base = -1.6 + 2.92 * t, top = -1 + 1.61 * t;
                face(point(side * .875, .86, base - .06), point(side * .875, .86, base + .06),
                    point(side * .695, 1.42, top + .06), point(side * .695, 1.42, top - .06), body);
            }
            face(a, d, point(0, 1.42, -1), point(0, .86, -1.6), GLASS);
            face(b, c, point(0, 1.42, .61), point(0, .86, 1.32), GLASS);
            box(side * .61, .57, -2.07, .42, .17, .03, Paint.rgb(0xb31e19));
            box(side * .61, .57, 2.07, .42, .17, .03, WHITE);
            for (double z : new double[]{-1.32, 1.32}) {
                wheel(x, z, .32, RUBBER);
                wheel(side * .97, z, .18, SILVER);
            }
        }
        box(0, 1.42, -.195, 1.4, .075, 1.67, body);
        box(0, .43, -2.07, .49, .12, .03, WHITE);
        box(0, .37, 2.07, .79, .29, .04, RUBBER);
        box(0, .4, 2.10, .49, .12, .03, WHITE);
    }

    private void wheel(double x, double z, double radius, Paint paint) {
        double outer = x + Math.copySign(radius * .3, x);
        Point center = point(outer, .3, z);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5, b = (i + 1) * Math.PI / 5;
            double ay = .3 + Math.sin(a) * radius, az = z + Math.cos(a) * radius;
            double by = .3 + Math.sin(b) * radius, bz = z + Math.cos(b) * radius;
            Point p = point(outer, ay, az), q = point(outer, by, bz);
            mesh.triangle(center, p, q, paint);
            if (paint == RUBBER) face(p, q, point(x - (outer - x), by, bz), point(x - (outer - x), ay, az), paint);
        }
    }
}
