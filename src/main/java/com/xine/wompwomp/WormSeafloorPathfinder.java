package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class WormSeafloorPathfinder {
    public static final double CRAWL_CLEARANCE_HEIGHT = 1.18;
    public static final double CRAWL_BODY_HALF_WIDTH = 1.44;
    public static final double CRAWL_BODY_HALF_HEIGHT = 1.12;
    public static final double CRAWL_OBSTACLE_LOOKAHEAD = 15.0;
    private static final double MAX_STEP_HEIGHT = 1.05;
    private static final double FLOOR_SEARCH_RANGE = 2.5;
    private static final int MAX_VISITED_STATES = 2200;
    private static final int MAX_HORIZONTAL_RANGE = 30;
    private static final double TURN_COST = 4.4;
    private static final int[][] NEIGHBORS = createNeighbors();

    private WormSeafloorPathfinder() {
    }

    public static FloorSample findFloorBelow(BobbitWormEntity entity, Vec3 position, double maximumDepth) {
        int x = (int) Math.floor(position.x);
        int z = (int) Math.floor(position.z);
        int startY = (int) Math.floor(position.y);
        int endY = (int) Math.floor(position.y - Math.max(1.0, maximumDepth));
        for (int y = startY; y >= endY; y--) {
            FloorSample sample = sampleAtBlock(entity, x, z, y);
            if (sample != null
                    && sample.surfaceY() <= position.y + 0.15
                    && isCrawlClear(entity, sample.anchor())) {
                return sample;
            }
        }
        return null;
    }

    public static FloorSample findFloorNearPosition(
            BobbitWormEntity entity,
            Vec3 position,
            double verticalRange
    ) {
        return findFloorNear(
                entity,
                (int) Math.floor(position.x),
                (int) Math.floor(position.z),
                position.y - CRAWL_CLEARANCE_HEIGHT,
                verticalRange
        );
    }

    public static double findSupportAnchorY(
            BobbitWormEntity entity,
            double x,
            double z,
            double referenceY,
            double verticalRange
    ) {
        FloorSample floor = findNearestSupportFloor(
                entity,
                (int) Math.floor(x),
                (int) Math.floor(z),
                referenceY - CRAWL_CLEARANCE_HEIGHT,
                verticalRange
        );
        return floor == null ? Double.NaN : floor.anchor().y;
    }

    public static boolean isCrawlNavigable(BobbitWormEntity entity, Vec3 position) {
        FloorSample floor = findFloorNearPosition(entity, position, 3.0);
        if (floor == null) {
            return false;
        }
        double baseline = entity.crawlReferenceSurfaceY(floor.surfaceY());
        return isWithinCrawlHeightBand(baseline, floor.surfaceY())
                && Math.abs(position.y - floor.anchor().y) <= 1.25
                && isCrawlClear(entity, new Vec3(position.x, floor.anchor().y, position.z));
    }

    public static boolean isRouteClearAhead(
            BobbitWormEntity entity,
            List<Vec3> route,
            double currentProgress
    ) {
        if (route == null || route.size() < 2) {
            return false;
        }
        double[] cumulative = new double[route.size()];
        for (int i = 1; i < route.size(); i++) {
            cumulative[i] = cumulative[i - 1] + route.get(i - 1).distanceTo(route.get(i));
        }
        double routeLength = cumulative[cumulative.length - 1];
        double startDistance = Math.max(0.0, Math.min(routeLength, currentProgress));
        double endDistance = Math.min(routeLength, startDistance + CRAWL_OBSTACLE_LOOKAHEAD);
        Vec3 start = pointAtDistance(route, cumulative, startDistance);
        FloorSample startFloor = findFloorNear(
                entity,
                (int) Math.floor(start.x),
                (int) Math.floor(start.z),
                start.y - CRAWL_CLEARANCE_HEIGHT,
                FLOOR_SEARCH_RANGE
        );
        if (startFloor == null) {
            return false;
        }

        double referenceSurface = entity.crawlReferenceSurfaceY(startFloor.surfaceY());
        if (!isWithinCrawlHeightBand(referenceSurface, startFloor.surfaceY())) {
            return false;
        }
        double previousSurface = startFloor.surfaceY();
        for (double distance = Math.min(endDistance, startDistance + 0.75);
             distance <= endDistance + 1.0E-8;
             distance += 0.75) {
            Vec3 point = pointAtDistance(route, cumulative, distance);
            FloorSample floor = findFloorNear(
                    entity,
                    (int) Math.floor(point.x),
                    (int) Math.floor(point.z),
                    previousSurface,
                    FLOOR_SEARCH_RANGE
            );
            if (floor == null
                    || !canTraverseSurfaceChangeFromBaseline(
                            referenceSurface, previousSurface, floor.surfaceY()
                    )
                    || !isCrawlClear(entity, new Vec3(point.x, floor.anchor().y, point.z))) {
                return false;
            }
            previousSurface = floor.surfaceY();
        }
        return true;
    }

    private static Vec3 pointAtDistance(List<Vec3> path, double[] cumulative, double distance) {
        for (int i = 0; i < path.size() - 1; i++) {
            double segmentEnd = cumulative[i + 1];
            if (distance <= segmentEnd || i == path.size() - 2) {
                double segmentLength = segmentEnd - cumulative[i];
                if (segmentLength < 1.0E-8) {
                    return path.get(i + 1);
                }
                double amount = Math.max(0.0, Math.min(1.0,
                        (distance - cumulative[i]) / segmentLength));
                return path.get(i).lerp(path.get(i + 1), amount);
            }
        }
        return path.get(path.size() - 1);
    }

    public static ChunkAwareCourse.Route findCoursePath(
            BobbitWormEntity entity,
            Vec3 preferredCourse,
            List<ChunkAwareCourse.Plan> plans
    ) {
        if (plans.isEmpty()) {
            return null;
        }
        Vec3 startPosition = entity.position();
        Vec3 forward = horizontal(preferredCourse);
        FloorSample startFloor = findFloorNearPosition(entity, startPosition, 12.0);
        if (startFloor == null) {
            return null;
        }

        for (ChunkAwareCourse.Plan plan : plans) {
            List<Vec3> curve = ChunkAwareCourse.createCurve(startPosition, forward, plan);
            List<Vec3> floorCurve = followNaturalCurve(entity, startPosition, curve, startFloor);
            if (floorCurve != null && floorCurve.size() > 2) {
                return new ChunkAwareCourse.Route(
                        floorCurve,
                        plan.direction(),
                        plan.arcDegrees(),
                        plan.radius()
                );
            }
        }

        for (ChunkAwareCourse.Plan fallbackPlan : plans) {
            int goalX = (int) Math.floor(fallbackPlan.targetPosition().x);
            int goalZ = (int) Math.floor(fallbackPlan.targetPosition().z);
            FloorSample goalFloor = findFloorNear(
                    entity,
                    goalX,
                    goalZ,
                    entity.crawlReferenceSurfaceY(startFloor.surfaceY()),
                    FLOOR_SEARCH_RANGE
            );
            if (goalFloor == null
                    || Math.max(Math.abs(goalX - startFloor.x()), Math.abs(goalZ - startFloor.z()))
                    > MAX_HORIZONTAL_RANGE) {
                continue;
            }

            List<FloorSample> cells = search(entity, startFloor, goalFloor);
            if (cells.size() <= 1) {
                continue;
            }
            List<Vec3> smoothed = smoothFloorRoute(entity, startPosition, cells);
            if (smoothed.size() <= 2) {
                continue;
            }
            return new ChunkAwareCourse.Route(
                    smoothed,
                    fallbackPlan.direction(),
                    fallbackPlan.arcDegrees(),
                    fallbackPlan.radius()
            );
        }
        return null;
    }

    private static List<Vec3> followNaturalCurve(
            BobbitWormEntity entity,
            Vec3 startPosition,
            List<Vec3> curve,
            FloorSample startFloor
    ) {
        if (curve.size() < 3) {
            return null;
        }
        double referenceSurface = entity.crawlReferenceSurfaceY(startFloor.surfaceY());
        if (!isWithinCrawlHeightBand(referenceSurface, startFloor.surfaceY())) {
            return null;
        }
        List<Vec3> result = new ArrayList<>(curve.size() + 1);
        result.add(startPosition);
        Vec3 startAnchor = startFloor.anchor();
        if (startPosition.distanceTo(startAnchor) > 0.15) {
            result.add(startAnchor);
        }

        double previousSurface = startFloor.surfaceY();
        for (int i = 1; i < curve.size(); i++) {
            Vec3 point = curve.get(i);
            FloorSample floor = findFloorNear(
                    entity,
                    (int) Math.floor(point.x),
                    (int) Math.floor(point.z),
                    previousSurface,
                    FLOOR_SEARCH_RANGE
            );
            if (floor == null || !canTraverseSurfaceChangeFromBaseline(
                    referenceSurface, previousSurface, floor.surfaceY()
            )) {
                return null;
            }
            Vec3 anchor = new Vec3(point.x, floor.anchor().y, point.z);
            if (!isCrawlClear(entity, anchor)) {
                return null;
            }
            result.add(anchor);
            previousSurface = floor.surfaceY();
        }
        return List.copyOf(result);
    }

    private static List<FloorSample> search(
            BobbitWormEntity entity,
            FloorSample start,
            FloorSample goal
    ) {
        PriorityQueue<SearchNode> open = new PriorityQueue<>(
                Comparator.comparingDouble(SearchNode::priority)
        );
        Map<SearchState, Double> costs = new HashMap<>();
        Map<SearchState, SearchState> parents = new HashMap<>();
        Map<Column, FloorSample> floorCache = new HashMap<>();
        Set<SearchState> closed = new HashSet<>();
        double referenceSurface = entity.crawlReferenceSurfaceY(start.surfaceY());
        if (!isWithinCrawlHeightBand(referenceSurface, start.surfaceY())) {
            return List.of();
        }
        SearchState startState = new SearchState(start.x(), start.z(), -1);
        costs.put(startState, 0.0);
        open.add(new SearchNode(startState, 0.0, horizontalHeuristic(start.x(), start.z(), goal.x(), goal.z())));
        int visited = 0;

        while (!open.isEmpty() && visited < MAX_VISITED_STATES) {
            SearchNode current = open.poll();
            SearchState state = current.state();
            double best = costs.getOrDefault(state, Double.POSITIVE_INFINITY);
            if (current.cost() > best + 1.0E-7 || !closed.add(state)) {
                continue;
            }
            if (state.x() == goal.x() && state.z() == goal.z()) {
                return reconstruct(parents, startState, state, start, floorCache, goal);
            }
            visited++;

            FloorSample currentFloor = state.x() == start.x() && state.z() == start.z()
                    ? start
                    : state.x() == goal.x() && state.z() == goal.z()
                            ? goal
                            : cachedFloor(entity, state.x(), state.z(), referenceSurface, floorCache);
            if (currentFloor == null) {
                continue;
            }

            for (int directionIndex = 0; directionIndex < NEIGHBORS.length; directionIndex++) {
                int[] offset = NEIGHBORS[directionIndex];
                int nextX = state.x() + offset[0];
                int nextZ = state.z() + offset[1];
                if (Math.max(Math.abs(nextX - start.x()), Math.abs(nextZ - start.z()))
                        > MAX_HORIZONTAL_RANGE) {
                    continue;
                }
                SearchState nextState = new SearchState(nextX, nextZ, directionIndex);
                if (closed.contains(nextState)) {
                    continue;
                }

                FloorSample nextFloor = cachedFloor(entity, nextX, nextZ, referenceSurface, floorCache);
                if (nextFloor == null
                        || !canTraverseSurfaceChangeFromBaseline(
                                referenceSurface, currentFloor.surfaceY(), nextFloor.surfaceY()
                        )) {
                    continue;
                }
                Vec3 nextAnchor = nextFloor.anchor();
                if (!isCrawlClear(entity, nextAnchor)) {
                    continue;
                }

                double stepDistance = Math.sqrt(offset[0] * offset[0] + offset[1] * offset[1]);
                double slopeCost = Math.abs(nextFloor.surfaceY() - currentFloor.surfaceY()) * 2.0;
                double turnCost = calculateTurnCost(state.incomingDirection(), directionIndex);
                double nextCost = current.cost() + stepDistance + slopeCost + turnCost;
                if (nextCost + 1.0E-7 >= costs.getOrDefault(nextState, Double.POSITIVE_INFINITY)) {
                    continue;
                }
                costs.put(nextState, nextCost);
                parents.put(nextState, state);
                double estimate = horizontalHeuristic(nextX, nextZ, goal.x(), goal.z());
                open.add(new SearchNode(nextState, nextCost, nextCost + estimate));
            }
        }
        return List.of();
    }

    private static List<FloorSample> reconstruct(
            Map<SearchState, SearchState> parents,
            SearchState start,
            SearchState goal,
            FloorSample startFloor,
            Map<Column, FloorSample> cache,
            FloorSample goalFloor
    ) {
        List<SearchState> states = new ArrayList<>();
        SearchState current = goal;
        states.add(current);
        while (!current.equals(start)) {
            current = parents.get(current);
            if (current == null) {
                return List.of();
            }
            states.add(current);
        }
        Collections.reverse(states);

        List<FloorSample> result = new ArrayList<>(states.size());
        for (SearchState state : states) {
            if (state.x() == start.x() && state.z() == start.z()) {
                result.add(startFloor);
            } else if (state.x() == goalFloor.x() && state.z() == goalFloor.z()) {
                result.add(goalFloor);
            } else {
                FloorSample floor = cache.get(new Column(state.x(), state.z()));
                if (floor == null) {
                    return List.of();
                }
                result.add(floor);
            }
        }
        return List.copyOf(result);
    }

    private static List<Vec3> smoothFloorRoute(
            BobbitWormEntity entity,
            Vec3 startPosition,
            List<FloorSample> cells
    ) {
        List<Vec3> result = new ArrayList<>();
        result.add(startPosition);
        Vec3 firstAnchor = cells.get(0).anchor();
        if (startPosition.distanceTo(firstAnchor) > 0.15) {
            result.add(firstAnchor);
        }

        int index = 0;
        while (index < cells.size() - 1) {
            int next = index + 1;
            for (int candidate = cells.size() - 1; candidate > index + 1; candidate--) {
                if (clearFloorCorridor(entity, cells.get(index), cells.get(candidate))) {
                    next = candidate;
                    break;
                }
            }
            result.add(cells.get(next).anchor());
            index = next;
        }
        return List.copyOf(result);
    }

    private static boolean clearFloorCorridor(
            BobbitWormEntity entity,
            FloorSample start,
            FloorSample end
    ) {
        Vec3 from = start.anchor();
        Vec3 to = end.anchor();
        double distance = from.distanceTo(to);
        int samples = Math.max(2, (int) Math.ceil(distance * 2.0));
        double referenceSurface = entity.crawlReferenceSurfaceY(start.surfaceY());
        double previousSurface = start.surfaceY();
        for (int i = 1; i <= samples; i++) {
            double amount = i / (double) samples;
            Vec3 point = from.lerp(to, amount);
            double expectedSurface = start.surfaceY()
                    + (end.surfaceY() - start.surfaceY()) * amount;
            FloorSample floor = findFloorNear(
                    entity,
                    (int) Math.floor(point.x),
                    (int) Math.floor(point.z),
                    expectedSurface,
                    1.25
            );
            if (floor == null || !canTraverseSurfaceChangeFromBaseline(
                    referenceSurface, previousSurface, floor.surfaceY()
            ) || !isCrawlClear(entity, new Vec3(point.x, floor.anchor().y, point.z))) {
                return false;
            }
            previousSurface = floor.surfaceY();
        }
        return true;
    }

    private static FloorSample cachedFloor(
            BobbitWormEntity entity,
            int x,
            int z,
            double referenceSurface,
            Map<Column, FloorSample> cache
    ) {
        Column column = new Column(x, z);
        if (cache.containsKey(column)) {
            return cache.get(column);
        }
        FloorSample sample = findFloorNear(entity, x, z, referenceSurface, FLOOR_SEARCH_RANGE);
        cache.put(column, sample);
        return sample;
    }

    private static FloorSample findNearestSupportFloor(
            BobbitWormEntity entity,
            int x,
            int z,
            double referenceSurface,
            double verticalRange
    ) {
        int highest = (int) Math.floor(referenceSurface + verticalRange);
        int lowest = (int) Math.floor(referenceSurface - verticalRange) - 1;
        FloorSample best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int y = highest; y >= lowest; y--) {
            FloorSample candidate = sampleAtBlock(entity, x, z, y);
            if (candidate == null || !hasSupportWaterClearance(entity, candidate)) {
                continue;
            }
            double distance = Math.abs(candidate.surfaceY() - referenceSurface);
            if (distance < bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean hasSupportWaterClearance(BobbitWormEntity entity, FloorSample floor) {
        double[] offsets = {0.55, 1.05, 1.55, 2.05};
        for (double offset : offsets) {
            BlockPos waterProbe = BlockPos.containing(
                    floor.x() + 0.5,
                    floor.surfaceY() + offset,
                    floor.z() + 0.5
            );
            if (!entity.level().getFluidState(waterProbe).is(FluidTags.WATER)) {
                return false;
            }
        }
        return true;
    }

    private static FloorSample findFloorNear(
            BobbitWormEntity entity,
            int x,
            int z,
            double referenceSurface,
            double verticalRange
    ) {
        int highest = (int) Math.floor(referenceSurface + verticalRange);
        int lowest = (int) Math.floor(referenceSurface - verticalRange) - 1;
        List<FloorSample> candidates = new ArrayList<>();
        for (int y = highest; y >= lowest; y--) {
            FloorSample candidate = sampleAtBlock(entity, x, z, y);
            if (candidate != null) {
                candidates.add(candidate);
            }
        }
        candidates.sort(Comparator.comparingDouble(
                candidate -> Math.abs(candidate.surfaceY() - referenceSurface)
        ));
        for (FloorSample candidate : candidates) {
            if (isCrawlClear(entity, candidate.anchor())) {
                return candidate;
            }
        }
        return null;
    }

    private static FloorSample sampleAtBlock(
            BobbitWormEntity entity,
            int x,
            int z,
            int y
    ) {
        BlockPos blockPos = new BlockPos(x, y, z);
        BlockState state = entity.level().getBlockState(blockPos);
        if (state.isAir() || !state.getFluidState().isEmpty()) {
            return null;
        }

        VoxelShape shape = state.getCollisionShape(entity.level(), blockPos);
        if (shape.isEmpty()) {
            return null;
        }

        double topSurface = Double.NEGATIVE_INFINITY;
        for (AABB box : shape.toAabbs()) {
            boolean supportsColumnCenter =
                    box.minX <= 0.5 && box.maxX >= 0.5
                            && box.minZ <= 0.5 && box.maxZ >= 0.5;
            if (supportsColumnCenter) {
                topSurface = Math.max(topSurface, box.maxY);
            }
        }
        if (topSurface < 0.1) {
            return null;
        }
        return new FloorSample(x, z, y + topSurface);
    }

    private static boolean isCrawlClear(BobbitWormEntity entity, Vec3 anchor) {
        double[] waterOffsets = {-0.68, 0.0, 0.65, 1.12};
        for (double offset : waterOffsets) {
            BlockPos waterProbe = BlockPos.containing(anchor.x, anchor.y + offset, anchor.z);
            if (!entity.level().getFluidState(waterProbe).is(FluidTags.WATER)) {
                return false;
            }
        }
        AABB clearance = new AABB(
                anchor.x - CRAWL_BODY_HALF_WIDTH,
                anchor.y - CRAWL_BODY_HALF_HEIGHT,
                anchor.z - CRAWL_BODY_HALF_WIDTH,
                anchor.x + CRAWL_BODY_HALF_WIDTH,
                anchor.y + CRAWL_BODY_HALF_HEIGHT,
                anchor.z + CRAWL_BODY_HALF_WIDTH
        );
        return entity.level().noCollision(entity, clearance);
    }

    public static boolean canTraverseSurfaceChange(double firstSurfaceY, double secondSurfaceY) {
        return Double.isFinite(firstSurfaceY)
                && Double.isFinite(secondSurfaceY)
                && Math.abs(secondSurfaceY - firstSurfaceY) <= MAX_STEP_HEIGHT + 1.0E-8;
    }

    public static boolean isWithinCrawlHeightBand(double referenceSurfaceY, double surfaceY) {
        return Double.isFinite(referenceSurfaceY)
                && Double.isFinite(surfaceY)
                && Math.abs(surfaceY - referenceSurfaceY) <= MAX_STEP_HEIGHT + 1.0E-8;
    }

    public static boolean canTraverseSurfaceChangeFromBaseline(
            double referenceSurfaceY,
            double previousSurfaceY,
            double nextSurfaceY
    ) {
        return isWithinCrawlHeightBand(referenceSurfaceY, previousSurfaceY)
                && isWithinCrawlHeightBand(referenceSurfaceY, nextSurfaceY)
                && canTraverseSurfaceChange(previousSurfaceY, nextSurfaceY);
    }

    private static double calculateTurnCost(int previousDirection, int nextDirection) {
        if (previousDirection < 0) {
            return 0.0;
        }
        int[] previous = NEIGHBORS[previousDirection];
        int[] next = NEIGHBORS[nextDirection];
        double previousLength = Math.sqrt(previous[0] * previous[0] + previous[1] * previous[1]);
        double nextLength = Math.sqrt(next[0] * next[0] + next[1] * next[1]);
        double alignment = (previous[0] * next[0] + previous[1] * next[1])
                / (previousLength * nextLength);
        return TURN_COST * (1.0 - Math.max(-1.0, Math.min(1.0, alignment)));
    }

    private static double horizontalHeuristic(int x, int z, int goalX, int goalZ) {
        return Math.sqrt((x - goalX) * (double) (x - goalX) + (z - goalZ) * (double) (z - goalZ));
    }

    private static Vec3 horizontal(Vec3 direction) {
        Vec3 result = new Vec3(direction.x, 0.0, direction.z);
        if (result.lengthSqr() < 1.0E-8) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        return result.normalize();
    }

    private static int[][] createNeighbors() {
        List<int[]> directions = new ArrayList<>(8);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    directions.add(new int[]{x, z});
                }
            }
        }
        return directions.toArray(int[][]::new);
    }

    private record Column(int x, int z) {
    }

    private record SearchState(int x, int z, int incomingDirection) {
    }

    private record SearchNode(SearchState state, double cost, double priority) {
    }

    public record FloorSample(int x, int z, double surfaceY) {
        public Vec3 anchor() {
            return new Vec3(x + 0.5, surfaceY + CRAWL_CLEARANCE_HEIGHT, z + 0.5);
        }
    }
}
