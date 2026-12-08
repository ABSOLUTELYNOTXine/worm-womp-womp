package com.xine.wompwomp;

public final class ModelValidationMain {
    private ModelValidationMain() {
    }

    public static void main(String[] args) {
        WormGeometry.validate();
        WormHitboxRig.validate();
        if (WormHitboxRig.interactionPartCount() != 45
                || WormHitboxRig.physicalPartCount() != 10) {
            throw new IllegalStateException("Unexpected interaction or physical collider count");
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

        System.out.println(
                "Worm Womp Womp model validation passed: 16 bones, 45 cubes, "
                        + segments.length + " articulated sections, interaction and physical volumes."
        );
    }
}
