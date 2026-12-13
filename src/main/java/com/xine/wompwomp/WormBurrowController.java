package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WormBurrowController {
    public static final int SHAFT_WIDTH = 3;
    public static final int SHAFT_RADIUS = 1;
    public static final int SHAFT_DEPTH = 24;
    public static final int BLOCKS_PER_LAYER = SHAFT_WIDTH * SHAFT_WIDTH;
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

    public static boolean canDigColumn(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null
                || topBlock.getY() - (SHAFT_DEPTH - 1) < level.getMinBuildHeight()
                || !hasWallIntegrity(level, topBlock)) {
            return false;
        }

        for (int depth = 0; depth < SHAFT_DEPTH; depth++) {
            BlockPos layer = topBlock.below(depth);
            for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
                for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                    BlockPos position = layer.offset(x, 0, z);
                    BlockState state = level.getBlockState(position);
                    if (!isPassable(level, position, state) && !isDiggable(state)) {
                        return false;
                    }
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
        BlockState state = level.getBlockState(position);
        if (isPassable(level, position, state)) {
            return true;
        }
        if (!isDiggable(state)) {
            return false;
        }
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

        BlockPos layer = topBlock.below(depth);
        for (int x = -SHAFT_RADIUS; x <= SHAFT_RADIUS; x++) {
            for (int z = -SHAFT_RADIUS; z <= SHAFT_RADIUS; z++) {
                BlockPos position = layer.offset(x, 0, z);
                BlockState state = level.getBlockState(position);
                if (isPassable(level, position, state)) {
                    continue;
                }
                if (!isDiggable(state)) {
                    return false;
                }
                level.destroyBlock(position, false);
            }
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
                if (isSupportingWall(level, wallPosition)) {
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

    private static boolean isPassable(Level level, BlockPos position, BlockState state) {
        if (state.isAir() || state.getFluidState().is(FluidTags.WATER)) {
            return true;
        }
        VoxelShape collision = state.getCollisionShape(level, position);
        return collision.isEmpty();
    }

    private static boolean isSupportingWall(Level level, BlockPos position) {
        BlockState state = level.getBlockState(position);
        if (state.isAir() || state.getFluidState().is(FluidTags.WATER)) {
            return false;
        }
        return !state.getCollisionShape(level, position).isEmpty();
    }
}
