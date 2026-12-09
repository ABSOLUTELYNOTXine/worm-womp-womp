package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class WormWaterPathfinder {
    private static final int MAX_VISITED_STATES = 3600;
    private static final int MAX_HORIZONTAL_RANGE = 22;
    private static final int MAX_VERTICAL_RANGE = 4;
    private static final double CLEARANCE_HALF_WIDTH = 1.42;
    private static final double CLEARANCE_HALF_HEIGHT = 1.42;
    private static final double VERTICAL_STEP_COST = 2.5;
    private static final double TURN_COST = 1.4;
    private static final int[][] NEIGHBORS = createNeighbors();

    private WormWaterPathfinder() {
    }

    public static ChunkPatrol.Route findPatrolPath(
            BobbitWormEntity entity,
            ChunkPatrol.Bounds bounds,
            Vec3 preferredCourse,
            List<ChunkPatrol.Plan> plans
    ) {
        Vec3 startPosition = entity.position();
        BlockPos start = BlockPos.containing(startPosition).immutable();
        Vec3 forward = horizontalDirection(preferredCourse, entity);

        for (ChunkPatrol.Plan plan : plans) {
            BlockPos goal = BlockPos.containing(plan.targetPosition()).immutable();
            if (goal.equals(start)
                    || !bounds.containsPatrolPoint(plan.targetPosition())
                    || !bounds.containsPatrolCell(goal)) {
                continue;
            }

            List<Vec3> naturalCurve = ChunkPatrol.createCurve(startPosition, forward, plan);
            if (isCurveNavigable(entity, naturalCurve, bounds)) {
                return new ChunkPatrol.Route(
                        naturalCurve,
                        plan.direction(),
                        plan.arcDegrees(),
                        plan.radius()
                );
            }

            if (!isNavigable(entity, goal)) {
                continue;
            }

            List<BlockPos> route = search(entity, start, goal, bounds);
            if (route.size() > 1) {
                List<Vec3> smoothed = smoothRoute(entity, route, bounds);
                if (smoothed.size() > 1) {
                    return new ChunkPatrol.Route(
                            smoothed,
                            plan.direction(),
                            plan.arcDegrees(),
                            plan.radius()
                    );
                }
            }
        }
        return null;
    }

    private static boolean isCurveNavigable(
            BobbitWormEntity entity,
            List<Vec3> curve,
            ChunkPatrol.Bounds bounds
    ) {
        if (curve.size() < 2 || !bounds.containsWholeChunk(curve.get(0))) {
            return false;
        }
        for (int i = 1; i < curve.size(); i++) {
            Vec3 start = curve.get(i - 1);
            Vec3 end = curve.get(i);
            if (!bounds.containsChunk(end)
                    || (i > 1 && !bounds.containsPatrolPoint(end))
                    || !isNavigableWithinChunk(entity, end, bounds)
                    || !clearCorridor(entity, start, end, bounds)) {
                return false;
            }
        }
        return true;
    }

    private static Vec3 horizontalDirection(Vec3 preferredCourse, BobbitWormEntity entity) {
        Vec3 forward = preferredCourse == null ? Vec3.ZERO : new Vec3(
                preferredCourse.x,
                0.0,
                preferredCourse.z
        );
        if (forward.lengthSqr() < 1.0E-6) {
            Vec3 look = entity.getLookAngle();
            forward = new Vec3(look.x, 0.0, look.z);
        }
        if (forward.lengthSqr() < 1.0E-6) {
            double yaw = Math.toRadians(entity.getYRot());
            forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        return forward.normalize();
    }

    public static boolean isNavigableWithinChunk(
            BobbitWormEntity entity,
            Vec3 position,
            ChunkPatrol.Bounds bounds
    ) {
        if (!bounds.containsChunk(position)) {
            return false;
        }
        BlockPos blockPos = BlockPos.containing(position);
        if (!isWater(entity, blockPos)) {
            return false;
        }
        return !bounds.containsPatrolPoint(position) || hasClearance(entity, position);
    }

    public static boolean isNavigable(BobbitWormEntity entity, Vec3 position) {
        BlockPos blockPos = BlockPos.containing(position);
        return isWater(entity, blockPos) && hasClearance(entity, position);
    }

    private static boolean isNavigable(BobbitWormEntity entity, BlockPos position) {
        return isWater(entity, position) && hasClearance(entity, center(position));
    }

    private static boolean isNavigableCached(
            BobbitWormEntity entity,
            BlockPos position,
            Map<BlockPos, Boolean> cache
    ) {
        Boolean known = cache.get(position);
        if (known != null) {
            return known;
        }
        boolean navigable = isNavigable(entity, position);
        cache.put(position.immutable(), navigable);
        return navigable;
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

    private static List<BlockPos> search(
            BobbitWormEntity entity,
            BlockPos start,
            BlockPos goal,
            ChunkPatrol.Bounds bounds
    ) {
        PriorityQueue<SearchNode> open = new PriorityQueue<>(
                Comparator.comparingDouble(SearchNode::priority)
        );
        Map<SearchState, Double> costs = new HashMap<>();
        Map<SearchState, SearchState> parents = new HashMap<>();
        Set<SearchState> closed = new HashSet<>();
        Map<BlockPos, Boolean> navigabilityCache = new HashMap<>();
        SearchState startState = new SearchState(start, -1);

        costs.put(startState, 0.0);
        open.add(new SearchNode(startState, 0.0, heuristic(start, goal)));
        int visited = 0;

        while (!open.isEmpty() && visited < MAX_VISITED_STATES) {
            SearchNode current = open.poll();
            SearchState currentState = current.state();
            double bestKnown = costs.getOrDefault(currentState, Double.POSITIVE_INFINITY);
            if (current.cost() > bestKnown + 1.0E-7 || !closed.add(currentState)) {
                continue;
            }
            if (currentState.position().equals(goal)) {
                return reconstruct(parents, startState, currentState);
            }
            visited++;

            for (int directionIndex = 0; directionIndex < NEIGHBORS.length; directionIndex++) {
                int[] offset = NEIGHBORS[directionIndex];
                BlockPos next = currentState.position()
                        .offset(offset[0], offset[1], offset[2])
                        .immutable();
                int dx = Math.abs(next.getX() - start.getX());
                int dy = Math.abs(next.getY() - start.getY());
                int dz = Math.abs(next.getZ() - start.getZ());
                if (Math.max(dx, dz) > MAX_HORIZONTAL_RANGE
                        || dy > MAX_VERTICAL_RANGE
                        || !bounds.containsPatrolCell(next)
                        || closed.contains(new SearchState(next, directionIndex))
                        || !isNavigableCached(entity, next, navigabilityCache)
                        || !clearStep(entity, currentState.position(), next, bounds)) {
                    continue;
                }

                double stepCost = calculateStepCost(currentState.incomingDirection(), directionIndex);
                double nextCost = current.cost() + stepCost;
                SearchState nextState = new SearchState(next, directionIndex);
                if (nextCost + 1.0E-7 >= costs.getOrDefault(nextState, Double.POSITIVE_INFINITY)) {
                    continue;
                }

                costs.put(nextState, nextCost);
                parents.put(nextState, currentState);
                open.add(new SearchNode(nextState, nextCost, nextCost + heuristic(next, goal)));
            }
        }
        return List.of();
    }

    static double calculateStepCost(int previousDirection, int nextDirection) {
        int[] previous = previousDirection < 0 ? null : NEIGHBORS[previousDirection];
        return calculateStepCost(previous, NEIGHBORS[nextDirection]);
    }

    static double calculateStepCost(int[] previous, int[] offset) {
        double distance = Math.sqrt(
                offset[0] * offset[0] + offset[1] * offset[1] + offset[2] * offset[2]
        );
        double verticalCost = Math.abs(offset[1]) * VERTICAL_STEP_COST;
        double turnCost = 0.0;

        if (previous != null) {
            double previousLength = Math.sqrt(
                    previous[0] * previous[0]
                            + previous[1] * previous[1]
                            + previous[2] * previous[2]
            );
            double alignment = (
                    previous[0] * offset[0]
                            + previous[1] * offset[1]
                            + previous[2] * offset[2]
            ) / (previousLength * distance);
            turnCost = TURN_COST * (1.0 - Math.max(-1.0, Math.min(1.0, alignment)));
        }

        return distance + verticalCost + turnCost;
    }

    private static boolean clearStep(
            BobbitWormEntity entity,
            BlockPos from,
            BlockPos to,
            ChunkPatrol.Bounds bounds
    ) {
        Vec3 start = center(from);
        Vec3 end = center(to);
        for (int sample = 1; sample < 3; sample++) {
            Vec3 point = start.lerp(end, sample / 3.0);
            if (!isNavigableWithinChunk(entity, point, bounds)) {
                return false;
            }
        }
        return true;
    }

    private static List<BlockPos> reconstruct(
            Map<SearchState, SearchState> parents,
            SearchState start,
            SearchState goal
    ) {
        List<BlockPos> route = new ArrayList<>();
        SearchState current = goal;
        route.add(current.position());
        while (!current.equals(start)) {
            current = parents.get(current);
            if (current == null) {
                return List.of();
            }
            route.add(current.position());
        }
        Collections.reverse(route);
        return List.copyOf(route);
    }

    private static List<Vec3> smoothRoute(
            BobbitWormEntity entity,
            List<BlockPos> route,
            ChunkPatrol.Bounds bounds
    ) {
        List<Vec3> result = new ArrayList<>();
        result.add(entity.position());
        int index = 0;
        while (index < route.size() - 1) {
            int next = index + 1;
            Vec3 corridorStart = index == 0 ? entity.position() : center(route.get(index));
            for (int candidate = route.size() - 1; candidate > index + 1; candidate--) {
                if (clearCorridor(entity, corridorStart, center(route.get(candidate)), bounds)) {
                    next = candidate;
                    break;
                }
            }
            result.add(center(route.get(next)));
            index = next;
        }
        return List.copyOf(result);
    }

    private static boolean clearCorridor(
            BobbitWormEntity entity,
            Vec3 start,
            Vec3 end,
            ChunkPatrol.Bounds bounds
    ) {
        double distance = start.distanceTo(end);
        int samples = Math.max(2, (int) Math.ceil(distance * 2.0));
        for (int i = 1; i <= samples; i++) {
            Vec3 point = start.lerp(end, i / (double) samples);
            if (!bounds.containsChunk(point)
                    || (i > 1 && !bounds.containsPatrolPoint(point))
                    || !isNavigableWithinChunk(entity, point, bounds)) {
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
        List<int[]> offsets = new ArrayList<>(10);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    offsets.add(new int[]{x, 0, z});
                }
            }
        }
        offsets.add(new int[]{0, -1, 0});
        offsets.add(new int[]{0, 1, 0});
        return offsets.toArray(int[][]::new);
    }

    private record SearchState(BlockPos position, int incomingDirection) {
    }

    private record SearchNode(SearchState state, double cost, double priority) {
    }
}
