package com.xine.wompwomp;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = WormWompWomp.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WormCollisionHandler {
    private static final int MAX_CORRECTION_PASSES = 4;
    private static final double CONTACT_EPSILON = 0.002;

    private WormCollisionHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Player player = event.player;
        if (player.level().isClientSide || !player.isAlive() || player.isSpectator()) {
            return;
        }

        AABB searchBounds = player.getBoundingBox().inflate(23.0);
        List<BobbitWormEntity> worms = player.level().getEntitiesOfClass(
                BobbitWormEntity.class,
                searchBounds,
                worm -> worm.isAlive() && !worm.isRemoved()
        );
        if (worms.isEmpty()) {
            return;
        }

        for (int pass = 0; pass < MAX_CORRECTION_PASSES; pass++) {
            AABB playerBounds = player.getBoundingBox();
            Contact best = null;

            for (BobbitWormEntity worm : worms) {
                for (WormHitboxRig.WorldHitbox hitbox : WormHitboxRig.transform(worm, 1.0F)) {
                    if (!hitbox.bounds().intersects(playerBounds)) {
                        continue;
                    }

                    var penetration = hitbox.penetration(playerBounds);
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
            AABB correctedBounds = playerBounds.move(correction);
            if (!player.level().noCollision(player, correctedBounds)) {
                break;
            }

            player.setPos(
                    player.getX() + correction.x,
                    player.getY() + correction.y,
                    player.getZ() + correction.z
            );

            Vec3 velocity = player.getDeltaMovement();
            double inwardVelocity = velocity.dot(best.normal());
            if (inwardVelocity < 0.0) {
                player.setDeltaMovement(velocity.subtract(best.normal().scale(inwardVelocity)));
            }
        }
    }

    private record Contact(Vec3 normal, double depth) {
    }
}
