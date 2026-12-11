package com.xine.wompwomp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.Optional;

public final class WormAttackHandler {
    private WormAttackHandler() {
    }

    public static void tryAttack(ServerPlayer player, int entityId) {
        if (player.isSpectator() || !(player.level() instanceof ServerLevel level)
                || player.getAttackStrengthScale(0.5F) < 0.90F) {
            return;
        }

        if (!(level.getEntity(entityId) instanceof BobbitWormEntity worm)
                || !worm.isAlive() || worm.isRemoved()) {
            return;
        }

        double reach = player.getAbilities().instabuild ? 5.0 : 3.0;
        Vec3 origin = player.getEyePosition();
        Vec3 direction = player.getLookAngle();
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        Vec3 end = origin.add(direction.scale(reach));
        BlockHitResult blockHit = level.clip(new ClipContext(
                origin,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (blockHit.getType() != HitResult.Type.MISS) {
            reach = Math.min(reach, origin.distanceTo(blockHit.getLocation()) - 0.015);
        }
        if (reach <= 0.0) {
            return;
        }

        Optional<WormHitboxRig.RayHit> hit = WormHitboxRig.raycastInteraction(
                worm,
                origin,
                direction,
                reach,
                1.0F
        );
        if (hit.isEmpty()) {
            return;
        }

        player.resetAttackStrengthTicker();
        worm.receivePartHit(player, hit.get());
    }
}
