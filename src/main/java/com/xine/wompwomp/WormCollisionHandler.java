package com.xine.wompwomp;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = WormWompWomp.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WormCollisionHandler {
    private static final int MAX_CORRECTION_PASSES = 4;
    private static final double CONTACT_EPSILON = 0.002;
    private static final double SEARCH_RADIUS = 23.0;

    private WormCollisionHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        resolveLivingEntity(event.player);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player || entity instanceof BobbitWormEntity) {
            return;
        }
        resolveLivingEntity(entity);
    }

    private static void resolveLivingEntity(LivingEntity target) {
        if (target.level().isClientSide || !target.isAlive() || target.isSpectator()) {
            return;
        }

        AABB searchBounds = target.getBoundingBox().inflate(SEARCH_RADIUS);
        List<BobbitWormEntity> worms = target.level().getEntitiesOfClass(
                BobbitWormEntity.class,
                searchBounds,
                worm -> worm.isAlive() && !worm.isRemoved()
        );
        if (worms.isEmpty()) {
            return;
        }

        for (int pass = 0; pass < MAX_CORRECTION_PASSES; pass++) {
            AABB targetBounds = target.getBoundingBox();
            Contact best = null;

            for (BobbitWormEntity worm : worms) {
                for (WormHitboxRig.WorldHitbox hitbox : WormHitboxRig.transformPhysical(worm, 1.0F)) {
                    if (!hitbox.bounds().intersects(targetBounds)) {
                        continue;
                    }

                    var penetration = hitbox.penetration(targetBounds);
                    if (penetration.isEmpty()) {
                        continue;
                    }

                    WormHitboxRig.Penetration overlap = penetration.get();
                    if (best == null || overlap.depth() > best.depth()) {
                        best = new Contact(overlap.normal(), overlap.depth());
                    }
                }
            }

            if (best == null) {
                break;
            }

            Vec3 correction = best.normal().scale(best.depth() + CONTACT_EPSILON);
            AABB correctedBounds = targetBounds.move(correction);
            if (!target.level().noCollision(target, correctedBounds)) {
                break;
            }

            target.setPos(
                    target.getX() + correction.x,
                    target.getY() + correction.y,
                    target.getZ() + correction.z
            );

            Vec3 velocity = target.getDeltaMovement();
            double inwardVelocity = velocity.dot(best.normal());
            if (inwardVelocity < 0.0) {
                target.setDeltaMovement(velocity.subtract(best.normal().scale(inwardVelocity)));
            }
        }
    }

    private record Contact(Vec3 normal, double depth) {
    }
}
