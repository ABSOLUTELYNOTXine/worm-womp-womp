package com.xine.wompwomp.client;

import com.xine.wompwomp.BobbitWormEntity;
import com.xine.wompwomp.WormAttackNetwork;
import com.xine.wompwomp.WormHitboxRig;
import com.xine.wompwomp.WormWompWomp;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = WormWompWomp.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT
)
public final class WormAttackInputHandler {
    private WormAttackInputHandler() {
    }

    @SubscribeEvent
    public static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null
                || !(minecraft.hitResult instanceof EntityHitResult entityHit)
                || !(entityHit.getEntity() instanceof BobbitWormEntity worm)) {
            return;
        }

        if (minecraft.level == null) {
            return;
        }
        double reach = minecraft.player.getAbilities().instabuild ? 5.0 : 3.0;
        Vec3 origin = minecraft.player.getEyePosition();
        Vec3 direction = minecraft.player.getLookAngle();
        Vec3 end = origin.add(direction.scale(reach));
        BlockHitResult blockHit = minecraft.level.clip(new ClipContext(
                origin,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                minecraft.player
        ));
        if (blockHit.getType() != HitResult.Type.MISS) {
            reach = Math.min(reach, origin.distanceTo(blockHit.getLocation()) - 0.015);
        }
        if (reach <= 0.0) {
            return;
        }
        var partHit = worm.clipHitboxes(origin, origin.add(direction.scale(reach)), 1.0F);
        if (partHit.isEmpty() || partHit.get().distance() > reach
                || minecraft.player.getAttackStrengthScale(0.5F) < 0.90F) {
            return;
        }

        event.setCanceled(true);
        event.setSwingHand(true);
        minecraft.player.resetAttackStrengthTicker();
        WormAttackNetwork.sendAttack(worm.getId());
    }
}
