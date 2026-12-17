package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WormBurrowController {
    private static final double BURROW_SPEED = 0.38;
    private static final double BURROW_START_SPEED = BURROW_SPEED * 0.25;
    private static final double BURROW_ACCELERATION = 0.02;
    private static final double BURROW_TURN_RADIUS = 2.5;
    private static final double BURROW_ENTRY_DISTANCE = 3.5;
    private static final double BURROW_MIN_PITCH = Math.toRadians(30.0);
    private static final double BURROW_MAX_PITCH = Math.toRadians(60.0);
    private static final double BURROW_MIN_DROP = 2.0;
    private static final double BURROW_MAX_DEPTH = 4.5;
    private static final double BURROW_MAX_SURFACE_DELTA = 6.0;
    private static final int BURROW_TIMEOUT_TICKS = 160;
    private static final int HIDDEN_DURATION_TICKS = 240;
    private static final int SEARCH_INTERVAL_TICKS = 10;
    private static final double BURIED_FRACTION_HIDDEN = 0.80;
    private static final double TRAIL_STEP = 0.2;
    private static final double TRAIL_RESET_DISTANCE = 4.0;
    private static final double BODY_LENGTH = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1);
    private static final double BODY_HALF_WIDTH = WormSeafloorPathfinder.CRAWL_BODY_HALF_WIDTH;
    private static final double BODY_HALF_HEIGHT = WormSeafloorPathfinder.CRAWL_BODY_HALF_HEIGHT;

    private Phase phase = Phase.IDLE;
    private final ArrayList<Vec3> tailTrail = new ArrayList<>();
    private Vec3 latestTail;
    private Vec3 lastRecordedTail;
    private Vec3 burrowStartTail;
    private Vec3 burrowStartHead;
    private Vec3 burrowTarget;
    private Vec3 burrowHeading;
    private Vec3 burrowDiveDir;
    private Vec3 burrowTunnelDir;
    private double burrowSurfaceY;
    private double burrowSpeed;
    private boolean burrowLevelOut;
    private int burrowTicks;
    private int hiddenTicks;
    private int searchCooldownTicks;

    public boolean tryBegin(BobbitWormEntity entity, WormMotion motion) {
        if (this.phase != Phase.IDLE || !entity.isCrawling()) {
            return false;
        }
        if (this.searchCooldownTicks > 0) {
            this.searchCooldownTicks--;
            return false;
        }
        this.searchCooldownTicks = SEARCH_INTERVAL_TICKS;
        if (!entity.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            return false;
        }

        Vec3 head = entity.position();
        Vec3 tail = motion.nodePosition(entity, WormMotion.NODE_COUNT - 1, 1.0F);
        Vec3 facing = horizontalDirection(entity.getLookAngle(), new Vec3(1.0, 0.0, 0.0));
        Vec3 tunnelDirection = facing.scale(-1.0);
        Vec3 entryPoint = tail.add(tunnelDirection.scale(BURROW_ENTRY_DISTANCE));
        WormSeafloorPathfinder.FloorSample floor =
                WormSeafloorPathfinder.findFloorNearPosition(entity, entryPoint, 10.0);
        if (floor == null) {
            return false;
        }

        BlockPos siteBlock = BlockPos.containing(
                floor.x() + 0.5,
                floor.surfaceY() - 0.05,
                floor.z() + 0.5
        );
        if (!WormBurrowMaterials.isDiggable(entity.level().getBlockState(siteBlock))) {
            return false;
        }

        double surfaceY = Mth.clamp(
                floor.surfaceY(),
                tail.y - BURROW_MAX_SURFACE_DELTA,
                tail.y + BURROW_MAX_SURFACE_DELTA
        );
        double targetY = Math.min(surfaceY - BURROW_MAX_DEPTH, tail.y - BURROW_MIN_DROP);
        double pitch = Mth.clamp(
                Math.atan2(tail.y - targetY, BURROW_ENTRY_DISTANCE),
                BURROW_MIN_PITCH,
                BURROW_MAX_PITCH
        );

        this.burrowStartTail = tail;
        this.burrowStartHead = head;
        this.burrowSurfaceY = surfaceY;
        this.burrowTarget = new Vec3(entryPoint.x, targetY, entryPoint.z);
        this.burrowTunnelDir = tunnelDirection;
        this.burrowDiveDir = new Vec3(
                tunnelDirection.x * Math.cos(pitch),
                -Math.sin(pitch),
                tunnelDirection.z * Math.cos(pitch)
        ).normalize();

        Vec3 reverseVelocity = new Vec3(
                -entity.getDeltaMovement().x,
                0.0,
                -entity.getDeltaMovement().z
        );
        this.burrowHeading = reverseVelocity.lengthSqr() > 1.0E-3
                && reverseVelocity.dot(tunnelDirection) > 0.0
                ? reverseVelocity.normalize()
                : tunnelDirection;
        this.burrowSpeed = Math.max(entity.getDeltaMovement().length(), BURROW_START_SPEED);
        this.burrowLevelOut = false;
        this.burrowTicks = 0;
        this.hiddenTicks = 0;
        this.resetTrailFromBody(entity, motion);
        this.phase = Phase.ENTERING;
        entity.beginBurrowingState();
        return true;
    }

    public void tick(BobbitWormEntity entity, WormMotion motion) {
        switch (this.phase) {
            case ENTERING -> this.tickEntering(entity, motion);
            case HIDDEN -> this.tickHidden(entity, motion);
            case EMERGING -> this.tickEmerging(entity, motion);
            case IDLE -> {
            }
        }
    }

    public boolean isActive() {
        return this.phase != Phase.IDLE;
    }

    public boolean isHidden() {
        return this.phase == Phase.HIDDEN;
    }

    public List<Vec3> bodyTrail() {
        if (this.tailTrail.isEmpty()) {
            return List.of();
        }
        ArrayList<Vec3> result = new ArrayList<>(this.tailTrail);
        if (this.latestTail != null
                && result.get(result.size() - 1).distanceToSqr(this.latestTail) > 1.0E-10) {
            result.add(this.latestTail);
        }
        return result;
    }

    private void tickEntering(BobbitWormEntity entity, WormMotion motion) {
        this.burrowTicks++;
        Vec3 tail = this.currentTail(entity, motion);

        if (!this.burrowLevelOut) {
            double down = Math.max(0.0, -this.burrowHeading.y);
            double arcDrop = BURROW_TURN_RADIUS
                    * (1.0 - Math.sqrt(Math.max(0.0, 1.0 - down * down)));
            if (tail.y <= this.burrowTarget.y + arcDrop) {
                this.burrowLevelOut = true;
            }
        }

        this.burrowSpeed += Mth.clamp(
                BURROW_SPEED - this.burrowSpeed,
                -BURROW_ACCELERATION,
                BURROW_ACCELERATION
        );
        Vec3 desiredDirection = this.burrowLevelOut ? this.burrowTunnelDir : this.burrowDiveDir;
        this.burrowHeading = rotateToward(
                this.burrowHeading,
                desiredDirection,
                this.burrowSpeed / BURROW_TURN_RADIUS
        );

        Vec3 tailNext = tail.add(this.burrowHeading.scale(this.burrowSpeed));
        List<Vec3> candidateTrail = this.predictedTrail(tailNext);
        Vec3 headNext = WormShellPhysics.sampleTrailFromEnd(candidateTrail, BODY_LENGTH, entity.position());
        if (!this.preparePassage(entity, candidateTrail)) {
            this.beginEmerging(entity, motion);
            return;
        }

        this.moveHeadTo(entity, headNext);
        this.recordTail(tailNext, entity, motion);

        if (this.buriedFraction(entity, motion) >= BURIED_FRACTION_HIDDEN) {
            this.phase = Phase.HIDDEN;
            this.hiddenTicks = 0;
            entity.setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (this.burrowTicks > BURROW_TIMEOUT_TICKS) {
            this.beginEmerging(entity, motion);
        }
    }

    private void tickHidden(BobbitWormEntity entity, WormMotion motion) {
        entity.setDeltaMovement(Vec3.ZERO);
        this.hiddenTicks++;
        if (this.hiddenTicks >= HIDDEN_DURATION_TICKS) {
            this.beginEmerging(entity, motion);
        }
    }

    private void tickEmerging(BobbitWormEntity entity, WormMotion motion) {
        Vec3 tail = this.currentTail(entity, motion);
        Vec3 toStart = this.burrowStartTail.subtract(tail);
        double distance = toStart.length();
        if (distance <= 0.45) {
            this.finish(entity);
            return;
        }

        this.burrowSpeed = Math.min(BURROW_SPEED, this.burrowSpeed + BURROW_ACCELERATION);
        Vec3 desiredDirection = toStart.scale(1.0 / distance);
        this.burrowHeading = rotateToward(
                this.burrowHeading,
                desiredDirection,
                this.burrowSpeed / BURROW_TURN_RADIUS
        );
        double step = Math.min(this.burrowSpeed, distance);
        Vec3 tailNext = tail.add(this.burrowHeading.scale(step));
        List<Vec3> candidateTrail = this.predictedTrail(tailNext);
        Vec3 headNext = WormShellPhysics.sampleTrailFromEnd(candidateTrail, BODY_LENGTH, entity.position());
        this.moveHeadTo(entity, headNext);
        this.recordTail(tailNext, entity, motion);

        if (tailNext.distanceTo(this.burrowStartTail) <= 0.45) {
            this.finish(entity);
        }
    }

    private void beginEmerging(BobbitWormEntity entity, WormMotion motion) {
        Vec3 tail = this.currentTail(entity, motion);
        if (this.burrowStartTail == null || tail.distanceTo(this.burrowStartTail) <= 0.45) {
            this.finish(entity);
            return;
        }
        this.resetTrailFromBody(entity, motion);
        this.phase = Phase.EMERGING;
        this.hiddenTicks = 0;
        this.burrowSpeed = Math.max(this.burrowSpeed, BURROW_START_SPEED);
        this.burrowHeading = normalizeOr(this.burrowHeading, this.burrowTunnelDir);
    }

    private void finish(BobbitWormEntity entity) {
        if (this.burrowStartHead != null) {
            entity.setPos(
                    this.burrowStartHead.x,
                    this.burrowStartHead.y,
                    this.burrowStartHead.z
            );
        }
        entity.setDeltaMovement(Vec3.ZERO);
        this.phase = Phase.IDLE;
        this.tailTrail.clear();
        this.latestTail = null;
        this.lastRecordedTail = null;
        this.burrowStartTail = null;
        this.burrowStartHead = null;
        this.burrowTarget = null;
        this.burrowHeading = null;
        this.burrowDiveDir = null;
        this.burrowTunnelDir = null;
        this.burrowLevelOut = false;
        this.burrowTicks = 0;
        this.hiddenTicks = 0;
        this.searchCooldownTicks = 100;
        entity.finishBurrowingState();
    }

    private void moveHeadTo(BobbitWormEntity entity, Vec3 nextHead) {
        Vec3 displacement = nextHead.subtract(entity.position());
        entity.setDeltaMovement(displacement);
        entity.setPos(nextHead.x, nextHead.y, nextHead.z);
    }

    private Vec3 currentTail(BobbitWormEntity entity, WormMotion motion) {
        if (this.latestTail != null) {
            return this.latestTail;
        }
        if (!this.tailTrail.isEmpty()) {
            return this.tailTrail.get(this.tailTrail.size() - 1);
        }
        return motion.nodePosition(entity, WormMotion.NODE_COUNT - 1, 1.0F);
    }

    private void resetTrailFromBody(BobbitWormEntity entity, WormMotion motion) {
        this.tailTrail.clear();
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            this.tailTrail.add(motion.nodePosition(entity, i, 1.0F));
        }
        this.latestTail = this.tailTrail.get(this.tailTrail.size() - 1);
        this.lastRecordedTail = this.latestTail;
    }

    private List<Vec3> predictedTrail(Vec3 tailNext) {
        ArrayList<Vec3> candidate = new ArrayList<>(this.bodyTrail());
        if (candidate.isEmpty()) {
            candidate.add(tailNext);
        } else if (candidate.get(candidate.size() - 1).distanceToSqr(tailNext) > 1.0E-10) {
            candidate.add(tailNext);
        }
        return candidate;
    }

    private void recordTail(Vec3 tail, BobbitWormEntity entity, WormMotion motion) {
        if (this.tailTrail.isEmpty()) {
            this.resetTrailFromBody(entity, motion);
            this.latestTail = tail;
            return;
        }
        double moved = this.lastRecordedTail == null
                ? Double.MAX_VALUE
                : tail.distanceTo(this.lastRecordedTail);
        if (moved > TRAIL_RESET_DISTANCE) {
            this.resetTrailFromBody(entity, motion);
        } else if (moved >= TRAIL_STEP) {
            this.tailTrail.add(tail);
            this.lastRecordedTail = tail;
            this.trimTrail();
        }
        this.latestTail = tail;
    }

    private void trimTrail() {
        double retainedLength = BODY_LENGTH + 4.0;
        double totalLength = 0.0;
        for (int i = this.tailTrail.size() - 1; i > 0; i--) {
            totalLength += this.tailTrail.get(i).distanceTo(this.tailTrail.get(i - 1));
        }
        while (this.tailTrail.size() > 2 && totalLength > retainedLength) {
            totalLength -= this.tailTrail.get(1).distanceTo(this.tailTrail.get(0));
            this.tailTrail.remove(0);
        }
    }

    private boolean preparePassage(BobbitWormEntity entity, List<Vec3> candidateTrail) {
        if (!entity.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            return false;
        }
        Set<BlockPos> checked = new HashSet<>();
        Set<BlockPos> removable = new HashSet<>();
        for (int node = 0; node < WormMotion.NODE_COUNT; node++) {
            double distanceFromTail = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1 - node);
            Vec3 center = WormShellPhysics.sampleTrailFromEnd(
                    candidateTrail,
                    distanceFromTail,
                    entity.position()
            );
            AABB bounds = new AABB(
                    center.x - BODY_HALF_WIDTH,
                    center.y - BODY_HALF_HEIGHT,
                    center.z - BODY_HALF_WIDTH,
                    center.x + BODY_HALF_WIDTH,
                    center.y + BODY_HALF_HEIGHT,
                    center.z + BODY_HALF_WIDTH
            );
            int minX = Mth.floor(bounds.minX);
            int minY = Mth.floor(bounds.minY);
            int minZ = Mth.floor(bounds.minZ);
            int maxX = Mth.floor(bounds.maxX);
            int maxY = Mth.floor(bounds.maxY);
            int maxZ = Mth.floor(bounds.maxZ);

            for (BlockPos mutable : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                BlockPos position = mutable.immutable();
                if (!checked.add(position)) {
                    continue;
                }
                BlockState state = entity.level().getBlockState(position);
                VoxelShape shape = state.getCollisionShape(entity.level(), position);
                if (shape.isEmpty()) {
                    continue;
                }

                boolean intersects = false;
                for (AABB localShape : shape.toAabbs()) {
                    if (bounds.intersects(localShape.move(
                            position.getX(),
                            position.getY(),
                            position.getZ()
                    ))) {
                        intersects = true;
                        break;
                    }
                }
                if (!intersects) {
                    continue;
                }
                if (!WormBurrowMaterials.isDiggable(state)
                        || entity.level().getBlockEntity(position) != null) {
                    return false;
                }
                removable.add(position);
            }
        }
        for (BlockPos position : removable) {
            entity.level().setBlock(position, Blocks.AIR.defaultBlockState(), 3);
        }
        return true;
    }

    private double buriedFraction(BobbitWormEntity entity, WormMotion motion) {
        int buried = 0;
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            if (motion.nodePosition(entity, i, 1.0F).y <= this.burrowSurfaceY - 0.15) {
                buried++;
            }
        }
        return (double) buried / WormMotion.NODE_COUNT;
    }

    private static Vec3 horizontalDirection(Vec3 value, Vec3 fallback) {
        Vec3 horizontal = new Vec3(value.x, 0.0, value.z);
        return horizontal.lengthSqr() > 1.0E-4 ? horizontal.normalize() : fallback.normalize();
    }

    private static Vec3 normalizeOr(Vec3 value, Vec3 fallback) {
        return value.lengthSqr() > 1.0E-8 ? value.normalize() : fallback.normalize();
    }

    static Vec3 rotateToward(Vec3 from, Vec3 to, double maximumAngle) {
        Vec3 first = normalizeOr(from, new Vec3(0.0, 0.0, -1.0));
        Vec3 second = normalizeOr(to, first);
        double angle = Math.acos(Mth.clamp(first.dot(second), -1.0, 1.0));
        if (angle <= maximumAngle || angle < 1.0E-6) {
            return second;
        }

        double sine = Math.sin(angle);
        if (sine < 1.0E-4) {
            Vec3 axis = Math.abs(first.y) < 0.99
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            Vec3 side = first.cross(axis).normalize();
            return first.scale(Math.cos(maximumAngle))
                    .add(side.scale(Math.sin(maximumAngle)))
                    .normalize();
        }

        double amount = maximumAngle / angle;
        return first.scale(Math.sin((1.0 - amount) * angle) / sine)
                .add(second.scale(Math.sin(amount * angle) / sine))
                .normalize();
    }

    public void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("WormBurrowPhase", this.phase.ordinal());
        tag.putInt("WormBurrowTicks", this.burrowTicks);
        tag.putInt("WormHiddenTicks", this.hiddenTicks);
        tag.putInt("WormBurrowSearchCooldown", this.searchCooldownTicks);
        tag.putDouble("WormBurrowSpeed", this.burrowSpeed);
        tag.putDouble("WormBurrowSurfaceY", this.burrowSurfaceY);
        tag.putBoolean("WormBurrowLevelOut", this.burrowLevelOut);
        putVector(tag, "WormBurrowStartTail", this.burrowStartTail);
        putVector(tag, "WormBurrowStartHead", this.burrowStartHead);
        putVector(tag, "WormBurrowTarget", this.burrowTarget);
        putVector(tag, "WormBurrowHeading", this.burrowHeading);
        putVector(tag, "WormBurrowDiveDir", this.burrowDiveDir);
        putVector(tag, "WormBurrowTunnelDir", this.burrowTunnelDir);

        ListTag points = new ListTag();
        for (Vec3 point : this.tailTrail) {
            CompoundTag entry = new CompoundTag();
            entry.putDouble("x", point.x);
            entry.putDouble("y", point.y);
            entry.putDouble("z", point.z);
            points.add(entry);
        }
        tag.put("WormBurrowTrail", points);
        if (this.latestTail != null) {
            putVector(tag, "WormBurrowLatestTail", this.latestTail);
        }
    }

    public void readAdditionalSaveData(CompoundTag tag) {
        int phaseIndex = tag.getInt("WormBurrowPhase");
        Phase[] phases = Phase.values();
        this.phase = phaseIndex >= 0 && phaseIndex < phases.length ? phases[phaseIndex] : Phase.IDLE;
        this.burrowTicks = Math.max(0, tag.getInt("WormBurrowTicks"));
        this.hiddenTicks = Math.max(0, tag.getInt("WormHiddenTicks"));
        this.searchCooldownTicks = Math.max(0, tag.getInt("WormBurrowSearchCooldown"));
        this.burrowSpeed = Math.max(0.0, tag.getDouble("WormBurrowSpeed"));
        this.burrowSurfaceY = tag.getDouble("WormBurrowSurfaceY");
        this.burrowLevelOut = tag.getBoolean("WormBurrowLevelOut");
        this.burrowStartTail = getVector(tag, "WormBurrowStartTail");
        this.burrowStartHead = getVector(tag, "WormBurrowStartHead");
        this.burrowTarget = getVector(tag, "WormBurrowTarget");
        this.burrowHeading = getVector(tag, "WormBurrowHeading");
        this.burrowDiveDir = getVector(tag, "WormBurrowDiveDir");
        this.burrowTunnelDir = getVector(tag, "WormBurrowTunnelDir");

        this.tailTrail.clear();
        ListTag points = tag.getList("WormBurrowTrail", Tag.TAG_COMPOUND);
        for (int i = 0; i < points.size(); i++) {
            CompoundTag entry = points.getCompound(i);
            this.tailTrail.add(new Vec3(
                    entry.getDouble("x"),
                    entry.getDouble("y"),
                    entry.getDouble("z")
            ));
        }
        this.latestTail = getVector(tag, "WormBurrowLatestTail");
        if (this.latestTail == null && !this.tailTrail.isEmpty()) {
            this.latestTail = this.tailTrail.get(this.tailTrail.size() - 1);
        }
        this.lastRecordedTail = this.tailTrail.isEmpty()
                ? this.latestTail
                : this.tailTrail.get(this.tailTrail.size() - 1);

        if (this.phase != Phase.IDLE
                && (this.tailTrail.size() < WormMotion.NODE_COUNT
                || this.burrowStartTail == null
                || this.burrowStartHead == null)) {
            this.phase = Phase.IDLE;
            this.tailTrail.clear();
            this.latestTail = null;
            this.lastRecordedTail = null;
        }
    }

    private static void putVector(CompoundTag tag, String key, Vec3 value) {
        if (value == null) {
            tag.remove(key + "X");
            tag.remove(key + "Y");
            tag.remove(key + "Z");
            return;
        }
        tag.putDouble(key + "X", value.x);
        tag.putDouble(key + "Y", value.y);
        tag.putDouble(key + "Z", value.z);
    }

    private static Vec3 getVector(CompoundTag tag, String key) {
        if (!tag.contains(key + "X") || !tag.contains(key + "Y") || !tag.contains(key + "Z")) {
            return null;
        }
        return new Vec3(
                tag.getDouble(key + "X"),
                tag.getDouble(key + "Y"),
                tag.getDouble(key + "Z")
        );
    }

    private enum Phase {
        IDLE,
        ENTERING,
        HIDDEN,
        EMERGING
    }
}
