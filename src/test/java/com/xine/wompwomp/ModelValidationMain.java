package com.xine.wompwomp;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ModelValidationMain {
    private ModelValidationMain() {
    }

    public static void main(String[] args) throws IOException {
        WormGeometry.validate();
        WormHitboxRig.validate();
        WormHitboxRig.validateSelfCollisionMath();
        validateContactResponse();
        validateSpringResponse();
        validateFlexibleContactTorque();
        validateSmoothMovement();
        validateBodyCurlLimit();
        if (WormMotion.springJointCount() != 7) {
            throw new IllegalStateException("Expected six independently simulated feeler joints and a spring tail tip");
        }
        validateCollisionSnapshot();
        if (WormHitboxRig.groupCount() != 7
                || WormHitboxRig.interactionPartCount() != 45
                || WormHitboxRig.physicalPartCount() != 45) {
            throw new IllegalStateException("Expected seven model groups and 45 shared per-cube OBBs");
        }

        String[] segments = {
                "head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"
        };
        for (String segment : segments) {
            int node = WormMotion.nodeIndexForBone(segment);
            int contactNode = WormMotion.contactNodeIndexForBone(segment);
            if (node < 0 || contactNode < 0) {
                throw new IllegalStateException("Missing node mapping for " + segment);
            }
            if (!segment.equals("head") && WormMotion.linkIndexForBone(segment) < 0) {
                throw new IllegalStateException("Missing link mapping for " + segment);
            }
        }

        if (WormGeometry.model().textureWidth() != 512
                || WormGeometry.model().textureHeight() != 512) {
            throw new IllegalStateException("Unexpected base texture size");
        }

        String[] texturePaths = {
                "/assets/womp_womp/textures/entity/bobbit_worm.png",
                "/assets/womp_womp/textures/entity/bobbit_worm_glowmask.png"
        };
        StringBuilder textureErrors = new StringBuilder();
        for (String texturePath : texturePaths) {
            try {
                validateTexture(texturePath);
            } catch (IOException | RuntimeException failure) {
                if (textureErrors.length() > 0) {
                    textureErrors.append("; ");
                }
                textureErrors.append(texturePath).append(": ").append(failure.getMessage());
            }
        }
        if (textureErrors.length() > 0) {
            throw new IllegalStateException("Texture validation failed: " + textureErrors);
        }

        System.out.println(
                "Worm Womp Womp model validation passed: 23 bones, 45 cubes, seven shared segment-pose groups, 45 oriented hitboxes, stable contact response, articulated spring joints, OBB self-collision and immutable snapshots, "
                        + segments.length + " articulated sections, and two readable 512x512 PNG textures."
        );
    }

    private static void validateContactResponse() {
        Vec3 normal = new Vec3(0.0, 1.0, 0.0);
        Vec3 inward = WormMotion.resolveContactVelocity(new Vec3(0.0, -1.0, 0.0), normal);
        Vec3 tangent = WormMotion.resolveContactVelocity(new Vec3(2.0, 0.0, 0.0), normal);
        Vec3 outward = WormMotion.resolveContactVelocity(new Vec3(0.0, 1.0, 0.0), normal);

        Vec3 compliantInward = WormMotion.resolveContactVelocity(
                new Vec3(0.0, -1.0, 0.0), normal, 1.0
        );
        Vec3 compliantTangent = WormMotion.resolveContactVelocity(
                new Vec3(2.0, 0.0, 0.0), normal, 1.0
        );

        if (Math.abs(inward.y - 0.025) > 1.0E-8
                || Math.abs(tangent.x - 1.68) > 1.0E-8
                || Math.abs(outward.y - 1.0) > 1.0E-8
                || Math.abs(compliantInward.y - 0.00625) > 1.0E-8
                || Math.abs(compliantTangent.x - 1.0) > 1.0E-8) {
            throw new IllegalStateException("Segment contact compliance, friction or restitution changed unexpectedly");
        }
    }

    private static void validateSpringResponse() {
        Vec3 angle = new Vec3(0.48, -0.22, 0.16);
        Vec3 velocity = Vec3.ZERO;
        for (int i = 0; i < 120; i++) {
            WormMotion.SpringState state = WormMotion.stepSpring(
                    angle, velocity, Vec3.ZERO, 0.075, 0.42, 1.05
            );
            angle = state.angle();
            velocity = state.velocity();
        }
        if (angle.length() > 0.002 || velocity.length() > 0.002) {
            throw new IllegalStateException("Damped feeler spring did not return smoothly to its rest pose");
        }

        WormMotion.SpringState flexibleResponse = WormMotion.stepSpring(
                Vec3.ZERO,
                new Vec3(0.25, 0.0, 0.0),
                Vec3.ZERO,
                0.075,
                0.42,
                1.05
        );
        if (flexibleResponse.angle().x < 0.16) {
            throw new IllegalStateException("Feeler spring is still too stiff to yield to contact");
        }

        WormMotion.SpringState bounded = WormMotion.stepSpring(
                Vec3.ZERO,
                new Vec3(2.0, -2.0, 2.0),
                Vec3.ZERO,
                0.075,
                0.42,
                1.05
        );
        if (Math.abs(bounded.angle().x) > 1.05
                || Math.abs(bounded.angle().y) > 1.05
                || Math.abs(bounded.angle().z) > 1.05) {
            throw new IllegalStateException("Spring joint exceeded its configured articulation limit");
        }
    }

    private static void validateFlexibleContactTorque() {
        Vec3 outwardTorque = WormMotion.contactTorque(
                new Vec3(1.0, 0.0, 0.0),
                Vec3.ZERO,
                new org.joml.Quaternionf(),
                new Vec3(0.0, 1.0, 0.0)
        );
        Vec3 reversedTorque = WormMotion.contactTorque(
                new Vec3(1.0, 0.0, 0.0),
                Vec3.ZERO,
                new org.joml.Quaternionf(),
                new Vec3(0.0, -1.0, 0.0)
        );
        if (Math.abs(outwardTorque.z - 1.0) > 1.0E-6
                || Math.abs(reversedTorque.z + 1.0) > 1.0E-6) {
            throw new IllegalStateException("Flexible appendage contact torque is not directed away from the contact force");
        }
    }

    private static void validateSmoothMovement() {
        float firstTurnStep = WormMotion.smoothTurnVelocity(0.0F, 90.0F, 2.8F, 0.34F);
        float brakingStep = WormMotion.smoothTurnVelocity(1.0F, -60.0F, 2.8F, 0.34F);
        Vec3 accelerated = WormMotion.approachVelocity(Vec3.ZERO, new Vec3(1.0, 0.0, 0.0), 0.0065);
        Vec3 braked = WormMotion.approachVelocity(new Vec3(0.1, 0.0, 0.0), Vec3.ZERO, 0.0075);
        Vec3[] body = {
                Vec3.ZERO,
                new Vec3(-1.0, 0.0, 0.0),
                new Vec3(2.0, 0.0, 0.0),
                new Vec3(1.0, 0.0, -1.0),
                new Vec3(0.0, 0.0, -2.0),
                new Vec3(-1.0, 0.0, -2.5)
        };
        Vec3 avoided = WormMotion.avoidSelfHeading(Vec3.ZERO, new Vec3(1.0, 0.0, 0.0), body);
        Vec3 limitedBend = WormMotion.limitBendDirection(
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(-1.0, 0.0, 0.0),
                Math.toRadians(72.0)
        );
        if (firstTurnStep <= 0.0F || firstTurnStep > 0.34F
                || brakingStep >= 1.0F
                || Math.abs(accelerated.x - 0.0065) > 1.0E-8
                || Math.abs(braked.x - 0.0925) > 1.0E-8
                || avoided.x >= 0.98
                || limitedBend.x < Math.cos(Math.toRadians(72.0)) - 1.0E-6) {
            throw new IllegalStateException("Smooth steering, acceleration or self-avoidance constraints failed");
        }
    }

    private static void validateBodyCurlLimit() {
        Vec3 backward = new Vec3(0.0, 0.0, -1.0);
        Vec3 naturalCurve = new Vec3(Math.sin(Math.toRadians(58.0)), 0.0,
                -Math.cos(Math.toRadians(58.0)));
        Vec3 preserved = WormMotion.limitBodyCurl(
                backward, naturalCurve, 1
        );
        Vec3 foldedBack = new Vec3(0.0, 0.0, 1.0);
        Vec3 limitedTail = WormMotion.limitBodyCurl(
                backward, foldedBack, 5
        );
        double preservedAngle = Math.acos(Math.max(-1.0, Math.min(1.0,
                preserved.dot(backward)));
        double tailAngle = Math.acos(Math.max(-1.0, Math.min(1.0,
                limitedTail.dot(backward)));
        double tailLimit = Math.toRadians(118.0);
        if (preservedAngle < Math.toRadians(57.9)
                || preservedAngle > Math.toRadians(58.1)
                || tailAngle > tailLimit + 1.0E-6
                || tailAngle < tailLimit - 1.0E-4) {
            throw new IllegalStateException("Natural body curvature was flattened or allowed to fold into a curl");
        }
    }

    private static void validateCollisionSnapshot() {
        List<WormHitboxRig.WorldHitbox> backing = new ArrayList<>();
        WormHitboxRig.CollisionSnapshot snapshot = new WormHitboxRig.CollisionSnapshot(
                backing,
                new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
                12
        );
        backing.add(null);
        if (!snapshot.hitboxes().isEmpty() || snapshot.tick() != 12) {
            throw new IllegalStateException("Collision snapshot was not detached from its mutable source list");
        }

        try {
            snapshot.hitboxes().add(null);
            throw new IllegalStateException("Collision snapshot hitbox list is mutable");
        } catch (UnsupportedOperationException expected) {
        }
    }

    private static void validateTexture(String path) throws IOException {
        try (InputStream input = ModelValidationMain.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing texture resource: " + path);
            }
            BufferedImage image = ImageIO.read(input);
            if (image == null || image.getWidth() != 512 || image.getHeight() != 512) {
                throw new IllegalStateException("Invalid or unreadable 512x512 texture: " + path);
            }
        }
    }
}
