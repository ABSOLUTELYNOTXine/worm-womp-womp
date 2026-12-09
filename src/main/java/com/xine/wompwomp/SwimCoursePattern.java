package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class SwimCoursePattern {
    public static final int SHARP_TURN_COOLDOWN_TICKS = 700;

    private static final double SHARP_TURN_CHANCE = 0.075;
    private static final double ORDINARY_TURN_CHANCE = 0.34;
    private static final int CURVE_STEPS = 5;

    private SwimCoursePattern() {
    }

    public static CourseChoice chooseNextCourse(
            Vec3 currentHeading,
            long tick,
            long entitySeed,
            int routeSequence,
            int lastSharpTurnTick
    ) {
        double category = sample(entitySeed, routeSequence, 0x243F6A8885A308D3L);
        double sign = sample(entitySeed, routeSequence, 0x13198A2E03707344L) < 0.5 ? -1.0 : 1.0;
        boolean sharpTurn = tick - lastSharpTurnTick >= SHARP_TURN_COOLDOWN_TICKS
                && category < SHARP_TURN_CHANCE;

        double turnAngle;
        if (sharpTurn) {
            double magnitude = 24.0 + sample(entitySeed, routeSequence, 0xA4093822299F31D0L) * 18.0;
            turnAngle = Math.toRadians(magnitude) * sign;
        } else if (category < ORDINARY_TURN_CHANCE) {
            double magnitude = 7.0 + sample(entitySeed, routeSequence, 0x082EFA98EC4E6C89L) * 10.0;
            turnAngle = Math.toRadians(magnitude) * sign;
        } else {
            double phase = (entitySeed & 0xFFFFL) * 0.00011;
            double slowDrift = WormMotion.smoothNoise(tick * 0.0015 + phase) * Math.toRadians(2.4);
            double localVariation = (sample(entitySeed, routeSequence, 0x452821E638D01377L) - 0.5)
                    * Math.toRadians(1.0);
            turnAngle = slowDrift + localVariation;
        }

        Vec3 base = horizontal(currentHeading);
        double cosine = Math.cos(turnAngle);
        double sine = Math.sin(turnAngle);
        Vec3 heading = new Vec3(
                base.x * cosine - base.z * sine,
                0.0,
                base.x * sine + base.z * cosine
        ).normalize();

        return new CourseChoice(heading, turnAngle, sharpTurn);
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

    private static double sample(long entitySeed, int routeSequence, long salt) {
        long value = entitySeed
                ^ (0x9E3779B97F4A7C15L * (routeSequence + 1L))
                ^ salt;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return (value >>> 11) * 0x1.0p-53;
    }

    private static Vec3 horizontal(Vec3 direction) {
        Vec3 result = new Vec3(direction.x, 0.0, direction.z);
        if (result.lengthSqr() < 1.0E-8) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        return result.normalize();
    }

    public record CourseChoice(Vec3 heading, double turnAngle, boolean sharpTurn) {
    }
}