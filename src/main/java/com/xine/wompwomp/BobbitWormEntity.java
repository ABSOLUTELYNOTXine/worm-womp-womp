package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class BobbitWormEntity extends WaterAnimal {
    private static final net.minecraft.network.syncher.EntityDataAccessor<CompoundTag> MOTION_SYNC =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BobbitWormEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG
            );

    private static final double SWIM_SPEED = 0.16;
    private static final double MAX_SPEED = 0.19;
    private static final double CRAWL_SPEED = 0.064;
    private static final double MAX_CRAWL_SPEED = 0.082;
    private final WormMotion motion = new WormMotion();
    private WormIndividuality individuality;
    private java.util.UUID individualityUuid;
    private boolean individualityStateInitialized;
    private WormHitboxRig.CollisionSnapshot collisionSnapshot = WormHitboxRig.CollisionSnapshot.empty();

    private SwimState swimState = SwimState.IDLE;
    private int stateTicks = 0;
    private Vec3 swimTarget;
    private List<Vec3> swimPath = List.of();
    private SwimPathFollower swimPathFollower;
    private int swimPathSegment;
    private double swimPathProgress;
    private Vec3 swimCourseHeading = Vec3.ZERO;
    private int courseDirection;
    private int swimRouteSequence;
    private int blockedTicks;
    private int missingFloorTicks;
    private int waterEscapeCooldownTicks;
    private int crawlRouteScanTicks;
    private int obstacleBashCooldownTicks;
    private int obstacleBashTicks;
    private int obstacleBashHits;
    private List<BlockPos> obstacleBashTargets = List.of();
    private BashPhase obstacleBashPhase = BashPhase.NONE;
    private float crawlBlend;
    private float yawVelocity;
    private float pitchVelocity;
    private boolean confined;
    private int confinedTicks;

    public BobbitWormEntity(EntityType<? extends WaterAnimal> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(MOTION_SYNC, new CompoundTag());
    }

    @Override
    protected void registerGoals() {
    }

    @Override
    public void travel(Vec3 travelVector) {
    }

    @Override
    public void tick() {
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);

        if (this.level().isClientSide) {
            this.motion.readSyncData(this.entityData.get(MOTION_SYNC));
            return;
        }

        if (!this.isAlive()) {
            return;
        }

        this.initializeIndividualMovement();
        if (this.waterEscapeCooldownTicks > 0) this.waterEscapeCooldownTicks--;
        if (this.crawlRouteScanTicks > 0) this.crawlRouteScanTicks--;
        if (this.obstacleBashCooldownTicks > 0) this.obstacleBashCooldownTicks--;
        this.tickSwimBehavior();
        this.updateConfinedState();
        float targetCrawlBlend = this.swimState == SwimState.CRAWLING ? 1.0F : 0.0F;
        this.crawlBlend = approach(this.crawlBlend, targetCrawlBlend, 0.05F);
        this.motion.tickServer(
                this,
                this.swimState == SwimState.SWIMMING,
                this.swimState == SwimState.CRAWLING,
                this.crawlBlend
        );
        if (!this.confined) {
            WormHitboxRig.resolveSelfContacts(this, this.motion);
        }
        WormHitboxRig.resolveBlockContacts(this, this.motion);
        this.collisionSnapshot = WormHitboxRig.scan(this);
        this.entityData.set(MOTION_SYNC, this.motion.writeSyncData(this));
    }

    // NOTE: remainder of class is large — this upload is incomplete marker
}
