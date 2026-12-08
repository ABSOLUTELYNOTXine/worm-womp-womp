package com.xine.wompwomp;

import com.xine.wompwomp.registry.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.world.BiomeLoadingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import software.bernie.geckolib.core.animatable.GeoEntity;
import software.bernie.geckolib.core.animation.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

@Mod(WormWompWomp.MOD_ID)
public final class WormWompWomp {
    public static final String MOD_ID = "womp_womp";

    public WormWompWomp() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModEntities.TYPES.register(modBus);
        ModContent.ITEMS.register(modBus);
        ModContent.TABS.register(modBus);
        modBus.addListener(this::commonSetup);
        modBus.addListener(WormWompWomp::registerAttributes);
        MinecraftForge.EVENT_BUS.addListener(WormWompWomp::onBiomeLoad);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> SpawnPlacements.register(
                ModEntities.BOBBIT_WORM.get(),
                SpawnPlacements.Type.IN_WATER,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                WormEntity::checkSpawnRules
        ));
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.BOBBIT_WORM.get(), WormEntity.createAttributes().build());
    }

    private static void onBiomeLoad(BiomeLoadingEvent event) {
        Biome.BiomeCategory category = event.getCategory();
        boolean deepOcean = category == Biome.BiomeCategory.DEEP_OCEAN
                || category == Biome.BiomeCategory.DEEP_LUKEWARM_OCEAN
                || category == Biome.BiomeCategory.DEEP_COLD_OCEAN
                || category == Biome.BiomeCategory.DEEP_FROZEN_OCEAN;
        if (deepOcean) {
            event.getSpawns().addSpawn(
                    MobCategory.WATER_CREATURE,
                    new MobSpawnSettings.SpawnerData(ModEntities.BOBBIT_WORM.get(), 1, 1, 1)
            );
        }
    }

    private static final class ModEntities {
        private static final DeferredRegister<EntityType<?>> TYPES =
                DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);
        private static final RegistryObject<EntityType<WormEntity>> BOBBIT_WORM = TYPES.register(
                "bobbit_worm",
                () -> EntityType.Builder.of(WormEntity::new, MobCategory.WATER_CREATURE)
                        .sized(3.5F, 4.0F)
                        .clientTrackingRange(16)
                        .updateInterval(2)
                        .build("bobbit_worm")
        );
    }

    private static final class ModContent {
        private static final DeferredRegister<Item> ITEMS =
                DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
        private static final DeferredRegister<CreativeModeTab> TABS =
                DeferredRegister.create(ForgeRegistries.CREATIVE_MODE_TABS, MOD_ID);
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

    public static final class WormEntity extends WaterAnimal implements GeoEntity {
        private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

        public WormEntity(EntityType<? extends WaterAnimal> type, Level level) {
            super(type, level);
            this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.025F, 0.08F, true);
            this.lookControl = new SmoothSwimmingLookControl(this, 10);
        }

        @Override
        protected void registerGoals() {
            this.goalSelector.addGoal(0, new FloatGoal(this));
            this.goalSelector.addGoal(1, new RandomSwimmingGoal(this, 0.9D, 50));
            this.goalSelector.addGoal(2, new RandomLookAroundGoal(this));
        }

        @Override
        protected PathNavigation createNavigation(Level level) {
            WaterBoundPathNavigation navigation = new WaterBoundPathNavigation(this, level);
            navigation.setCanFloat(true);
            return navigation;
        }

        @Override
        public MobType getMobType() {
            return MobType.WATER;
        }

        @Override
        public AABB getBoundingBoxForCulling() {
            return super.getBoundingBoxForCulling().inflate(12.0D, 6.0D, 12.0D);
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<>(this, "procedural", 0, state -> PlayState.STOP));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return this.animationCache;
        }

        public static AttributeSupplier.Builder createAttributes() {
            return Mob.createMobAttributes()
                    .add(Attributes.MAX_HEALTH, 40.0D)
                    .add(Attributes.MOVEMENT_SPEED, 0.12D)
                    .add(Attributes.FOLLOW_RANGE, 24.0D)
                    .add(Attributes.KNOCKBACK_RESISTANCE, 0.5D);
        }

        public static boolean checkSpawnRules(EntityType<WormEntity> type, ServerLevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random) {
            return pos.getY() <= -30 && level.getFluidState(pos).is(FluidTags.WATER);
        }
    }
}
