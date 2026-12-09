package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class ChunkPatrol {
    public static final double EDGE_CLEARANCE = 1.5;
    public static final double ORBIT_RADIUS_MIN = 4.8;
    public static final double ORBIT_RADIUS_MAX = 5.15;

    private static final int CURVE_STEPS = 10;

    private ChunkPatrol() {
    }

    public static Bounds boundsAt(Vec3 position) {
        return new Bounds(chunkCoordinate(position.x), chunkCoordinate(position.z));
    }

    public static int chunkCoordinate(double coordinate) {
        return ((int) Math.floor(coordinate)) >> 4;
    }

    public static List<Plan> createPlans(
            Vec3 position,
            Vec3 currentHeading,
            Bounds bounds,
            int preferredDirection,
            long entitySeed,
            int routeSequence
    ) {
        int direction = preferredDirection < 0 ? -1 : 1;
        Vec3 heading = horizontal(currentHeading);
        double offsetX = position.x - bounds.centerX();
        double offsetZ = position.z - bounds.centerZ();
        double radialLength = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
        double currentAngle = radialLength > 0.75
                ? Math.atan2(offsetZ, offsetX)
                : Math.atan2(-direction * heading.x, direction * heading.z);

        double arcDegrees = 48.0 + sample(entitySeed, routeSequence, 0x243F6A8885A308D3L) * 24.0;
        double radius = ORBIT_RADIUS_MIN
                + sample(entitySeed, routeSequence, 0x13198A2E03707344L)
                * (ORBIT_RADIUS_MAX - ORBIT_RADIUS_MIN);

        double[] arcCandidates = {
                arcDegrees,
                Math.min(92.0, arcDegrees + 18.0),
                Math.max(34.0, arcDegrees - 15.0),
                112.0,
                48.0,
                78.0
        };
        int[] directions = {
                direction,
                direction,
                direction,
                direction,
                -direction,
                -direction
        };
        double[] radiusOffsets = {
                0.0,
                -0.18,
                0.12,
                -0.28,
                0.0,
                0.15
        };

        List<Plan> plans = new ArrayList<>(arcCandidates.length);
        for (int i = 0; i < arcCandidates.length; i++) {
            int planDirection = directions[i];
            double planRadius = clampRadius(radius + radiusOffsets[i]);
            double targetAngle = currentAngle + Math.toRadians(arcCandidates[i]) * planDirection;
            double cosine = Math.cos(targetAngle);
            double sine = Math.sin(targetAngle);
            Vec3 target = new Vec3(
                    bounds.centerX() + cosine * planRadius,
                    position.y,
                    bounds.centerZ() + sine * planRadius
            );
            Vec3 tangent = new Vec3(
                    -sine * planDirection,
                    0.0,
                    cosine * planDirection
            ).normalize();
            plans.add(new Plan(target, tangent, planDirection, arcCandidates[i], planRadius));
        }
        return List.copyOf(plans);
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
        double handleLength = Math.max(0.65, Math.min(distance * 0.42, circleHandle));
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

    private static double clampRadius(double radius) {
        return Math.max(ORBIT_RADIUS_MIN, Math.min(ORBIT_RADIUS_MAX, radius));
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

    public record Bounds(int chunkX, int chunkZ) {
        public double minX() {
            return chunkX * 16.0;
        }

        public double maxX() {
            return minX() + 16.0;
        }

        public double minZ() {
            return chunkZ * 16.0;
        }

        public double maxZ() {
            return minZ() + 16.0;
        }

        public double centerX() {
            return minX() + 8.0;
        }

        public double centerZ() {
            return minZ() + 8.0;
        }

        public boolean containsChunk(Vec3 position) {
            return position.x >= minX()
                    && position.x < maxX()
                    && position.z >= minZ()
                    && position.z < maxZ();
        }

        public boolean containsPatrolPoint(Vec3 position) {
            return position.x >= minX() + EDGE_CLEARANCE
                    && position.x <= maxX() - EDGE_CLEARANCE
                    && position.z >= minZ() + EDGE_CLEARANCE
                    && position.z <= maxZ() - EDGE_CLEARANCE;
        }

        public boolean containsPatrolCell(net.minecraft.core.BlockPos position) {
            return containsPatrolPoint(new Vec3(
                    position.getX() + 0.5,
                    position.getY() + 0.5,
                    position.getZ() + 0.5
            ));
        }

        public boolean containsWholeChunk(Vec3 position) {
            return chunkCoordinate(position.x) == chunkX
                    && chunkCoordinate(position.z) == chunkZ;
        }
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