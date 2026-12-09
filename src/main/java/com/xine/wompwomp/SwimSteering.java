package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

public final class SwimSteering {
    private SwimSteering() {
    }

    public static double forwardThrustScale(Vec3 facing, Vec3 desiredHeading) {
        if (facing.lengthSqr() < 1.0E-8 || desiredHeading.lengthSqr() < 1.0E-8) {
            return 0.0;
        }
        double alignment = Math.max(0.0, Math.min(1.0,
                facing.normalize().dot(desiredHeading.normalize())));
        return alignment * alignment;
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
