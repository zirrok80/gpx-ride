package de.gpxride;

final class RoadProfile {
    private static final double SAMPLE_METERS = 2;
    static final double LOOK_AHEAD = 160;
    private static final double METERS_PER_DEGREE = Math.PI * 6_371_000 / 180;

    final double[] offset = new double[(int) (LOOK_AHEAD / SAMPLE_METERS) + 2];
    final double[] rise = new double[offset.length];
    final double[] lateral = new double[offset.length];
    final double[] depth = new double[offset.length];
    final double[] normalX = new double[offset.length];
    final double[] normalZ = new double[offset.length];
    int count;
    int segment;
    private double sinHeading, cosHeading;

    void sample(Route route, double meters) {
        var origin = route.at(meters);
        segment = origin.segment();
        double heading = route.headingRadians(meters, 5);
        if (!Double.isFinite(heading)) heading = 0;
        sinHeading = Math.sin(heading);
        cosHeading = Math.cos(heading);
        count = 0;
        double remaining = route.length - meters;
        double limit = Math.min(LOOK_AHEAD, Math.max(remaining, 12));
        for (double step = 0; ; step += SAMPLE_METERS) {
            double ahead = Math.min(step, limit);
            double position = Math.min(route.length, meters + ahead);
            var point = route.at(position);
            if (point.segment() != segment) break;
            double direction = route.headingRadians(position, 4);
            double angle = Double.isFinite(direction) ? direction - heading : 0;
            double beyondEnd = Math.max(0, ahead - remaining);
            double east = eastMeters(origin.lat(), origin.lon(), point.lat(), point.lon());
            double north = northMeters(origin.lat(), point.lat());
            int i = count++;
            offset[i] = ahead;
            lateral[i] = x(east, north) + beyondEnd * Math.sin(angle);
            depth[i] = z(east, north) + beyondEnd * Math.cos(angle);
            normalX[i] = Math.cos(angle);
            normalZ[i] = -Math.sin(angle);
            rise[i] = i == 0 ? 0 : rise[i - 1] + (ahead - offset[i - 1])
                * route.grade(Math.min(route.length, meters + (ahead + offset[i - 1]) / 2)) / 100;
            if (ahead == limit) break;
        }
    }

    double x(double east, double north) { return east * cosHeading - north * sinHeading; }
    double z(double east, double north) { return east * sinHeading + north * cosHeading; }

    static double eastMeters(double fromLat, double fromLon, double toLat, double toLon) {
        return Route.wrapLongitude(toLon - fromLon) * METERS_PER_DEGREE
            * Math.cos(Math.toRadians((fromLat + toLat) / 2));
    }

    static double northMeters(double fromLat, double toLat) {
        return (toLat - fromLat) * METERS_PER_DEGREE;
    }
}
