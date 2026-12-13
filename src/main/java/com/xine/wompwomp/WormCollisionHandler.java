package com.xine.wompwomp;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = WormWompWomp.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WormCollisionHandler {
    private static final int MAX_CORRECTION_PASSES = 8;
    private static final double CONTACT_EPSILON = 0.002;
    private static final double SEARCH_RADIUS = 23.0;

    private WormCollisionHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (updateHeldPlayer(event.player)) return;
        resolveLivingEntity(event.player);
    }

    private static boolean updateHeldPlayer(Player player) {
        if (player.level().isClientSide || !player.isAlive()) return false;
        List<BobbitWormEntity> worms = player.level().getEntitiesOfClass(
                BobbitWormEntity.class, player.getBoundingBox().inflate(64.0),
                worm -> worm.isAlive() && worm.isHoldingEntity(player));
        if (worms.isEmpty()) return false;
        worms.get(0).updateHeldPlayerTether(player);
        return true;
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

        AABB initialBounds = target.getBoundingBox();
        for (BobbitWormEntity worm : worms) {
            if (worm.isHoldingEntity(target)) {
                continue;
            }
            boolean burrowed = worm.isInBurrow();
            WormHitboxRig.CollisionSnapshot snapshot = worm.collisionSnapshot();
            if (!snapshot.bounds().intersects(initialBounds)) {
                continue;
            }
            Map<String, FlexibleEntityContact> flexibleContacts = new HashMap<>();
            for (WormHitboxRig.WorldHitbox hitbox : snapshot.hitboxes()) {
                if (!hitbox.isFlexible()
                        || burrowed && !WormHitboxRig.isBurrowFeelerAttachment(hitbox.attachment())
                        || !hitbox.bounds().intersects(initialBounds)) {
                    continue;
                }

                var penetration = hitbox.penetration(initialBounds);
                if (penetration.isEmpty()) {
                    continue;
                }

                WormHitboxRig.Penetration overlap = penetration.get();
                FlexibleEntityContact current = flexibleContacts.get(hitbox.attachment());
                if (current == null || overlap.depth() > current.penetration().depth()) {
                    flexibleContacts.put(
                            hitbox.attachment(),
                            new FlexibleEntityContact(hitbox, overlap)
                    );
                }
            }

            for (Map.Entry<String, FlexibleEntityContact> entry : flexibleContacts.entrySet()) {
                FlexibleEntityContact contact = entry.getValue();
                WormHitboxRig.WorldHitbox hitbox = contact.hitbox();
                Vec3 outward = contact.penetration().normal().scale(-1.0);
                WormBurrowDiagnostics.contact(
                        worm,
                        "ENTITY_FLEXIBLE",
                        "target=" + target.getUUID()
                                + " targetPos=" + WormBurrowDiagnostics.formatVector(target.position())
                                + " targetBox=" + WormBurrowDiagnostics.formatBounds(target.getBoundingBox())
                                + " attachment=" + hitbox.attachment()
                                + " segment=" + hitbox.segment()
                                + " part=" + hitbox.part()
                                + " depth=" + contact.penetration().depth()
                                + " normal=" + WormBurrowDiagnostics.formatVector(contact.penetration().normal())
                );
                worm.motion().applyFlexibleContact(
                        worm,
                        entry.getKey(),
                        outward,
                        contact.penetration().depth(),
                        hitbox.supportPoint(contact.penetration().normal()),
                        hitbox.attachmentPivot(),
                        hitbox.attachmentRotation()
                );
                if (entry.getKey().startsWith("feel_")) {
                    worm.recordFeelerEntityContact();
                }
            }
            if (burrowed && !flexibleContacts.isEmpty()) {
                WormBurrowDiagnostics.event(
                        worm,
                        "WormCollisionHandler.resolveLivingEntity",
                        "target=" + target.getUUID()
                                + " feelerContacts=" + flexibleContacts.keySet()
                );
            }
        }

        boolean outwardImpulseApplied = false;
        for (int pass = 0; pass < MAX_CORRECTION_PASSES; pass++) {
            AABB targetBounds = target.getBoundingBox();
            BodyContact best = null;

            for (BobbitWormEntity worm : worms) {
                if (worm.isInBurrow() || worm.isHoldingEntity(target)) continue;
                WormHitboxRig.CollisionSnapshot snapshot = worm.collisionSnapshot();
                if (!snapshot.bounds().intersects(targetBounds)) {
                    continue;
                }
                Optional<WormHitboxRig.ExternalRepulsion> shellRepulsion =
                        WormHitboxRig.calculateShellRepulsion(snapshot.hitboxes(), targetBounds);
                Optional<WormHitboxRig.ExternalRepulsion> repulsion = shellRepulsion.isPresent()
                        ? shellRepulsion
                        : WormHitboxRig.calculateExternalRepulsion(snapshot.hitboxes(), targetBounds);
                if (repulsion.isEmpty()) {
                    continue;
                }

                WormHitboxRig.ExternalRepulsion contact = repulsion.get();
                if (best == null
                        || contact.deepestPenetration() > best.repulsion().deepestPenetration()) {
                    best = new BodyContact(worm, contact);
                }
            }

            if (best == null) {
                break;
            }

            Vec3 correction = best.repulsion().vector();
            WormBurrowDiagnostics.contact(
                    best.worm(),
                    "ENTITY_BODY",
                    "target=" + target.getUUID()
                            + " targetPos=" + WormBurrowDiagnostics.formatVector(target.position())
                            + " targetVel=" + WormBurrowDiagnostics.formatVector(target.getDeltaMovement())
                            + " targetBox=" + WormBurrowDiagnostics.formatBounds(target.getBoundingBox())
                            + " pass=" + pass
                            + " contacts=" + best.repulsion().contactCount()
                            + " depth=" + best.repulsion().deepestPenetration()
                            + " requestedCorrection=" + WormBurrowDiagnostics.formatVector(correction)
            );
            double correctionLength = correction.length();
            if (correctionLength < 1.0E-8) {
                break;
            }
            if (correctionLength > 0.28) {
                correction = correction.scale(0.28 / correctionLength);
            }

            AABB correctedBounds = targetBounds.move(correction);
            if (!target.level().noCollision(target, correctedBounds)) {
                correction = correction.scale(0.5);
                correctedBounds = targetBounds.move(correction);
                if (!target.level().noCollision(target, correctedBounds)) {
                    break;
                }
            }

            target.setPos(
                    target.getX() + correction.x,
                    target.getY() + correction.y,
                    target.getZ() + correction.z
            );

            Vec3 outward = correction.normalize();
            Vec3 velocity = target.getDeltaMovement();
            double inwardVelocity = velocity.dot(outward);
            if (inwardVelocity < 0.0) {
                velocity = velocity.subtract(outward.scale(inwardVelocity));
            }
            if (!outwardImpulseApplied) {
                double impulse = Math.min(
                        0.11,
                        0.025 + best.repulsion().deepestPenetration() * 0.045
                );
                velocity = velocity.add(outward.scale(impulse));
                outwardImpulseApplied = true;
            }
            if (outward.y > 0.55 && velocity.y <= 0.001) {
                target.setOnGround(true);
                target.resetFallDistance();
                if (velocity.y < 0.0) {
                    velocity = new Vec3(velocity.x, 0.0, velocity.z);
                }
            }
            target.setDeltaMovement(velocity);
        }
    }

    private record FlexibleEntityContact(
            WormHitboxRig.WorldHitbox hitbox,
            WormHitboxRig.Penetration penetration
    ) {
    }

    private record BodyContact(
            BobbitWormEntity worm,
            WormHitboxRig.ExternalRepulsion repulsion
    ) {
    }
}
