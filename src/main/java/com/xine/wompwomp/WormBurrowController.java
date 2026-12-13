package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class WormBurrowController {
    public static final int SHAFT_WIDTH = 3;
    public static final int SHAFT_RADIUS = 1;
    public static final int SHAFT_DEPTH = 24;
    public static final int BLOCKS_PER_LAYER = SHAFT_WIDTH * SHAFT_WIDTH;
    public static final int DIG_BLOCKS_PER_TICK = 3;
    private static final double PENETRATION_EPSILON = 0.002;
    private static final double PENETRATION_PROGRESS_EPSILON = 1.0E-4;
    private static final int[][] DIG_ORDER = {
            {0, 0},
            {0, -1},
            {1, 0},
            {0, 1},
            {-1, 0},
            {1, -1},
            {1, 1},
            {-1, 1},
            {-1, -1}
    };

    private static final Direction[] WALL_DIRECTIONS = {
            Direction.NORTH,
            Direction.SOUTH,
            Direction.WEST,
            Direction.EAST
    };

    private WormBurrowController() {
    }

    public static BlockPos findSite(BobbitWormEntity entity, Vec3 nearPosition) {
        if (entity == null || nearPosition == null || !(entity.level() instanceof ServerLevel level)) return null;
        List<int[]> offsets = new ArrayList<>();
        for (int radius = 0; radius <= 2; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) == radius) offsets.add(new int[]{x, z});
                }
            }
        }
        offsets.sort(Comparator.comparingDouble(offset ->
                (double) offset[0] * offset[0] + (double) offset[1] * offset[1]));
        BlockPos best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (int[] offset : offsets) {
            Vec3 probe = new Vec3(nearPosition.x + offset[0], nearPosition.y, nearPosition.z + offset[1]);
            WormSeafloorPathfinder.FloorSample floor =
                    WormSeafloorPathfinder.findFloorNearPosition(entity, probe, 3.0);
            if (floor == null) continue;
            BlockPos candidate = new BlockPos(
                    net.minecraft.util.Mth.floor(floor.anchor().x),
                    net.minecraft.util.Mth.floor(floor.surfaceY() - 1.0E-3),
                    net.minecraft.util.Mth.floor(floor.anchor().z));
            if (!canDigColumn(level, candidate)) continue;
            double dx = candidate.getX() + 0.5 - nearPosition.x;
            double dz = candidate.getZ() + 0.5 - nearPosition.z;
            double dy = candidate.getY() - nearPosition.y;
            double score = dx * dx + dz * dz + dy * dy * 1.5;
            if (score < bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    public static boolean canDigColumn(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null
                || topBlock.getY() - (SHAFT_DEPTH - 1) < level.getMinBuildHeight()
                || topBlock.getY() + requiredWaterHeight(3) >= level.getMaxBuildHeight()
                || !hasWaterClearance(level, topBlock, 3)
                || !hasWallIntegrity(level, topBlock)) return false;
        for (int depth = 0; depth < SHAFT_DEPTH; depth++) {
            BlockPos layer = topBlock.below(depth);
            for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
                for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                    BlockPos position = layer.offset(x, 0, z);
                    if (!level.hasChunkAt(position)) return false;
                    BlockState state = level.getBlockState(position);
                    if (level.getBlockEntity(position) != null
                            || (!isPassable(level, position, state) && !isDiggable(state))) return false;
                }
            }
        }
        return true;
    }

    public static boolean digNextBlock(
            ServerLevel level,
            BlockPos topBlock,
            int depth,
            int cursor
    ) {
        if (level == null || topBlock == null
                || depth < 0 || depth >= SHAFT_DEPTH
                || cursor < 0 || cursor >= BLOCKS_PER_LAYER) {
            return false;
        }

        int[] offset = DIG_ORDER[cursor];
        BlockPos position = topBlock.below(depth).offset(offset[0], 0, offset[1]);
        if (!level.hasChunkAt(position)) return false;
        BlockState state = level.getBlockState(position);
        if (state.isAir()) return level.setBlock(position, Blocks.WATER.defaultBlockState(), 3);
        if (state.getFluidState().is(FluidTags.WATER)) {
            return state.getCollisionShape(level, position).isEmpty();
        }
        if (state.canBeReplaced() && state.getCollisionShape(level, position).isEmpty()
                && state.getFluidState().isEmpty()) {
            return level.setBlock(position, Blocks.WATER.defaultBlockState(), 3);
        }
        if (!isDiggable(state) || level.getBlockEntity(position) != null) return false;
        return level.setBlock(position, Blocks.WATER.defaultBlockState(), 3);
    }

    public static boolean isSand(BlockState state) {
        return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND);
    }

    public static boolean hasHeadClearance(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null) {
            return false;
        }
        for (int y = 1; y <= 2; y++) {
            for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
                for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                    BlockPos position = topBlock.offset(x, y, z);
                    BlockState state = level.getBlockState(position);
                    if (!state.getFluidState().is(FluidTags.WATER)
                            || !state.getCollisionShape(level, position).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static boolean digLayer(ServerLevel level, BlockPos topBlock, int depth) {
        if (level == null || topBlock == null || depth < 0 || depth >= SHAFT_DEPTH) {
            return false;
        }

        for (int cursor = 0; cursor < BLOCKS_PER_LAYER; cursor++) {
            if (!digNextBlock(level, topBlock, depth, cursor)) return false;
        }
        return true;
    }

    public static boolean isBurrowClear(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null) {
            return false;
        }

        BlockPos entranceLayer = topBlock.above();
        for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
            for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                BlockPos position = entranceLayer.offset(x, 0, z);
                if (!isPassable(level, position, level.getBlockState(position))) {
                    return false;
                }
            }
        }

        for (int depth = 0; depth < SHAFT_DEPTH; depth++) {
            BlockPos layer = topBlock.below(depth);
            for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
                for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                    BlockPos position = layer.offset(x, 0, z);
                    if (!isPassable(level, position, level.getBlockState(position))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static boolean hasWallIntegrity(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null) {
            return false;
        }

        int totalSupports = 0;
        for (int depth = 0; depth < SHAFT_DEPTH; depth++) {
            BlockPos layer = topBlock.below(depth);
            int supports = 0;
            for (Direction direction : WALL_DIRECTIONS) {
                BlockPos wallPosition = layer.relative(direction, SHAFT_RADIUS + 1);
                if (level.hasChunkAt(wallPosition) && isSupportingWall(level, wallPosition)) {
                    supports++;
                }
            }

            if (supports < 2 || (depth < 4 && supports < 3)) {
                return false;
            }
            totalSupports += supports;
        }
        return totalSupports >= SHAFT_DEPTH * 3;
    }

    public static boolean hasWaterClearance(Level level, BlockPos topBlock, int visibleSegments) {
        if (level == null || topBlock == null || visibleSegments < 1 || visibleSegments > 3) {
            return false;
        }

        int requiredHeight = requiredWaterHeight(visibleSegments);
        int firstWaterY = topBlock.getY() + 1;
        for (int y = 0; y < requiredHeight; y++) {
            for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
                for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                    BlockPos position = new BlockPos(
                            topBlock.getX() + x,
                            firstWaterY + y,
                            topBlock.getZ() + z
                    );
                    BlockState state = level.getBlockState(position);
                    if (!state.getFluidState().is(FluidTags.WATER)
                            || !state.getCollisionShape(level, position).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static int requiredWaterHeight(int visibleSegments) {
        if (visibleSegments < 1 || visibleSegments > 3) {
            return 0;
        }
        return (int) Math.ceil(
                4.5 + (visibleSegments - 1) * WormMotion.REST_LENGTH
        );
    }

    public static boolean isDiggable(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.SAND)
                || state.is(Blocks.RED_SAND)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CLAY)
                || state.is(Blocks.MUD)
                || state.is(Blocks.PACKED_MUD)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE);
    }

    public static boolean isSafePenetrationStep(double currentDepth, double candidateDepth) {
        if (!Double.isFinite(currentDepth) || !Double.isFinite(candidateDepth)
                || currentDepth < 0.0 || candidateDepth < 0.0) return false;
        if (candidateDepth <= PENETRATION_EPSILON) return true;
        return currentDepth > PENETRATION_EPSILON
                && candidateDepth < currentDepth - PENETRATION_PROGRESS_EPSILON;
    }

    private static boolean isPassable(Level level, BlockPos position, BlockState state) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) {
            return state.getFluidState().is(FluidTags.WATER)
                    && state.getCollisionShape(level, position).isEmpty();
        }
        return state.canBeReplaced() && state.getCollisionShape(level, position).isEmpty();
    }

    private static boolean isSupportingWall(Level level, BlockPos position) {
        BlockState state = level.getBlockState(position);
        if (state.isAir() || state.getFluidState().is(FluidTags.WATER)) {
            return false;
        }
        return !state.getCollisionShape(level, position).isEmpty();
    }
}
