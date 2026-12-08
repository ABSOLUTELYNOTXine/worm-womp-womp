package com.xine.wompwomp.client;

import com.xine.wompwomp.WormWompWomp;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import software.bernie.geckolib.core.animatable.model.GeoModel;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

@Mod.EventBusSubscriber(modid = WormWompWomp.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(WormWompWomp.ModEntities.BOBBIT_WORM.get(), WormRenderer::new);
    }

    private static final class WormRenderer extends GeoEntityRenderer<WormWompWomp.WormEntity> {
        private WormRenderer(EntityRendererProvider.Context context) {
            super(context, new WormModel());
            this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
            this.shadowRadius = 1.0F;
        }
    }

    private static final class WormModel extends GeoModel<WormWompWomp.WormEntity> {
        private static final ResourceLocation MODEL = new ResourceLocation(WormWompWomp.MOD_ID, "geo/bobbit_worm.geo.json");
        private static final ResourceLocation TEXTURE = new ResourceLocation(WormWompWomp.MOD_ID, "textures/entity/bobbit_worm.png");
        private static final ResourceLocation ANIMATIONS = new ResourceLocation(WormWompWomp.MOD_ID, "animations/bobbit_worm.animation.json");

        @Override
        public ResourceLocation getModelResource(WormWompWomp.WormEntity entity) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(WormWompWomp.WormEntity entity) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(WormWompWomp.WormEntity entity) {
            return ANIMATIONS;
        }

        @Override
        public void setCustomAnimations(WormWompWomp.WormEntity entity, long instanceId, AnimationState<WormWompWomp.WormEntity> state) {
            super.setCustomAnimations(entity, instanceId, state);
            float time = entity.tickCount + state.getPartialTick();
            float speed = (float) entity.getDeltaMovement().horizontalDistance();
            float activity = Mth.clamp(speed * 3.5F, 0.18F, 1.0F);

            getBone("root").ifPresent(root ->
                    root.setPosY(32.0F + Mth.sin(time * 0.075F) * (0.7F + activity * 1.1F)));
            getBone("body").ifPresent(body -> body.setRotX(Mth.HALF_PI));

            String[] sections = {"head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"};
            for (int i = 0; i < sections.length; i++) {
                final int index = i;
                float phase = time * (0.105F + activity * 0.035F) - index * 0.58F;
                float lateral = Mth.sin(phase) * (0.012F + activity * 0.07F);
                float vertical = Mth.cos(phase * 0.82F) * (0.006F + activity * 0.025F);
                getBone(sections[index]).ifPresent(segment -> {
                    segment.setRotY(lateral);
                    segment.setRotX(vertical);
                });
            }

            getBone("feel_1").ifPresent(bone -> {
                bone.setRotZ(Mth.sin(time * 0.13F) * 0.06F);
                bone.setRotX(Mth.cos(time * 0.09F) * 0.025F);
            });
            getBone("feel_2").ifPresent(bone -> {
                bone.setRotZ(Mth.sin(time * 0.11F + 1.7F) * 0.055F);
                bone.setRotX(Mth.cos(time * 0.10F + 0.4F) * 0.025F);
            });
            getBone("feel_3").ifPresent(bone -> {
                bone.setRotZ(Mth.sin(time * 0.10F + 3.1F) * 0.055F);
                bone.setRotX(Mth.cos(time * 0.08F + 0.8F) * 0.025F);
            });
        }
    }
}
