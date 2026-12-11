package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(WormWompWomp.MOD_ID)
public final class WormWompWomp {
    public static final String MOD_ID = "womp_womp";

    public WormWompWomp() {
        WormAttackNetwork.register();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModEntities.TYPES.register(modBus);
        ModContent.ITEMS.register(modBus);
        ModContent.TABS.register(modBus);
        modBus.addListener(this::commonSetup);
        modBus.addListener(WormWompWomp::registerAttributes);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            WormGeometry.validate();
            WormHitboxRig.validate();
            SpawnPlacements.register(
                    ModEntities.BOBBIT_WORM.get(),
                    SpawnPlacements.Type.IN_WATER,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    WormWompWomp::checkSpawnRules
            );
        });
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.BOBBIT_WORM.get(), BobbitWormEntity.createAttributes().build());
    }

    public static boolean checkSpawnRules(
            EntityType<BobbitWormEntity> type,
            ServerLevelAccessor level,
            MobSpawnType reason,
            BlockPos pos,
            RandomSource random
    ) {
        return pos.getY() <= -30 && level.getFluidState(pos).is(FluidTags.WATER);
    }

    public static final class ModEntities {
        private static final DeferredRegister<EntityType<?>> TYPES =
                DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);

        public static final RegistryObject<EntityType<BobbitWormEntity>> BOBBIT_WORM = TYPES.register(
                "bobbit_worm",
                () -> EntityType.Builder.of(BobbitWormEntity::new, MobCategory.WATER_CREATURE)
                        .sized(0.01F, 0.01F)
                        .clientTrackingRange(32)
                        .updateInterval(1)
                        .build("bobbit_worm")
        );
    }

    private static final class ModContent {
        private static final DeferredRegister<Item> ITEMS =
                DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
        private static final DeferredRegister<CreativeModeTab> TABS =
                DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

        private static final RegistryObject<Item> BOBBIT_WORM_SPAWN_EGG = ITEMS.register(
                "bobbit_worm_spawn_egg",
                () -> new ForgeSpawnEggItem(ModEntities.BOBBIT_WORM, 0x33242A, 0x12EFFF, new Item.Properties())
        );

        private static final RegistryObject<CreativeModeTab> MAIN_TAB = TABS.register(
                "main",
                () -> CreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.womp_womp.main"))
                        .icon(() -> new ItemStack(BOBBIT_WORM_SPAWN_EGG.get()))
                        .displayItems((parameters, output) -> output.accept(BOBBIT_WORM_SPAWN_EGG.get()))
                        .build()
        );
    }
}
