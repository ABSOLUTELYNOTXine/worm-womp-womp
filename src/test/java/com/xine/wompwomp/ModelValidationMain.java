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
                    angle, velocity, Vec3.ZERO, 0.118, 0.77, 0.82
            );
            angle = state.angle();
            velocity = state.velocity();
        }
        if (angle.length() > 0.002 || velocity.length() > 0.002) {
            throw new IllegalStateException("Damped feeler spring did not return smoothly to its rest pose");
        }

        WormMotion.SpringState bounded = WormMotion.stepSpring(
                Vec3.ZERO,
                new Vec3(2.0, -2.0, 2.0),
                Vec3.ZERO,
                0.118,
                0.77,
                0.82
        );
        if (Math.abs(bounded.angle().x) > 0.82
                || Math.abs(bounded.angle().y) > 0.82
                || Math.abs(bounded.angle().z) > 0.82) {
            throw new IllegalStateException("Spring joint exceeded its configured articulation limit");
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
