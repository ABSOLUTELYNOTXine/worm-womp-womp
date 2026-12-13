package com.xine.wompwomp;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Soft terrain the worm may partially penetrate and later dig into.
 * Softness 0 = hard obstacle, 1 = fully passable diggable medium.
 */
public final class WormBurrowMaterials {
    private WormBurrowMaterials() {
    }

    public static boolean isDiggable(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        return state.is(Blocks.SAND)
                || state.is(Blocks.RED_SAND)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SUSPICIOUS_SAND)
                || state.is(Blocks.SUSPICIOUS_GRAVEL)
                || state.is(Blocks.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(BlockTags.DIRT);
    }

    /**
     * 0 = rigid, 1 = maximum softness (almost no repulsion).
     */
    public static double softness(BlockState state) {
        if (state == null || state.isAir()) {
            return 0.0;
        }
        if (state.is(Blocks.SUSPICIOUS_SAND) || state.is(Blocks.SUSPICIOUS_GRAVEL)) {
            return 0.92;
        }
        if (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(BlockTags.SAND)) {
            return 0.88;
        }
        if (state.is(Blocks.GRAVEL)) {
            return 0.82;
        }
        if (state.is(Blocks.DIRT) || state.is(BlockTags.DIRT)) {
            return 0.55;
        }
        return 0.0;
    }

    /**
     * How much of a contact correction to keep against this material.
     * Soft materials retain only a small fraction so the body can push in.
     */
    public static double correctionScale(BlockState state) {
        double soft = softness(state);
        if (soft <= 0.0) {
            return 1.0;
        }
        // soft 0.88 -> keep ~12% of the hard correction
        return Math.max(0.08, 1.0 - soft);
    }

    public static double maxAllowedPenetration(BlockState state) {
        double soft = softness(state);
        if (soft <= 0.0) {
            return 0.0;
        }
        // allow deeper sink into sand than dirt
        return 0.15 + soft * 1.10;
    }
}
