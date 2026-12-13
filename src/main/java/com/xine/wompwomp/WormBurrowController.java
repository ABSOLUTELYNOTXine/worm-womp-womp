package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class WormBurrowController {
    public static final int SHAFT_WIDTH = 3;
    public static final int SHAFT_RADIUS = 1;
    public static final int SHAFT_DEPTH = 24;
    public static final int BLOCKS_PER_LAYER = SHAFT_WIDTH * SHAFT_WIDTH;
    public static final int DIG_BLOCKS_PER_TICK = 3;
    public static final int LOOT_PATCH_RADIUS = 6;
    public static final int PARTICLE_RADIUS = 7;
    public static final int MIN_SUSPICIOUS_BLOCKS = 5;
    public static final int MAX_SUSPICIOUS_BLOCKS = 8;
    public static final double PARTICLE_SPHERE_RADIUS = 7.5;
    public static final double ANCHOR_TILT_DEGREES = 37.5;
    private static final int PARTICLE_COUNT = 12;
    private static final int PARTICLE_ATTEMPTS = 120;
    private static final double PENETRATION_EPSILON = 0.002;
    private static final double PENETRATION_PROGRESS_EPSILON = 1.0E-4;
    private static final ResourceLocation BURIED_REMAINS_LOOT =
            new ResourceLocation("womp_womp", "archaeology/buried_remains");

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
                    net.minecraft.util.Mth.floor(floor.anchor().z)
            );
            if (!canBurrowAt(level, candidate)) continue;

            double dx = candidate.getX() + 0.5 - nearPosition.x;
            double dz = candidate.getZ() + 0.5 - nearPosition.z;
            double dy = candidate.getY() + 1.0 - nearPosition.y;
            double score = dx * dx + dz * dz + dy * dy * 1.5;
            if (score < bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    private static boolean canBurrowAt(Level level, BlockPos surfaceBlock) {
        if (level == null || surfaceBlock == null
                || surfaceBlock.getY() <= level.getMinBuildHeight()
                || surfaceBlock.getY() + requiredWaterHeight(1) >= level.getMaxBuildHeight()
                || !level.hasChunkAt(surfaceBlock)
                || level.getBlockEntity(surfaceBlock) != null) return false;

        BlockState substrate = level.getBlockState(surfaceBlock);
        if (!isLootSubstrate(substrate)
                || !substrate.getFluidState().isEmpty()
                || !hasWaterClearance(level, surfaceBlock, 1)) return false;

        return collectSuspiciousCandidates(level, surfaceBlock).size() >= MIN_SUSPICIOUS_BLOCKS;
    }

    public static boolean isSand(BlockState state) {
        return isLootSubstrate(state)
                || state.is(Blocks.SUSPICIOUS_SAND)
                || state.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    private static boolean isLootSubstrate(BlockState state) {
        return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL);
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

    public static boolean hasHeadClearance(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null) return false;
        for (int y = 1; y <= 2; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    BlockPos position = topBlock.offset(x, y, z);
                    if (!level.hasChunkAt(position)) return false;
                    BlockState state = level.getBlockState(position);
                    if (!state.getFluidState().is(FluidTags.WATER)
                            || !state.getCollisionShape(level, position).isEmpty()) return false;
                }
            }
        }
        return true;
    }

    public static boolean isBurrowClear(Level level, BlockPos topBlock) {
        return level != null && topBlock != null && level.hasChunkAt(topBlock)
                && isSand(level.getBlockState(topBlock))
                && hasWaterClearance(level, topBlock, 1);
    }

    public static boolean hasWallIntegrity(Level level, BlockPos topBlock) {
        if (level == null || topBlock == null || !level.hasChunkAt(topBlock.below())) return false;
        BlockPos supportPosition = topBlock.below();
        BlockState support = level.getBlockState(supportPosition);
        return !support.isAir()
                && support.getFluidState().isEmpty()
                && !support.getCollisionShape(level, supportPosition).isEmpty();
    }

    public static boolean hasWaterClearance(Level level, BlockPos topBlock, int visibleSegments) {
        if (level == null || topBlock == null || visibleSegments < 1 || visibleSegments > 3) return false;
        int requiredHeight = requiredWaterHeight(visibleSegments);
        for (int y = 1; y <= requiredHeight; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    BlockPos position = topBlock.offset(x, y, z);
                    if (!level.hasChunkAt(position)) return false;
                    BlockState state = level.getBlockState(position);
                    if (!state.getFluidState().is(FluidTags.WATER)
                            || !state.getCollisionShape(level, position).isEmpty()) return false;
                }
            }
        }
        return true;
    }

    public static int requiredWaterHeight(int visibleSegments) {
        if (visibleSegments < 1 || visibleSegments > 3) return 0;
        return (int) Math.ceil(4.5 + (visibleSegments - 1) * WormMotion.REST_LENGTH);
    }

    public static void playBurrowDigEffects(ServerLevel level, BlockPos center) {
        if (level == null || center == null || !level.hasChunkAt(center)) return;
        BlockState substrate = level.getBlockState(center);
        boolean gravel = substrate.is(Blocks.GRAVEL) || substrate.is(Blocks.SUSPICIOUS_GRAVEL);
        level.playSound(null, center,
                gravel ? SoundEvents.BRUSH_GRAVEL : SoundEvents.BRUSH_SAND,
                SoundSource.BLOCKS, 0.58F, 0.88F + level.getRandom().nextFloat() * 0.24F);

        BlockState particleState = gravel ? Blocks.GRAVEL.defaultBlockState() : Blocks.SAND.defaultBlockState();
        int spawned = 0;
        for (int attempt = 0; attempt < PARTICLE_ATTEMPTS && spawned < PARTICLE_COUNT; attempt++) {
            double dx = (level.getRandom().nextDouble() * 2.0 - 1.0) * PARTICLE_SPHERE_RADIUS;
            double dy = (level.getRandom().nextDouble() * 2.0 - 1.0) * PARTICLE_SPHERE_RADIUS;
            double dz = (level.getRandom().nextDouble() * 2.0 - 1.0) * PARTICLE_SPHERE_RADIUS;
            if (dx * dx + dy * dy + dz * dz > PARTICLE_SPHERE_RADIUS * PARTICLE_SPHERE_RADIUS) continue;

            double x = center.getX() + 0.5 + dx;
            double y = center.getY() + 0.5 + dy;
            double z = center.getZ() + 0.5 + dz;
            BlockPos particleBlock = BlockPos.containing(x, y, z);
            if (!level.hasChunkAt(particleBlock)) continue;
            BlockState state = level.getBlockState(particleBlock);
            if (!state.getFluidState().is(FluidTags.WATER)
                    || !state.getCollisionShape(level, particleBlock).isEmpty()) continue;

            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, particleState),
                    x, y, z, 1, 0.055, 0.055, 0.055, 0.015);
            spawned++;
        }
    }

    public static void playBurrowCompleteSound(ServerLevel level, BlockPos center) {
        if (level == null || center == null || !level.hasChunkAt(center)) return;
        BlockState substrate = level.getBlockState(center);
        boolean gravel = substrate.is(Blocks.GRAVEL) || substrate.is(Blocks.SUSPICIOUS_GRAVEL);
        level.playSound(null, center,
                gravel ? SoundEvents.BRUSH_GRAVEL_COMPLETED : SoundEvents.BRUSH_SAND_COMPLETED,
                SoundSource.BLOCKS, 0.78F, 0.92F + level.getRandom().nextFloat() * 0.16F);
    }

    public static int createSuspiciousLootPatch(ServerLevel level, BlockPos center) {
        if (level == null || center == null || !level.hasChunkAt(center)) return 0;
        List<BlockPos> candidates = collectSuspiciousCandidates(level, center);
        if (candidates.size() < MIN_SUSPICIOUS_BLOCKS) return 0;

        long seed = level.getRandom().nextLong();
        candidates.sort(Comparator.<BlockPos>comparingDouble(position ->
                samplePatchNoise(seed, position.getX() - center.getX(), position.getZ() - center.getZ())
        ).reversed());
        int requested = MIN_SUSPICIOUS_BLOCKS
                + level.getRandom().nextInt(MAX_SUSPICIOUS_BLOCKS - MIN_SUSPICIOUS_BLOCKS + 1);
        int converted = 0;
        for (BlockPos position : candidates) {
            if (converted >= requested) break;
            if (!level.hasChunkAt(position)) continue;
            BlockState original = level.getBlockState(position);
            if (!isLootSubstrate(original) || level.getBlockEntity(position) != null) continue;

            BlockState suspicious = original.is(Blocks.GRAVEL)
                    ? Blocks.SUSPICIOUS_GRAVEL.defaultBlockState()
                    : Blocks.SUSPICIOUS_SAND.defaultBlockState();
            if (!level.setBlock(position, suspicious, 3)) continue;
            if (!(level.getBlockEntity(position) instanceof BrushableBlockEntity brushable)) {
                level.setBlock(position, original, 3);
                continue;
            }
            brushable.setLootTable(BURIED_REMAINS_LOOT, level.getRandom().nextLong());
            brushable.setChanged();
            level.sendBlockUpdated(position, suspicious, suspicious, 3);
            converted++;
        }
        return converted;
    }

    private static List<BlockPos> collectSuspiciousCandidates(Level level, BlockPos center) {
        List<BlockPos> candidates = new ArrayList<>();
        for (int x = -LOOT_PATCH_RADIUS; x <= LOOT_PATCH_RADIUS; x++) {
            for (int z = -LOOT_PATCH_RADIUS; z <= LOOT_PATCH_RADIUS; z++) {
                if (x * x + z * z > LOOT_PATCH_RADIUS * LOOT_PATCH_RADIUS) continue;
                for (int y = 2; y >= -2; y--) {
                    BlockPos position = center.offset(x, y, z);
                    BlockPos waterPosition = position.above();
                    if (!level.hasChunkAt(position) || !level.hasChunkAt(waterPosition)) continue;
                    BlockState state = level.getBlockState(position);
                    if (!isLootSubstrate(state)
                            || level.getBlockEntity(position) != null
                            || !level.getFluidState(waterPosition).is(FluidTags.WATER)
                            || !level.getBlockState(waterPosition)
                                    .getCollisionShape(level, waterPosition).isEmpty()) continue;
                    candidates.add(position.immutable());
                    break;
                }
            }
        }
        return candidates;
    }

    private static double samplePatchNoise(long seed, int x, int z) {
        double a = Math.sin(x * 0.39 + seed * 1.0E-7);
        double b = Math.cos(z * 0.43 - seed * 1.3E-7);
        double c = Math.sin((x + z) * 0.22 + seed * 1.7E-7);
        double d = Math.cos((x - 2.0 * z) * 0.61 - seed * 0.9E-7);
        return a * b + c * 0.42 + d * 0.16;
    }

    public static boolean isSafePenetrationStep(double currentDepth, double candidateDepth) {
        if (!Double.isFinite(currentDepth) || !Double.isFinite(candidateDepth)
                || currentDepth < 0.0 || candidateDepth < 0.0) return false;
        if (candidateDepth <= PENETRATION_EPSILON) return true;
        return currentDepth > PENETRATION_EPSILON
                && candidateDepth < currentDepth - PENETRATION_PROGRESS_EPSILON;
    }

    public static void validateBurrowProfile() {
        int[] lootWeights = {20, 20, 8, 10, 10, 10, 10, 5, 4, 3};
        int total = 0;
        for (int weight : lootWeights) total += weight;
        if (total != 100 || MIN_SUSPICIOUS_BLOCKS != 5 || MAX_SUSPICIOUS_BLOCKS != 8
                || LOOT_PATCH_RADIUS != 6 || Math.abs(PARTICLE_SPHERE_RADIUS - 7.5) > 1.0E-8
                || ANCHOR_TILT_DEGREES < 30.0 || ANCHOR_TILT_DEGREES > 45.0) {
            throw new IllegalStateException("Burrow mechanics profile is inconsistent");
        }
    }
}
