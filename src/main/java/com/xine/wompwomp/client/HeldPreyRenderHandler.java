package com.xine.wompwomp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xine.wompwomp.BobbitWormEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = "womp_womp",
        bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT
)
public final class HeldPreyRenderHandler {
    private static final ThreadLocal<Boolean> RENDERING_HELD_ENTITY =
            ThreadLocal.withInitial(() -> false);

    private HeldPreyRenderHandler() {
    }

    @SubscribeEvent
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (RENDERING_HELD_ENTITY.get()) {
            return;
        }
        LivingEntity rendered = event.getEntity();
        Minecraft minecraft = Minecraft.getInstance();
        if (rendered == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (rendered.level().isClientSide
                && rendered.isAlive()
                && !rendered.level().getEntitiesOfClass(
                        BobbitWormEntity.class,
                        rendered.getBoundingBox().inflate(64.0),
                        worm -> worm.getHeldTargetId() == rendered.getId()
                ).isEmpty()) {
            event.setCanceled(true);
        }
    }

    public static void renderHeld(
            BobbitWormEntity worm,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        if (RENDERING_HELD_ENTITY.get()) {
            return;
        }
        LivingEntity held = worm.getHeldTargetForRender();
        if (held == null || held.isRemoved() || !held.isAlive()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (held instanceof Player player
                && player == minecraft.player
                && minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }

        Vec3 wormPosition = worm.getPosition(partialTick);
        Vec3 mouthCenter = worm.heldTargetRenderPosition(partialTick);
        Vec3 heading = worm.motion().renderHeading(partialTick);
        float yaw = (float) (Math.atan2(-heading.x, heading.z) * (180.0 / Math.PI));

        poseStack.pushPose();
        poseStack.translate(
                mouthCenter.x - wormPosition.x,
                mouthCenter.y - wormPosition.y - held.getBbHeight() * 0.5,
                mouthCenter.z - wormPosition.z
        );
        RENDERING_HELD_ENTITY.set(true);
        try {
            minecraft.getEntityRenderDispatcher().render(
                    held,
                    0.0,
                    0.0,
                    0.0,
                    yaw,
                    partialTick,
                    poseStack,
                    bufferSource,
                    packedLight
            );
        } finally {
            RENDERING_HELD_ENTITY.set(false);
            poseStack.popPose();
        }
    }
}
