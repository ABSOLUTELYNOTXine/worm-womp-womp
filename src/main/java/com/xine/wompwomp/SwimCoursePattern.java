package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class SwimCoursePattern {
    private static final double MAX_WANDER_ANGLE = Math.toRadians(38.0);
    private static final double PRIMARY_NOISE_RATE = 0.0032;
    private static final double SECONDARY_NOISE_RATE = 0.0085;
    private static final int CURVE_STEPS = 5;

    private SwimCoursePattern() {
    }

    public static double wanderAngle(long tick, long entitySeed) {
        double phase = (entitySeed & 0xFFFFL) * 0.00011;
        double primary = WormMotion.smoothNoise(tick * PRIMARY_NOISE_RATE + phase);
        double secondary = WormMotion.smoothNoise(
                tick * SECONDARY_NOISE_RATE + phase * 1.37 + 17.3
        );
        double combined = primary * 0.82 + secondary * 0.18;
        return MAX_WANDER_ANGLE * Math.max(-1.0, Math.min(1.0, combined));
    }

    public static Vec3 desiredHeading(Vec3 baseHeading, long tick, long entitySeed) {
        Vec3 base = horizontal(baseHeading);
        double angle = wanderAngle(tick, entitySeed);
        double cosine = Math.cos(angle);
        double sine = Math.sin(angle);
        return new Vec3(
                base.x * cosine - base.z * sine,
                0.0,
                base.x * sine + base.z * cosine
        ).normalize();
    }

    public static List<Vec3> createCurve(
            Vec3 start,
            Vec3 startHeading,
            Vec3 endHeading,
            double distance
    ) {
        Vec3 firstDirection = horizontal(startHeading);
        Vec3 lastDirection = horizontal(endHeading);
        Vec3 bisector = firstDirection.add(lastDirection);
        if (bisector.lengthSqr() < 1.0E-8) {
            bisector = firstDirection;
        } else {
            bisector = bisector.normalize();
        }

        double length = Math.max(4.0, distance);
        Vec3 end = start.add(bisector.scale(length));
        double handleLength = length * 0.36;
        Vec3 controlOne = start.add(firstDirection.scale(handleLength));
        Vec3 controlTwo = end.subtract(lastDirection.scale(handleLength));

        List<Vec3> points = new ArrayList<>(CURVE_STEPS + 1);
        points.add(start);
        for (int step = 1; step <= CURVE_STEPS; step++) {
            double t = step / (double) CURVE_STEPS;
            double inverse = 1.0 - t;
            Vec3 point = start.scale(inverse * inverse * inverse)
                    .add(controlOne.scale(3.0 * inverse * inverse * t))
                    .add(controlTwo.scale(3.0 * inverse * t * t))
                    .add(end.scale(t * t * t));
            points.add(point);
        }
        return List.copyOf(points);
    }

    private static Vec3 horizontal(Vec3 direction) {
        Vec3 result = new Vec3(direction.x, 0.0, direction.z);
        if (result.lengthSqr() < 1.0E-8) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        return result.normalize();
    }
}
