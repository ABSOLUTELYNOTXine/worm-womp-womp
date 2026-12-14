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
    public static final int PARTICLE_RADIUS = 11;
    public static final int MIN_SUSPICIOUS_BLOCKS = 5;
    public static final int MAX_SUSPICIOUS_BLOCKS = 8;
    public static final double PARTICLE_SPHERE_RADIUS = 11.0;
    public static final double ANCHOR_TILT_DEGREES = 37.5;
    private static final int PARTICLE_COUNT = 160;
    private static final int PARTICLE_ATTEMPTS = 4096;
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
        level.playSound(
                null,
                center,
                gravel ? SoundEvents.GRAVEL_BREAK : SoundEvents.SAND_BREAK,
                SoundSource.BLOCKS,
                1.65F,
                0.76F + level.getRandom().nextFloat() * 0.18F
        );
    }

    public static void playBurrowCompleteSound(
            ServerLevel level,
            BlockPos center,
            SuspiciousPatchResult result
    ) {
        if (level == null || center == null || result == null || !level.hasChunkAt(center)) return;
        if (result.convertedGravel() > 0) {
            level.playSound(null, center, SoundEvents.BRUSH_GRAVEL_COMPLETED,
                    SoundSource.BLOCKS, 1.45F, 0.94F + level.getRandom().nextFloat() * 0.12F);
        }
        if (result.convertedSand() > 0) {
            level.playSound(null, center, SoundEvents.BRUSH_SAND_COMPLETED,
                    SoundSource.BLOCKS, 1.45F, 0.94F + level.getRandom().nextFloat() * 0.12F);
        }
    }

    public static int createSuspiciousLootPatch(ServerLevel level, BlockPos center) {
        return createSuspiciousLootPatchDetailed(level, center).totalConverted();
    }

    public static SuspiciousPatchResult createSuspiciousLootPatchDetailed(ServerLevel level, BlockPos center) {
        if (level == null || center == null || !level.hasChunkAt(center)) {
            return SuspiciousPatchResult.empty();
        }

        List<BlockPos> candidates = collectSuspiciousCandidates(level, center);
        if (candidates.isEmpty()) {
            WormBurrowDiagnostics.worldEvent(level, center,
                    "path=WormBurrowController.createSuspiciousLootPatchDetailed result=no_candidates");
            return SuspiciousPatchResult.empty();
        }

        int candidateSand = 0;
        int candidateGravel = 0;
        for (BlockPos position : candidates) {
            if (level.getBlockState(position).is(Blocks.GRAVEL)) candidateGravel++;
            else candidateSand++;
        }

        long seed = level.getRandom().nextLong();
        int requested = Math.min(candidates.size(),
                MIN_SUSPICIOUS_BLOCKS
                        + level.getRandom().nextInt(MAX_SUSPICIOUS_BLOCKS - MIN_SUSPICIOUS_BLOCKS + 1));
        List<BlockPos> selected = selectScatteredSuspiciousCandidates(candidates, center, requested, seed);
        int convertedSand = 0;
        int convertedGravel = 0;
        int failed = 0;
        for (BlockPos position : selected) {
            if (convertedSand + convertedGravel >= requested) break;
            if (!level.hasChunkAt(position)) {
                failed++;
                continue;
            }
            BlockState original = level.getBlockState(position);
            if (!isLootSubstrate(original) || level.getBlockEntity(position) != null) {
                failed++;
                continue;
            }

            boolean gravel = original.is(Blocks.GRAVEL);
            BlockState suspicious = suspiciousStateFor(original);
            if (!level.setBlock(position, suspicious, 3)) {
                failed++;
                continue;
            }
            if (!(level.getBlockEntity(position) instanceof BrushableBlockEntity brushable)) {
                level.setBlock(position, original, 3);
                failed++;
                continue;
            }
            brushable.setLootTable(BURIED_REMAINS_LOOT, level.getRandom().nextLong());
            brushable.setChanged();
            level.sendBlockUpdated(position, suspicious, suspicious, 3);
            if (gravel) convertedGravel++;
            else convertedSand++;
        }

        SuspiciousPatchResult result = new SuspiciousPatchResult(
                convertedSand, convertedGravel, candidateSand, candidateGravel, failed
        );
        WormBurrowDiagnostics.worldEvent(level, center,
                "path=WormBurrowController.createSuspiciousLootPatchDetailed " + result
                        + " seed=" + seed
                        + " requested=" + requested
                        + " selectedPositions=" + selected
                        + " minimumSpacing=" + String.format(java.util.Locale.ROOT, "%.2f",
                                minimumSelectedSpacing(selected)));
        return result;
    }

    static BlockState suspiciousStateFor(BlockState substrate) {
        if (substrate != null && substrate.is(Blocks.GRAVEL)) {
            return Blocks.SUSPICIOUS_GRAVEL.defaultBlockState();
        }
        if (substrate != null && (substrate.is(Blocks.SAND) || substrate.is(Blocks.RED_SAND))) {
            return Blocks.SUSPICIOUS_SAND.defaultBlockState();
        }
        throw new IllegalArgumentException("Unsupported suspicious-block substrate: " + substrate);
    }

    public record SuspiciousPatchResult(
            int convertedSand,
            int convertedGravel,
            int candidateSand,
            int candidateGravel,
            int failed
    ) {
        public int totalConverted() {
            return convertedSand + convertedGravel;
        }

        static SuspiciousPatchResult empty() {
            return new SuspiciousPatchResult(0, 0, 0, 0, 0);
        }
    }

    public static int suspiciousCandidateCount(Level level, BlockPos center) {
        if (level == null || center == null || !level.hasChunkAt(center)) return 0;
        return collectSuspiciousCandidates(level, center).size();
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

    static List<BlockPos> selectScatteredSuspiciousCandidates(
            List<BlockPos> candidates,
            BlockPos center,
            int requested,
            long seed
    ) {
        if (candidates == null || candidates.isEmpty() || center == null || requested <= 0) {
            return List.of();
        }

        int sectorCount = 8;
        double innerRadiusSquared = 4.0;
        double minimumSpacingSquared = 4.0;
        List<List<BlockPos>> sectors = new ArrayList<>(sectorCount);
        for (int i = 0; i < sectorCount; i++) sectors.add(new ArrayList<>());

        for (BlockPos position : candidates) {
            int dx = position.getX() - center.getX();
            int dz = position.getZ() - center.getZ();
            if ((double) dx * dx + (double) dz * dz < innerRadiusSquared) continue;
            double angle = (Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2.0);
            int sector = Math.min(sectorCount - 1, (int) Math.floor(angle * sectorCount));
            sectors.get(sector).add(position);
        }

        List<Integer> sectorOrder = new ArrayList<>(sectorCount);
        for (int i = 0; i < sectorCount; i++) sectorOrder.add(i);
        sectorOrder.sort(Comparator.comparingDouble(sector -> samplePatchNoise(seed, sector, 17)));

        List<BlockPos> selected = new ArrayList<>(Math.min(requested, candidates.size()));
        for (int sector : sectorOrder) {
            if (selected.size() >= requested) break;
            List<BlockPos> options = sectors.get(sector);
            options.sort(Comparator.<BlockPos>comparingDouble(position ->
                    samplePatchNoise(
                            seed,
                            position.getX() - center.getX(),
                            position.getZ() - center.getZ()
                    )).reversed());
            for (BlockPos candidate : options) {
                boolean spaced = true;
                for (BlockPos previous : selected) {
                    if (horizontalDistanceSquared(candidate, previous) < minimumSpacingSquared) {
                        spaced = false;
                        break;
                    }
                }
                if (spaced) {
                    selected.add(candidate);
                    break;
                }
            }
        }

        double[] spacingFallbacks = {2.0, 1.75, 1.5, 1.25, 1.0};
        for (double minimumSpacing : spacingFallbacks) {
            while (selected.size() < requested) {
                BlockPos best = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (BlockPos candidate : candidates) {
                    if (containsHorizontalPosition(selected, candidate)) continue;
                    int dx = candidate.getX() - center.getX();
                    int dz = candidate.getZ() - center.getZ();
                    double radiusSquared = (double) dx * dx + (double) dz * dz;

                    double nearestDistance = selected.isEmpty() ? 6.0 : Double.POSITIVE_INFINITY;
                    for (BlockPos previous : selected) {
                        nearestDistance = Math.min(
                                nearestDistance,
                                Math.sqrt(horizontalDistanceSquared(candidate, previous))
                        );
                    }
                    if (!selected.isEmpty() && nearestDistance < minimumSpacing) continue;

                    double noise = samplePatchNoise(seed, dx, dz);
                    double score = nearestDistance * 0.75 + noise * 1.4 + radiusSquared * 0.002;
                    if (score > bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
                if (best == null) break;
                selected.add(best);
            }
            if (selected.size() >= requested) break;
        }
        return selected;
    }

    private static boolean containsHorizontalPosition(List<BlockPos> positions, BlockPos candidate) {
        for (BlockPos position : positions) {
            if (position.getX() == candidate.getX() && position.getZ() == candidate.getZ()) return true;
        }
        return false;
    }

    private static double horizontalDistanceSquared(BlockPos first, BlockPos second) {
        double dx = first.getX() - second.getX();
        double dz = first.getZ() - second.getZ();
        return dx * dx + dz * dz;
    }

    private static double minimumSelectedSpacing(List<BlockPos> positions) {
        if (positions == null || positions.size() < 2) return 0.0;
        double minimum = Double.POSITIVE_INFINITY;
        for (int i = 0; i < positions.size(); i++) {
            for (int j = i + 1; j < positions.size(); j++) {
                minimum = Math.min(
                        minimum,
                        Math.sqrt(horizontalDistanceSquared(positions.get(i), positions.get(j)))
                );
            }
        }
        return minimum;
    }

    private static double samplePatchNoise(long seed, int x, int z) {
        long value = seed
                ^ ((long) x * 0x9E3779B97F4A7C15L)
                ^ ((long) z * 0xC2B2AE3D27D4EB4FL);
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return (value >>> 11) * 0x1.0p-53;
    }

    public static void validateSuspiciousPatchScatter() {
        BlockPos center = BlockPos.ZERO;
        List<BlockPos> candidates = new ArrayList<>();
        for (int x = -LOOT_PATCH_RADIUS; x <= LOOT_PATCH_RADIUS; x++) {
            for (int z = -LOOT_PATCH_RADIUS; z <= LOOT_PATCH_RADIUS; z++) {
                if (x * x + z * z <= LOOT_PATCH_RADIUS * LOOT_PATCH_RADIUS) {
                    candidates.add(center.offset(x, 0, z));
                }
            }
        }

        List<BlockPos> first = selectScatteredSuspiciousCandidates(candidates, center, 8, 12345L);
        List<BlockPos> repeated = selectScatteredSuspiciousCandidates(candidates, center, 8, 12345L);
        List<BlockPos> alternate = selectScatteredSuspiciousCandidates(candidates, center, 8, 54321L);
        if (first.size() != 8 || !first.equals(repeated) || first.equals(alternate)) {
            throw new IllegalStateException("Suspicious block noise must be seeded, repeatable and fill the requested scatter");
        }

        boolean[] occupiedSectors = new boolean[8];
        for (BlockPos position : first) {
            int dx = position.getX() - center.getX();
            int dz = position.getZ() - center.getZ();
            if ((double) dx * dx + (double) dz * dz < 4.0) {
                throw new IllegalStateException("Suspicious blocks must be distributed around the burrow, not on its centre");
            }
            double angle = (Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2.0);
            int sector = Math.min(7, (int) Math.floor(angle * 8.0));
            if (occupiedSectors[sector]) {
                throw new IllegalStateException("Suspicious blocks must be spread across separate directions around the burrow");
            }
            occupiedSectors[sector] = true;
        }
        if (minimumSelectedSpacing(first) < 2.0) {
            throw new IllegalStateException("Suspicious blocks must not form a tight cluster");
        }

        List<BlockPos> sparseCandidates = List.of(
                center,
                center.offset(1, 0, 0),
                center.offset(-1, 0, 0),
                center.offset(0, 0, 1),
                center.offset(0, 0, -1)
        );
        if (selectScatteredSuspiciousCandidates(sparseCandidates, center, 5, 9876L).size() != 5) {
            throw new IllegalStateException("Sparse suspicious substrate must still produce available suspicious blocks");
        }
    }

    public static boolean isSafePenetrationStep(double currentDepth, double candidateDepth) {
        if (!Double.isFinite(currentDepth) || !Double.isFinite(candidateDepth)
                || currentDepth < 0.0 || candidateDepth < 0.0) return false;
        return candidateDepth <= Math.max(PENETRATION_EPSILON, currentDepth)
                + PENETRATION_PROGRESS_EPSILON;
    }

    public static void validateBurrowProfile() {
        int[] lootWeights = {20, 20, 8, 10, 10, 10, 10, 5, 4, 3};
        int total = 0;
        for (int weight : lootWeights) total += weight;
        if (total != 100 || MIN_SUSPICIOUS_BLOCKS != 5 || MAX_SUSPICIOUS_BLOCKS != 8
                || LOOT_PATCH_RADIUS != 6 || Math.abs(PARTICLE_SPHERE_RADIUS - 11.0) > 1.0E-8
                || PARTICLE_COUNT < 150 || PARTICLE_ATTEMPTS < PARTICLE_COUNT * 20
                || ANCHOR_TILT_DEGREES < 30.0 || ANCHOR_TILT_DEGREES > 45.0) {
            throw new IllegalStateException("Burrow mechanics profile is inconsistent");
        }
    }
}
