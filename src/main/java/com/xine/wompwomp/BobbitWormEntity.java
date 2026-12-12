package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
    private static final double SWIM_VERTICAL_GAIN = 0.035;
    private static final double MAX_SWIM_VERTICAL_SPEED = 0.055;
    private static final double SWIM_VERTICAL_ACCELERATION = 0.006;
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
    private BurrowPhase burrowPhase = BurrowPhase.NONE;
    private BlockPos burrowCenter;
    private boolean deepBurrow;
    private int burrowDigLayer;
    private int burrowPhaseTicks;
    private int burrowSearchCooldownTicks;
    private int burrowAttackCooldownTicks;
    private int burrowNightSegments = 2;
    private boolean burrowNightExtended;
    private boolean burrowBiteApplied;
    private double burrowHeadOffset;
    private double burrowBaseHeadOffset;
    private double burrowTargetHeadOffset;
    private float burrowEntryBlend;
    private Vec3 burrowEntryHeading = Vec3.ZERO;
    private LivingEntity burrowAttackTarget;
    private float jawTuckBlend = 1.0F;
    private float jawCloseBlend;
    private float maxillaTuckBlend = 1.0F;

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
        if (this.burrowSearchCooldownTicks > 0) this.burrowSearchCooldownTicks--;
        if (this.burrowAttackCooldownTicks > 0) this.burrowAttackCooldownTicks--;

        if (this.burrowPhase == BurrowPhase.NONE) {
            this.tickSwimBehavior();
        } else {
            this.tickBurrowBehavior();
        }

        boolean burrowedPose = this.burrowPhase != BurrowPhase.NONE
                && this.burrowPhase != BurrowPhase.DIGGING;
        boolean crawling = !burrowedPose
                && (this.swimState == SwimState.CRAWLING || this.burrowPhase == BurrowPhase.DIGGING);
        this.crawlBlend = crawling
                ? approach(this.crawlBlend, 1.0F, 0.05F)
                : 0.0F;

        if (!crawling) {
            this.pitchVelocity = 0.0F;
            if (!burrowedPose) this.setXRot(0.0F);
        }

        this.updateMandiblePose();
        if (burrowedPose) {
            this.motion.tickBurrowServer(
                    this,
                    this.burrowHeading(),
                    this.jawTuckBlend,
                    this.jawCloseBlend,
                    this.maxillaTuckBlend
            );
        } else {
            this.motion.setMandiblePose(
                    this.jawTuckBlend,
                    this.jawCloseBlend,
                    this.maxillaTuckBlend
            );
            this.motion.tickServer(
                    this,
                    this.burrowPhase == BurrowPhase.NONE && this.swimState == SwimState.SWIMMING,
                    crawling,
                    this.crawlBlend
            );
        }
        if (!this.isInBurrow()) {
            WormHitboxRig.resolveSelfContacts(this, this.motion);
        }
        WormHitboxRig.resolveBlockContacts(this, this.motion);
        this.collisionSnapshot = WormHitboxRig.scan(this);
        this.entityData.set(MOTION_SYNC, this.motion.writeSyncData(this));
    }

    private void tickSwimBehavior() {
        if (this.swimState != SwimState.CRAWLING && this.waterEscapeCooldownTicks <= 0) {
            WormSeafloorPathfinder.FloorSample nearbyFloor =
                    WormSeafloorPathfinder.findFloorNearPosition(this, this.position(), 10.0);
            if (nearbyFloor != null) {
                double floorGap = this.position().y - nearbyFloor.anchor().y;
                if (floorGap >= -0.15 && floorGap <= 0.55) {
                    this.enterCrawling();
                }
            }
        }

        if (this.swimState == SwimState.CRAWLING) {
            this.tickSeafloorBehavior();
            return;
        }

        if (this.swimState == SwimState.IDLE) {
            if (this.stateTicks > 0) {
                this.stateTicks--;
            }
            Vec3 drift = this.getDeltaMovement().scale(0.88);
            if (drift.lengthSqr() < 0.000004) {
                drift = Vec3.ZERO;
            }
            this.setDeltaMovement(drift);
            this.move(MoverType.SELF, drift);

            if (this.stateTicks <= 0 && !this.startWaterRoute()) {
                this.stateTicks = 12 + this.random.nextInt(13);
            }
            return;
        }

        SwimPathFollower.Sample pathSample = this.advanceSwimPath(this.individuality().swimLookAhead());
        if (pathSample.complete()) {
            if (!this.startWaterRoute()) {
                this.beginIdle();
            }
            return;
        }

        this.swimTarget = pathSample.lookAheadTarget();
        Vec3 toTarget = this.swimTarget.subtract(this.position());
        if (toTarget.lengthSqr() < 1.0E-8) {
            this.beginIdle();
            return;
        }

        Vec3 horizontalTarget = new Vec3(toTarget.x, 0.0, toTarget.z);
        Vec3 desiredHeading;
        if (horizontalTarget.lengthSqr() > 1.0E-8) {
            desiredHeading = this.motion.avoidSelfHeading(this, horizontalTarget.normalize());
        } else {
            Vec3 currentHeading = this.getLookAngle();
            desiredHeading = new Vec3(currentHeading.x, 0.0, currentHeading.z);
            if (desiredHeading.lengthSqr() < 1.0E-8) {
                desiredHeading = new Vec3(0.0, 0.0, -1.0);
            } else {
                desiredHeading = desiredHeading.normalize();
            }
        }
        this.turnToward(desiredHeading, false);
        Vec3 heading = this.getLookAngle();
        heading = new Vec3(heading.x, 0.0, heading.z);
        if (heading.lengthSqr() < 1.0E-8) {
            heading = desiredHeading;
        } else {
            heading = heading.normalize();
        }

        double thrustScale = SwimSteering.forwardThrustScale(heading, desiredHeading);
        Vec3 desiredHorizontalVelocity = heading.scale(
                SWIM_SPEED * this.individuality().swimSpeedScale() * thrustScale
        );
        Vec3 horizontalVelocity = WormMotion.approachVelocity(
                new Vec3(this.getDeltaMovement().x, 0.0, this.getDeltaMovement().z),
                desiredHorizontalVelocity,
                thrustScale > 0.02 ? 0.009 : 0.016
        );
        horizontalVelocity = SwimSteering.constrainVelocityToForward(horizontalVelocity, heading);

        double desiredVerticalVelocity = Mth.clamp(
                toTarget.y * SWIM_VERTICAL_GAIN,
                -MAX_SWIM_VERTICAL_SPEED,
                MAX_SWIM_VERTICAL_SPEED
        );
        double currentVerticalVelocity = this.getDeltaMovement().y;
        double verticalVelocity = currentVerticalVelocity + Mth.clamp(
                desiredVerticalVelocity - currentVerticalVelocity,
                -SWIM_VERTICAL_ACCELERATION,
                SWIM_VERTICAL_ACCELERATION
        );
        Vec3 velocity = new Vec3(horizontalVelocity.x, verticalVelocity, horizontalVelocity.z);
        double maximumSwimSpeed = MAX_SPEED * this.individuality().swimSpeedScale();
        if (velocity.length() > maximumSwimSpeed) velocity = velocity.normalize().scale(maximumSwimSpeed);

        Vec3 nextPosition = this.position().add(velocity);
        if (!WormWaterPathfinder.isNavigable(this, nextPosition)) {
            this.blockedTicks++;
            this.setDeltaMovement(WormMotion.approachVelocity(
                    this.getDeltaMovement(),
                    Vec3.ZERO,
                    0.016
            ));
            if (this.blockedTicks >= 16 && !this.startWaterRoute()) {
                this.beginIdle();
            }
            return;
        }

        this.blockedTicks = 0;
        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private boolean tryBeginBurrow() {
        if (this.burrowSearchCooldownTicks > 0 || !(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        this.burrowSearchCooldownTicks = 240;

        WormSeafloorPathfinder.FloorSample floor =
                WormSeafloorPathfinder.findFloorNearPosition(this, this.position(), 3.0);
        if (floor == null) {
            return false;
        }

        BlockPos topBlock = new BlockPos(
                Mth.floor(floor.anchor().x),
                Mth.floor(floor.surfaceY() - 1.0E-3),
                Mth.floor(floor.anchor().z)
        );
        if (!WormBurrowController.canDigColumn(serverLevel, topBlock)) {
            return false;
        }

        long variantSeed = this.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(this.getUUID().getLeastSignificantBits(), 17)
                ^ (long) this.swimRouteSequence * 0x9E3779B97F4A7C15L;
        this.deepBurrow = (variantSeed & 1L) != 0L;
        this.burrowNightSegments = (variantSeed & 2L) == 0L ? 2 : 3;
        this.burrowCenter = topBlock;
        this.burrowDigLayer = 0;
        this.burrowPhaseTicks = 0;
        this.burrowNightExtended = false;
        this.burrowBiteApplied = false;
        this.burrowAttackTarget = null;
        this.burrowBaseHeadOffset = this.deepBurrow ? -3.0 : 1.2;
        this.burrowHeadOffset = 1.2;
        this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
        this.burrowEntryBlend = 0.0F;
        Vec3 look = this.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0, look.z);
        if (horizontal.lengthSqr() < 1.0E-8) {
            double yaw = Math.toRadians(this.getYRot());
            horizontal = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        this.burrowEntryHeading = horizontal.normalize();
        this.burrowPhase = BurrowPhase.DIGGING;
        this.swimState = SwimState.CRAWLING;
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        this.obstacleBashPhase = BashPhase.NONE;
        this.obstacleBashTargets = List.of();
        this.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private void tickBurrowBehavior() {
        if (this.burrowCenter == null) {
            this.finishBurrowExit();
            return;
        }

        switch (this.burrowPhase) {
            case DIGGING -> this.tickBurrowDigging();
            case ENTERING -> this.tickBurrowEntering();
            case RESTING -> this.tickBurrowResting();
            case STRIKING -> this.tickBurrowStrike();
            case EXITING -> this.tickBurrowExiting();
            default -> {
            }
        }
        this.setDeltaMovement(Vec3.ZERO);
    }

    private void tickBurrowDigging() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (++this.burrowPhaseTicks < 4) {
            return;
        }
        this.burrowPhaseTicks = 0;
        int depth = this.burrowDigLayer;
        if (!WormBurrowController.digLayer(serverLevel, this.burrowCenter, depth)) {
            this.burrowPhase = BurrowPhase.NONE;
            this.burrowCenter = null;
            this.burrowSearchCooldownTicks = 200;
            this.startSeafloorRoute();
            return;
        }

        this.burrowDigLayer++;
        if (this.burrowDigLayer >= WormBurrowController.SHAFT_DEPTH) {
            this.burrowPhase = BurrowPhase.ENTERING;
            this.burrowPhaseTicks = 0;
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.burrowEntryBlend = 0.0F;
        }
    }

    private void tickBurrowEntering() {
        this.burrowPhaseTicks++;
        this.burrowEntryBlend = approach(this.burrowEntryBlend, 1.0F, 0.055F);
        this.burrowHeadOffset = approach(
                this.burrowHeadOffset,
                this.burrowTargetHeadOffset,
                0.095
        );
        this.updateBurrowPosition();
        if (this.burrowEntryBlend >= 1.0F
                && Math.abs(this.burrowHeadOffset - this.burrowTargetHeadOffset) < 0.02) {
            this.burrowPhase = BurrowPhase.RESTING;
            this.burrowPhaseTicks = 0;
            this.burrowHeadOffset = this.burrowBaseHeadOffset;
            this.updateBurrowPosition();
        }
    }

    private void tickBurrowResting() {
        if (++this.burrowPhaseTicks >= 20) {
            this.burrowPhaseTicks = 0;
            if (!WormBurrowController.isBurrowClear(this.level(), this.burrowCenter)
                    || !WormBurrowController.hasWallIntegrity(this.level(), this.burrowCenter)) {
                this.burrowPhase = BurrowPhase.EXITING;
                this.burrowTargetHeadOffset = 1.2;
                this.burrowAttackTarget = null;
                this.burrowNightExtended = false;
                return;
            }
            this.updateNightBurrowPose();
        }

        this.burrowHeadOffset = approach(
                this.burrowHeadOffset,
                this.burrowTargetHeadOffset,
                0.035
        );
        this.updateBurrowPosition();

        if (this.burrowAttackCooldownTicks <= 0) {
            LivingEntity target = this.findBurrowTarget();
            if (target != null) {
                this.burrowAttackTarget = target;
                this.burrowBiteApplied = false;
                this.burrowAttackCooldownTicks = 100;
                this.burrowPhase = BurrowPhase.STRIKING;
                this.burrowPhaseTicks = 0;
                this.burrowTargetHeadOffset = this.deepBurrow ? 1.2 : this.burrowHeadOffset;
                this.burrowNightExtended = false;
            }
        }
    }

    private void updateNightBurrowPose() {
        long dayTime = this.level().getDayTime() % 24000L;
        boolean night = dayTime >= 13000L && dayTime < 23000L;
        if (night && !this.burrowNightExtended) {
            int segments = this.burrowNightSegments;
            if (!WormBurrowController.hasWaterClearance(this.level(), this.burrowCenter, segments)
                    && segments == 3
                    && WormBurrowController.hasWaterClearance(this.level(), this.burrowCenter, 2)) {
                segments = 2;
            }
            if (WormBurrowController.hasWaterClearance(this.level(), this.burrowCenter, segments)) {
                this.burrowNightSegments = segments;
                this.burrowTargetHeadOffset = 1.2
                        + (segments - 1) * WormMotion.REST_LENGTH;
                this.burrowNightExtended = true;
            }
        } else if (night && this.burrowNightExtended
                && !WormBurrowController.hasWaterClearance(
                        this.level(), this.burrowCenter, this.burrowNightSegments)) {
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.burrowNightExtended = false;
        } else if (!night && this.burrowNightExtended) {
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.burrowNightExtended = false;
        }
    }

    private LivingEntity findBurrowTarget() {
        Vec3 mouth = this.burrowJawPosition();
        Vec3 opening = this.burrowMouthPosition();
        AABB searchBounds = new AABB(
                mouth.x - 4.0, mouth.y - 2.5, mouth.z - 4.0,
                mouth.x + 4.0, mouth.y + 4.0, mouth.z + 4.0
        );
        LivingEntity nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (LivingEntity candidate : this.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBounds,
                target -> target != this && target.isAlive()
                        && !(target instanceof BobbitWormEntity)
        )) {
            double distance = candidate.position().distanceToSqr(mouth);
            if (distance > 20.25 || distance >= nearestDistance) {
                continue;
            }
            if (candidate instanceof Player player && !this.isPlayerLookingIntoBurrow(player, opening)) {
                continue;
            }
            if (!this.hasClearViewToBurrow(candidate, opening)) {
                continue;
            }
            nearest = candidate;
            nearestDistance = distance;
        }
        return nearest;
    }

    private boolean isPlayerLookingIntoBurrow(Player player, Vec3 mouth) {
        Vec3 toMouth = mouth.subtract(player.getEyePosition());
        if (toMouth.lengthSqr() < 1.0E-8) {
            return true;
        }
        return player.getViewVector(1.0F).normalize().dot(toMouth.normalize()) >= 0.20;
    }

    private boolean hasClearViewToBurrow(LivingEntity observer, Vec3 mouth) {
        Vec3 eye = observer.getEyePosition();
        BlockHitResult hit = this.level().clip(new ClipContext(
                eye,
                mouth,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                observer
        ));
        return hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(mouth) <= 0.20;
    }

    private void tickBurrowStrike() {
        this.burrowPhaseTicks++;
        if (this.deepBurrow && this.burrowPhaseTicks <= 5 && this.burrowHeadOffset < 1.2) {
            this.burrowHeadOffset = approach(this.burrowHeadOffset, 1.2, 0.95);
            this.updateBurrowPosition();
        }

        if (this.burrowPhaseTicks >= 5 && this.burrowPhaseTicks <= 8) {
            this.jawCloseBlend = approach(this.jawCloseBlend, 1.0F, 0.34F);
        }
        if (this.burrowPhaseTicks == 8 && !this.burrowBiteApplied) {
            this.applyBurrowBite();
            this.burrowBiteApplied = true;
        }
        if (this.burrowPhaseTicks > 9) {
            this.jawCloseBlend = approach(this.jawCloseBlend, 0.0F, 0.22F);
            if (this.deepBurrow) {
                this.burrowHeadOffset = approach(
                        this.burrowHeadOffset,
                        this.burrowBaseHeadOffset,
                        0.55
                );
                this.updateBurrowPosition();
            }
        }
        if (this.burrowPhaseTicks >= 16) {
            this.burrowPhase = BurrowPhase.RESTING;
            this.burrowPhaseTicks = 0;
            this.burrowAttackTarget = null;
            this.burrowHeadOffset = this.burrowBaseHeadOffset;
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.updateBurrowPosition();
        }
    }

    private void applyBurrowBite() {
        LivingEntity target = this.burrowAttackTarget;
        if (target == null || !target.isAlive()) {
            return;
        }
        Vec3 jawPosition = this.burrowJawPosition();
        if (target.position().distanceToSqr(jawPosition) > 16.0) {
            return;
        }
        target.hurt(this.damageSources().mobAttack(this), 6.0F);
        Vec3 mouth = this.burrowMouthPosition();
        Vec3 pull = mouth.subtract(target.position());
        if (pull.lengthSqr() > 1.0E-6) {
            target.setDeltaMovement(target.getDeltaMovement().add(pull.normalize().scale(0.30)));
        }
    }

    private void tickBurrowExiting() {
        this.burrowEntryBlend = approach(this.burrowEntryBlend, 0.0F, 0.055F);
        this.burrowHeadOffset = approach(this.burrowHeadOffset, 1.2, 0.10);
        this.updateBurrowPosition();
        if (this.burrowEntryBlend <= 0.001F
                && Math.abs(this.burrowHeadOffset - 1.2) < 0.02) {
            this.finishBurrowExit();
        }
    }

    private void finishBurrowExit() {
        this.burrowPhase = BurrowPhase.NONE;
        this.burrowCenter = null;
        this.burrowAttackTarget = null;
        this.burrowNightExtended = false;
        this.burrowHeadOffset = 0.0;
        this.burrowTargetHeadOffset = 0.0;
        this.burrowEntryBlend = 0.0F;
        this.burrowEntryHeading = Vec3.ZERO;
        this.deepBurrow = false;
        this.swimState = SwimState.SWIMMING;
        this.waterEscapeCooldownTicks = 200;
        this.crawlBlend = 0.0F;
        this.setXRot(0.0F);
        if (!this.startWaterRoute()) {
            this.beginIdle();
        }
    }

    private void updateBurrowPosition() {
        if (this.burrowCenter == null) {
            return;
        }
        this.setPos(
                this.burrowCenter.getX() + 0.5,
                this.burrowCenter.getY() + 1.0 + this.burrowHeadOffset,
                this.burrowCenter.getZ() + 0.5
        );
    }

    private Vec3 burrowMouthPosition() {
        return this.burrowCenter == null
                ? this.position()
                : new Vec3(
                        this.burrowCenter.getX() + 0.5,
                        this.burrowCenter.getY() + 1.25,
                        this.burrowCenter.getZ() + 0.5
                );
    }

    private Vec3 burrowJawPosition() {
        return this.position().add(this.burrowHeading().scale(3.05));
    }

    private Vec3 burrowHeading() {
        Vec3 horizontal = this.burrowEntryHeading.lengthSqr() > 1.0E-8
                ? this.burrowEntryHeading.normalize()
                : new Vec3(0.0, 0.0, -1.0);
        Vec3 mixed = horizontal.scale(1.0 - this.burrowEntryBlend)
                .add(0.0, this.burrowEntryBlend, 0.0);
        return mixed.lengthSqr() < 1.0E-8 ? new Vec3(0.0, 1.0, 0.0) : mixed.normalize();
    }

    private void updateMandiblePose() {
        float tuckTarget = 1.0F;
        float closeTarget = 0.0F;
        float maxillaTarget = 1.0F;

        if (this.burrowPhase == BurrowPhase.RESTING
                && (!this.deepBurrow || this.burrowHeadOffset > 0.0)) {
            tuckTarget = 0.0F;
            maxillaTarget = 0.0F;
        } else if (this.burrowPhase == BurrowPhase.STRIKING) {
            tuckTarget = 0.0F;
            maxillaTarget = 0.0F;
            closeTarget = this.burrowPhaseTicks >= 5 && this.burrowPhaseTicks <= 9 ? 1.0F : 0.0F;
        } else if (this.burrowPhase == BurrowPhase.RESTING
                && this.burrowNightExtended) {
            tuckTarget = 0.0F;
            maxillaTarget = 0.0F;
        }

        this.jawTuckBlend = approach(this.jawTuckBlend, tuckTarget, 0.12F);
        this.jawCloseBlend = approach(this.jawCloseBlend, closeTarget, 0.25F);
        this.maxillaTuckBlend = approach(this.maxillaTuckBlend, maxillaTarget, 0.10F);
    }

    public boolean isInBurrow() {
        return this.burrowPhase != BurrowPhase.NONE
                && this.burrowPhase != BurrowPhase.DIGGING;
    }

    private void enterCrawling() {
        this.swimState = SwimState.CRAWLING;
        this.stateTicks = 0;
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        this.missingFloorTicks = 0;
        this.crawlRouteScanTicks = 0;
        Vec3 horizontalVelocity = new Vec3(
                this.getDeltaMovement().x,
                0.0,
                this.getDeltaMovement().z
        );
        this.setDeltaMovement(horizontalVelocity.scale(0.65));
        if (!this.startSeafloorRoute()) {
            this.stateTicks = 10;
        }
    }

    private void leaveSeafloor() {
        this.swimState = SwimState.SWIMMING;
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        this.missingFloorTicks = 0;
        this.crawlRouteScanTicks = 0;
        this.startWaterRoute();
    }

    private void tickSeafloorBehavior() {
        if (this.obstacleBashPhase != BashPhase.NONE) {
            this.tickObstacleBash();
            return;
        }

        WormSeafloorPathfinder.FloorSample floor =
                WormSeafloorPathfinder.findFloorNearPosition(this, this.position(), 8.0);
        if (floor == null) {
            this.missingFloorTicks++;
            this.applyCrawlMovement(Vec3.ZERO, Double.NaN, 0.008);
            if (this.missingFloorTicks >= 40) this.leaveSeafloor();
            return;
        }
        this.missingFloorTicks = 0;
        double floorAnchorY = floor.anchor().y;

        if (this.swimPathFollower != null && this.crawlRouteScanTicks <= 0) {
            this.crawlRouteScanTicks = 8;
            if (!WormSeafloorPathfinder.isRouteClearAhead(
                    this,
                    this.swimPath,
                    this.swimPathProgress
            )) {
                Vec3 currentHeading = this.getLookAngle();
                Vec3 horizontalHeading = new Vec3(currentHeading.x, 0.0, currentHeading.z);
                if (horizontalHeading.lengthSqr() > 1.0E-8) {
                    this.swimCourseHeading = horizontalHeading.normalize();
                }
                if (!this.startSeafloorRoute()) {
                    this.blockedTicks++;
                    this.stateTicks = 8;
                    if (this.blockedTicks >= 2) {
                        this.recoverFromCrawlObstacle();
                        if (this.obstacleBashPhase != BashPhase.NONE
                                || this.swimState != SwimState.CRAWLING) {
                            return;
                        }
                    }
                    this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.008);
                    return;
                }
            }
        }
        Vec3 crawlForward = this.getLookAngle();
        crawlForward = new Vec3(crawlForward.x, 0.0, crawlForward.z);
        if (crawlForward.lengthSqr() > 1.0E-8) {
            crawlForward = crawlForward.normalize();
            double[] lookAheadDistances = {0.65, 1.15, 1.65};
            for (double lookAhead : lookAheadDistances) {
                Vec3 probe = this.position().add(crawlForward.scale(lookAhead));
                double aheadAnchor = WormSeafloorPathfinder.findSupportAnchorY(
                        this, probe.x, probe.z, this.getY(), 2.5
                );
                if (!Double.isFinite(aheadAnchor)) {
                    continue;
                }
                double aheadSurface = aheadAnchor - WormSeafloorPathfinder.CRAWL_CLEARANCE_HEIGHT;
                if (WormSeafloorPathfinder.canTraverseSurfaceChange(floor.surfaceY(), aheadSurface)) {
                    floorAnchorY = WormCrawlController.leadFloorAnchorY(
                            floor.anchor().y, aheadAnchor, lookAhead
                    );
                }
            }
        }

        if (this.swimPathFollower == null) {
            if (this.stateTicks > 0) {
                this.stateTicks--;
                this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.006);
                return;
            }
            if (!this.startSeafloorRoute()) {
                this.blockedTicks++;
                this.stateTicks = 12;
                if (this.blockedTicks >= 2) {
                    this.recoverFromCrawlObstacle();
                    if (this.obstacleBashPhase != BashPhase.NONE || this.swimState != SwimState.CRAWLING) {
                        return;
                    }
                }
                this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.006);
                return;
            }
        }

        SwimPathFollower.Sample pathSample =
                this.advanceSwimPath(this.individuality().crawlLookAhead());
        if (pathSample.complete()) {
            if (this.tryBeginBurrow()) {
                return;
            }
            if (!this.startSeafloorRoute()) {
                this.swimPathFollower = null;
                this.blockedTicks++;
                this.stateTicks = 10;
                if (this.blockedTicks >= 2) {
                    this.recoverFromCrawlObstacle();
                    if (this.obstacleBashPhase != BashPhase.NONE || this.swimState != SwimState.CRAWLING) {
                        return;
                    }
                }
            }
            this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.008);
            return;
        }

        this.swimTarget = pathSample.lookAheadTarget();
        Vec3 toTarget = this.swimTarget.subtract(this.position());
        Vec3 horizontalTarget = new Vec3(toTarget.x, 0.0, toTarget.z);
        if (horizontalTarget.lengthSqr() < 1.0E-8) {
            horizontalTarget = this.getLookAngle();
            horizontalTarget = new Vec3(horizontalTarget.x, 0.0, horizontalTarget.z);
        }
        if (horizontalTarget.lengthSqr() < 1.0E-8) {
            this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.008);
            return;
        }

        double targetSurface = this.swimTarget.y - WormSeafloorPathfinder.CRAWL_CLEARANCE_HEIGHT;
        double terrainPitch = WormCrawlController.terrainPitchRadians(
                floor.surfaceY(),
                targetSurface,
                horizontalTarget.length()
        );
        Vec3 slopeHeading = new Vec3(
                horizontalTarget.x,
                Math.tan(terrainPitch) * horizontalTarget.length(),
                horizontalTarget.z
        ).normalize();
        Vec3 desiredHeading = this.motion.avoidSelfHeading(this, slopeHeading);
        this.turnToward(desiredHeading, true);
        Vec3 heading = this.getLookAngle();
        heading = new Vec3(heading.x, 0.0, heading.z);
        heading = heading.lengthSqr() < 1.0E-8 ? desiredHeading : heading.normalize();

        double thrustScale = SwimSteering.forwardThrustScale(heading, desiredHeading);
        Vec3 desiredHorizontalVelocity = heading.scale(
                CRAWL_SPEED * this.individuality().crawlSpeedScale() * thrustScale
        );
        Vec3 velocity = this.createCrawlVelocity(
                desiredHorizontalVelocity, floorAnchorY,
                thrustScale > 0.02 ? 0.006 : 0.009
        );

        if (!WormSeafloorPathfinder.isCrawlNavigable(this, this.position().add(velocity))) {
            this.blockedTicks++;
            this.applyCrawlMovement(Vec3.ZERO, floorAnchorY, 0.008);
            if (this.blockedTicks >= 8) {
                this.blockedTicks = 0;
                if (!this.startSeafloorRoute()) this.recoverFromCrawlObstacle();
            }
            return;
        }

        this.blockedTicks = 0;
        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private void recoverFromCrawlObstacle() {
        this.blockedTicks = 0;
        if (this.startWaterEscapeRoute()) return;
        if (this.beginObstacleBash()) return;
        this.swimPathFollower = null;
        this.swimPath = List.of();
        this.swimTarget = null;
        this.stateTicks = 24;
        this.setDeltaMovement(Vec3.ZERO);
    }

    private boolean beginObstacleBash() {
        if (this.obstacleBashCooldownTicks > 0) return false;
        List<BlockPos> targets = WormObstacleBreaker.findTargets(this);
        if (targets.isEmpty()) return false;
        this.obstacleBashTargets = targets;
        this.obstacleBashHits = 0;
        this.obstacleBashTicks = 0;
        this.obstacleBashPhase = BashPhase.RETREAT;
        this.swimPathFollower = null;
        this.swimPath = List.of();
        this.swimTarget = null;
        this.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private void tickObstacleBash() {
        Vec3 forward = this.getLookAngle();
        forward = new Vec3(forward.x, 0.0, forward.z);
        if (forward.lengthSqr() < 1.0E-8) {
            double yaw = Math.toRadians(this.getYRot());
            forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        } else {
            forward = forward.normalize();
        }

        if (this.obstacleBashPhase == BashPhase.RETREAT) {
            Vec3 velocity = forward.scale(-0.045);
            this.setDeltaMovement(velocity);
            this.move(MoverType.SELF, velocity);
            if (++this.obstacleBashTicks >= 7) {
                this.obstacleBashPhase = BashPhase.LUNGE;
                this.obstacleBashTicks = 0;
            }
            return;
        }

        Vec3 velocity = forward.scale(this.obstacleBashTicks == 0 ? 0.22 : 0.12);
        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
        if (++this.obstacleBashTicks >= 2) {
            this.obstacleBashHits++;
            boolean destroyed = this.applyObstacleBashImpact();
            if (this.obstacleBashHits >= 3) {
                this.finishObstacleBash(destroyed);
            } else {
                this.obstacleBashPhase = BashPhase.RETREAT;
                this.obstacleBashTicks = 0;
            }
        }
    }

    private boolean applyObstacleBashImpact() {
        if (!(this.level() instanceof ServerLevel serverLevel)) return false;
        int crackStage = WormObstacleBreaker.crackStageForImpact(this.obstacleBashHits);
        boolean destroyedAny = false;
        for (BlockPos position : this.obstacleBashTargets) {
            if (!WormObstacleBreaker.isBreakable(this, position)) {
                serverLevel.destroyBlockProgress(this.getId(), position, -1);
                continue;
            }
            if (crackStage >= 0) {
                serverLevel.destroyBlockProgress(this.getId(), position, crackStage);
            } else {
                serverLevel.destroyBlockProgress(this.getId(), position, -1);
                destroyedAny |= this.level().destroyBlock(position, true, this);
            }
        }
        return destroyedAny;
    }

    private void finishObstacleBash(boolean destroyedAny) {
        if (this.level() instanceof ServerLevel serverLevel) {
            for (BlockPos position : this.obstacleBashTargets) {
                serverLevel.destroyBlockProgress(this.getId(), position, -1);
            }
        }
        this.obstacleBashTargets = List.of();
        this.obstacleBashPhase = BashPhase.NONE;
        this.obstacleBashTicks = 0;
        this.obstacleBashHits = 0;
        this.obstacleBashCooldownTicks = 100;
        this.setDeltaMovement(Vec3.ZERO);
        if (destroyedAny && !this.startSeafloorRoute()) this.stateTicks = 24;
    }

    private boolean startWaterEscapeRoute() {
        Vec3 preferredCourse = this.swimCourseHeading;
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            Vec3 look = this.getLookAngle();
            preferredCourse = new Vec3(look.x, 0.0, look.z);
        }
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            double yaw = Math.toRadians(this.getYRot());
            preferredCourse = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        preferredCourse = preferredCourse.normalize();
        ChunkAwareCourse.Route route = WormWaterPathfinder.findEscapeRoute(this, preferredCourse);
        if (route == null || route.points().size() < 2) return false;

        this.swimState = SwimState.SWIMMING;
        this.swimPath = route.points();
        this.swimPathFollower = new SwimPathFollower(route.points());
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.swimTarget = route.points().get(1);
        Vec3 tangent = route.points().get(route.points().size() - 1)
                .subtract(route.points().get(route.points().size() - 2));
        Vec3 horizontalTangent = new Vec3(tangent.x, 0.0, tangent.z);
        this.swimCourseHeading = horizontalTangent.lengthSqr() > 1.0E-6
                ? horizontalTangent.normalize()
                : preferredCourse;
        this.waterEscapeCooldownTicks = 100;
        this.stateTicks = 0;
        this.blockedTicks = 0;
        return true;
    }

    private void applyCrawlMovement(Vec3 desiredHorizontalVelocity, double floorAnchorY, double acceleration) {
        Vec3 velocity = this.createCrawlVelocity(desiredHorizontalVelocity, floorAnchorY, acceleration);
        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private Vec3 createCrawlVelocity(Vec3 desiredHorizontalVelocity, double floorAnchorY, double acceleration) {
        Vec3 current = this.getDeltaMovement();
        Vec3 horizontal = WormMotion.approachVelocity(
                new Vec3(current.x, 0.0, current.z),
                new Vec3(desiredHorizontalVelocity.x, 0.0, desiredHorizontalVelocity.z),
                acceleration
        );
        double speed = Math.sqrt(horizontal.x * horizontal.x + horizontal.z * horizontal.z);
        double maximumSpeed = MAX_CRAWL_SPEED * this.individuality().crawlSpeedScale();
        if (speed > maximumSpeed) horizontal = horizontal.scale(maximumSpeed / speed);
        double vertical = WormCrawlController.verticalHoldVelocity(this.getY(), floorAnchorY);
        return new Vec3(horizontal.x, vertical, horizontal.z);
    }

    private boolean startSeafloorRoute() {
        Vec3 preferredCourse = this.swimCourseHeading;
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            Vec3 look = this.getLookAngle();
            preferredCourse = new Vec3(look.x, 0.0, look.z);
        }
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            double yaw = Math.toRadians(this.getYRot());
            preferredCourse = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        preferredCourse = preferredCourse.normalize();

        if (this.courseDirection == 0) {
            this.courseDirection = (this.getUUID().getLeastSignificantBits() & 1L) == 0L ? 1 : -1;
        }

        List<ChunkAwareCourse.Plan> plans = ChunkAwareCourse.createCrawlPlans(
                this.position(),
                preferredCourse,
                this.courseDirection,
                this.getUUID().getLeastSignificantBits(),
                this.swimRouteSequence,
                this.individuality().turnBiasDegrees(),
                this.individuality().radiusScale()
        );
        ChunkAwareCourse.Route route = WormSeafloorPathfinder.findCoursePath(
                this,
                preferredCourse,
                plans
        );
        if (route == null || route.points().size() < 2) {
            this.swimPath = List.of();
            this.swimPathFollower = null;
            this.swimPathSegment = 0;
            this.swimPathProgress = 0.0;
            this.swimTarget = null;
            this.swimRouteSequence++;
            this.courseDirection = -this.courseDirection;
            return false;
        }

        this.courseDirection = route.direction();
        this.swimRouteSequence++;
        this.swimPath = route.points();
        this.swimPathFollower = new SwimPathFollower(route.points());
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.crawlRouteScanTicks = 8;
        this.swimTarget = route.points().get(Math.min(1, route.points().size() - 1));

        Vec3 tangent = route.points().get(route.points().size() - 1)
                .subtract(route.points().get(route.points().size() - 2));
        Vec3 horizontalTangent = new Vec3(tangent.x, 0.0, tangent.z);
        if (horizontalTangent.lengthSqr() > 1.0E-6) {
            this.swimCourseHeading = horizontalTangent.normalize();
        } else {
            this.swimCourseHeading = preferredCourse;
        }

        this.stateTicks = 0;
        this.blockedTicks = 0;
        return true;
    }

    private boolean startWaterRoute() {
        Vec3 preferredCourse = this.swimCourseHeading;
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            Vec3 look = this.getLookAngle();
            preferredCourse = new Vec3(look.x, 0.0, look.z);
        }
        if (preferredCourse.lengthSqr() < 1.0E-6) {
            double yaw = Math.toRadians(this.getYRot());
            preferredCourse = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        preferredCourse = preferredCourse.normalize();

        if (this.courseDirection == 0) {
            this.courseDirection = (this.getUUID().getLeastSignificantBits() & 1L) == 0L ? 1 : -1;
        }

        List<ChunkAwareCourse.Plan> plans = ChunkAwareCourse.createPlans(
                this.position(),
                preferredCourse,
                this.courseDirection,
                this.getUUID().getLeastSignificantBits(),
                this.swimRouteSequence,
                this.individuality().turnBiasDegrees(),
                this.individuality().radiusScale()
        );
        ChunkAwareCourse.Route route = WormWaterPathfinder.findCoursePath(
                this,
                preferredCourse,
                plans
        );
        if (route == null || route.points().size() < 2) {
            this.swimPath = List.of();
            this.swimPathFollower = null;
            this.swimPathSegment = 0;
            this.swimPathProgress = 0.0;
            this.swimTarget = null;
            this.swimRouteSequence++;
            this.courseDirection = -this.courseDirection;
            return false;
        }

        this.courseDirection = route.direction();
        this.swimRouteSequence++;
        this.swimPath = route.points();
        this.swimPathFollower = new SwimPathFollower(route.points());
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.swimTarget = route.points().get(Math.min(1, route.points().size() - 1));

        Vec3 finalTangent = route.points().get(route.points().size() - 1)
                .subtract(route.points().get(route.points().size() - 2));
        Vec3 horizontalTangent = new Vec3(finalTangent.x, 0.0, finalTangent.z);
        if (horizontalTangent.lengthSqr() > 1.0E-6) {
            this.swimCourseHeading = horizontalTangent.normalize();
        } else {
            this.swimCourseHeading = preferredCourse;
        }

        this.swimState = SwimState.SWIMMING;
        this.stateTicks = 0;
        this.blockedTicks = 0;
        return true;
    }

    private SwimPathFollower.Sample advanceSwimPath() {
        return advanceSwimPath(3.8);
    }

    private SwimPathFollower.Sample advanceSwimPath(double lookAheadDistance) {
        if (this.swimPathFollower == null) {
            return new SwimPathFollower.Sample(this.position(), 0, 0.0, true);
        }
        SwimPathFollower.Sample sample = this.swimPathFollower.advance(
                this.position(),
                this.swimPathSegment,
                this.swimPathProgress,
                lookAheadDistance
        );
        this.swimPathSegment = sample.segmentIndex();
        this.swimPathProgress = sample.progress();
        return sample;
    }

    private void beginIdle() {
        this.swimState = SwimState.IDLE;
        this.stateTicks = 8 + this.random.nextInt(15);
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        Vec3 velocity = WormMotion.approachVelocity(this.getDeltaMovement(), Vec3.ZERO, 0.012);
        this.setDeltaMovement(velocity.lengthSqr() < 0.000004 ? Vec3.ZERO : velocity);
    }

    private void turnToward(Vec3 direction, boolean crawling) {
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        float targetYaw = (float) (Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90.0F;
        float yawError = Mth.wrapDegrees(targetYaw - this.getYRot());

        this.yawVelocity = WormMotion.smoothTurnVelocity(
                this.yawVelocity,
                yawError,
                (crawling ? 3.2F : 4.1F) * (float) (
                        crawling ? this.individuality().crawlTurnRateScale()
                                : this.individuality().swimTurnRateScale()
                ),
                (crawling ? 0.22F : 0.34F) * (float) this.individuality().turnAccelerationScale()
        );
        this.setYRot(this.getYRot() + this.yawVelocity);

        if (!crawling) {
            this.pitchVelocity = 0.0F;
            this.setXRot(0.0F);
            return;
        }

        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float maximumPitch = (float) Math.toDegrees(
                WormCrawlController.maximumTerrainPitchRadians()
        );
        float targetPitch = Mth.clamp(
                (float) (-(Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI))),
                -maximumPitch,
                maximumPitch
        );
        float pitchError = Mth.wrapDegrees(targetPitch - this.getXRot());
        this.pitchVelocity = WormMotion.smoothTurnVelocity(
                this.pitchVelocity,
                pitchError,
                3.0F * (float) this.individuality().crawlTurnRateScale(),
                0.30F * (float) this.individuality().turnAccelerationScale()
        );
        this.setXRot(Mth.clamp(
                this.getXRot() + this.pitchVelocity,
                -maximumPitch,
                maximumPitch
        ));
    }

    @Override
    public MobType getMobType() {
        return MobType.WATER;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    public WormHitboxRig.CollisionSnapshot collisionSnapshot() {
        return this.collisionSnapshot;
    }

    public boolean intersectsHitboxes(AABB targetBounds) {
        for (WormHitboxRig.WorldHitbox hitbox : this.collisionSnapshot.hitboxes()) {
            if (hitbox.bounds().intersects(targetBounds) && hitbox.penetration(targetBounds).isPresent()) {
                return true;
            }
        }
        return false;
    }

    public java.util.Optional<WormHitboxRig.RayHit> clipHitboxes(Vec3 start, Vec3 end, float partialTick) {
        Vec3 direction = end.subtract(start);
        return WormHitboxRig.raycastInteraction(
                this,
                start,
                direction,
                direction.length(),
                partialTick
        );
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    public void receivePartDamage(DamageSource source, WormHitboxRig.RayHit hit) {
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 forward = this.getLookAngle();
        Vec3 tail = forward.scale(-18.0);
        return super.getBoundingBoxForCulling()
                .expandTowards(tail.x, tail.y, tail.z)
                .inflate(3.0, 3.0, 3.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSquared) {
        double renderDistance = 64.0 * net.minecraft.world.entity.Entity.getViewScale();
        return distanceSquared < renderDistance * renderDistance;
    }

    public WormMotion motion() {
        return this.motion;
    }

    public boolean hasRecentFeelerContact(int maximumAgeTicks) {
        return this.motion.hasRecentFeelerContact(this, maximumAgeTicks);
    }

    public int lastFeelerContactTick() {
        return this.motion.lastFeelerContactTick();
    }

    public void recordFeelerEntityContact() {
        this.motion.recordFeelerEntityContact(this);
    }

    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, 80.0)
                .add(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, 0.0)
                .add(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("StateTicks", this.stateTicks);
        tag.putInt("CourseDirection", this.courseDirection);
        tag.putInt("SwimRouteSequence", this.swimRouteSequence);
        tag.putBoolean("Crawling", this.swimState == SwimState.CRAWLING);
        tag.putFloat("CrawlBlend", this.crawlBlend);
        tag.putInt("ObstacleBashCooldown", this.obstacleBashCooldownTicks);
        tag.putInt("BurrowPhase", this.burrowPhase.ordinal());
        tag.putBoolean("DeepBurrow", this.deepBurrow);
        tag.putInt("BurrowDigLayer", this.burrowDigLayer);
        tag.putInt("BurrowPhaseTicks", this.burrowPhaseTicks);
        tag.putInt("BurrowSearchCooldown", this.burrowSearchCooldownTicks);
        tag.putInt("BurrowAttackCooldown", this.burrowAttackCooldownTicks);
        tag.putInt("BurrowNightSegments", this.burrowNightSegments);
        tag.putBoolean("BurrowNightExtended", this.burrowNightExtended);
        tag.putDouble("BurrowHeadOffset", this.burrowHeadOffset);
        tag.putDouble("BurrowBaseHeadOffset", this.burrowBaseHeadOffset);
        tag.putDouble("BurrowTargetHeadOffset", this.burrowTargetHeadOffset);
        tag.putFloat("BurrowEntryBlend", this.burrowEntryBlend);
        tag.putDouble("BurrowHeadingX", this.burrowEntryHeading.x);
        tag.putDouble("BurrowHeadingY", this.burrowEntryHeading.y);
        tag.putDouble("BurrowHeadingZ", this.burrowEntryHeading.z);
        if (this.burrowCenter != null) {
            tag.putLong("BurrowCenter", this.burrowCenter.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.individuality = null;
        this.individualityUuid = null;
        WormIndividuality profile = this.individuality();
        this.individualityStateInitialized = true;
        this.swimState = tag.getBoolean("Crawling") ? SwimState.CRAWLING : SwimState.IDLE;
        this.stateTicks = this.swimState == SwimState.CRAWLING ? 0 : Math.max(20, tag.getInt("StateTicks"));
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        this.swimCourseHeading = Vec3.ZERO;
        this.courseDirection = tag.contains("CourseDirection")
                ? (tag.getInt("CourseDirection") < 0 ? -1 : 1)
                : tag.contains("PatrolDirection")
                        ? (tag.getInt("PatrolDirection") < 0 ? -1 : 1)
                        : profile.preferredCourseDirection();
        this.swimRouteSequence = tag.contains("SwimRouteSequence")
                ? Math.max(0, tag.getInt("SwimRouteSequence"))
                : profile.initialRouteSequence();
        this.crawlBlend = Math.max(0.0F, Math.min(1.0F, tag.getFloat("CrawlBlend")));
        this.obstacleBashCooldownTicks = Math.max(0, tag.getInt("ObstacleBashCooldown"));
        this.obstacleBashPhase = BashPhase.NONE;
        this.obstacleBashTargets = List.of();
        this.waterEscapeCooldownTicks = 0;
        int burrowOrdinal = tag.getInt("BurrowPhase");
        this.burrowPhase = burrowOrdinal >= 0 && burrowOrdinal < BurrowPhase.values().length
                ? BurrowPhase.values()[burrowOrdinal]
                : BurrowPhase.NONE;
        this.deepBurrow = tag.getBoolean("DeepBurrow");
        this.burrowDigLayer = Math.max(0, Math.min(
                WormBurrowController.SHAFT_DEPTH,
                tag.getInt("BurrowDigLayer")
        ));
        this.burrowPhaseTicks = Math.max(0, tag.getInt("BurrowPhaseTicks"));
        this.burrowSearchCooldownTicks = Math.max(0, tag.getInt("BurrowSearchCooldown"));
        this.burrowAttackCooldownTicks = Math.max(0, tag.getInt("BurrowAttackCooldown"));
        this.burrowNightSegments = tag.getInt("BurrowNightSegments") == 3 ? 3 : 2;
        this.burrowNightExtended = tag.getBoolean("BurrowNightExtended");
        this.burrowHeadOffset = tag.getDouble("BurrowHeadOffset");
        this.burrowBaseHeadOffset = tag.getDouble("BurrowBaseHeadOffset");
        this.burrowTargetHeadOffset = tag.contains("BurrowTargetHeadOffset")
                ? tag.getDouble("BurrowTargetHeadOffset")
                : this.burrowBaseHeadOffset;
        this.burrowEntryBlend = Math.max(0.0F, Math.min(1.0F, tag.getFloat("BurrowEntryBlend")));
        this.burrowEntryHeading = new Vec3(
                tag.getDouble("BurrowHeadingX"),
                tag.getDouble("BurrowHeadingY"),
                tag.getDouble("BurrowHeadingZ")
        );
        this.burrowCenter = tag.contains("BurrowCenter")
                ? BlockPos.of(tag.getLong("BurrowCenter"))
                : null;
        this.burrowAttackTarget = null;
        this.burrowBiteApplied = false;
        if (this.burrowCenter == null) {
            this.burrowPhase = BurrowPhase.NONE;
        } else if (this.burrowPhase == BurrowPhase.STRIKING) {
            this.burrowPhase = BurrowPhase.RESTING;
            this.burrowAttackCooldownTicks = Math.max(this.burrowAttackCooldownTicks, 40);
        }
        if (this.burrowPhase != BurrowPhase.NONE) {
            this.swimState = this.burrowPhase == BurrowPhase.DIGGING
                    ? SwimState.CRAWLING
                    : SwimState.IDLE;
            this.updateBurrowPosition();
        }
    }

    public boolean isCrawling() {
        return this.burrowPhase == BurrowPhase.DIGGING
                || (this.burrowPhase == BurrowPhase.NONE && this.swimState == SwimState.CRAWLING);
    }

    public WormIndividuality individuality() {
        java.util.UUID currentUuid = this.getUUID();
        if (this.individuality == null || !currentUuid.equals(this.individualityUuid)) {
            this.individuality = WormIndividuality.from(currentUuid);
            this.individualityUuid = currentUuid;
        }
        return this.individuality;
    }

    private void initializeIndividualMovement() {
        if (this.individualityStateInitialized) {
            return;
        }
        WormIndividuality profile = this.individuality();
        this.stateTicks = profile.initialDelayTicks();
        this.swimRouteSequence = profile.initialRouteSequence();
        this.courseDirection = profile.preferredCourseDirection();
        this.individualityStateInitialized = true;
    }

    private static float approach(float current, float target, float maximumStep) {
        if (current < target) {
            return Math.min(target, current + maximumStep);
        }
        return Math.max(target, current - maximumStep);
    }

    private static double approach(double current, double target, double maximumStep) {
        if (current < target) {
            return Math.min(target, current + maximumStep);
        }
        return Math.max(target, current - maximumStep);
    }

    private enum BashPhase {
        NONE,
        RETREAT,
        LUNGE
    }

    private enum SwimState {
        IDLE,
        SWIMMING,
        CRAWLING
    }

    private enum BurrowPhase {
        NONE,
        DIGGING,
        ENTERING,
        RESTING,
        STRIKING,
        EXITING
    }
}
