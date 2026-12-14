package com.xine.wompwomp;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;

@Mod.EventBusSubscriber(
        modid = WormWompWomp.MOD_ID,
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class WormClientAttackHandler {
    private static final double MODEL_QUERY_PADDING = 24.0;

    private WormClientAttackHandler() {
    }

    @SubscribeEvent
    public static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || event.isCanceled()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
                || minecraft.screen != null || minecraft.player.isSpectator()) {
            return;
        }

        double reach = minecraft.player.getEntityReach();
        if (!Double.isFinite(reach) || reach <= 0.0) {
            return;
        }

        Vec3 start = minecraft.player.getEyePosition();
        Vec3 direction = minecraft.player.getViewVector(1.0F);
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        direction = direction.normalize();
        Vec3 end = start.add(direction.scale(reach));

        BlockHitResult blockHit = minecraft.level.clip(new ClipContext(
                start,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                minecraft.player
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
        float partialTick = minecraft.getFrameTime();
        Optional<WormHitboxRig.RayHit> nearestHit = Optional.empty();

        for (BobbitWormEntity worm : minecraft.level.getEntitiesOfClass(
                BobbitWormEntity.class,
                candidatesBounds,
                candidate -> candidate.isAlive() && !candidate.isRemoved()
        )) {
            Optional<WormHitboxRig.RayHit> candidateHit =
                    worm.clipHitboxes(start, visibleEnd, partialTick);
            if (candidateHit.isPresent()
                    && (nearestHit.isEmpty()
                    || candidateHit.get().distance() < nearestHit.get().distance())) {
                nearestHit = candidateHit;
            }
        }

        if (nearestHit.isEmpty()) {
            return;
        }

        event.setCanceled(true);
        event.setSwingHand(true);
        WormNetwork.sendAttackRequest();
    }
}
