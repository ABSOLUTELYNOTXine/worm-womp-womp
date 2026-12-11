package com.xine.wompwomp.client;

import com.xine.wompwomp.BobbitWormEntity;
import com.xine.wompwomp.WormAttackNetwork;
import com.xine.wompwomp.WormWompWomp;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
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

        event.setCanceled(true);
        event.setSwingHand(true);
        if (minecraft.player.getAttackStrengthScale(0.5F) < 0.90F) {
            return;
        }

        minecraft.player.resetAttackStrengthTicker();
        WormAttackNetwork.sendAttack(worm.getId());
    }
}
