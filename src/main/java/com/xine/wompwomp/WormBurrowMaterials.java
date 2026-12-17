package com.xine.wompwomp;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

public final class WormBurrowMaterials {
    private WormBurrowMaterials() {
    }

    public static boolean isDiggable(BlockState state) {
        if (state == null) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key != null && isDiggableId(key.toString());
    }

    static boolean isDiggableId(String id) {
        return "minecraft:sand".equals(id)
                || "minecraft:red_sand".equals(id)
                || "minecraft:gravel".equals(id)
                || "minecraft:dirt".equals(id);
    }
}
