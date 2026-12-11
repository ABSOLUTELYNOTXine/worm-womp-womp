package com.xine.wompwomp.client;

import com.xine.wompwomp.BobbitWormEntity;
import com.xine.wompwomp.WormHitboxRig;
import com.xine.wompwomp.WormNetwork;
import com.xine.wompwomp.WormWompWomp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Optional;

@Mod.EventBusSubscriber(
        modid = WormWompWomp.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT
)
public final class WormClientInteractionEvents {
    private static final double MODEL_QUERY_PADDING = 20.0;

    private WormClientInteractionEvents() {
    }

    @SubscribeEvent
    public static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.screen != null
                || player.isSpectator()) {
            return;
        }

        Vec3 origin = player.getEyePosition(1.0F);
        Vec3 direction = player.getViewVector(1.0F);
        if (direction.lengthSqr() < 1.0E-10) {
            return;
        }
        double reach = player.isCreative() ? 6.0 : 3.0;
        Vec3 end = origin.add(direction.normalize().scale(reach));
        AABB searchBounds = new AABB(
                Math.min(origin.x, end.x),
                Math.min(origin.y, end.y),
                Math.min(origin.z, end.z),
                Math.max(origin.x, end.x),
                Math.max(origin.y, end.y),
                Math.max(origin.z, end.z)
        ).inflate(MODEL_QUERY_PADDING);

        List<BobbitWormEntity> worms = minecraft.level.getEntitiesOfClass(
                BobbitWormEntity.class,
                searchBounds,
                Entity::isAlive
        );
        BobbitWormEntity closestWorm = null;
        WormHitboxRig.RayHit closestHit = null;
        for (BobbitWormEntity worm : worms) {
            Optional<WormHitboxRig.RayHit> hit = WormHitboxRig.raycastInteraction(
                    worm,
                    origin,
                    direction,
                    reach,
                    1.0F
            );
            if (hit.isPresent()
                    && (closestHit == null || hit.get().distance() < closestHit.distance())) {
                closestWorm = worm;
                closestHit = hit.get();
            }
        }
        if (closestWorm == null || closestHit == null) {
            return;
        }

        BlockHitResult blockHit = minecraft.level.clip(new ClipContext(
                origin,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                player
        ));
        if (blockHit.getType() != HitResult.Type.MISS
                && origin.distanceTo(blockHit.getLocation()) + 1.0E-4 < closestHit.distance()) {
            return;
        }

        HitResult vanillaHit = minecraft.hitResult;
        if (vanillaHit instanceof EntityHitResult entityHit
                && entityHit.getEntity() != closestWorm
                && origin.distanceTo(vanillaHit.getLocation()) + 1.0E-4 < closestHit.distance()) {
            return;
        }

        event.setCanceled(true);
        WormNetwork.sendPartHit(closestWorm.getId());
    }
}
