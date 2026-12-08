package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BobbitWormEntity extends WaterAnimal {
    private static final net.minecraft.network.syncher.EntityDataAccessor<CompoundTag> MOTION_SYNC =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    BobbitWormEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG
            );

    private static final double SWIM_SPEED = 0.105;
    private static final double MAX_SPEED = 0.13;
    private final WormMotion motion = new WormMotion();
    private WormHitboxRig.CollisionSnapshot collisionSnapshot = WormHitboxRig.CollisionSnapshot.empty();

    private SwimState swimState = SwimState.IDLE;
    private int stateTicks = 0;
    private Vec3 swimTarget;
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

            if (this.stateTicks <= 0) {
                Vec3 target = this.findWaterTarget();
                if (target != null) {
                    this.swimTarget = target;
                    this.swimState = SwimState.SWIMMING;
                    this.stateTicks = 100 + this.random.nextInt(60);
                } else {
                    this.stateTicks = 20 + this.random.nextInt(30);
                }
            }
            return;
        }

        if (this.swimTarget == null || this.stateTicks <= 0
                || this.position().distanceToSqr(this.swimTarget) < 2.0) {
            this.beginIdle();
            return;
        }

        Vec3 toTarget = this.swimTarget.subtract(this.position());
        if (toTarget.lengthSqr() < 1.0E-8) {
            this.beginIdle();
            return;
        }

        Vec3 safeHeading = this.motion.avoidSelfHeading(this, toTarget.normalize());
        this.turnToward(safeHeading);
        Vec3 heading = this.getLookAngle();
        if (heading.lengthSqr() < 1.0E-8) {
            heading = toTarget.normalize();
        } else {
            heading = heading.normalize();
        }

        Vec3 desiredVelocity = heading.scale(SWIM_SPEED);
        Vec3 velocity = approachVelocity(this.getDeltaMovement(), desiredVelocity, 0.0065);
        if (velocity.length() > MAX_SPEED) {
            velocity = velocity.normalize().scale(MAX_SPEED);
        }

        Vec3 nextPosition = this.position().add(velocity);
        AABB nextBounds = this.getBoundingBox().move(velocity);
        BlockPos nextBlock = BlockPos.containing(nextPosition);
        boolean waterAhead = this.level().getFluidState(nextBlock).is(FluidTags.WATER);
        if (!waterAhead || !this.level().noCollision(this, nextBounds)) {
            this.swimTarget = this.findWaterTarget();
            this.setDeltaMovement(approachVelocity(this.getDeltaMovement(), Vec3.ZERO, 0.0075));
            if (this.swimTarget == null) {
                this.beginIdle();
            }
            return;
        }

        this.setDeltaMovement(velocity);
        this.move(MoverType.SELF, velocity);
    }

    private Vec3 findWaterTarget() {
        boolean seekingDepth = this.getY() > -30.0;
        for (int attempt = 0; attempt < 40; attempt++) {
            double x = this.random.nextDouble() * 2.0 - 1.0;
            double y = seekingDepth
                    ? -(0.65 + this.random.nextDouble() * 0.55)
                    : (this.random.nextDouble() * 2.0 - 1.0) * 0.30;
            double z = this.random.nextDouble() * 2.0 - 1.0;
            Vec3 direction = new Vec3(x, y, z);
            if (direction.lengthSqr() < 0.03) {
                continue;
            }

            double distance = seekingDepth
                    ? 7.0 + this.random.nextDouble() * 9.0
                    : 5.0 + this.random.nextDouble() * 10.0;
            Vec3 candidate = this.position().add(direction.normalize().scale(distance));
            BlockPos blockPos = BlockPos.containing(candidate);
            if (seekingDepth && blockPos.getY() >= this.blockPosition().getY()) {
                continue;
            }
            if (!this.level().getFluidState(blockPos).is(FluidTags.WATER)) {
                continue;
            }

            Vec3 target = new Vec3(
                    blockPos.getX() + 0.5,
                    blockPos.getY() + 0.5,
                    blockPos.getZ() + 0.5
            );
            AABB candidateBounds = this.getBoundingBox().move(target.subtract(this.position()));
            if (this.level().noCollision(this, candidateBounds)) {
                return target;
            }
        }
        return null;
    }

    private void beginIdle() {
        this.swimState = SwimState.IDLE;
        this.stateTicks = 20 + this.random.nextInt(40);
        this.swimTarget = null;
        Vec3 velocity = this.getDeltaMovement().scale(0.52);
        this.setDeltaMovement(velocity.lengthSqr() < 0.000004 ? Vec3.ZERO : velocity);
    }

    private void turnToward(Vec3 direction) {
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float targetYaw = (float) (Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI)));
        float yawError = Mth.wrapDegrees(targetYaw - this.getYRot());
        float pitchError = Mth.wrapDegrees(targetPitch - this.getXRot());

        this.yawVelocity = smoothTurnVelocity(this.yawVelocity, yawError, 2.8F, 0.34F);
        this.pitchVelocity = smoothTurnVelocity(this.pitchVelocity, pitchError, 1.8F, 0.22F);
        this.setYRot(this.getYRot() + this.yawVelocity);
        this.setXRot(Mth.clamp(this.getXRot() + this.pitchVelocity, -82.0F, 82.0F));
    }

    static float smoothTurnVelocity(float currentVelocity, float angularError, float maximumRate, float acceleration) {
        float brakingRate = (float) Math.sqrt(Math.max(0.0F, 2.0F * acceleration * Math.abs(angularError)));
        float targetVelocity = Math.copySign(Math.min(maximumRate, brakingRate), angularError);
        return currentVelocity + Mth.clamp(targetVelocity - currentVelocity, -acceleration, acceleration);
    }

    static Vec3 approachVelocity(Vec3 current, Vec3 target, double maximumAcceleration) {
        Vec3 difference = target.subtract(current);
        double distance = difference.length();
        if (distance <= maximumAcceleration || distance < 1.0E-8) {
            return target;
        }
        return current.add(difference.scale(maximumAcceleration / distance));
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
        tag.putInt("SwimState", this.swimState.ordinal());
        tag.putInt("StateTicks", this.stateTicks);
        if (this.swimTarget != null) {
            tag.putDouble("TargetX", this.swimTarget.x);
            tag.putDouble("TargetY", this.swimTarget.y);
            tag.putDouble("TargetZ", this.swimTarget.z);
            tag.putBoolean("HasTarget", true);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        int state = Mth.clamp(tag.getInt("SwimState"), 0, SwimState.values().length - 1);
        this.swimState = SwimState.values()[state];
        this.stateTicks = Math.max(0, tag.getInt("StateTicks"));
        this.swimTarget = tag.getBoolean("HasTarget")
                ? new Vec3(tag.getDouble("TargetX"), tag.getDouble("TargetY"), tag.getDouble("TargetZ"))
                : null;
    }

    private enum SwimState {
        IDLE,
        SWIMMING
    }
}
