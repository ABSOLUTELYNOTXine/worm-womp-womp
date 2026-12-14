package com.xine.wompwomp;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public final class WormCaptureController {
    public static final int HOLD_TICKS = 100;
    public static final int DAMAGE_INTERVAL_TICKS = 10;
    private static final double MAX_PLAYER_TETHER_SPEED = 0.28;
    private static final double PLAYER_TETHER_GAIN = 0.65;
    private static final double POSITION_EPSILON = 0.0025;
    private LivingEntity target;
    private int heldTicks;

    public void capture(BobbitWormEntity worm, LivingEntity captured) {
        if (worm == null || captured == null || !captured.isAlive()) return;
        this.target = captured;
        this.heldTicks = 0;
        worm.setHeldTargetId(captured.getId());
        WormBurrowDiagnostics.event(
                worm,
                "WormCaptureController.capture",
                "target=" + captured.getUUID()
                        + " id=" + captured.getId()
                        + " pos=" + WormBurrowDiagnostics.formatVector(captured.position())
                        + " vel=" + WormBurrowDiagnostics.formatVector(captured.getDeltaMovement())
                        + " box=" + WormBurrowDiagnostics.formatBounds(captured.getBoundingBox())
        );
    }

    public boolean tick(BobbitWormEntity worm) {
        LivingEntity held = this.target;
        if (held == null) return false;
        if (!held.isAlive() || held.isRemoved()) return true;
        Vec3 desiredOrigin = desiredTargetOrigin(worm, held);
        if (held instanceof Player player) {
            player.setDeltaMovement(playerTetherVelocity(player.position(), desiredOrigin));
        } else {
            held.setPos(desiredOrigin.x, desiredOrigin.y, desiredOrigin.z);
            held.setDeltaMovement(Vec3.ZERO);
        }
        held.fallDistance = 0.0F;
        this.heldTicks++;
        if (this.heldTicks % DAMAGE_INTERVAL_TICKS == 0) worm.applyBurrowHoldDamage(held);
        return this.heldTicks >= HOLD_TICKS;
    }

    public void tickPlayerTether(BobbitWormEntity worm, Player player) {
        if (this.target != player || !player.isAlive() || player.isRemoved()) return;
        player.setDeltaMovement(playerTetherVelocity(
                player.position(), desiredTargetOrigin(worm, player)));
        player.fallDistance = 0.0F;
    }

    public UUID release(BobbitWormEntity worm, Vec3 heading) {
        LivingEntity released = this.target;
        UUID releasedId = released == null ? null : released.getUUID();
        if (released != null && released.isAlive() && !released.isRemoved()) {
            Vec3 direction = heading == null || heading.lengthSqr() < 1.0E-8
                    ? Vec3.ZERO : heading.normalize().scale(0.04);
            released.setDeltaMovement(direction.add(0.0, -0.06, 0.0));
            released.fallDistance = 0.0F;
        }
        WormBurrowDiagnostics.event(
                worm,
                "WormCaptureController.release",
                "target=" + releasedId
                        + " heldTicks=" + this.heldTicks
                        + " heading=" + WormBurrowDiagnostics.formatVector(heading)
                        + " releasedPos=" + (released == null
                                ? "none" : WormBurrowDiagnostics.formatVector(released.position()))
        );
        this.target = null;
        this.heldTicks = 0;
        worm.setHeldTargetId(-1);
        return releasedId;
    }

    public void reset(BobbitWormEntity worm) {
        this.target = null;
        this.heldTicks = 0;
        worm.setHeldTargetId(-1);
    }

    public boolean isHolding() { return this.target != null; }
    public boolean isHolding(LivingEntity candidate) { return candidate != null && this.target == candidate; }
    public LivingEntity target() { return this.target; }
    public int heldTicks() { return this.heldTicks; }

    static Vec3 playerTetherVelocity(Vec3 currentPosition, Vec3 desiredPosition) {
        Vec3 offset = desiredPosition.subtract(currentPosition);
        double distance = offset.length();
        if (!Double.isFinite(distance) || distance <= POSITION_EPSILON) return Vec3.ZERO;
        double speed = Math.min(MAX_PLAYER_TETHER_SPEED, distance * PLAYER_TETHER_GAIN);
        return offset.scale(speed / distance);
    }

    private static Vec3 desiredTargetOrigin(BobbitWormEntity worm, LivingEntity target) {
        return worm.heldTargetRenderPosition(1.0F).add(0.0, -target.getBbHeight() * 0.5, 0.0);
    }
}
