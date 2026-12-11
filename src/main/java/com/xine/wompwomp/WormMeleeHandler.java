package com.xine.wompwomp;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;

@Mod.EventBusSubscriber(
        modid = WormWompWomp.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class WormMeleeHandler {
    private WormMeleeHandler() {
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getTarget() instanceof BobbitWormEntity worm) || worm.level().isClientSide) {
            return;
        }

        event.setCanceled(true);
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) {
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
        Optional<WormHitboxRig.RayHit> hit = worm.clipHitboxes(start, visibleEnd, 1.0F);
        if (hit.isEmpty()) {
            return;
        }

        WormHitboxRig.RayHit selectedPart = hit.get();
        if (selectedPart.distance() > visibleDistance + 1.0E-4
                || !player.canReach(selectedPart.position(), 0.0)) {
            return;
        }

        worm.receivePartDamage(player.damageSources().playerAttack(player), selectedPart);
    }
}
