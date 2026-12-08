package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

public final class SwimSteering {
    private static final double MAX_THRUST_ANGLE = Math.toRadians(35.0);
    private static final double MIN_THRUST_ALIGNMENT = Math.cos(MAX_THRUST_ANGLE);

    private SwimSteering() {
    }

    public static boolean canThrustToward(Vec3 facing, Vec3 desiredHeading) {
        if (facing.lengthSqr() < 1.0E-8 || desiredHeading.lengthSqr() < 1.0E-8) {
            return false;
        }
        return facing.normalize().dot(desiredHeading.normalize()) >= MIN_THRUST_ALIGNMENT;
    }

    public static Vec3 constrainVelocityToForward(Vec3 velocity, Vec3 facing) {
        if (facing.lengthSqr() < 1.0E-8) {
            return Vec3.ZERO;
        }
        Vec3 forward = facing.normalize();
        double forwardSpeed = Math.max(0.0, velocity.dot(forward));
        return forward.scale(forwardSpeed);
    }
}
