package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class ChunkAwareCourse {
    public static final double MIN_TURN_DEGREES = 36.0;
    public static final double MAX_TURN_DEGREES = 52.0;
    public static final double MIN_RADIUS = 18.0;
    public static final double MAX_RADIUS = 26.0;

    private static final int CURVE_STEPS = 24;

    private ChunkAwareCourse() {
    }

    public static int chunkCoordinate(double coordinate) {
        return ((int) Math.floor(coordinate)) >> 4;
    }

    public static List<Plan> createPlans(
            Vec3 position, Vec3 currentHeading, int preferredDirection, long entitySeed, int routeSequence
    ) {
        return createPlans(position, currentHeading, preferredDirection, entitySeed, routeSequence, 0.0, 1.0);
    }

    public static List<Plan> createPlans(
            Vec3 position,
            Vec3 currentHeading,
            int preferredDirection,
            long entitySeed,
            int routeSequence,
            double turnBiasDegrees,
            double radiusScale
    ) {
        Vec3 forward = horizontal(currentHeading);
        int direction = preferredDirection < 0 ? -1 : 1;
        long chunkSalt = ((long) chunkCoordinate(position.x) << 32)
                ^ (chunkCoordinate(position.z) & 0xFFFFFFFFL);
        long regionalSeed = entitySeed ^ chunkSalt;

        double boundedTurnBias = Math.max(-7.0, Math.min(7.0, turnBiasDegrees));
        double primaryAngle = Math.max(29.0, Math.min(59.0,
                MIN_TURN_DEGREES
                        + sample(regionalSeed, routeSequence, 0x243F6A8885A308D3L)
                        * (MAX_TURN_DEGREES - MIN_TURN_DEGREES)
                        + boundedTurnBias
        ));
        double boundedRadiusScale = Math.max(0.88, Math.min(1.14, radiusScale));
        double baseRadius = Math.max(15.5, Math.min(30.0,
                (MIN_RADIUS
                        + sample(regionalSeed, routeSequence, 0x13198A2E03707344L)
                        * (MAX_RADIUS - MIN_RADIUS)) * boundedRadiusScale
        ));

        double[] arcCandidates = {
                primaryAngle,
                Math.min(63.0, primaryAngle + 4.0
                        + sample(regionalSeed, routeSequence, 0xA4093822299F31D0L) * 3.0),
                Math.max(26.0, primaryAngle - 8.0
                        - sample(regionalSeed, routeSequence, 0x082EFA98EC4E6C89L)),
                primaryAngle,
                Math.max(40.0, Math.min(63.0,
                        48.0 + sample(regionalSeed, routeSequence, 0x452821E638D01377L) * 7.0
                                + boundedTurnBias * 0.45))
        };
        int[] directions = {
                direction,
                direction,
                direction,
                -direction,
                -direction
        };
        double[] radiusOffsets = {
                0.0,
                1.0,
                -1.0,
                0.0,
                -1.5
        };

        double maximumRadius = Math.abs(boundedTurnBias) < 1.0E-8
                && Math.abs(boundedRadiusScale - 1.0) < 1.0E-8
                ? MAX_RADIUS
                : 30.0;
        List<Plan> plans = new ArrayList<>(arcCandidates.length);
        for (int i = 0; i < arcCandidates.length; i++) {
            double angle = arcCandidates[i];
            double radius = Math.max(MIN_RADIUS - 2.0,
                    Math.min(maximumRadius, baseRadius + radiusOffsets[i]));
            plans.add(createPlan(position, forward, directions[i], angle, radius));
        }
        return List.copyOf(plans);
    }

    public static List<Plan> createCrawlPlans(
            Vec3 position,
            Vec3 currentHeading,
            int preferredDirection,
            long entitySeed,
            int routeSequence,
            double turnBiasDegrees,
            double radiusScale
    ) {
        Vec3 forward = horizontal(currentHeading);
        int direction = preferredDirection < 0 ? -1 : 1;
        long chunkSalt = ((long) chunkCoordinate(position.x) << 32)
                ^ (chunkCoordinate(position.z) & 0xFFFFFFFFL);
        long regionalSeed = entitySeed ^ chunkSalt;
        double bias = Math.max(-7.0, Math.min(7.0, turnBiasDegrees));
        double primaryAngle = Math.max(18.2, Math.min(22.5,
                18.2
                        + sample(regionalSeed, routeSequence, 0xB7E151628AED2A6BL) * 4.3
                        + bias * 0.12
        ));
        double boundedRadiusScale = Math.max(0.88, Math.min(1.14, radiusScale));
        double baseRadius = Math.max(50.0, Math.min(56.0,
                (50.0 + sample(regionalSeed, routeSequence, 0xC6EF372FE94F82BEL) * 6.0)
                        * boundedRadiusScale
        ));
        double[] angles = {
                primaryAngle,
                Math.min(30.0, primaryAngle + 4.0),
                Math.min(30.0, primaryAngle + 8.0),
                primaryAngle,
                Math.min(30.0, primaryAngle + 4.0),
                Math.min(30.0, primaryAngle + 8.0)
        };
        int[] directions = {
                direction, direction, direction,
                -direction, -direction, -direction
        };
        double[] radiusOffsets = {0.0, -2.0, -4.0, 0.0, -2.0, -4.0};
        List<Plan> plans = new ArrayList<>(angles.length);
        for (int i = 0; i < angles.length; i++) {
            double radius = Math.max(46.0, Math.min(56.0, baseRadius + radiusOffsets[i]));
            plans.add(createPlan(position, forward, directions[i], angles[i], radius));
        }
        return List.copyOf(plans);
    }

    private static Plan createPlan(
            Vec3 position,
            Vec3 forward,
            int direction,
            double arcDegrees,
            double radius
    ) {
        double angle = Math.toRadians(arcDegrees);
        Vec3 side = new Vec3(-forward.z, 0.0, forward.x).scale(direction);
        Vec3 target = position
                .add(forward.scale(radius * Math.sin(angle)))
                .add(side.scale(radius * (1.0 - Math.cos(angle))));
        Vec3 endHeading = forward.scale(Math.cos(angle))
                .add(side.scale(Math.sin(angle)))
                .normalize();
        return new Plan(target, endHeading, direction, arcDegrees, radius);
    }

    public static List<Vec3> createCurve(
            Vec3 start,
            Vec3 startHeading,
            Plan plan
    ) {
        Vec3 firstDirection = horizontal(startHeading);
        Vec3 lastDirection = horizontal(plan.endHeading());
        Vec3 end = plan.targetPosition();
        double distance = start.distanceTo(end);
        if (distance < 0.25) {
            return List.of(start, end);
        }

        double circleHandle = (4.0 / 3.0)
                * plan.radius()
                * Math.tan(Math.toRadians(plan.arcDegrees()) / 4.0);
        double handleLength = Math.max(0.65, Math.min(distance * 0.49, circleHandle));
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

    public record Plan(
            Vec3 targetPosition,
            Vec3 endHeading,
            int direction,
            double arcDegrees,
            double radius
    ) {
    }

    public record Route(List<Vec3> points, int direction, double arcDegrees, double radius) {
        public Route {
            points = List.copyOf(points);
        }
    }
}
