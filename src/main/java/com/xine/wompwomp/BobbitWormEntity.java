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
    private int swimPathIndex;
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
        if (this.stateTicks > 0) {
            this.stateTicks--;
        }

        if (this.swimState == SwimState.IDLE) {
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

        if (this.stateTicks <= 0 || !this.advanceSwimPath()) {
            if (!this.startWaterRoute()) {
                this.beginIdle();
            }
            return;
        }

        Vec3 toTarget = this.swimTarget.subtract(this.position());
        if (toTarget.lengthSqr() < 1.0E-8) {
            this.beginIdle();
            return;
        }

        Vec3 safeHeading = this.motion.avoidSelfHeading(this, toTarget.normalize());
        safeHeading = this.motion.constrainHeadDirection(this, safeHeading);
        this.turnToward(safeHeading);
        Vec3 heading = this.getLookAngle();
        if (heading.lengthSqr() < 1.0E-8) {
            heading = safeHeading;
        } else {
            heading = heading.normalize();
        }

        boolean thrustAllowed = SwimSteering.canThrustToward(heading, safeHeading);
        Vec3 desiredVelocity = thrustAllowed ? heading.scale(SWIM_SPEED) : Vec3.ZERO;
        double acceleration = thrustAllowed ? 0.012 : 0.018;
        Vec3 velocity = WormMotion.approachVelocity(this.getDeltaMovement(), desiredVelocity, acceleration);
        velocity = SwimSteering.constrainVelocityToForward(velocity, heading);
        if (velocity.length() > MAX_SPEED) {
            velocity = velocity.normalize().scale(MAX_SPEED);
        }

        Vec3 nextPosition = this.position().add(velocity);
        if (!WormWaterPathfinder.isNavigable(this, nextPosition)) {
            if (!this.startWaterRoute()) {
                this.beginIdle();
            }
            return;
        }

        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private boolean startWaterRoute() {
        List<Vec3> route = WormWaterPathfinder.findPath(
                this,
                this.random,
                this.getY() > -30.0
        );
        if (route.isEmpty()) {
            this.swimPath = List.of();
            this.swimPathIndex = 0;
            this.swimTarget = null;
            return false;
        }

        this.swimPath = route;
        this.swimPathIndex = 0;
        this.swimTarget = route.get(0);
        this.swimState = SwimState.SWIMMING;
        this.stateTicks = Math.max(240, route.size() * 24);
        return true;
    }

    private boolean advanceSwimPath() {
        while (this.swimPathIndex < this.swimPath.size()) {
            Vec3 waypoint = this.swimPath.get(this.swimPathIndex);
            if (this.position().distanceToSqr(waypoint) > 0.72 * 0.72) {
                this.swimTarget = waypoint;
                return true;
            }
            this.swimPathIndex++;
        }

        this.swimTarget = null;
        return false;
    }

    private void beginIdle() {
        this.swimState = SwimState.IDLE;
        this.stateTicks = 8 + this.random.nextInt(15);
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathIndex = 0;
        Vec3 velocity = WormMotion.approachVelocity(this.getDeltaMovement(), Vec3.ZERO, 0.012);
        this.setDeltaMovement(velocity.lengthSqr() < 0.000004 ? Vec3.ZERO : velocity);
    }

    private void turnToward(Vec3 direction) {
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        Vec3 constrainedTarget = this.motion.constrainHeadDirection(this, direction);
        double horizontal = Math.sqrt(
                constrainedTarget.x * constrainedTarget.x
                        + constrainedTarget.z * constrainedTarget.z
        );
        float targetYaw = (float) (Mth.atan2(
                constrainedTarget.z,
                constrainedTarget.x
        ) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(
                constrainedTarget.y,
                horizontal
        ) * (180.0 / Math.PI)));
        targetPitch = Mth.clamp(targetPitch, -60.0F, 60.0F);
        float yawError = Mth.wrapDegrees(targetYaw - this.getYRot());
        float pitchError = Mth.wrapDegrees(targetPitch - this.getXRot());

        this.yawVelocity = WormMotion.smoothTurnVelocity(this.yawVelocity, yawError, 4.0F, 0.48F);
        this.pitchVelocity = WormMotion.smoothTurnVelocity(this.pitchVelocity, pitchError, 2.8F, 0.34F);
        this.setYRot(this.getYRot() + this.yawVelocity);
        this.setXRot(Mth.clamp(this.getXRot() + this.pitchVelocity, -60.0F, 60.0F));

        Vec3 actualHeading = this.getLookAngle().normalize();
        Vec3 constrainedHeading = this.motion.constrainHeadDirection(this, actualHeading);
        if (actualHeading.dot(constrainedHeading) < 0.999999) {
            double constrainedHorizontal = Math.sqrt(
                    constrainedHeading.x * constrainedHeading.x
                            + constrainedHeading.z * constrainedHeading.z
            );
            float constrainedYaw = (float) (Mth.atan2(
                    constrainedHeading.z,
                    constrainedHeading.x
            ) * (180.0 / Math.PI)) - 90.0F;
            float constrainedPitch = (float) (-(Mth.atan2(
                    constrainedHeading.y,
                    constrainedHorizontal
            ) * (180.0 / Math.PI)));
            this.setYRot(constrainedYaw);
            this.setXRot(constrainedPitch);
            this.yawVelocity = 0.0F;
            this.pitchVelocity = 0.0F;
        }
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
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.swimState = SwimState.IDLE;
        this.stateTicks = Math.max(20, tag.getInt("StateTicks"));
        this.swimTarget = null;
        this.swimPath = List.of();
        this.swimPathIndex = 0;
    }

    private enum SwimState {
        IDLE,
        SWIMMING
    }
}
