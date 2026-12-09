package com.xine.wompwomp;

import net.minecraft.nbt.CompoundTag;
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
    private final WormMotion motion = new WormMotion();
    private WormHitboxRig.CollisionSnapshot collisionSnapshot = WormHitboxRig.CollisionSnapshot.empty();

    private SwimState swimState = SwimState.IDLE;
    private int stateTicks = 0;
    private Vec3 swimTarget;
    private List<Vec3> swimPath = List.of();
    private SwimPathFollower swimPathFollower;
    private int swimPathSegment;
    private double swimPathProgress;
    private Vec3 swimCourseHeading = Vec3.ZERO;
    private int patrolChunkX;
    private int patrolChunkZ;
    private int patrolDirection;
    private int swimRouteSequence;
    private boolean patrolInitialized;
    private int blockedTicks;
    private float yawVelocity;
    private float pitchVelocity;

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

        this.tickSwimBehavior();
        this.motion.tickServer(this, this.swimState == SwimState.SWIMMING);
        WormHitboxRig.resolveSelfContacts(this, this.motion);
        WormHitboxRig.resolveBlockContacts(this, this.motion);
        this.collisionSnapshot = WormHitboxRig.scan(this);
        this.entityData.set(MOTION_SYNC, this.motion.writeSyncData(this));
    }

    private void tickSwimBehavior() {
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

        SwimPathFollower.Sample pathSample = this.advanceSwimPath();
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

        Vec3 desiredHeading = this.motion.avoidSelfHeading(this, toTarget.normalize());
        this.turnToward(desiredHeading);
        Vec3 heading = this.getLookAngle();
        if (heading.lengthSqr() < 1.0E-8) {
            heading = desiredHeading;
        } else {
            heading = heading.normalize();
        }

        double thrustScale = SwimSteering.forwardThrustScale(heading, desiredHeading);
        Vec3 desiredVelocity = heading.scale(SWIM_SPEED * thrustScale);
        Vec3 velocity = WormMotion.approachVelocity(
                this.getDeltaMovement(),
                desiredVelocity,
                thrustScale > 0.02 ? 0.009 : 0.016
        );
        velocity = SwimSteering.constrainVelocityToForward(velocity, heading);
        if (velocity.length() > MAX_SPEED) {
            velocity = velocity.normalize().scale(MAX_SPEED);
        }

        Vec3 nextPosition = this.position().add(velocity);
        if (!this.patrolBounds().containsChunk(nextPosition)
                || !WormWaterPathfinder.isNavigableWithinChunk(this, nextPosition, this.patrolBounds())) {
            this.blockedTicks++;
            this.setDeltaMovement(WormMotion.approachVelocity(
                    this.getDeltaMovement(),
                    Vec3.ZERO,
                    0.016
            ));
            if (this.blockedTicks >= 16) {
                if (!this.startWaterRoute()) {
                    this.beginIdle();
                }
            }
            return;
        }

        this.blockedTicks = 0;
        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private boolean startWaterRoute() {
        ChunkPatrol.Bounds bounds = this.ensurePatrolBounds();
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

        List<ChunkPatrol.Plan> plans = ChunkPatrol.createPlans(
                this.position(),
                preferredCourse,
                bounds,
                this.patrolDirection,
                this.getUUID().getLeastSignificantBits(),
                this.swimRouteSequence
        );
        ChunkPatrol.Route route = WormWaterPathfinder.findPatrolPath(
                this,
                bounds,
                preferredCourse,
                plans
        );
        if (route == null || route.points().size() < 2) {
            this.swimPath = List.of();
            this.swimPathFollower = null;
            this.swimPathSegment = 0;
            this.swimPathProgress = 0.0;
            this.swimTarget = null;
            return false;
        }

        this.patrolDirection = route.direction();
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

    private ChunkPatrol.Bounds ensurePatrolBounds() {
        int currentChunkX = ChunkPatrol.chunkCoordinate(this.getX());
        int currentChunkZ = ChunkPatrol.chunkCoordinate(this.getZ());
        if (!this.patrolInitialized
                || currentChunkX != this.patrolChunkX
                || currentChunkZ != this.patrolChunkZ) {
            this.patrolChunkX = currentChunkX;
            this.patrolChunkZ = currentChunkZ;
            if (!this.patrolInitialized) {
                this.patrolDirection = (this.getUUID().getLeastSignificantBits() & 1L) == 0L ? 1 : -1;
            }
            this.patrolInitialized = true;
            this.swimRouteSequence = 0;
        }
        return this.patrolBounds();
    }

    private ChunkPatrol.Bounds patrolBounds() {
        return new ChunkPatrol.Bounds(this.patrolChunkX, this.patrolChunkZ);
    }

    private SwimPathFollower.Sample advanceSwimPath() {
        if (this.swimPathFollower == null) {
            return new SwimPathFollower.Sample(this.position(), 0, 0.0, true);
        }
        SwimPathFollower.Sample sample = this.swimPathFollower.advance(
                this.position(),
                this.swimPathSegment,
                this.swimPathProgress,
                2.2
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

    private void turnToward(Vec3 direction) {
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float targetYaw = (float) (Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI)));
        targetPitch = Mth.clamp(targetPitch, -48.0F, 48.0F);
        float yawError = Mth.wrapDegrees(targetYaw - this.getYRot());
        float pitchError = Mth.wrapDegrees(targetPitch - this.getXRot());

        this.yawVelocity = WormMotion.smoothTurnVelocity(this.yawVelocity, yawError, 2.6F, 0.20F);
        this.pitchVelocity = WormMotion.smoothTurnVelocity(this.pitchVelocity, pitchError, 1.45F, 0.12F);
        this.setYRot(this.getYRot() + this.yawVelocity);
        this.setXRot(Mth.clamp(this.getXRot() + this.pitchVelocity, -48.0F, 48.0F));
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
                .add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, 40.0)
                .add(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, 0.0)
                .add(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("StateTicks", this.stateTicks);
        tag.putInt("PatrolChunkX", this.patrolChunkX);
        tag.putInt("PatrolChunkZ", this.patrolChunkZ);
        tag.putInt("PatrolDirection", this.patrolDirection);
        tag.putInt("SwimRouteSequence", this.swimRouteSequence);
        tag.putBoolean("PatrolInitialized", this.patrolInitialized);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.swimState = SwimState.IDLE;
        this.stateTicks = Math.max(20, tag.getInt("StateTicks"));
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathFollower = null;
        this.swimPathSegment = 0;
        this.swimPathProgress = 0.0;
        this.blockedTicks = 0;
        this.swimCourseHeading = Vec3.ZERO;
        this.patrolChunkX = tag.getInt("PatrolChunkX");
        this.patrolChunkZ = tag.getInt("PatrolChunkZ");
        this.patrolDirection = tag.getInt("PatrolDirection") < 0 ? -1 : 1;
        this.swimRouteSequence = Math.max(0, tag.getInt("SwimRouteSequence"));
        this.patrolInitialized = tag.getBoolean("PatrolInitialized");
    }

    private enum SwimState {
        IDLE,
        SWIMMING
    }
}
