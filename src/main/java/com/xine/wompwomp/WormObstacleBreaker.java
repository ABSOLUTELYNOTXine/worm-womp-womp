package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class WormObstacleBreaker {
    private static final double MIN_FORWARD_DISTANCE = 0.35;
    private static final double MAX_FORWARD_DISTANCE = 2.85;
    private static final double MAX_LATERAL_DISTANCE = 1.50;
    private static final double MIN_VERTICAL_DISTANCE = -0.85;
    private static final double MAX_VERTICAL_DISTANCE = 1.80;
    private static final float MAX_BLOCK_HARDNESS = 4.0F;
    private static final int MAX_TARGET_BLOCKS = 8;

    private WormObstacleBreaker() {
    }

    public static List<BlockPos> findTargets(BobbitWormEntity entity) {
        if (entity == null || entity.level().isClientSide
                || !entity.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) {
            return List.of();
        }

        Vec3 forward = entity.getLookAngle();
        if (forward.lengthSqr() < 1.0E-8) {
            double yaw = Math.toRadians(entity.getYRot());
            forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        } else {
            forward = forward.normalize();
        }

        Vec3 origin = entity.position();
        Vec3 strikeCenter = origin.add(forward.scale(1.55));
        AABB strikeBounds = new AABB(
                strikeCenter.x - 1.45,
                strikeCenter.y - 1.20,
                strikeCenter.z - 1.45,
                strikeCenter.x + 1.45,
                strikeCenter.y + 1.20,
                strikeCenter.z + 1.45
        );
        int minX = net.minecraft.util.Mth.floor(strikeBounds.minX);
        int minY = net.minecraft.util.Mth.floor(strikeBounds.minY);
        int minZ = net.minecraft.util.Mth.floor(strikeBounds.minZ);
        int maxX = net.minecraft.util.Mth.floor(strikeBounds.maxX);
        int maxY = net.minecraft.util.Mth.floor(strikeBounds.maxY);
        int maxZ = net.minecraft.util.Mth.floor(strikeBounds.maxZ);

        List<BlockPos> targets = new ArrayList<>();
        for (BlockPos mutable : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            BlockPos position = mutable.immutable();
            if (!isBreakable(entity, position)) continue;

            Vec3 offset = Vec3.atCenterOf(position).subtract(origin);
            double forwardDistance = offset.dot(forward);
            if (forwardDistance < MIN_FORWARD_DISTANCE || forwardDistance > MAX_FORWARD_DISTANCE
                    || offset.y < MIN_VERTICAL_DISTANCE || offset.y > MAX_VERTICAL_DISTANCE) {
                continue;
            }
            Vec3 lateral = offset.subtract(forward.scale(forwardDistance));
            if (lateral.length() > MAX_LATERAL_DISTANCE) continue;

            VoxelShape shape = entity.level().getBlockState(position)
                    .getCollisionShape(entity.level(), position);
            if (shape.isEmpty()) continue;
            boolean intersectsStrike = false;
            for (AABB local : shape.toAabbs()) {
                if (local.move(position.getX(), position.getY(), position.getZ()).intersects(strikeBounds)) {
                    intersectsStrike = true;
                    break;
                }
            }
            if (intersectsStrike) targets.add(position);
        }

        targets.sort(Comparator.comparingDouble(position ->
                Vec3.atCenterOf(position).distanceToSqr(origin)
        ));
        if (targets.size() > MAX_TARGET_BLOCKS) {
            return List.copyOf(targets.subList(0, MAX_TARGET_BLOCKS));
        }
        return List.copyOf(targets);
    }

    public static boolean isBreakable(BobbitWormEntity entity, BlockPos position) {
        if (entity == null || position == null || entity.level().isClientSide
                || !entity.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) {
            return false;
        }
        var state = entity.level().getBlockState(position);
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) {
            return false;
        }
        float hardness = state.getDestroySpeed(entity.level(), position);
        boolean naturalMaterial = state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
        return naturalMaterial && hardness >= 0.0F && hardness <= MAX_BLOCK_HARDNESS;
    }

    public static int crackStageForImpact(int impact) {
        return switch (impact) {
            case 1 -> 2;
            case 2 -> 5;
            default -> -1;
        };
    }
}
