package com.xine.wompwomp;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

public final class ModelValidationMain {
    private ModelValidationMain() {
    }

    public static void main(String[] args) throws IOException {
        WormGeometry.validate();
        WormHitboxRig.validate();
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
                "Worm Womp Womp model validation passed: 16 bones, 45 cubes, seven shared segment-pose groups, 45 oriented hitboxes, "
                        + segments.length + " articulated sections, and two readable 512x512 PNG textures."
        );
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
