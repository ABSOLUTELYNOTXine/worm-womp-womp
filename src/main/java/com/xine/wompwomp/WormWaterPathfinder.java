package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class WormWaterPathfinder {
    private static final int GOAL_ATTEMPTS = 10;
    private static final int MAX_VISITED_NODES = 1200;
    private static final int MAX_HORIZONTAL_RANGE = 20;
    private static final int MAX_VERTICAL_RANGE = 16;
    private static final double CLEARANCE_HALF_WIDTH = 1.42;
    private static final double CLEARANCE_HALF_HEIGHT = 1.42;
    private static final int[][] NEIGHBORS = createNeighbors();

    private WormWaterPathfinder() {
    }

    public static List<Vec3> findPath(BobbitWormEntity entity, RandomSource random, boolean seekingDepth) {
        BlockPos start = BlockPos.containing(entity.position()).immutable();
        for (int attempt = 0; attempt < GOAL_ATTEMPTS; attempt++) {
            Vec3 look = entity.getLookAngle();
            Vec3 forward = new Vec3(look.x, 0.0, look.z);
            if (forward.lengthSqr() < 1.0E-6) {
                double yaw = Math.toRadians(entity.getYRot());
                forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
            }
            forward = forward.normalize();
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
            double turnAngle = (random.nextDouble() * 2.0 - 1.0) * Math.toRadians(58.0);
            Vec3 horizontal = forward.scale(Math.cos(turnAngle))
                    .add(right.scale(Math.sin(turnAngle)));
            double vertical = seekingDepth
                    ? -(0.12 + random.nextDouble() * 0.08)
                    : (random.nextDouble() * 2.0 - 1.0) * 0.08;
            Vec3 direction = new Vec3(horizontal.x, vertical, horizontal.z);
            double distance = 10.0 + random.nextDouble() * 8.0;
            Vec3 destination = entity.position().add(direction.normalize().scale(distance));
            BlockPos goal = BlockPos.containing(destination).immutable();
            if (goal.equals(start)
                    || (seekingDepth && goal.getY() > start.getY() - 2)
                    || !isNavigable(entity, goal)) {
                continue;
            }

            List<BlockPos> route = search(entity, start, goal);
            if (route.size() > 1) {
                return smoothRoute(entity, route);
            }
        }
        return List.of();
    }

    public static boolean isNavigable(BobbitWormEntity entity, Vec3 position) {
        BlockPos blockPos = BlockPos.containing(position);
        return isWater(entity, blockPos) && hasClearance(entity, position);
    }

    private static boolean isNavigable(BobbitWormEntity entity, BlockPos position) {
        return isWater(entity, position) && hasClearance(entity, center(position));
    }

    private static boolean isWater(BobbitWormEntity entity, BlockPos position) {
        return entity.level().getFluidState(position).is(FluidTags.WATER);
    }

    private static boolean hasClearance(BobbitWormEntity entity, Vec3 center) {
        AABB bounds = new AABB(
                center.x - CLEARANCE_HALF_WIDTH,
                center.y - CLEARANCE_HALF_HEIGHT,
                center.z - CLEARANCE_HALF_WIDTH,
                center.x + CLEARANCE_HALF_WIDTH,
                center.y + CLEARANCE_HALF_HEIGHT,
                center.z + CLEARANCE_HALF_WIDTH
        );
        return entity.level().noCollision(entity, bounds);
    }

    private static List<BlockPos> search(BobbitWormEntity entity, BlockPos start, BlockPos goal) {
        PriorityQueue<SearchNode> open = new PriorityQueue<>(
                Comparator.comparingDouble(SearchNode::priority)
        );
        Map<BlockPos, Double> costs = new HashMap<>();
        Map<BlockPos, BlockPos> parents = new HashMap<>();
        Set<BlockPos> closed = new HashSet<>();

        costs.put(start, 0.0);
        open.add(new SearchNode(start, 0.0, heuristic(start, goal)));
        int visited = 0;

        while (!open.isEmpty() && visited < MAX_VISITED_NODES) {
            SearchNode current = open.poll();
            double bestKnown = costs.getOrDefault(current.position(), Double.POSITIVE_INFINITY);
            if (current.cost() > bestKnown + 1.0E-7 || !closed.add(current.position())) {
                continue;
            }
            if (current.position().equals(goal)) {
                return reconstruct(parents, start, goal);
            }
            visited++;

            for (int[] offset : NEIGHBORS) {
                BlockPos next = current.position().offset(offset[0], offset[1], offset[2]).immutable();
                int dx = Math.abs(next.getX() - start.getX());
                int dy = Math.abs(next.getY() - start.getY());
                int dz = Math.abs(next.getZ() - start.getZ());
                if (Math.max(dx, dz) > MAX_HORIZONTAL_RANGE || dy > MAX_VERTICAL_RANGE
                        || closed.contains(next) || !isNavigable(entity, next)
                        || !clearStep(entity, current.position(), next)) {
                    continue;
                }

                double distance = Math.sqrt(
                        offset[0] * offset[0] + offset[1] * offset[1] + offset[2] * offset[2]
                );
                double stepCost = distance + Math.abs(offset[1]) * 0.16;
                double nextCost = current.cost() + stepCost;
                if (nextCost + 1.0E-7 >= costs.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                    continue;
                }

                costs.put(next, nextCost);
                parents.put(next, current.position());
                open.add(new SearchNode(next, nextCost, nextCost + heuristic(next, goal)));
            }
        }
        return List.of();
    }

    private static boolean clearStep(BobbitWormEntity entity, BlockPos from, BlockPos to) {
        Vec3 start = center(from);
        Vec3 end = center(to);
        for (int sample = 1; sample < 3; sample++) {
            Vec3 point = start.lerp(end, sample / 3.0);
            if (!isNavigable(entity, point)) {
                return false;
            }
        }
        return true;
    }

    private static List<BlockPos> reconstruct(
            Map<BlockPos, BlockPos> parents,
            BlockPos start,
            BlockPos goal
    ) {
        List<BlockPos> route = new ArrayList<>();
        BlockPos current = goal;
        route.add(current);
        while (!current.equals(start)) {
            current = parents.get(current);
            if (current == null) {
                return List.of();
            }
            route.add(current);
        }
        java.util.Collections.reverse(route);
        return List.copyOf(route);
    }

    private static List<Vec3> smoothRoute(BobbitWormEntity entity, List<BlockPos> route) {
        List<Vec3> result = new ArrayList<>();
        int index = 0;
        while (index < route.size() - 1) {
            int next = index + 1;
            for (int candidate = route.size() - 1; candidate > index + 1; candidate--) {
                if (clearCorridor(entity, center(route.get(index)), center(route.get(candidate)))) {
                    next = candidate;
                    break;
                }
            }
            result.add(center(route.get(next)));
            index = next;
        }
        return List.copyOf(result);
    }

    private static boolean clearCorridor(BobbitWormEntity entity, Vec3 start, Vec3 end) {
        double distance = start.distanceTo(end);
        int samples = Math.max(2, (int) Math.ceil(distance * 2.0));
        for (int i = 1; i <= samples; i++) {
            if (!isNavigable(entity, start.lerp(end, i / (double) samples))) {
                return false;
            }
        }
        return true;
    }

    private static double heuristic(BlockPos first, BlockPos second) {
        double x = first.getX() - second.getX();
        double y = first.getY() - second.getY();
        double z = first.getZ() - second.getZ();
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static Vec3 center(BlockPos position) {
        return new Vec3(
                position.getX() + 0.5,
                position.getY() + 0.5,
                position.getZ() + 0.5
        );
    }

    private static int[][] createNeighbors() {
        List<int[]> offsets = new ArrayList<>(26);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x != 0 || y != 0 || z != 0) {
                        offsets.add(new int[]{x, y, z});
                    }
                }
            }
        }
        return offsets.toArray(int[][]::new);
    }

    private record SearchNode(BlockPos position, double cost, double priority) {
    }
}
