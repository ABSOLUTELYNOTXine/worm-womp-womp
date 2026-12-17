package com.xine.wompwomp;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class WormBurrowMaterials {
    private WormBurrowMaterials() {
    }

    public static boolean isDiggable(BlockState state) {
        return state != null && (
                state.is(Blocks.SAND)
                        || state.is(Blocks.RED_SAND)
                        || state.is(Blocks.GRAVEL)
                        || state.is(Blocks.DIRT)
        );
    }
}
