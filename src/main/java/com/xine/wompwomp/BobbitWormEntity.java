package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BobbitWormEntity extends WaterAnimal {
    private static final net.minecraft.network.syncher.EntityDataAccessor<CompoundTag> MOTION_SYNC =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BobbitWormEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG
            );

    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> HELD_TARGET_ID =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BobbitWormEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.INT
            );

    private static final double SWIM_SPEED = 0.16;
    private static final double MAX_SPEED = 0.19;
    private static final double SWIM_VERTICAL_GAIN = 0.035;
    private static final double MAX_SWIM_VERTICAL_SPEED = 0.055;
    private static final double SWIM_VERTICAL_ACCELERATION = 0.006;
    private static final double CRAWL_SPEED = 0.064;
    private static final double MAX_CRAWL_SPEED = 0.082;
    private static final int BURROW_ALERT_LINGER_TICKS = 40;
    private static final int BURROW_MAX_LUNGE_SEGMENTS = 4;
    private static final int BURROW_PEAK_TICKS = 30;
    private static final int BURROW_RETRACT_PATH_TICKS = 30;
    private static final int BURROW_HELD_TICKS = 100;
    private static final int BURROW_HELD_DAMAGE_INTERVAL = 10;
    private static final int BURROW_IGNORE_TARGET_TICKS = 60;
    private static final int BURROW_MAX_ANCHOR_BLOCKED_TICKS = 80;
    private static final double BURROW_EXIT_CLEARANCE = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1) + 1.8;
    private static final int BURROW_ENTRY_STAGES = WormMotion.NODE_COUNT - 1;
    private static final int BURROW_ENTRY_STAGE_TICKS = 30;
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
    private int burrowDigBlockCursor;
    private int burrowPhaseTicks;
    private int burrowSearchCooldownTicks;
    private int burrowAttackCooldownTicks;
    private int burrowNightSegments = 2;
    private boolean burrowNightExtended;
    private boolean burrowBiteApplied;
    private double burrowHeadOffset;
    private Vec3 burrowHeadOffsetVector = Vec3.ZERO;
    private double burrowBaseHeadOffset;
    private double burrowTargetHeadOffset;
    private float burrowEntryBlend;
    private Vec3 burrowEntryHeading = Vec3.ZERO;
    private int burrowEntryStage;
    private int burrowEntryStageTicks;
    private Vec3 burrowEntryHeadStart = Vec3.ZERO;
    private Vec3 burrowEntryAnchorStart = Vec3.ZERO;
    private Vec3 burrowEntryTailStart = Vec3.ZERO;
    private Vec3 burrowEntryAnchorCurrent = Vec3.ZERO;
    private Vec3 burrowEntryTailCurrent = Vec3.ZERO;
    private LivingEntity burrowAttackTarget;
    private LivingEntity burrowHeldTarget;
    private int burrowHeldTicks;
    private UUID ignoredBurrowTarget;
    private int ignoredBurrowTargetTicks;
    private final Map<UUID, BurrowPresence> burrowPresence = new HashMap<>();
    private int burrowStrikeBlockedTicks;
    private double burrowPreviousJawDistance = Double.POSITIVE_INFINITY;
    private double burrowExitTravel;
    private int burrowExitBlockedTicks;
    private Vec3 burrowExitDirection = Vec3.ZERO;
    private Vec3 burrowAnchorStart = Vec3.ZERO;
    private Vec3 burrowAnchorTailStart = Vec3.ZERO;
    private double burrowAnchorProgress;
    private int burrowAnchorBlockedTicks;
    private Vec3 burrowRootVelocity = Vec3.ZERO;
    private Vec3 burrowRetractStart = Vec3.ZERO;
    private Vec3 burrowRetractControl = Vec3.ZERO;
    private Vec3 burrowRetractEnd = Vec3.ZERO;
    private int burrowRetractDuration = BURROW_RETRACT_PATH_TICKS;
    private double burrowRetractProgress;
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
        this.entityData.define(HELD_TARGET_ID, -1);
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
        if (this.ignoredBurrowTargetTicks > 0) {
            this.ignoredBurrowTargetTicks--;
            if (this.ignoredBurrowTargetTicks == 0) {
                this.ignoredBurrowTarget = null;
            }
        }

        if (this.burrowPhase == BurrowPhase.NONE) {
            this.tickSwimBehavior();
        } else {
            this.tickBurrowBehavior();
        }

        boolean burrowedPose = this.burrowPhase != BurrowPhase.NONE;
        boolean diggingBurrow = this.burrowPhase == BurrowPhase.DIGGING;
        boolean crawling = !burrowedPose && this.swimState == SwimState.CRAWLING;
        this.crawlBlend = crawling
                ? approach(this.crawlBlend, 1.0F, 0.05F)
                : 0.0F;

        if (!crawling) {
            this.pitchVelocity = 0.0F;
            if (!burrowedPose) this.setXRot(0.0F);
        }

        this.updateMandiblePose();
        if (diggingBurrow) {
            this.motion.setMandiblePose(
                    this.jawTuckBlend,
                    this.jawCloseBlend,
                    this.maxillaTuckBlend
            );
            this.motion.freezeServerPose(this);
        } else if (burrowedPose) {
            this.motion.tickBurrowServer(
                    this,
                    this.burrowHeading(),
                    this.burrowMouthPosition(),
                    this.burrowTailAnchor(),
                    this.isBurrowAnchorPhase(),
                    this.burrowAnchorPosition(),
                    this.burrowAnchorTailPosition(),
                    this.burrowSwayAmount(),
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
                    this.swimState == SwimState.SWIMMING,
                    crawling,
                    this.crawlBlend
            );
        }
        if (!burrowedPose) {
            WormHitboxRig.resolveSelfContacts(this, this.motion);
        }
        if (burrowedPose && !diggingBurrow) {
            for (int pass = 0; pass < 3; pass++) {
                this.motion.constrainBurrowChain(
                        this,
                        this.burrowAnchorPosition(),
                        this.burrowAnchorTailPosition()
                );
                WormHitboxRig.resolveBlockContacts(this, this.motion);
            }
            this.syncBurrowHeadOffsetFromPosition();
        } else if (!burrowedPose) {
            WormHitboxRig.resolveBlockContacts(this, this.motion);
        }
        this.collisionSnapshot = WormHitboxRig.scan(this);
        if (this.burrowPhase == BurrowPhase.STRIKING) {
            this.updateBurrowStrikeAfterPhysics();
        }
        if (burrowedPose) {
            this.updateHeldBurrowTarget();
        }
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

        Vec3 initialTailPosition = this.motion.nodePosition(this, WormMotion.NODE_COUNT - 1, 1.0F);
        WormSeafloorPathfinder.FloorSample floor =
                WormSeafloorPathfinder.findFloorNearPosition(this, initialTailPosition, 3.0);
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
        this.burrowDigBlockCursor = 0;
        this.burrowPhaseTicks = 0;
        this.burrowNightExtended = false;
        this.burrowBiteApplied = false;
        this.burrowAttackTarget = null;
        this.burrowHeldTarget = null;
        this.burrowPresence.clear();
        this.burrowHeadOffsetVector = Vec3.ZERO;
        this.burrowBaseHeadOffset = this.deepBurrow ? -3.0 : -1.6;
        this.burrowHeadOffset = 1.2;
        this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
        this.burrowRootVelocity = Vec3.ZERO;
        this.burrowRetractStart = Vec3.ZERO;
        this.burrowRetractControl = Vec3.ZERO;
        this.burrowRetractProgress = 0.0;
        this.burrowEntryBlend = 0.0F;
        this.burrowEntryStage = 0;
        this.burrowEntryStageTicks = 0;
        this.burrowEntryHeadStart = Vec3.ZERO;
        this.burrowEntryAnchorStart = Vec3.ZERO;
        this.burrowEntryTailStart = Vec3.ZERO;
        this.burrowEntryAnchorCurrent = Vec3.ZERO;
        this.burrowEntryTailCurrent = Vec3.ZERO;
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
            case HOLDING -> this.tickBurrowHolding();
            case PEAK -> this.tickBurrowPeak();
            case RETRACTING -> this.tickBurrowRetracting();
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

        while (this.burrowDigBlockCursor < WormBurrowController.BLOCKS_PER_LAYER) {
            if (!WormBurrowController.digNextBlock(
                    serverLevel,
                    this.burrowCenter,
                    this.burrowDigLayer,
                    this.burrowDigBlockCursor
            )) {
                this.burrowPhase = BurrowPhase.NONE;
                this.burrowCenter = null;
                this.burrowHeadOffsetVector = Vec3.ZERO;
                this.burrowRootVelocity = Vec3.ZERO;
                this.burrowSearchCooldownTicks = 200;
                this.startSeafloorRoute();
                return;
            }
            this.burrowDigBlockCursor++;
        }

        this.burrowDigBlockCursor = 0;
        this.burrowDigLayer++;
        if (this.burrowDigLayer >= WormBurrowController.SHAFT_DEPTH) {
            this.beginTailFirstBurrowEntry();
        }
    }

    private void beginTailFirstBurrowEntry() {
        this.burrowEntryHeadStart = this.position();
        this.burrowEntryAnchorStart = this.motion.nodePosition(this, 4, 1.0F);
        this.burrowEntryTailStart = this.motion.nodePosition(this, 5, 1.0F);
        this.burrowEntryAnchorCurrent = this.burrowEntryAnchorStart;
        this.burrowEntryTailCurrent = this.burrowEntryTailStart;
        Vec3 headward = this.burrowEntryHeadStart.subtract(this.burrowEntryTailStart);
        Vec3 horizontal = new Vec3(headward.x, 0.0, headward.z);
        if (horizontal.lengthSqr() < 1.0E-8) {
            Vec3 look = this.getLookAngle();
            horizontal = new Vec3(look.x, 0.0, look.z);
        }
        this.burrowEntryHeading = horizontal.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : horizontal.normalize();
        this.burrowEntryStage = 0;
        this.burrowEntryStageTicks = 0;
        this.burrowEntryBlend = 0.0F;
        this.burrowPhase = BurrowPhase.ENTERING;
        this.burrowPhaseTicks = 0;
    }

    private void tickBurrowEntering() {
        this.burrowPhaseTicks++;
        if (this.burrowEntryStage >= BURROW_ENTRY_STAGES) {
            this.completeTailFirstBurrowEntry();
            return;
        }

        int candidateTicks = Math.min(
                BURROW_ENTRY_STAGE_TICKS,
                this.burrowEntryStageTicks + 1
        );
        double rawProgress = (double) candidateTicks / BURROW_ENTRY_STAGE_TICKS;
        double easedProgress = smoothEntryProgress(rawProgress);
        Vec3 mouth = this.burrowMouthPosition();
        int stage = this.burrowEntryStage;

        Vec3 startAnchor = stage == 0
                ? this.burrowEntryAnchorStart
                : tailFirstEntryAnchor(mouth, stage - 1);
        Vec3 startTail = stage == 0
                ? this.burrowEntryTailStart
                : tailFirstEntryAnchor(mouth, stage);
        Vec3 targetAnchor = tailFirstEntryAnchor(mouth, stage);
        Vec3 targetTail = tailFirstEntryAnchor(mouth, stage + 1);

        Vec3 candidateAnchor = startAnchor.lerp(targetAnchor, easedProgress);
        Vec3 candidateTail = startTail.lerp(targetTail, easedProgress);
        double entryDepth = Mth.clamp(
                stage + easedProgress - 1.0,
                0.0,
                BURROW_ENTRY_STAGES - 1.0
        );
        float candidateBlend = (float) (entryDepth / (BURROW_ENTRY_STAGES - 1.0));
        Vec3 candidateHead = WormShellPhysics.tailFirstEntryHeadTarget(
                mouth,
                this.burrowEntryHeading,
                this.burrowEntryHeadStart,
                stage,
                easedProgress
        );

        double currentPenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                this.position(),
                this.burrowEntryAnchorCurrent,
                this.burrowEntryTailCurrent
        );
        double candidatePenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                candidateHead,
                candidateAnchor,
                candidateTail
        );
        if (candidatePenetration > currentPenetration + 1.0E-4) {
            this.burrowAnchorBlockedTicks++;
            if (this.burrowAnchorBlockedTicks >= BURROW_MAX_ANCHOR_BLOCKED_TICKS) {
                this.beginBurrowExit();
            }
            return;
        }

        this.burrowAnchorBlockedTicks = 0;
        this.burrowEntryStageTicks = candidateTicks;
        this.burrowEntryAnchorCurrent = candidateAnchor;
        this.burrowEntryTailCurrent = candidateTail;
        this.burrowEntryBlend = candidateBlend;
        this.setPos(candidateHead.x, candidateHead.y, candidateHead.z);
        this.syncBurrowHeadOffsetFromPosition();

        if (candidateTicks >= BURROW_ENTRY_STAGE_TICKS) {
            this.burrowEntryStage++;
            this.burrowEntryStageTicks = 0;
            if (this.burrowEntryStage >= BURROW_ENTRY_STAGES) {
                this.completeTailFirstBurrowEntry();
            }
        }
    }

    private void completeTailFirstBurrowEntry() {
        Vec3 mouth = this.burrowMouthPosition();
        this.burrowEntryAnchorCurrent = tailFirstEntryAnchor(mouth, BURROW_ENTRY_STAGES - 1);
        this.burrowEntryTailCurrent = tailFirstEntryAnchor(mouth, BURROW_ENTRY_STAGES);
        this.setPos(mouth.x, mouth.y, mouth.z);
        this.burrowHeadOffset = 0.0;
        this.burrowHeadOffsetVector = Vec3.ZERO;
        this.burrowEntryBlend = 1.0F;
        this.burrowPhase = BurrowPhase.RESTING;
        this.burrowPhaseTicks = 0;
        this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
        this.burrowRootVelocity = Vec3.ZERO;
        this.updateBurrowPosition();
    }

    private static Vec3 tailFirstEntryAnchor(Vec3 mouth, int depth) {
        return mouth.add(0.0, -WormMotion.REST_LENGTH * depth, 0.0);
    }

    private static double smoothEntryProgress(double value) {
        double t = Mth.clamp(value, 0.0, 1.0);
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private void tickBurrowResting() {
        this.burrowPhaseTicks++;
        if (this.burrowPhaseTicks % 20 == 0) {
            if (!WormBurrowController.isBurrowClear(this.level(), this.burrowCenter)
                    || !WormBurrowController.hasWallIntegrity(this.level(), this.burrowCenter)) {
                this.beginBurrowExit();
                return;
            }
            this.updateNightBurrowPose();
        }

        double restingOffset = approach(
                this.burrowHeadOffset,
                this.burrowTargetHeadOffset,
                0.035
        );
        this.burrowHeadOffset = restingOffset
                + (this.burrowNightExtended
                        ? Math.sin(this.tickCount * 0.075) * 0.045
                        : 0.0);
        this.updateBurrowPosition();

        if (this.burrowAttackCooldownTicks <= 0) {
            LivingEntity target = this.findBurrowTarget();
            if (target != null) {
                this.burrowAttackTarget = target;
                this.burrowHeldTarget = null;
                this.burrowBiteApplied = false;
                this.burrowRootVelocity = Vec3.ZERO;
                this.burrowRetractProgress = 0.0;
                this.burrowAttackCooldownTicks = 120;
                this.burrowPhase = BurrowPhase.STRIKING;
                this.burrowPhaseTicks = 0;
                this.burrowStrikeBlockedTicks = 0;
                this.burrowAnchorStart = this.motion.nodePosition(this, 4, 1.0F);
                this.burrowAnchorTailStart = this.motion.nodePosition(this, 5, 1.0F);
                this.burrowAnchorProgress = 0.0;
                this.burrowAnchorBlockedTicks = 0;
                this.burrowPreviousJawDistance = WormHitboxRig.jawCenter(this, 1.0F)
                        .distanceTo(target.position().add(0.0, target.getBbHeight() * 0.5, 0.0));
                this.burrowNightExtended = false;
                this.burrowPresence.remove(target.getUUID());
            }
        }
    }

    private void updateNightBurrowPose() {
        long dayTime = this.level().getDayTime() % 24000L;
        boolean night = dayTime >= 13000L && dayTime < 23000L;
        if (night && !this.burrowNightExtended) {
            if (WormBurrowController.hasHeadClearance(this.level(), this.burrowCenter)) {
                this.burrowTargetHeadOffset = this.deepBurrow ? -1.45 : -1.05;
                this.burrowNightExtended = true;
            }
        } else if (!night && this.burrowNightExtended) {
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.burrowNightExtended = false;
        } else if (night && this.burrowNightExtended
                && !WormBurrowController.hasHeadClearance(this.level(), this.burrowCenter)) {
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.burrowNightExtended = false;
        }
    }

    private LivingEntity findBurrowTarget() {
        if (this.burrowCenter == null) {
            return null;
        }

        double centerX = this.burrowCenter.getX() + 0.5;
        double centerZ = this.burrowCenter.getZ() + 0.5;
        AABB searchBounds = new AABB(
                centerX - 5.5,
                this.burrowCenter.getY() - 2.0,
                centerZ - 5.5,
                centerX + 5.5,
                this.burrowCenter.getY() + 6.0,
                centerZ + 5.5
        );
        Set<UUID> present = new HashSet<>();
        LivingEntity nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;

        for (LivingEntity candidate : this.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBounds,
                this::isValidBurrowPrey
        )) {
            double dx = candidate.getX() - centerX;
            double dz = candidate.getZ() - centerZ;
            if (Math.abs(dx) > 5.5 || Math.abs(dz) > 5.5) {
                continue;
            }

            UUID id = candidate.getUUID();
            present.add(id);
            BlockPos groundPosition = candidate.blockPosition().below();
            boolean onSand = WormBurrowController.isSand(
                    this.level().getBlockState(groundPosition)
            );
            BurrowPresence previous = this.burrowPresence.get(id);
            if (this.ignoredBurrowTargetTicks > 0 && id.equals(this.ignoredBurrowTarget)) {
                long firstSeen = previous == null ? this.tickCount : previous.firstSeenTick();
                this.burrowPresence.put(id, new BurrowPresence(firstSeen, candidate.position(), onSand));
                continue;
            }
            long firstSeen = previous == null ? this.tickCount : previous.firstSeenTick();
            boolean moved = previous == null
                    ? candidate.getDeltaMovement().x * candidate.getDeltaMovement().x
                            + candidate.getDeltaMovement().z * candidate.getDeltaMovement().z > 0.0009
                    : candidate.position().distanceToSqr(previous.lastPosition()) > 0.0025;
            boolean steppedOntoSand = previous != null
                    && onSand
                    && !previous.onSand()
                    && moved;
            boolean walkingOnSand = onSand && moved;
            boolean lingered = this.tickCount - firstSeen >= BURROW_ALERT_LINGER_TICKS;

            this.burrowPresence.put(
                    id,
                    new BurrowPresence(firstSeen, candidate.position(), onSand)
            );

            if (!steppedOntoSand && !walkingOnSand && !lingered) {
                continue;
            }

            double distance = candidate.position().distanceToSqr(this.burrowMouthPosition());
            if (distance < nearestDistance) {
                nearest = candidate;
                nearestDistance = distance;
            }
        }

        this.burrowPresence.keySet().removeIf(id -> !present.contains(id));
        return nearest;
    }

    private boolean isValidBurrowPrey(LivingEntity candidate) {
        return candidate != this
                && !(candidate instanceof BobbitWormEntity)
                && candidate.isAlive()
                && !(candidate instanceof Player player && player.isSpectator())
                && candidate.getType() != EntityType.ENDER_DRAGON
                && candidate.getType() != EntityType.WITHER;
    }

    private void tickBurrowStrike() {
        this.burrowPhaseTicks++;
        if (!this.motion.isBurrowAnchorActive()) {
            this.motion.activateBurrowAnchor(this);
        }
        this.advanceBurrowAnchor(1.0, 0.035);
        if (this.burrowAnchorBlockedTicks >= BURROW_MAX_ANCHOR_BLOCKED_TICKS) {
            this.beginBurrowRetracting();
            return;
        }

        LivingEntity target = this.burrowAttackTarget;
        if (target == null || !this.isValidBurrowPrey(target)) {
            this.beginBurrowRetracting();
            return;
        }

        Vec3 targetPoint = target.position().add(
                0.0,
                target.getBbHeight() * 0.5,
                0.0
        );
        Vec3 jawCenter = WormHitboxRig.jawCenter(this, 1.0F);
        Vec3 desiredHead = this.position().add(targetPoint.subtract(jawCenter));
        Vec3 anchor = this.burrowAnchorPosition();
        Vec3 reach = desiredHead.subtract(anchor);
        double maximumReach = WormMotion.REST_LENGTH * BURROW_MAX_LUNGE_SEGMENTS - 0.05;
        if (reach.length() > maximumReach) {
            desiredHead = anchor.add(reach.normalize().scale(maximumReach));
        }
        if (!this.moveBurrowRootTowardSafely(desiredHead, 0.22)) {
            this.burrowStrikeBlockedTicks++;
            if (this.burrowStrikeBlockedTicks >= BURROW_MAX_ANCHOR_BLOCKED_TICKS) {
                this.beginBurrowRetracting();
            }
            return;
        }

        if (this.burrowPhaseTicks >= 160) {
            this.beginBurrowRetracting();
        }
    }

    private void updateBurrowStrikeAfterPhysics() {
        LivingEntity target = this.burrowAttackTarget;
        if (target == null || !this.isValidBurrowPrey(target)) {
            this.beginBurrowRetracting();
            return;
        }

        Vec3 targetPoint = target.position().add(
                0.0,
                target.getBbHeight() * 0.5,
                0.0
        );
        double jawDistance = WormHitboxRig.jawCenter(this, 1.0F).distanceTo(targetPoint);
        double captureDistance = Math.max(0.62, target.getBbWidth() * 0.95);
        if (WormHitboxRig.jawsTouching(this, target.getBoundingBox())
                || jawDistance <= captureDistance) {
            this.captureBurrowTarget();
            return;
        }

        if (jawDistance + 0.015 < this.burrowPreviousJawDistance) {
            this.burrowStrikeBlockedTicks = 0;
        } else {
            this.burrowStrikeBlockedTicks++;
        }
        this.burrowPreviousJawDistance = jawDistance;

        if (this.burrowStrikeBlockedTicks >= 65 || this.burrowPhaseTicks >= 160) {
            this.beginBurrowRetracting();
        }
    }

    private void captureBurrowTarget() {
        LivingEntity target = this.burrowAttackTarget;
        if (target == null || !target.isAlive()) {
            this.beginBurrowRetracting();
            return;
        }

        this.burrowHeldTarget = target;
        this.entityData.set(HELD_TARGET_ID, target.getId());
        this.burrowHeldTicks = 0;
        this.burrowRootVelocity = Vec3.ZERO;
        this.jawCloseBlend = 1.0F;
        this.beginBurrowRetracting();
    }

    private void tickBurrowHolding() {
        this.burrowPhase = BurrowPhase.PEAK;
        this.burrowPhaseTicks = 0;
    }

    private void tickBurrowPeak() {
        this.advanceBurrowAnchor(1.0, 0.065);
        if (this.burrowAnchorBlockedTicks >= BURROW_MAX_ANCHOR_BLOCKED_TICKS) {
            this.beginBurrowRetracting();
            return;
        }
        if (this.burrowAnchorProgress < 0.999) {
            this.burrowPhaseTicks = 0;
            return;
        }
        this.burrowPhaseTicks++;
        if (this.burrowHeldTarget != null && !this.burrowHeldTarget.isAlive()) {
            this.releaseBurrowTarget();
        }
        if (this.burrowPhaseTicks >= BURROW_PEAK_TICKS) {
            this.beginBurrowRetracting();
        }
    }

    private void beginBurrowRetracting() {
        this.burrowPhase = BurrowPhase.RETRACTING;
        this.burrowPhaseTicks = 0;
        this.burrowRetractStart = this.position();
        Vec3 mouth = this.burrowMouthPosition();
        this.burrowRetractEnd = new Vec3(
                this.burrowCenter.getX() + 0.5,
                this.burrowCenter.getY() + 1.0 + this.burrowBaseHeadOffset,
                this.burrowCenter.getZ() + 0.5
        );
        this.burrowRetractControl = this.burrowRetractStart.lerp(mouth, 0.58)
                .add(0.0, 1.0, 0.0);
        this.burrowRetractDuration = this.burrowHeldTarget != null
                ? BURROW_HELD_TICKS
                : BURROW_RETRACT_PATH_TICKS;
        this.burrowRetractProgress = 0.0;
        this.burrowRootVelocity = Vec3.ZERO;
    }

    private void tickBurrowRetracting() {
        this.burrowPhaseTicks++;
        double nextAnchorProgress = approach(
                this.burrowAnchorProgress,
                0.0,
                1.0 / this.burrowRetractDuration
        );
        double nextRetractProgress = Math.min(
                1.0,
                this.burrowRetractProgress + 1.0 / this.burrowRetractDuration
        );
        double eased = smoothEntryProgress(nextRetractProgress);
        Vec3 candidateHead = WormShellPhysics.quadraticBezier(
                this.burrowRetractStart,
                this.burrowRetractControl,
                this.burrowRetractEnd,
                eased
        );
        Vec3 candidateAnchor = this.burrowAnchorStart.lerp(
                this.burrowMouthPosition(),
                nextAnchorProgress
        );
        Vec3 candidateTail = this.burrowAnchorTailAt(nextAnchorProgress);
        double currentPenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                this.position(),
                this.burrowAnchorPosition(),
                this.burrowAnchorTailPosition()
        );
        double candidatePenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                candidateHead,
                candidateAnchor,
                candidateTail
        );
        if (candidatePenetration > currentPenetration + 1.0E-4) {
            this.burrowAnchorBlockedTicks++;
            if (this.burrowAnchorBlockedTicks % 20 == 0) {
                this.burrowRetractControl = this.burrowRetractControl.add(0.0, 0.25, 0.0);
            }
            if (this.burrowAnchorBlockedTicks >= BURROW_MAX_ANCHOR_BLOCKED_TICKS) {
                this.beginBurrowExit();
            }
            return;
        }

        this.burrowAnchorBlockedTicks = 0;
        this.burrowAnchorProgress = nextAnchorProgress;
        this.burrowRetractProgress = nextRetractProgress;
        this.setPos(candidateHead.x, candidateHead.y, candidateHead.z);
        this.syncBurrowHeadOffsetFromPosition();

        if (this.burrowRetractProgress >= 1.0
                && this.burrowAnchorProgress <= 0.005) {
            this.releaseBurrowTarget();
            this.burrowPhase = BurrowPhase.RESTING;
            this.burrowPhaseTicks = 0;
            this.burrowAttackTarget = null;
            this.burrowHeadOffset = this.burrowBaseHeadOffset;
            this.burrowTargetHeadOffset = this.burrowBaseHeadOffset;
            this.jawCloseBlend = 0.0F;
            this.burrowStrikeBlockedTicks = 0;
            this.burrowPreviousJawDistance = Double.POSITIVE_INFINITY;
            this.burrowAnchorProgress = 0.0;
            this.burrowAnchorBlockedTicks = 0;
            this.burrowAnchorStart = Vec3.ZERO;
            this.burrowAnchorTailStart = Vec3.ZERO;
            this.burrowRetractProgress = 0.0;
            this.burrowRetractStart = Vec3.ZERO;
            this.burrowRetractControl = Vec3.ZERO;
            this.burrowRetractEnd = Vec3.ZERO;
            this.burrowRootVelocity = Vec3.ZERO;
            this.updateBurrowPosition();
        }
    }

    private void advanceBurrowAnchor(double targetProgress, double maximumStep) {
        double nextProgress = approach(
                this.burrowAnchorProgress,
                targetProgress,
                maximumStep
        );
        if (Math.abs(nextProgress - this.burrowAnchorProgress) < 1.0E-7) {
            return;
        }

        double totalStep = nextProgress - this.burrowAnchorProgress;
        if (this.burrowPhase == BurrowPhase.RETRACTING) {
            this.burrowAnchorProgress = nextProgress;
            this.burrowAnchorBlockedTicks = 0;
            return;
        }
        double currentPenetration = this.motion.burrowAnchorPenetrationDepth(
                this,
                this.burrowAnchorPosition(),
                this.burrowAnchorTailPosition(),
                this.burrowAnchorProgress
        );
        for (int attempt = 0; attempt < 5; attempt++) {
            double fraction = 1.0 / (1 << attempt);
            double candidateProgress = this.burrowAnchorProgress + totalStep * fraction;
            Vec3 candidateAnchor = this.burrowAnchorStart.lerp(
                    this.burrowMouthPosition(),
                    candidateProgress
            );
            Vec3 candidateTail = this.burrowAnchorTailAt(candidateProgress);
            double candidatePenetration = this.motion.burrowAnchorPenetrationDepth(
                    this,
                    candidateAnchor,
                    candidateTail,
                    candidateProgress
            );
            if (candidatePenetration <= currentPenetration + 1.0E-4) {
                this.burrowAnchorProgress = candidateProgress;
                this.burrowAnchorBlockedTicks = 0;
                return;
            }
        }
        this.burrowAnchorBlockedTicks++;
    }

    private void releaseBurrowTarget() {
        LivingEntity target = this.burrowHeldTarget;
        if (target != null) {
            this.ignoredBurrowTarget = target.getUUID();
            this.ignoredBurrowTargetTicks = BURROW_IGNORE_TARGET_TICKS;
            if (target.isAlive()) {
                Vec3 releaseVelocity = target.getDeltaMovement()
                        .add(this.burrowEntryHeading.scale(0.04))
                        .add(0.0, -0.08, 0.0);
                target.setDeltaMovement(releaseVelocity);
                target.fallDistance = 0.0F;
            }
        }
        this.burrowHeldTarget = null;
        this.burrowHeldTicks = 0;
        this.entityData.set(HELD_TARGET_ID, -1);
    }

    private void updateHeldBurrowTarget() {
        LivingEntity target = this.burrowHeldTarget;
        if (target == null) {
            return;
        }
        if (!target.isAlive() || target.isRemoved()) {
            this.releaseBurrowTarget();
            return;
        }

        Vec3 heldPosition = this.heldTargetRenderPosition(1.0F);
        Vec3 targetOrigin = new Vec3(
                heldPosition.x,
                heldPosition.y - target.getBbHeight() * 0.5,
                heldPosition.z
        );
        target.setDeltaMovement(targetOrigin.subtract(target.position()));
        target.fallDistance = 0.0F;

        this.burrowHeldTicks++;
        if (this.burrowHeldTicks > 0
                && this.burrowHeldTicks % BURROW_HELD_DAMAGE_INTERVAL == 0) {
            this.applyBurrowHoldDamage(target);
        }
        if (this.burrowHeldTicks >= BURROW_HELD_TICKS) {
            this.releaseBurrowTarget();
        }
    }

    private void applyBurrowHoldDamage(LivingEntity target) {
        if (target != null && target.isAlive()) {
            target.hurt(
                    this.damageSources().mobAttack(this),
                    5.0F + this.random.nextInt(2)
            );
        }
    }

    private void moveBurrowRootToward(Vec3 destination, double maximumSpeed) {
        Vec3 current = this.position();
        Vec3 difference = destination.subtract(current);
        double distance = difference.length();
        Vec3 desiredVelocity = Vec3.ZERO;
        if (distance > 1.0E-5) {
            double stoppingSpeed = Math.sqrt(2.0 * 0.035 * distance);
            double speed = Math.min(maximumSpeed, stoppingSpeed);
            desiredVelocity = difference.scale(speed / distance);
        }
        this.burrowRootVelocity = WormMotion.approachVelocity(
                this.burrowRootVelocity,
                desiredVelocity,
                0.035
        );
        Vec3 step = this.burrowRootVelocity;
        if (distance <= step.length() && distance > 1.0E-6
                && step.dot(difference) > 0.0) {
            step = difference;
            this.burrowRootVelocity = Vec3.ZERO;
        }
        Vec3 next = current.add(step);
        this.setPos(next.x, next.y, next.z);
        if (distance < 0.015 && this.burrowRootVelocity.lengthSqr() < 0.0004) {
            this.setPos(destination.x, destination.y, destination.z);
            this.burrowRootVelocity = Vec3.ZERO;
        }
        this.syncBurrowHeadOffsetFromPosition();
    }

    private double moveBurrowRootInDirection(Vec3 direction, double maximumSpeed) {
        Vec3 normalized = direction.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 1.0, 0.0)
                : direction.normalize();
        Vec3 desiredVelocity = normalized.scale(maximumSpeed);
        this.burrowRootVelocity = WormMotion.approachVelocity(
                this.burrowRootVelocity,
                desiredVelocity,
                0.022
        );
        Vec3 next = this.position().add(this.burrowRootVelocity);
        this.setPos(next.x, next.y, next.z);
        this.syncBurrowHeadOffsetFromPosition();
        return this.burrowRootVelocity.length();
    }

    private boolean moveBurrowRootTowardSafely(Vec3 destination, double maximumSpeed) {
        Vec3 previousPosition = this.position();
        Vec3 anchor = this.burrowAnchorPosition();
        Vec3 tail = this.burrowAnchorTailPosition();
        double previousPenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                previousPosition,
                anchor,
                tail
        );

        this.moveBurrowRootToward(destination, maximumSpeed);
        double nextPenetration = this.motion.burrowEntryPenetrationDepth(
                this,
                this.position(),
                anchor,
                tail
        );
        if (nextPenetration > previousPenetration + 1.0E-4) {
            this.setPos(previousPosition.x, previousPosition.y, previousPosition.z);
            this.burrowRootVelocity = Vec3.ZERO;
            this.syncBurrowHeadOffsetFromPosition();
            return false;
        }
        return true;
    }

    private void syncBurrowHeadOffsetFromPosition() {
        if (this.burrowCenter == null) {
            return;
        }
        this.burrowHeadOffset = this.getY() - (this.burrowCenter.getY() + 1.0);
        this.burrowHeadOffsetVector = new Vec3(
                this.getX() - (this.burrowCenter.getX() + 0.5),
                0.0,
                this.getZ() - (this.burrowCenter.getZ() + 0.5)
        );
    }

    private void beginBurrowExit() {
        this.burrowPhase = BurrowPhase.EXITING;
        this.burrowPhaseTicks = 0;
        this.burrowExitTravel = 0.0;
        this.burrowExitBlockedTicks = 0;
        Vec3 heading = new Vec3(
                this.burrowEntryHeading.x,
                0.0,
                this.burrowEntryHeading.z
        );
        this.burrowExitDirection = heading.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : heading.normalize();
        Vec3 clearDirection = this.chooseBurrowExitDirection();
        if (clearDirection.lengthSqr() > 1.0E-8) {
            this.burrowExitDirection = clearDirection;
        }
        this.burrowEntryBlend = 1.0F;
        this.burrowRootVelocity = Vec3.ZERO;
        this.burrowTargetHeadOffset = 0.6;
        this.burrowAttackTarget = null;
        this.burrowNightExtended = false;
    }

    private void tickBurrowExiting() {
        this.burrowPhaseTicks++;
        double riseProgress = Mth.clamp(
                (this.getY() - (this.burrowCenter.getY() - 2.0)) / 4.6,
                0.0,
                1.0
        );
        double horizontalBlend = smoothEntryProgress(riseProgress);
        this.burrowEntryBlend = (float) (1.0 - horizontalBlend);

        Vec3 direction = new Vec3(0.0, 1.0 - horizontalBlend, 0.0)
                .add(this.burrowExitDirection.scale(horizontalBlend));
        if (direction.lengthSqr() < 1.0E-8) {
            direction = new Vec3(0.0, 1.0, 0.0);
        } else {
            direction = direction.normalize();
        }

        Vec3 probe = this.position().add(direction.scale(0.35));
        if (!WormWaterPathfinder.isBurrowExitNavigable(this, probe)) {
            this.burrowExitBlockedTicks++;
            Vec3 alternate = this.chooseBurrowExitDirection();
            if (alternate.lengthSqr() > 1.0E-8) {
                this.burrowExitDirection = alternate;
                direction = new Vec3(0.0, 1.0 - horizontalBlend, 0.0)
                        .add(alternate.scale(horizontalBlend))
                        .normalize();
                probe = this.position().add(direction.scale(0.35));
            }
            if (!WormWaterPathfinder.isBurrowExitNavigable(this, probe)) {
                Vec3 upward = new Vec3(0.0, 1.0, 0.0);
                Vec3 upwardProbe = this.position().add(upward.scale(0.25));
                if (WormWaterPathfinder.isBurrowExitNavigable(this, upwardProbe)) {
                    direction = upward;
                } else {
                    return;
                }
            }
        } else {
            this.burrowExitBlockedTicks = 0;
        }

        double moved = this.moveBurrowRootInDirection(direction, 0.14);
        this.burrowExitTravel += moved;

        Vec3 tail = this.motion.nodePosition(this, WormMotion.NODE_COUNT - 1, 1.0F);
        double tailHorizontal = Math.sqrt(
                Math.pow(tail.x - (this.burrowCenter.getX() + 0.5), 2.0)
                        + Math.pow(tail.z - (this.burrowCenter.getZ() + 0.5), 2.0)
        );
        if (this.burrowExitTravel >= BURROW_EXIT_CLEARANCE
                && tail.y > this.burrowCenter.getY() + 0.8
                && tailHorizontal > 1.35) {
            this.finishBurrowExit();
        } else if (this.burrowExitTravel >= BURROW_EXIT_CLEARANCE + 3.0
                && tail.y > this.burrowCenter.getY() + 0.25
                && tailHorizontal > 0.95) {
            this.finishBurrowExit();
        }
    }

    private Vec3 chooseBurrowExitDirection() {
        Vec3 base = this.burrowExitDirection.lengthSqr() < 1.0E-8
                ? this.burrowEntryHeading
                : this.burrowExitDirection;
        if (base.lengthSqr() < 1.0E-8) {
            base = new Vec3(0.0, 0.0, -1.0);
        }
        base = new Vec3(base.x, 0.0, base.z).normalize();
        double[] turns = {0.0, Math.PI / 4.0, -Math.PI / 4.0,
                Math.PI / 2.0, -Math.PI / 2.0, Math.PI};
        for (double turn : turns) {
            double cosine = Math.cos(turn);
            double sine = Math.sin(turn);
            Vec3 candidate = new Vec3(
                    base.x * cosine - base.z * sine,
                    0.0,
                    base.x * sine + base.z * cosine
            ).normalize();
            if (WormWaterPathfinder.isBurrowExitNavigable(
                    this,
                    this.position().add(candidate.scale(0.45))
            )) {
                return candidate;
            }
        }
        return Vec3.ZERO;
    }

    private void finishBurrowExit() {
        if (this.burrowHeldTarget != null
                && this.burrowHeldTicks < BURROW_HELD_TICKS) {
            return;
        }
        this.releaseBurrowTarget();
        this.burrowPhase = BurrowPhase.NONE;
        this.burrowCenter = null;
        this.burrowAttackTarget = null;
        this.burrowPresence.clear();
        this.burrowNightExtended = false;
        this.burrowHeadOffset = 0.0;
        this.burrowHeadOffsetVector = Vec3.ZERO;
        this.burrowTargetHeadOffset = 0.0;
        this.burrowExitTravel = 0.0;
        this.burrowExitBlockedTicks = 0;
        this.burrowExitDirection = Vec3.ZERO;
        this.burrowRootVelocity = Vec3.ZERO;
        this.burrowRetractStart = Vec3.ZERO;
        this.burrowRetractControl = Vec3.ZERO;
        this.burrowRetractProgress = 0.0;
        this.burrowStrikeBlockedTicks = 0;
        this.burrowPreviousJawDistance = Double.POSITIVE_INFINITY;
        this.burrowEntryBlend = 0.0F;
        this.burrowEntryHeading = Vec3.ZERO;
        this.burrowEntryStage = 0;
        this.burrowEntryStageTicks = 0;
        this.burrowEntryHeadStart = Vec3.ZERO;
        this.burrowEntryAnchorStart = Vec3.ZERO;
        this.burrowEntryTailStart = Vec3.ZERO;
        this.burrowEntryAnchorCurrent = Vec3.ZERO;
        this.burrowEntryTailCurrent = Vec3.ZERO;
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
                this.burrowCenter.getX() + 0.5 + this.burrowHeadOffsetVector.x,
                this.burrowCenter.getY() + 1.0 + this.burrowHeadOffset,
                this.burrowCenter.getZ() + 0.5 + this.burrowHeadOffsetVector.z
        );
    }

    private Vec3 burrowMouthPosition() {
        return this.burrowCenter == null
                ? this.position()
                : new Vec3(
                        this.burrowCenter.getX() + 0.5,
                        this.burrowCenter.getY() + 1.05,
                        this.burrowCenter.getZ() + 0.5
                );
    }

    private Vec3 burrowTailAnchor() {
        if (this.burrowCenter == null) {
            return this.position().subtract(0.0, 8.0, 0.0);
        }
        double bodyDepth = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1) + 0.7;
        double depth = bodyDepth;
        if (this.burrowPhase == BurrowPhase.DIGGING) {
            depth = Math.min(
                    bodyDepth,
                    Math.max(0.35, this.burrowDigLayer)
            );
        } else if (this.burrowPhase == BurrowPhase.EXITING) {
            Vec3 deepTail = new Vec3(
                    this.burrowCenter.getX() + 0.5,
                    this.burrowCenter.getY() - bodyDepth,
                    this.burrowCenter.getZ() + 0.5
            );
            Vec3 trailingTail = this.position().subtract(
                    this.burrowExitDirection.scale(WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1))
            );
            double blend = Mth.clamp(
                    this.burrowExitTravel / BURROW_EXIT_CLEARANCE,
                    0.0,
                    1.0
            );
            return deepTail.lerp(trailingTail, blend);
        }
        return new Vec3(
                this.burrowCenter.getX() + 0.5,
                this.burrowCenter.getY() - depth,
                this.burrowCenter.getZ() + 0.5
        );
    }

    private double burrowSwayAmount() {
        if (this.burrowPhase != BurrowPhase.RESTING) {
            return 0.0;
        }
        if (this.burrowNightExtended) {
            return 0.085;
        }
        return this.deepBurrow ? 0.008 : 0.025;
    }

    private Vec3 burrowJawPosition() {
        return WormHitboxRig.jawCenter(this, 1.0F);
    }

    private boolean isBurrowAnchorPhase() {
        return this.burrowPhase == BurrowPhase.ENTERING
                || this.burrowPhase == BurrowPhase.STRIKING
                || this.burrowPhase == BurrowPhase.PEAK
                || this.burrowPhase == BurrowPhase.HOLDING
                || this.burrowPhase == BurrowPhase.RETRACTING;
    }

    private Vec3 burrowAnchorPosition() {
        if (this.burrowPhase == BurrowPhase.ENTERING) {
            return this.burrowEntryAnchorCurrent;
        }
        return this.burrowAnchorStart.lerp(
                this.burrowMouthPosition(),
                this.burrowAnchorProgress
        );
    }

    private Vec3 burrowAnchorTailPosition() {
        return this.burrowPhase == BurrowPhase.ENTERING
                ? this.burrowEntryTailCurrent
                : this.burrowAnchorTailAt(this.burrowAnchorProgress);
    }

    private Vec3 burrowAnchorTailAt(double progress) {
        Vec3 initialDirection = this.burrowAnchorTailStart
                .subtract(this.burrowAnchorStart)
                .normalize();
        Vec3 entranceDirection = new Vec3(0.0, -1.0, 0.0);
        Vec3 direction = initialDirection.lerp(
                entranceDirection,
                progress
        );
        if (direction.lengthSqr() < 1.0E-8) {
            direction = entranceDirection;
        }
        Vec3 anchor = this.burrowAnchorStart.lerp(this.burrowMouthPosition(), progress);
        return anchor.add(direction.normalize().scale(WormMotion.REST_LENGTH));
    }

    private Vec3 burrowHeading() {
        if (this.burrowPhase == BurrowPhase.STRIKING
                && this.burrowAttackTarget != null
                && this.burrowAttackTarget.isAlive()) {
            Vec3 targetPoint = this.burrowAttackTarget.position().add(
                    0.0,
                    this.burrowAttackTarget.getBbHeight() * 0.5,
                    0.0
            );
            Vec3 toward = targetPoint.subtract(this.position());
            if (toward.lengthSqr() > 1.0E-8) {
                return toward.normalize();
            }
        }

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
                && (!this.deepBurrow || this.burrowHeadOffset > -2.2)) {
            tuckTarget = 0.0F;
            maxillaTarget = 0.0F;
        } else if (this.burrowPhase == BurrowPhase.STRIKING
                || this.burrowPhase == BurrowPhase.PEAK) {
            tuckTarget = 0.0F;
            maxillaTarget = 0.0F;
            closeTarget = this.burrowHeldTarget != null ? 1.0F : 0.0F;
        } else if (this.burrowPhase == BurrowPhase.HOLDING
                || this.burrowPhase == BurrowPhase.RETRACTING) {
            tuckTarget = 0.0F;
            closeTarget = 1.0F;
            maxillaTarget = 0.0F;
        }

        this.jawTuckBlend = approach(this.jawTuckBlend, tuckTarget, 0.12F);
        this.jawCloseBlend = approach(this.jawCloseBlend, closeTarget, 0.25F);
        this.maxillaTuckBlend = approach(this.maxillaTuckBlend, maxillaTarget, 0.10F);
    }

    public boolean isInBurrow() {
        return this.burrowPhase != BurrowPhase.NONE;
    }

    boolean isBurrowEntering() {
        return this.burrowPhase == BurrowPhase.ENTERING;
    }

    boolean isBurrowStriking() {
        return this.burrowPhase == BurrowPhase.STRIKING;
    }

    public boolean isBurrowAnchorActive() {
        return this.motion.isBurrowAnchorActive();
    }

    public boolean isBurrowAttackAnchorActive() {
        return this.motion.isBurrowAnchorActive()
                && (this.burrowPhase == BurrowPhase.STRIKING
                || this.burrowPhase == BurrowPhase.PEAK
                || this.burrowPhase == BurrowPhase.HOLDING
                || this.burrowPhase == BurrowPhase.RETRACTING);
    }

    double burrowAttackAnchorBlend() {
        return this.isBurrowAttackAnchorActive()
                ? smoothEntryProgress(this.burrowAnchorProgress)
                : 0.0;
    }

    double burrowAnchorProgressForPreview() {
        return this.burrowAnchorProgress;
    }

    void setBurrowAnchorProgressForPreview(double value) {
        this.burrowAnchorProgress = Mth.clamp(value, 0.0, 1.0);
    }

    boolean isBurrowRetracting() {
        return this.burrowPhase == BurrowPhase.RETRACTING;
    }

    public boolean isHoldingEntity(LivingEntity target) {
        return target != null && this.burrowHeldTarget == target;
    }

    public int getHeldTargetId() {
        return this.entityData.get(HELD_TARGET_ID);
    }

    public LivingEntity getHeldTargetForRender() {
        int id = this.getHeldTargetId();
        if (id < 0) {
            return null;
        }
        Entity entity = this.level().getEntity(id);
        return entity instanceof LivingEntity living ? living : null;
    }

    public Vec3 heldTargetRenderPosition(float partialTick) {
        return WormHitboxRig.jawCenter(this, partialTick);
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
        tag.putInt("BurrowDigBlockCursor", this.burrowDigBlockCursor);
        tag.putInt("BurrowPhaseTicks", this.burrowPhaseTicks);
        tag.putDouble("BurrowExitTravel", this.burrowExitTravel);
        tag.putDouble("BurrowExitDirectionX", this.burrowExitDirection.x);
        tag.putDouble("BurrowExitDirectionZ", this.burrowExitDirection.z);
        tag.putInt("BurrowSearchCooldown", this.burrowSearchCooldownTicks);
        tag.putInt("BurrowAttackCooldown", this.burrowAttackCooldownTicks);
        tag.putInt("BurrowNightSegments", this.burrowNightSegments);
        tag.putBoolean("BurrowNightExtended", this.burrowNightExtended);
        tag.putDouble("BurrowHeadOffset", this.burrowHeadOffset);
        tag.putDouble("BurrowHeadOffsetX", this.burrowHeadOffsetVector.x);
        tag.putDouble("BurrowHeadOffsetZ", this.burrowHeadOffsetVector.z);
        tag.putDouble("BurrowBaseHeadOffset", this.burrowBaseHeadOffset);
        tag.putDouble("BurrowTargetHeadOffset", this.burrowTargetHeadOffset);
        tag.putFloat("BurrowEntryBlend", this.burrowEntryBlend);
        tag.putInt("BurrowEntryStage", this.burrowEntryStage);
        tag.putInt("BurrowEntryStageTicks", this.burrowEntryStageTicks);
        putBurrowVector(tag, "BurrowEntryHeadStart", this.burrowEntryHeadStart);
        putBurrowVector(tag, "BurrowEntryAnchorStart", this.burrowEntryAnchorStart);
        putBurrowVector(tag, "BurrowEntryTailStart", this.burrowEntryTailStart);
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
        this.burrowDigBlockCursor = Math.max(
                0,
                Math.min(WormBurrowController.BLOCKS_PER_LAYER - 1, tag.getInt("BurrowDigBlockCursor"))
        );
        this.burrowPhaseTicks = Math.max(0, tag.getInt("BurrowPhaseTicks"));
        this.burrowExitTravel = Math.max(0.0, tag.getDouble("BurrowExitTravel"));
        this.burrowExitDirection = new Vec3(
                tag.getDouble("BurrowExitDirectionX"),
                0.0,
                tag.getDouble("BurrowExitDirectionZ")
        );
        this.burrowExitBlockedTicks = 0;
        this.burrowStrikeBlockedTicks = 0;
        this.burrowAnchorProgress = 0.0;
        this.burrowAnchorBlockedTicks = 0;
        this.burrowRootVelocity = Vec3.ZERO;
        this.burrowRetractStart = Vec3.ZERO;
        this.burrowRetractControl = Vec3.ZERO;
        this.burrowRetractEnd = Vec3.ZERO;
        this.burrowRetractDuration = BURROW_RETRACT_PATH_TICKS;
        this.burrowRetractProgress = 0.0;
        this.burrowHeldTarget = null;
        this.burrowHeldTicks = 0;
        this.entityData.set(HELD_TARGET_ID, -1);
        this.ignoredBurrowTarget = null;
        this.ignoredBurrowTargetTicks = 0;
        this.burrowAnchorStart = Vec3.ZERO;
        this.burrowAnchorTailStart = Vec3.ZERO;
        this.burrowPreviousJawDistance = Double.POSITIVE_INFINITY;
        this.burrowSearchCooldownTicks = Math.max(0, tag.getInt("BurrowSearchCooldown"));
        this.burrowAttackCooldownTicks = Math.max(0, tag.getInt("BurrowAttackCooldown"));
        this.burrowNightSegments = tag.getInt("BurrowNightSegments") == 3 ? 3 : 2;
        this.burrowNightExtended = tag.getBoolean("BurrowNightExtended");
        this.burrowHeadOffset = tag.getDouble("BurrowHeadOffset");
        this.burrowHeadOffsetVector = new Vec3(
                tag.getDouble("BurrowHeadOffsetX"),
                0.0,
                tag.getDouble("BurrowHeadOffsetZ")
        );
        this.burrowBaseHeadOffset = tag.getDouble("BurrowBaseHeadOffset");
        this.burrowTargetHeadOffset = tag.contains("BurrowTargetHeadOffset")
                ? tag.getDouble("BurrowTargetHeadOffset")
                : this.burrowBaseHeadOffset;
        this.burrowEntryBlend = Math.max(0.0F, Math.min(1.0F, tag.getFloat("BurrowEntryBlend")));
        this.burrowEntryStage = Math.max(0, Math.min(BURROW_ENTRY_STAGES, tag.getInt("BurrowEntryStage")));
        this.burrowEntryStageTicks = Math.max(0, Math.min(BURROW_ENTRY_STAGE_TICKS, tag.getInt("BurrowEntryStageTicks")));
        this.burrowEntryHeadStart = readBurrowVector(tag, "BurrowEntryHeadStart");
        this.burrowEntryAnchorStart = readBurrowVector(tag, "BurrowEntryAnchorStart");
        this.burrowEntryTailStart = readBurrowVector(tag, "BurrowEntryTailStart");
        this.burrowEntryAnchorCurrent = this.burrowEntryAnchorStart;
        this.burrowEntryTailCurrent = this.burrowEntryTailStart;
        this.burrowEntryHeading = new Vec3(
                tag.getDouble("BurrowHeadingX"),
                tag.getDouble("BurrowHeadingY"),
                tag.getDouble("BurrowHeadingZ")
        );
        this.burrowCenter = tag.contains("BurrowCenter")
                ? BlockPos.of(tag.getLong("BurrowCenter"))
                : null;
        this.burrowAttackTarget = null;
        this.burrowHeldTarget = null;
        this.burrowPresence.clear();
        this.burrowBiteApplied = false;
        if (this.burrowCenter == null) {
            this.burrowPhase = BurrowPhase.NONE;
        } else if (this.burrowPhase == BurrowPhase.STRIKING
                || this.burrowPhase == BurrowPhase.HOLDING
                || this.burrowPhase == BurrowPhase.RETRACTING
                || this.burrowPhase == BurrowPhase.PEAK) {
            this.burrowPhase = BurrowPhase.RESTING;
            this.burrowAttackCooldownTicks = Math.max(this.burrowAttackCooldownTicks, 60);
            this.burrowHeadOffsetVector = Vec3.ZERO;
        }
        if (this.burrowPhase != BurrowPhase.NONE) {
            this.swimState = this.burrowPhase == BurrowPhase.DIGGING
                    ? SwimState.CRAWLING
                    : SwimState.IDLE;
            this.updateBurrowPosition();
        }
    }

    public boolean isCrawling() {
        return this.burrowPhase == BurrowPhase.NONE && this.swimState == SwimState.CRAWLING;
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

    private static void putBurrowVector(CompoundTag tag, String key, Vec3 value) {
        tag.putDouble(key + "X", value.x);
        tag.putDouble(key + "Y", value.y);
        tag.putDouble(key + "Z", value.z);
    }

    private static Vec3 readBurrowVector(CompoundTag tag, String key) {
        return new Vec3(
                tag.getDouble(key + "X"),
                tag.getDouble(key + "Y"),
                tag.getDouble(key + "Z")
        );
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
        EXITING,
        HOLDING,
        RETRACTING,
        PEAK
    }

    private record BurrowPresence(
            long firstSeenTick,
            Vec3 lastPosition,
            boolean onSand
    ) {
    }
}
