package de.gpxride;

final class RidePhysics {
    static final double ROAD_CRR = 0.004;
    static final double DEFAULT_MASS = 85;
    static final int LOW_GEAR = 1;
    static final int HIGH_GEAR = 24;
    static final int DEFAULT_GEAR = 12;
    private static final double GRAVITY = 9.80665;
    private static final double AIR_DRAG = 0.5 * 1.225 * 0.34;
    private static final double WIND_STRENGTH = 0.65;
    private static final double MAX_WIND_GRADE = 3;

    private double speed;

    double advance(double dt, double power, double grade, double mass) {
        return advance(dt, power, grade, mass, 0);
    }

    double advance(double dt, double power, double grade, double mass, double headwind) {
        double slope = Math.atan(grade / 100);
        double pedal = Math.min(260, Math.max(0, power) * 0.97 / Math.max(1.7, speed));
        double rolling = GRAVITY * mass * (Math.sin(slope) + Math.cos(slope) * ROAD_CRR);
        double air = drag(speed) + windForce(speed, mass, headwind);
        if (power < 1 && speed < 0.35 && grade >= -0.5) {
            speed = 0;
        } else {
            speed = Math.max(0, Math.min(25, speed + dt * (pedal - rolling - air) / mass));
        }
        return speed;
    }

    static double windGrade(double speed, double mass, double headwind) {
        return 100 * windForce(speed, mass, headwind) / (mass * GRAVITY);
    }

    private static double windForce(double speed, double mass, double headwind) {
        double airSpeed = Math.max(0, speed + WIND_STRENGTH * headwind);
        double change = drag(airSpeed) - drag(speed);
        double limit = mass * GRAVITY * MAX_WIND_GRADE / 100;
        return Math.max(-limit, Math.min(limit, change));
    }

    private static double drag(double speed) {
        return AIR_DRAG * speed * speed;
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
