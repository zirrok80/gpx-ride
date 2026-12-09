package de.gpxride;

import java.util.List;

final class RouteWind {
    record Wind(double east, double north) {
        static Wind fromForecast(double metersPerSecond, double fromDegrees) {
            double radians = Math.toRadians(fromDegrees);
            return new Wind(-metersPerSecond * Math.sin(radians), -metersPerSecond * Math.cos(radians));
        }

        double kmh() {
            return 3.6 * Math.hypot(east, north);
        }

        double towardDegrees() {
            return (Math.toDegrees(Math.atan2(east, north)) + 360) % 360;
        }

        double headwind(double headingRadians) {
            if (!Double.isFinite(headingRadians)) return 0;
            return -east * Math.sin(headingRadians) - north * Math.cos(headingRadians);
        }
    }

    record Sample(double meters, Wind wind) {}

    private final List<Sample> samples;

    RouteWind(List<Sample> samples) {
        this.samples = List.copyOf(samples);
    }

    Wind at(double meters) {
        Sample previous = samples.get(0);
        if (meters <= previous.meters()) return previous.wind();
        for (int i = 1; i < samples.size(); i++) {
            Sample next = samples.get(i);
            if (meters <= next.meters()) {
                double fraction = (meters - previous.meters()) / (next.meters() - previous.meters());
                Wind a = previous.wind();
                Wind b = next.wind();
                return new Wind(a.east() + fraction * (b.east() - a.east()), a.north() + fraction * (b.north() - a.north()));
            }
            previous = next;
        }
        return previous.wind();
    }
}
