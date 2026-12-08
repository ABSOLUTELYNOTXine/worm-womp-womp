package com.xine.wompwomp.client;

import com.xine.wompwomp.BobbitWormEntity;
import com.xine.wompwomp.WormWompWomp;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = WormWompWomp.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT
)
public final class ClientEvents {
    private ClientEvents() {
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                WormWompWomp.ModEntities.BOBBIT_WORM.get(),
                WormRenderer::new
        );
    }
}
