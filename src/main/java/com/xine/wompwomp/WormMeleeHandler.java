package com.xine.wompwomp;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public final class WormMeleeHandler {
    private static final double MODEL_QUERY_PADDING = 24.0;

    private WormMeleeHandler() {
    }

    public static void handleServerAttack(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()
                || player.getAttackStrengthScale(0.5F) < 0.9F) {
            return;
        }

        double reach = player.getEntityReach();
        if (!Double.isFinite(reach) || reach <= 0.0) {
            return;
        }

        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getViewVector(1.0F);
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        direction = direction.normalize();
        Vec3 end = start.add(direction.scale(reach));

        BlockHitResult blockHit = player.level().clip(new ClipContext(
                start,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        double visibleDistance = reach;
        if (blockHit.getType() != HitResult.Type.MISS) {
            visibleDistance = Math.min(
                    visibleDistance,
                    start.distanceTo(blockHit.getLocation()) - 1.0E-3
            );
        }
        if (visibleDistance <= 0.0) {
            return;
        }

        Vec3 visibleEnd = start.add(direction.scale(visibleDistance));
        AABB candidatesBounds = new AABB(start, end).inflate(MODEL_QUERY_PADDING);
        Optional<WormHitboxRig.RayHit> nearestHit = Optional.empty();
        BobbitWormEntity nearestWorm = null;

        for (BobbitWormEntity worm : player.level().getEntitiesOfClass(
                BobbitWormEntity.class,
                candidatesBounds,
                candidate -> candidate.isAlive() && !candidate.isRemoved()
        )) {
            Optional<WormHitboxRig.RayHit> candidateHit =
                    worm.clipHitboxes(start, visibleEnd, 1.0F);
            if (candidateHit.isPresent()
                    && (nearestHit.isEmpty()
                    || candidateHit.get().distance() < nearestHit.get().distance())) {
                nearestHit = candidateHit;
                nearestWorm = worm;
            }
        }

        if (nearestWorm == null || nearestHit.isEmpty()) {
            return;
        }

        WormHitboxRig.RayHit hit = nearestHit.get();
        if (hit.distance() > visibleDistance + 1.0E-4
                || !player.canReach(hit.position(), 0.0)) {
            return;
        }

        nearestWorm.receivePartDamage(player.damageSources().playerAttack(player), hit);
        player.resetAttackStrengthTicker();
    }
}
