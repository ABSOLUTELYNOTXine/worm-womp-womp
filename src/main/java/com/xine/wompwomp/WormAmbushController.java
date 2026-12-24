package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import org.slf4j.Logger;

/**
 * Server-authoritative burrow, ambush and capture controller.
 *
 * The rail geometry and behavior timings are adapted from WormAmbush.java.
 * Body nodes are not separate entities in this project: the controller supplies
 * a head-to-tail rail to WormMotion, which keeps the existing six-node shell
 * solver, segment spacing and model-derived OBB rig authoritative.
 */
public final class WormAmbushController {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int BURY_DURATION_TICKS = 240;
    private static final int BURY_PULSE_INTERVAL = 40;
    private static final double BURY_AREA = 15.0;
    private static final int BURY_PARTICLE_POINTS = 24;
    private static final double BURY_MOUTH_OFFSET = 1.5;
    private static final double BURROW_TAIL_MARGIN = 2.0;
    private static final double BURROW_MIN_DEPTH = 2.0;
    private static final double MAX_BURROW_DEPTH = 6.0;
    private static final double BURROW_MAX_SURFACE_DELTA = 6.0;
    private static final int BURY_RETRY_TICKS = 100;

    private static final double COLLAR_TO_HEAD = 0.5;
    private static final double COLLAR_DAY = 0.0;
    private static final double COLLAR_NIGHT = 1.6;
    private static final double COLLAR_HIDDEN = -2.0;
    private static final double ALERT_RAISE = 0.35;
    private static final double ALERT_RADIUS = 6.0;
    private static final double ALERT_RADIUS_SNEAK = 2.5;
    private static final double EXPOSE_SPEED = 0.03;
    private static final double HIDE_SPEED = 0.08;
    private static final int ARM_DELAY_TICKS = 40;

    private static final double FEELER_WAKE_RANGE = 8.0;
    private static final double FEELER_CONTACT_RADIUS = 0.45;
    private static final double STRIKE_REACH = 5.0;
    private static final double STRIKE_SPEED = 0.9;
    private static final double STRIKE_LEAD_TICKS = 2.0;
    private static final float STRIKE_DAMAGE = 5.0F;
    private static final int STRIKE_MAX_TICKS = 20;
    private static final double MAX_EXTENSION_RATIO = 0.6;
    private static final double RETRACT_SPEED = 0.45;
    private static final int RETRACT_MAX_TICKS = 60;
    private static final double DRAG_SPEED = 0.30;
    private static final int GRAB_MAX_TICKS = 60;
    private static final int CHEW_INTERVAL = 15;
    private static final float CHEW_DAMAGE = 1.5F;
    private static final double MAX_HOLD_DISTANCE = 8.0;
    private static final int COOLDOWN_MISS = 100;
    private static final int COOLDOWN_HIT = 300;
    private static final int FLINCH_COOLDOWN = 100;

    private static final double RAIL_SAMPLE_STEP = 0.20;
    private static final double TRAIL_RESET_DISTANCE = 4.0;
    private static final double HEAD_SWAY_FALLOFF = 3.0;
    private static final int TARGET_SCAN_INTERVAL = 10;
    private static final double TARGET_SCAN_RADIUS = 128.0;
    private static final double TARGET_SCAN_RADIUS_SQR = TARGET_SCAN_RADIUS * TARGET_SCAN_RADIUS;
    private static final int FEELER_CHECK_INTERVAL = 2;
    private static final boolean PREY_PLAYERS_ONLY = true;
    private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);

    private enum Phase {
        IDLE,
        BURROWING,
        HIDDEN,
        STRIKING,
        DRAGGING,
        RETRACTING
    }

    private Phase phase = Phase.IDLE;
    private int stateTicks;
    private boolean burrowReady;
    private final double[] railX = new double[256];
    private final double[] railY = new double[256];
    private final double[] railZ = new double[256];
    private final double[] railArc = new double[256];
    private int railSize;
    private boolean trailHasPreview;
    private double railHeadArc;

    private double burrowMouthX;
    private double burrowMouthZ;
    private double burrowSurfaceY;
    private double burrowBottomY;
    private double burrowTopY;
    private double burrowKnee;
    private double kneeDirX;
    private double kneeDirZ;
    private double buryArcStart;
    private double buryArcEnd;
    private double buryRestCollar;

    private double collarHeight;
    private double alertLevel;
    private double nightFactor;
    private double alertLookX;
    private double alertLookZ;
    private double headSwayX;
    private double headSwayZ;
    private int ambushCooldown;
    private boolean ambushLowered;

    private LivingEntity strikePrey;
    private LivingEntity heldPrey;
    private double strikeEndArc;
    private double strikeHomeArc;
    private int grabTicks;

    private LivingEntity cachedTarget;
    private boolean reportedNoEligiblePrey;
    private int targetScanCooldown;
    private int nightCheckCooldown;
    private int buryRetryCooldown;
    private int feelerCheckCooldown;
    private BlockParticleOption sandParticle;

    private final ArrayList<Vec3> bodyTrailScratch = new ArrayList<>(72);

    public boolean isActive() {
        return this.phase != Phase.IDLE;
    }

    public boolean isSubsurface() {
        return this.phase == Phase.BURROWING || this.phase == Phase.HIDDEN;
    }

    /**
     * Ordered from head toward tail. WormShellPhysics samples forward by arc
     * distance from the first point so every node follows the same rail.
     */
    public List<Vec3> bodyTrail() {
        if (this.railSize < 2) {
            return null;
        }
        this.bodyTrailScratch.clear();
        double bodyLength = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1);
        double startArc = Math.max(0.0, this.railHeadArc - bodyLength - RAIL_SAMPLE_STEP);
        double arc = this.railHeadArc;
        boolean applySway = this.isActive();
        while (arc > startArc) {
            double behind = this.railHeadArc - arc;
            Vec3 point = this.sampleRail(arc);
            if (applySway) {
                point = point.add(this.swayOffset(behind));
            }
            this.bodyTrailScratch.add(point);
            arc -= RAIL_SAMPLE_STEP;
        }
        Vec3 tailPoint = this.sampleRail(startArc);
        if (applySway) {
            tailPoint = tailPoint.add(this.swayOffset(this.railHeadArc - startArc));
        }
        this.bodyTrailScratch.add(tailPoint);
        return this.bodyTrailScratch;
    }

    /**
     * Source-defined per-state cap for how quickly articulated nodes may catch up
     * to their path targets. Cruising scales with head speed; ambush phases use
     * their explicit behavior caps.
     */
    public double bodyTrailSpeedCap(BobbitWormEntity entity) {
        return switch (this.phase) {
            case IDLE -> Math.max(0.6, entity.getDeltaMovement().length() * 1.5);
            case BURROWING, HIDDEN -> 0.6;
            case STRIKING -> STRIKE_SPEED * 1.6;
            case DRAGGING -> 1.0;
            case RETRACTING -> RETRACT_SPEED * 1.6;
        };
    }

    public double jawOpenAmount() {
        return switch (this.phase) {
            case STRIKING -> smoothStep(this.stateTicks / 5.0);
            case DRAGGING -> 0.14;
            case RETRACTING -> 0.14 * (1.0 - smoothStep(this.stateTicks / 8.0));
            default -> 0.0;
        };
    }

    public void tick(BobbitWormEntity entity, WormMotion motion) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive()) {
            return;
        }
        this.updateNightFactor(level, false);
        switch (this.phase) {
            case IDLE -> this.tickCruising(entity, motion, level);
            case BURROWING -> this.tickBurrowing(entity, level);
            case HIDDEN -> this.tickHidden(entity, level);
            case STRIKING -> this.tickStriking(entity, level);
            case DRAGGING -> this.tickDragging(entity, level);
            case RETRACTING -> this.tickRetracting(entity, level);
        }
    }

    private void tickCruising(BobbitWormEntity entity, WormMotion motion, ServerLevel level) {
        this.refreshTarget(entity, level);
        this.updateCruiseTrail(entity, motion);
        if (this.buryRetryCooldown > 0) {
            this.buryRetryCooldown--;
        }

        LivingEntity target = this.cachedTarget;
        if (target != null
                && this.isValidPrey(target, entity)
                && this.buryRetryCooldown == 0
                && !this.beginBurying(entity, motion, level)) {
            this.buryRetryCooldown = BURY_RETRY_TICKS;
        }
    }

    /**
     * Record the head's predicted next position, then let the six-node shell solver
     * place each segment by distance along that history. This is the normal-motion
     * counterpart of the ambush rail and prevents the tail from cutting corners.
     */
    private void updateCruiseTrail(BobbitWormEntity entity, WormMotion motion) {
        // Roll back the prior tick's temporary sub-step sample. It is retained
        // through bodyTrail() so the external shell solver can consume it first.
        if (this.trailHasPreview && this.railSize > 0) {
            this.railSize--;
        }
        this.trailHasPreview = false;

        Vec3 head = motion.nodePosition(entity, 0, 1.0F);
        Vec3 velocity = entity.getDeltaMovement();
        double nextX = head.x + velocity.x;
        double nextY = head.y + velocity.y;
        double nextZ = head.z + velocity.z;

        double moved = this.railSize > 0
                ? distance(
                        new Vec3(
                                this.railX[this.railSize - 1],
                                this.railY[this.railSize - 1],
                                this.railZ[this.railSize - 1]
                        ),
                        new Vec3(nextX, nextY, nextZ)
                )
                : Double.MAX_VALUE;

        if (this.railSize == 0 || moved > TRAIL_RESET_DISTANCE) {
            this.railReset();
            for (int i = WormMotion.NODE_COUNT - 1; i >= 0; i--) {
                Vec3 point = motion.nodePosition(entity, i, 1.0F);
                this.railAdd(point.x, point.y, point.z);
            }
            moved = distance(head, new Vec3(nextX, nextY, nextZ));
        }

        // Unlike the source's inline driveChain(), the project runs its shell
        // solver after this controller returns. Keep a temporary endpoint in the
        // rail for this tick; the next tick rolls it back unless it crossed TRAIL_STEP.
        this.railAdd(nextX, nextY, nextZ);
        this.railHeadArc = this.railArc[this.railSize - 1];
        this.trailHasPreview = moved < RAIL_SAMPLE_STEP;

        this.headSwayX = 0.0;
        this.headSwayZ = 0.0;
        this.trimTrail(
                this.railHeadArc,
                WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1)
        );
    }

    private void trimTrail(double headArc, double bodyLength) {
        double minimumArc = headArc - bodyLength - RAIL_SAMPLE_STEP * 4.0;
        int drop = 0;
        while (drop < this.railSize - 2 && this.railArc[drop + 1] < minimumArc) {
            drop++;
        }
        if (drop >= 32) {
            int keep = this.railSize - drop;
            System.arraycopy(this.railX, drop, this.railX, 0, keep);
            System.arraycopy(this.railY, drop, this.railY, 0, keep);
            System.arraycopy(this.railZ, drop, this.railZ, 0, keep);
            System.arraycopy(this.railArc, drop, this.railArc, 0, keep);
            this.railSize = keep;
        }
    }

    private boolean beginBurying(BobbitWormEntity entity, WormMotion motion, ServerLevel level) {
        // The entity root has already moved in tickSwimBehavior(), while the
        // motion array is advanced later in the same entity tick. Use the current
        // root for node 0 and the last committed shell positions for the tail.
        Vec3 head = entity.position();
        Vec3 tail = motion.nodePosition(entity, WormMotion.NODE_COUNT - 1, 1.0F);
        Vec3 beforeTail = motion.nodePosition(entity, WormMotion.NODE_COUNT - 2, 1.0F);
        Vec3 back = horizontalDirection(
                tail.subtract(beforeTail),
                horizontalDirection(tail.subtract(head), new Vec3(1.0, 0.0, 0.0))
        );
        double mouthX = tail.x + back.x * BURY_MOUTH_OFFSET;
        double mouthZ = tail.z + back.z * BURY_MOUTH_OFFSET;
        BlockPos mouthColumn = BlockPos.containing(mouthX, tail.y, mouthZ);
        if (!level.hasChunkAt(mouthColumn)) {
            LOGGER.info("Bobbit worm {} skipped burrow: mouth is in an unloaded chunk at {}",
                    entity.getId(), mouthColumn);
            return false;
        }

        // Burrow planning must use the actual ocean-floor heightmap, just like
        // the source's safeSurfaceY()/getSurfaceY() hook. The crawl pathfinder is
        // intentionally stricter: it rejects sites lacking a full crawl-clearance
        // water column, which is not a requirement for a no-clip burrow.
        int mouthXBlock = Mth.floor(mouthX);
        int mouthZBlock = Mth.floor(mouthZ);
        double sampledSurface = this.safeOceanFloorY(level, mouthXBlock, mouthZBlock);
        if (!Double.isFinite(sampledSurface)) {
            LOGGER.info("Bobbit worm {} skipped burrow: ocean-floor chunk is unavailable at {},{}",
                    entity.getId(), mouthXBlock, mouthZBlock);
            return false;
        }
        double surface = Mth.clamp(
                sampledSurface,
                tail.y - BURROW_MAX_SURFACE_DELTA,
                tail.y + BURROW_MAX_SURFACE_DELTA
        );
        double bodyLength = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1);
        double requiredLength = bodyLength + BURROW_TAIL_MARGIN;
        double depth = Math.min(
                Math.min(MAX_BURROW_DEPTH, requiredLength),
                surface - (level.getMinBuildHeight() + 2.0)
        );
        if (depth < BURROW_MIN_DEPTH) {
            LOGGER.info("Bobbit worm {} skipped burrow: insufficient vertical depth (surface={}, tailY={}, depth={})",
                    entity.getId(), sampledSurface, tail.y, depth);
            return false;
        }
        double knee = Math.max(0.0, requiredLength - depth);
        BlockPos kneeColumn = BlockPos.containing(mouthX + back.x * knee, surface - depth, mouthZ + back.z * knee);
        if (!level.hasChunkAt(kneeColumn)) {
            LOGGER.info("Bobbit worm {} skipped burrow: lower knee would enter an unloaded chunk at {}",
                    entity.getId(), kneeColumn);
            return false;
        }

        this.burrowMouthX = mouthX;
        this.burrowMouthZ = mouthZ;
        this.burrowSurfaceY = surface;
        this.burrowBottomY = surface - depth;
        this.burrowKnee = knee;
        this.kneeDirX = back.x;
        this.kneeDirZ = back.z;
        this.burrowTopY = surface + COLLAR_NIGHT + ALERT_RAISE + COLLAR_TO_HEAD + 0.25;

        this.updateNightFactor(level, true);
        this.buryRestCollar = this.restCollarHeight();
        double restY = surface + this.buryRestCollar + COLLAR_TO_HEAD;

        this.railReset();
        if (this.burrowKnee > 1.0E-6) {
            this.railAdd(mouthX + back.x * knee, this.burrowBottomY, mouthZ + back.z * knee);
        }
        this.railAdd(mouthX, this.burrowBottomY, mouthZ);
        this.railAdd(mouthX, restY, mouthZ);
        this.buryArcEnd = this.railArc[this.railSize - 1];
        for (int i = WormMotion.NODE_COUNT - 1; i >= 0; i--) {
            Vec3 p = i == 0 ? entity.position() : motion.nodePosition(entity, i, 1.0F);
            this.railAdd(p.x, p.y, p.z);
        }
        this.buryArcStart = this.railArc[this.railSize - 1];
        this.railHeadArc = this.buryArcStart;
        this.burrowReady = false;
        this.phase = Phase.BURROWING;
        this.stateTicks = 0;
        this.headSwayX = 0.0;
        LOGGER.info("Bobbit worm {} began burrowing at {},{} (surface={}, depth={}, knee={})",
                entity.getId(), mouthX, mouthZ, surface, depth, knee);
        this.headSwayZ = 0.0;
        entity.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    /**
     * Equivalent to the source fragment's getSurfaceY() adapter. OCEAN_FLOOR
     * ignores the water surface and returns the top of the supporting seabed.
     * The chunk check is performed before reading the heightmap so no chunk is
     * force-loaded by an ambush attempt.
     */
    private static double safeOceanFloorY(ServerLevel level, int x, int z) {
        if (!level.hasChunkAt(new BlockPos(x, level.getMinBuildHeight(), z))) {
            return Double.NaN;
        }
        int surface = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
        return surface <= level.getMinBuildHeight() ? Double.NaN : surface;
    }

    private void tickBurrowing(BobbitWormEntity entity, ServerLevel level) {
        if (this.railSize < 2) {
            LOGGER.error("Bobbit worm {} aborted burrowing: transition rail has fewer than two points",
                    entity.getId());
            this.leaveBurrow();
            return;
        }
        this.stateTicks++;
        double t = this.stateTicks / (double) BURY_DURATION_TICKS;
        this.railHeadArc = this.buryArcStart
                + (this.buryArcEnd - this.buryArcStart) * smoothStep(t);
        this.moveHeadToRail(entity, 0.6, false);
        Vec3 tangent = this.tangentAtArc(this.railHeadArc);
        Vec3 facing = tangent.lerp(UP, smoothStep((t - 0.8) / 0.2)).normalize();
        entity.faceAmbush(facing);

        if (this.stateTicks % BURY_PULSE_INTERVAL == 1) {
            this.emitBuryPulse(level);
        }
        if (this.stateTicks >= BURY_DURATION_TICKS) {
            this.finishBurying(entity);
        }
    }

    private void finishBurying(BobbitWormEntity entity) {
        this.collarHeight = this.buryRestCollar;
        this.buildAmbushRail();
        this.railHeadArc = this.shaftArc(this.burrowSurfaceY + this.collarHeight + COLLAR_TO_HEAD);
        this.alertLevel = 0.0;
        this.ambushLowered = false;
        this.ambushCooldown = ARM_DELAY_TICKS;
        this.burrowReady = true;
        this.phase = Phase.HIDDEN;
        this.stateTicks = 0;
        this.moveHeadToRail(entity, 0.6, false);
    }

    private void emitBuryPulse(ServerLevel level) {
        level.playSound(
                null, this.burrowMouthX, this.burrowSurfaceY, this.burrowMouthZ,
                SoundEvents.BRUSH_SAND_COMPLETED, SoundSource.HOSTILE,
                2.0F, 0.85F + level.random.nextFloat() * 0.3F
        );
        double half = BURY_AREA * 0.5;
        for (int i = 0; i < BURY_PARTICLE_POINTS; i++) {
            double x = this.burrowMouthX + (level.random.nextDouble() * 2.0 - 1.0) * half;
            double z = this.burrowMouthZ + (level.random.nextDouble() * 2.0 - 1.0) * half;
            int bx = Mth.floor(x);
            int bz = Mth.floor(z);
            if (!level.hasChunkAt(bx, bz)) {
                continue;
            }
            double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) + 0.1;
            this.sendSand(level, x, y, z, 4, 0.3, 0.05, 0.3, 0.05);
        }
    }

    private void buildAmbushRail() {
        this.railReset();
        if (this.burrowKnee > 1.0E-6) {
            this.railAdd(
                    this.burrowMouthX + this.kneeDirX * this.burrowKnee,
                    this.burrowBottomY,
                    this.burrowMouthZ + this.kneeDirZ * this.burrowKnee
            );
        }
        this.railAdd(this.burrowMouthX, this.burrowBottomY, this.burrowMouthZ);
        this.railAdd(this.burrowMouthX, this.burrowTopY, this.burrowMouthZ);
    }

    private double shaftArc(double y) {
        return this.burrowKnee + Mth.clamp(y, this.burrowBottomY, this.burrowTopY) - this.burrowBottomY;
    }

    private void tickHidden(BobbitWormEntity entity, ServerLevel level) {
        if (this.railSize < 2 || !this.burrowReady()) {
            this.buildAmbushRail();
            if (this.railSize < 2) {
                this.phase = Phase.IDLE;
                return;
            }
        }

        this.stateTicks++;
        this.refreshTarget(entity, level);
        this.updateAlert(entity);
        if (this.ambushCooldown > 0 && --this.ambushCooldown == 0) {
            this.ambushLowered = false;
        }

        double targetCollar = this.ambushLowered
                ? COLLAR_HIDDEN
                : this.restCollarHeight() + ALERT_RAISE * this.alertLevel;
        this.collarHeight = approach(
                this.collarHeight,
                targetCollar,
                EXPOSE_SPEED,
                HIDE_SPEED
        );
        this.railHeadArc = this.shaftArc(this.burrowSurfaceY + this.collarHeight + COLLAR_TO_HEAD);

        double swayAmplitude = this.ambushLowered
                ? 0.0
                : 0.04 + 0.06 * this.nightFactor + 0.05 * this.alertLevel;
        this.headSwayX = Math.sin(this.stateTicks * 0.09) * swayAmplitude;
        this.headSwayZ = Math.cos(this.stateTicks * 0.07) * swayAmplitude;

        this.moveHeadToRail(entity, 0.6, true);
        double axisX = this.alertLookX * 0.35 * this.alertLevel;
        double axisZ = this.alertLookZ * 0.35 * this.alertLevel;
        double inverseLength = 1.0 / Math.sqrt(axisX * axisX + 1.0 + axisZ * axisZ);
        entity.faceAmbush(new Vec3(axisX * inverseLength, inverseLength, axisZ * inverseLength));
    }

    private void updateAlert(BobbitWormEntity entity) {
        double goal = 0.0;
        LivingEntity target = this.cachedTarget;
        if (target != null
                && !this.ambushLowered
                && target.isAlive()
                && Math.abs(target.getY() - this.burrowSurfaceY) < 4.0) {
            double dx = target.getX() - this.burrowMouthX;
            double dz = target.getZ() - this.burrowMouthZ;
            double distanceSquared = dx * dx + dz * dz;
            double radius = target instanceof Player player && player.isShiftKeyDown()
                    ? ALERT_RADIUS_SNEAK
                    : ALERT_RADIUS * (1.0 + 0.5 * this.nightFactor);
            if (distanceSquared <= radius * radius) {
                goal = 1.0;
                double distance = Math.sqrt(Math.max(1.0E-8, distanceSquared));
                this.alertLookX = dx / distance;
                this.alertLookZ = dz / distance;
            }
        }
        this.alertLevel = approach(this.alertLevel, goal, 0.08, 0.03);
    }

    private LivingEntity findFeelerContact(BobbitWormEntity entity) {
        LivingEntity near = this.cachedTarget;
        if (PREY_PLAYERS_ONLY && (near == null
                || !near.isAlive()
                || near.distanceToSqr(entity) > FEELER_WAKE_RANGE * FEELER_WAKE_RANGE)) {
            return null;
        }

        double contactRadius = feelerContactRadius(this.nightFactor);
        List<WormHitboxRig.WorldHitbox> feelers = new ArrayList<>(9);
        AABB search = null;
        for (WormHitboxRig.WorldHitbox hitbox : entity.collisionSnapshot().hitboxes()) {
            if (!hitbox.isFlexible() || !hitbox.attachment().startsWith("feel_")) {
                continue;
            }
            feelers.add(hitbox);
            search = search == null ? hitbox.bounds() : search.minmax(hitbox.bounds());
        }
        if (feelers.isEmpty() || search == null) {
            return null;
        }

        Predicate<LivingEntity> filter = prey -> this.isValidPrey(prey, entity);
        List<LivingEntity> candidates = entity.level().getEntitiesOfClass(
                LivingEntity.class, search.inflate(contactRadius + 0.02), filter
        );
        candidates.sort(Comparator.comparingDouble(entity::distanceToSqr));
        for (LivingEntity prey : candidates) {
            // Preserve the source's sensory radius while using the exact model
            // OBB as the sensor's shape instead of reducing each feeler to a point.
            AABB sensedBounds = prey.getBoundingBox().inflate(contactRadius);
            for (WormHitboxRig.WorldHitbox hitbox : feelers) {
                if (hitbox.bounds().intersects(sensedBounds)
                        && hitbox.penetration(sensedBounds).isPresent()) {
                    return prey;
                }
            }
        }
        return null;
    }

    static double feelerContactRadius(double nightFactor) {
        double night = Mth.clamp(nightFactor, 0.0, 1.0);
        return FEELER_CONTACT_RADIUS * (1.0 + 0.25 * night);
    }

    private boolean isValidPrey(LivingEntity prey, BobbitWormEntity entity) {
        if (prey == entity || !prey.isAlive() || prey.isRemoved() || prey.isSpectator()) {
            return false;
        }
        if (prey instanceof Player) {
            return true;
        }
        return !PREY_PLAYERS_ONLY && !prey.isInvulnerable() && prey.getType() != entity.getType();
    }

    private void beginStrike(BobbitWormEntity entity, ServerLevel level, LivingEntity prey) {
        WormHitboxRig.MouthGap mouth = WormHitboxRig.mouthGap(entity, 1.0F).orElse(null);
        if (mouth == null) {
            LOGGER.error("Bobbit worm {} cannot strike because the model jaw aperture is unavailable", entity.getId());
            return;
        }

        double h0y = this.burrowBottomY + (this.railHeadArc - this.burrowKnee);
        Vec3 center = prey.getBoundingBox().getCenter();
        Vec3 velocity = prey.getDeltaMovement();
        Vec3 predictedTarget = center.add(velocity.scale(STRIKE_LEAD_TICKS));
        Vec3 mouthStart = mouth.center();
        Vec3 targetDelta = predictedTarget.subtract(mouthStart);
        double distance = targetDelta.length();
        Vec3 strikeDirection = distance > 1.0E-6
                ? targetDelta.scale(1.0 / distance)
                : entity.getLookAngle().normalize();

        double bodyLength = WormMotion.REST_LENGTH * (WormMotion.NODE_COUNT - 1);
        double reach = Math.min(STRIKE_REACH, bodyLength * MAX_EXTENSION_RATIO);
        double strikeLength = Math.min(distance, reach);
        Vec3 mouthEnd = mouthStart.add(strikeDirection.scale(strikeLength));
        Vec3 mouthOffset = mouthStart.subtract(entity.position());
        double strikeHorizontal = Math.sqrt(
                strikeDirection.x * strikeDirection.x + strikeDirection.z * strikeDirection.z
        );
        float strikeYaw = strikeHorizontal > 1.0E-4
                ? (float) (Mth.atan2(strikeDirection.z, strikeDirection.x) * (180.0 / Math.PI)) - 90.0F
                : entity.getYRot();
        Vec3 finalMouthOffset = WormMotion.rotateOffsetToForward(
                mouthOffset,
                entity.getLookAngle(),
                entity.getYRot(),
                strikeDirection,
                strikeYaw
        );
        Vec3 targetHeadPosition = mouthEnd.subtract(finalMouthOffset);
        double tx = targetHeadPosition.x;
        double ty = targetHeadPosition.y;
        double tz = targetHeadPosition.z;

        this.strikeHomeArc = this.railHeadArc;
        this.railReset();
        if (this.burrowKnee > 1.0E-6) {
            this.railAdd(
                    this.burrowMouthX + this.kneeDirX * this.burrowKnee,
                    this.burrowBottomY,
                    this.burrowMouthZ + this.kneeDirZ * this.burrowKnee
            );
        }
        this.railAdd(this.burrowMouthX, this.burrowBottomY, this.burrowMouthZ);
        Vec3 startHead = new Vec3(this.burrowMouthX, h0y, this.burrowMouthZ);
        Vec3 firstControl = startHead.add(0.0, Math.min(1.5, strikeLength * 0.35), 0.0);
        Vec3 endHead = new Vec3(tx, ty, tz);
        Vec3 secondControl = endHead.subtract(strikeDirection.scale(Math.min(1.5, strikeLength * 0.35)));
        this.railAdd(startHead.x, startHead.y, startHead.z);
        for (int i = 1; i <= 12; i++) {
            double t = i / 12.0;
            double oneMinusT = 1.0 - t;
            double a = oneMinusT * oneMinusT * oneMinusT;
            double b = 3.0 * oneMinusT * oneMinusT * t;
            double c = 3.0 * oneMinusT * t * t;
            double d = t * t * t;
            Vec3 point = startHead.scale(a)
                    .add(firstControl.scale(b))
                    .add(secondControl.scale(c))
                    .add(endHead.scale(d));
            this.railAdd(point.x, point.y, point.z);
        }
        this.strikeEndArc = this.railArc[this.railSize - 1];
        this.headSwayX = 0.0;
        this.headSwayZ = 0.0;
        this.strikePrey = prey;
        this.heldPrey = null;
        this.phase = Phase.STRIKING;
        this.stateTicks = 0;

        level.playSound(
                null, this.burrowMouthX, this.burrowSurfaceY, this.burrowMouthZ,
                SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 1.5F, 0.7F
        );
        this.sendSand(level, this.burrowMouthX, this.burrowSurfaceY + 0.2, this.burrowMouthZ,
                16, 0.5, 0.2, 0.5, 0.08);
    }

    private void tickStriking(BobbitWormEntity entity, ServerLevel level) {
        if (!this.burrowReady() || this.railSize < 2) {
            this.leaveBurrow();
            return;
        }
        this.stateTicks++;
        this.railHeadArc = Math.min(this.strikeEndArc, this.railHeadArc + STRIKE_SPEED);
        this.moveHeadToRail(entity, STRIKE_SPEED * 1.6, false);
        entity.faceAmbush(this.tangentAtArc(this.railHeadArc));

        // OBB hit confirmation is deferred until after WormMotion advances the
        // current rail pose for this tick.
        
    }

    /**
     * Runs after the shell solver and collision snapshot have been updated for the
     * current tick. This keeps feeler and jaw contacts aligned with the pose that
     * was actually moved along the rail, rather than the previous tick's nodes.
     */
    public void afterMotionTick(BobbitWormEntity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive()) {
            return;
        }

        if (this.phase == Phase.HIDDEN
                && !this.ambushLowered
                && this.ambushCooldown <= 0
                && --this.feelerCheckCooldown <= 0) {
            this.feelerCheckCooldown = FEELER_CHECK_INTERVAL;
            LivingEntity touched = this.findFeelerContact(entity);
            if (touched != null) {
                entity.recordFeelerEntityContact();
                this.beginStrike(entity, level, touched);
            }
            return;
        }

        if (this.phase == Phase.DRAGGING) {
            this.updateHeldPrey(entity, level);
            return;
        }

        if (this.phase != Phase.STRIKING) {
            return;
        }

        LivingEntity prey = this.strikePrey;
        if (prey != null && this.isValidPrey(prey, entity) && this.jawTouches(entity, prey)) {
            prey.hurt(level.damageSources().mobAttack(entity), STRIKE_DAMAGE);
            level.playSound(
                    null, prey.getX(), prey.getY(), prey.getZ(),
                    SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 1.0F, 0.5F
            );
            this.heldPrey = prey;
            this.strikePrey = null;
            this.grabTicks = 0;
            this.phase = Phase.DRAGGING;
            this.stateTicks = 0;
            return;
        }

        if (this.railHeadArc >= this.strikeEndArc || this.stateTicks > STRIKE_MAX_TICKS) {
            this.phase = Phase.RETRACTING;
            this.stateTicks = 0;
            this.strikePrey = null;
        }
    }

    private boolean jawTouches(BobbitWormEntity entity, LivingEntity prey) {
        return WormHitboxRig.mouthGap(entity, 1.0F)
                .map(gap -> gap.contains(prey.getBoundingBox()))
                .orElse(false);
    }

    private void updateHeldPrey(BobbitWormEntity entity, ServerLevel level) {
        LivingEntity prey = this.heldPrey;
        WormHitboxRig.MouthGap mouth = WormHitboxRig.mouthGap(entity, 1.0F).orElse(null);
        if (prey == null || !this.isValidPrey(prey, entity) || mouth == null) {
            this.endStrike(level, true);
            return;
        }

        Vec3 preyCenter = prey.getBoundingBox().getCenter();
        if (preyCenter.distanceTo(mouth.center()) > MAX_HOLD_DISTANCE) {
            this.endStrike(level, true);
            return;
        }

        Vec3 pull = mouth.center().subtract(preyCenter).scale(0.4);
        double length = pull.length();
        if (length > 0.8) {
            pull = pull.scale(0.8 / length);
        }
        prey.setDeltaMovement(pull);
        prey.hurtMarked = true;
        prey.resetFallDistance();

        if (this.grabTicks > 0 && this.grabTicks % CHEW_INTERVAL == 0) {
            prey.hurt(level.damageSources().mobAttack(entity), CHEW_DAMAGE);
        }
    }

    private void tickDragging(BobbitWormEntity entity, ServerLevel level) {
        if (!this.burrowReady() || this.railSize < 2) {
            this.leaveBurrow();
            return;
        }
        this.stateTicks++;
        this.grabTicks++;
        LivingEntity prey = this.heldPrey;
        if (prey == null
                || !this.isValidPrey(prey, entity)
                || this.grabTicks > GRAB_MAX_TICKS) {
            this.endStrike(level, true);
            return;
        }

        this.railHeadArc = Math.max(this.strikeHomeArc, this.railHeadArc - DRAG_SPEED);
        this.moveHeadToRail(entity, 1.0, false);
        entity.faceAmbush(this.tangentAtArc(this.railHeadArc));

    }

    private void tickRetracting(BobbitWormEntity entity, ServerLevel level) {
        if (!this.burrowReady() || this.railSize < 2) {
            this.leaveBurrow();
            return;
        }
        this.stateTicks++;
        this.railHeadArc = Math.max(this.strikeHomeArc, this.railHeadArc - RETRACT_SPEED);
        this.moveHeadToRail(entity, RETRACT_SPEED * 1.6, false);
        entity.faceAmbush(this.tangentAtArc(this.railHeadArc));
        if (this.railHeadArc <= this.strikeHomeArc + 1.0E-6 || this.stateTicks > RETRACT_MAX_TICKS) {
            this.endStrike(level, false);
        }
    }

    private void endStrike(ServerLevel level, boolean hit) {
        this.buildAmbushRail();
        this.railHeadArc = this.strikeHomeArc;
        this.strikePrey = null;
        this.heldPrey = null;
        this.grabTicks = 0;
        this.ambushLowered = true;
        this.ambushCooldown = hit ? COOLDOWN_HIT : COOLDOWN_MISS;
        this.phase = Phase.HIDDEN;
        this.stateTicks = 0;
        this.sendSand(level, this.burrowMouthX, this.burrowSurfaceY + 0.2, this.burrowMouthZ,
                14, 0.5, 0.1, 0.5, 0.05);
    }

    public void flinch() {
        if (this.phase == Phase.HIDDEN) {
            this.ambushLowered = true;
            this.ambushCooldown = Math.max(this.ambushCooldown, FLINCH_COOLDOWN);
        }
    }

    public void leaveBurrow() {
        this.reportedNoEligiblePrey = false;
        this.phase = Phase.IDLE;
        this.stateTicks = 0;
        this.burrowReady = false;
        this.burrowMouthX = 0.0;
        this.burrowMouthZ = 0.0;
        this.railReset();
        this.strikePrey = null;
        this.heldPrey = null;
        this.cachedTarget = null;
        this.feelerCheckCooldown = 0;
        this.ambushLowered = false;
        this.ambushCooldown = 0;
        this.alertLevel = 0.0;
        this.headSwayX = 0.0;
        this.headSwayZ = 0.0;
        this.buryRetryCooldown = BURY_RETRY_TICKS;
    }

    private void refreshTarget(BobbitWormEntity entity, ServerLevel level) {
        if (--this.targetScanCooldown > 0) {
            if (this.cachedTarget != null && !this.isValidPrey(this.cachedTarget, entity)) {
                this.cachedTarget = null;
            }
            return;
        }
        this.targetScanCooldown = TARGET_SCAN_INTERVAL;
        // This creature lives deep below the sea surface. Search the server's
        // player list in a bounded 128-block sphere so players above the seabed
        // and worms spawned near the edge of the normal player spawn radius are
        // both visible. This only iterates connected players and never loads chunks.
        List<? extends Player> candidates = level.players().stream()
                .filter(prey -> this.isValidPrey(prey, entity))
                .filter(prey -> isInsideTargetScan(entity.position(), prey.position()))
                .toList();
        LivingEntity previousTarget = this.cachedTarget;
        this.cachedTarget = candidates.stream()
                .min(Comparator.comparingDouble(entity::distanceToSqr))
                .orElse(null);

        if (this.cachedTarget == null) {
            if (!this.reportedNoEligiblePrey) {
                long spectatorsInRange = level.players().stream()
                        .filter(Player::isSpectator)
                        .filter(player -> isInsideTargetScan(entity.position(), player.position()))
                        .count();
                Player nearestPlayer = level.players().stream()
                        .min(Comparator.comparingDouble(entity::distanceToSqr))
                        .orElse(null);
                double nearestDistance = nearestPlayer == null
                        ? Double.NaN
                        : Math.sqrt(entity.distanceToSqr(nearestPlayer));
                LOGGER.info(
                        "Bobbit worm {} is not burrowing: no eligible prey within {} blocks; " +
                                "spectatorsInRange={}, nearestPlayer={}, nearestDistance={}",
                        entity.getId(), TARGET_SCAN_RADIUS,
                        spectatorsInRange,
                        nearestPlayer == null ? "none" : nearestPlayer.getName().getString(),
                        nearestDistance
                );
                this.reportedNoEligiblePrey = true;
            }
        } else {
            if (this.cachedTarget != previousTarget) {
                LOGGER.info("Bobbit worm {} acquired burrow/ambush target {}",
                        entity.getId(), this.cachedTarget.getName().getString());
            }
            this.reportedNoEligiblePrey = false;
        }
    }

    static boolean isInsideTargetScan(Vec3 origin, Vec3 candidate) {
        return origin.distanceToSqr(candidate) <= TARGET_SCAN_RADIUS_SQR;
    }

    private void updateNightFactor(ServerLevel level, boolean force) {
        if (!force && --this.nightCheckCooldown > 0) {
            return;
        }
        this.nightCheckCooldown = 20;
        double timeOfDay = level.getDayTime() % 24000L;
        this.nightFactor = smoothStep((timeOfDay - 12000.0) / 1500.0)
                * (1.0 - smoothStep((timeOfDay - 22500.0) / 1500.0));
    }

    private double restCollarHeight() {
        return COLLAR_DAY + (COLLAR_NIGHT - COLLAR_DAY) * this.nightFactor;
    }

    private void moveHeadToRail(BobbitWormEntity entity, double speedCap, boolean sway) {
        Vec3 target = this.sampleRail(this.railHeadArc);
        if (sway) {
            target = target.add(this.swayOffset(0.0));
        }
        Vec3 delta = target.subtract(entity.position());
        double distance = delta.length();
        if (distance > speedCap && speedCap > 0.0) {
            delta = delta.scale(speedCap / distance);
        }
        entity.setDeltaMovement(delta);
        entity.move(MoverType.SELF, delta);
    }

    private Vec3 swayOffset(double behindHead) {
        double weight = Math.max(0.0, 1.0 - behindHead / HEAD_SWAY_FALLOFF);
        weight *= weight;
        return new Vec3(this.headSwayX * weight, 0.0, this.headSwayZ * weight);
    }

    private boolean burrowReady() {
        return this.burrowReady && this.burrowBottomY < this.burrowSurfaceY;
    }

    private void railReset() {
        this.railSize = 0;
        this.trailHasPreview = false;
    }

    private void railAdd(double x, double y, double z) {
        if (this.railSize >= this.railX.length) {
            throw new IllegalStateException("Ambush rail exceeded its bounded 256-point capacity");
        }
        this.railX[this.railSize] = x;
        this.railY[this.railSize] = y;
        this.railZ[this.railSize] = z;
        double arc = this.railSize > 0
                ? this.railArc[this.railSize - 1]
                    + distance(
                            new Vec3(this.railX[this.railSize - 1], this.railY[this.railSize - 1], this.railZ[this.railSize - 1]),
                            new Vec3(x, y, z)
                    )
                : 0.0;
        this.railArc[this.railSize] = arc;
        this.railSize++;
    }

    private Vec3 sampleRail(double arc) {
        if (this.railSize == 0) {
            return Vec3.ZERO;
        }
        if (this.railSize == 1 || arc <= this.railArc[0]) {
            return new Vec3(this.railX[0], this.railY[0], this.railZ[0]);
        }
        if (arc >= this.railArc[this.railSize - 1]) {
            int last = this.railSize - 1;
            return new Vec3(this.railX[last], this.railY[last], this.railZ[last]);
        }
        int low = 0;
        int high = this.railSize - 1;
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            if (this.railArc[mid] <= arc) {
                low = mid;
            } else {
                high = mid;
            }
        }
        double length = this.railArc[high] - this.railArc[low];
        double t = length > 1.0E-9 ? (arc - this.railArc[low]) / length : 0.0;
        return new Vec3(
                Mth.lerp(t, this.railX[low], this.railX[high]),
                Mth.lerp(t, this.railY[low], this.railY[high]),
                Mth.lerp(t, this.railZ[low], this.railZ[high])
        );
    }

    private Vec3 tangentAtArc(double arc) {
        if (this.railSize < 2) {
            return UP;
        }
        int i = 0;
        while (i + 1 < this.railSize - 1 && this.railArc[i + 1] < arc) {
            i++;
        }
        Vec3 tangent = new Vec3(
                this.railX[i + 1] - this.railX[i],
                this.railY[i + 1] - this.railY[i],
                this.railZ[i + 1] - this.railZ[i]
        );
        return tangent.lengthSqr() > 1.0E-8 ? tangent.normalize() : UP;
    }

    private void sendSand(ServerLevel level, double x, double y, double z, int count,
                          double dx, double dy, double dz, double speed) {
        if (this.sandParticle == null) {
            this.sandParticle = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState());
        }
        level.sendParticles(this.sandParticle, x, y, z, count, dx, dy, dz, speed);
    }

    private static Vec3 horizontalDirection(Vec3 value, Vec3 fallback) {
        Vec3 horizontal = new Vec3(value.x, 0.0, value.z);
        return horizontal.lengthSqr() > 1.0E-8 ? horizontal.normalize() : fallback.normalize();
    }

    private static double smoothStep(double value) {
        double t = Mth.clamp(value, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double approach(double current, double target, double up, double down) {
        return target > current ? Math.min(target, current + up) : Math.max(target, current - down);
    }

    private static double distance(Vec3 a, Vec3 b) {
        return a.distanceTo(b);
    }

    public void addAdditionalSaveData(CompoundTag tag) {
        boolean wasAttacking = this.phase == Phase.STRIKING
                || this.phase == Phase.DRAGGING
                || this.phase == Phase.RETRACTING;
        Phase savePhase = wasAttacking ? Phase.HIDDEN : this.phase;
        tag.putBoolean("WormAmbushWasAttacking", wasAttacking);
        tag.putInt("WormAmbushPhase", savePhase.ordinal());
        tag.putInt("WormAmbushTicks", this.stateTicks);
        tag.putInt("WormAmbushCooldown", this.ambushCooldown);
        tag.putInt("WormAmbushRetry", this.buryRetryCooldown);
        tag.putDouble("WormAmbushMouthX", this.burrowMouthX);
        tag.putDouble("WormAmbushMouthZ", this.burrowMouthZ);
        tag.putDouble("WormAmbushSurfaceY", this.burrowSurfaceY);
        tag.putDouble("WormAmbushBottomY", this.burrowBottomY);
        tag.putDouble("WormAmbushTopY", this.burrowTopY);
        tag.putDouble("WormAmbushKnee", this.burrowKnee);
        tag.putDouble("WormAmbushKneeDirX", this.kneeDirX);
        tag.putDouble("WormAmbushKneeDirZ", this.kneeDirZ);
        tag.putDouble("WormAmbushCollar", this.collarHeight);
        tag.putDouble("WormAmbushArc", this.railHeadArc);
        tag.putDouble("WormAmbushBuryArcStart", this.buryArcStart);
        tag.putDouble("WormAmbushBuryArcEnd", this.buryArcEnd);
        tag.putDouble("WormAmbushBuryRestCollar", this.buryRestCollar);
        tag.putBoolean("WormAmbushLowered", this.ambushLowered);
        tag.putBoolean("WormAmbushReady", this.burrowReady);

        ListTag points = new ListTag();
        for (int i = 0; i < this.railSize; i++) {
            CompoundTag point = new CompoundTag();
            point.putDouble("x", this.railX[i]);
            point.putDouble("y", this.railY[i]);
            point.putDouble("z", this.railZ[i]);
            points.add(point);
        }
        tag.put("WormAmbushRail", points);
    }

    public void readAdditionalSaveData(CompoundTag tag) {
        int index = tag.getInt("WormAmbushPhase");
        Phase[] values = Phase.values();
        this.phase = index >= 0 && index < values.length ? values[index] : Phase.IDLE;
        if (this.phase == Phase.STRIKING || this.phase == Phase.DRAGGING || this.phase == Phase.RETRACTING) {
            this.phase = Phase.HIDDEN;
        }
        this.stateTicks = Math.max(0, tag.getInt("WormAmbushTicks"));
        this.ambushCooldown = Math.max(0, tag.getInt("WormAmbushCooldown"));
        this.buryRetryCooldown = Math.max(0, tag.getInt("WormAmbushRetry"));
        this.burrowMouthX = tag.getDouble("WormAmbushMouthX");
        this.burrowMouthZ = tag.getDouble("WormAmbushMouthZ");
        this.burrowSurfaceY = tag.getDouble("WormAmbushSurfaceY");
        this.burrowBottomY = tag.getDouble("WormAmbushBottomY");
        this.burrowTopY = tag.getDouble("WormAmbushTopY");
        this.burrowKnee = Math.max(0.0, tag.getDouble("WormAmbushKnee"));
        this.kneeDirX = tag.getDouble("WormAmbushKneeDirX");
        this.kneeDirZ = tag.getDouble("WormAmbushKneeDirZ");
        this.collarHeight = tag.getDouble("WormAmbushCollar");
        this.railHeadArc = Math.max(0.0, tag.getDouble("WormAmbushArc"));
        this.buryArcStart = tag.getDouble("WormAmbushBuryArcStart");
        this.buryArcEnd = tag.getDouble("WormAmbushBuryArcEnd");
        this.buryRestCollar = tag.getDouble("WormAmbushBuryRestCollar");
        this.ambushLowered = tag.getBoolean("WormAmbushLowered");
        this.burrowReady = tag.getBoolean("WormAmbushReady")
                || this.burrowBottomY < this.burrowSurfaceY;

        this.railReset();
        ListTag points = tag.getList("WormAmbushRail", Tag.TAG_COMPOUND);
        for (int i = 0; i < points.size() && i < this.railX.length; i++) {
            CompoundTag point = points.getCompound(i);
            this.railAdd(point.getDouble("x"), point.getDouble("y"), point.getDouble("z"));
        }
        if (this.phase == Phase.BURROWING
                && (!Double.isFinite(this.buryArcStart)
                || !Double.isFinite(this.buryArcEnd)
                || this.buryArcStart <= this.buryArcEnd
                || this.railSize < 2)) {
            this.phase = Phase.IDLE;
            this.burrowReady = false;
            this.railReset();
        }
        boolean restoreFromAttack = tag.getBoolean("WormAmbushWasAttacking");
        if (this.phase == Phase.HIDDEN && this.burrowSurfaceY > this.burrowBottomY
                && (restoreFromAttack || this.railSize < 2)) {
            this.burrowReady = true;
            this.buildAmbushRail();
            this.railHeadArc = this.shaftArc(this.burrowSurfaceY + this.collarHeight + COLLAR_TO_HEAD);
            this.ambushLowered = false;
            this.ambushCooldown = Math.max(this.ambushCooldown, ARM_DELAY_TICKS);
        }
        if (this.phase != Phase.IDLE && this.railSize < 2) {
            this.phase = Phase.IDLE;
        }
        this.strikePrey = null;
        this.heldPrey = null;
        this.cachedTarget = null;
        this.feelerCheckCooldown = 0;
    }
}
