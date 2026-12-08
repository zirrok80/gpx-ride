package de.gpxride;

final class RidePhysics {
    static final double ROAD_CRR = 0.004;
    static final double DEFAULT_MASS = 85;
    static final int LOW_GEAR = 1;
    static final int HIGH_GEAR = 24;
    static final int DEFAULT_GEAR = 12;

    private double speed;

    double advance(double dt, double power, double grade, double mass) {
        double slope = Math.atan(grade / 100);
        double pedal = Math.min(260, Math.max(0, power) * 0.97 / Math.max(1.7, speed));
        double rolling = 9.80665 * mass * (Math.sin(slope) + Math.cos(slope) * ROAD_CRR);
        double air = 0.5 * 1.225 * 0.34 * speed * speed;
        if (power < 1 && speed < 0.35 && grade >= -0.5) {
            speed = 0;
        } else {
            speed = Math.max(0, Math.min(25, speed + dt * (pedal - rolling - air) / mass));
        }
        return speed;
    }

    void reset() { speed = 0; }

    static double ratio(int gear) {
        double fraction = (gear - LOW_GEAR) / (double) (HIGH_GEAR - LOW_GEAR);
        return 0.75 * Math.pow(5.49 / 0.75, fraction);
    }

    static double ftmsGrade(double grade, int gear) {
        double factor = ratio(gear) / ratio(DEFAULT_GEAR);
        return Math.max(-10, Math.min(16, (grade + 0.4) * factor - 0.4 + (factor - 1) * 0.55));
    }
}
