package com.xine.wompwomp;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class WormMotion {
    public static final int NODE_COUNT = 6;
    public static final double REST_LENGTH = 37.0 / 16.0;
    private static final double CONTACT_FRICTION = 0.16;
    private static final double CONTACT_RESTITUTION = 0.025;

    private final Vec3[] positions = new Vec3[NODE_COUNT];
    private final Vec3[] previousPositions = new Vec3[NODE_COUNT];
    private final Vec3[] previousOffsets = new Vec3[NODE_COUNT];
    private final Vec3[] currentOffsets = new Vec3[NODE_COUNT];
    private Vec3 previousHeading = new Vec3(0.0, 0.0, -1.0);
    private Vec3 currentHeading = new Vec3(0.0, 0.0, -1.0);
    private boolean headingInitialized;
    private float previousCrawlBlend;
    private float currentCrawlBlend;
    private float previousJawOpenAmount;
    private float currentJawOpenAmount;
    private static final int SPRING_JOINT_COUNT = 7;
    private final SpringJoint[] springJoints = {
            new SpringJoint(0.075, 0.42, 1.05),
            new SpringJoint(0.055, 0.34, 1.25),
            new SpringJoint(0.075, 0.42, 1.05),
            new SpringJoint(0.055, 0.34, 1.25),
            new SpringJoint(0.075, 0.42, 1.05),
            new SpringJoint(0.055, 0.34, 1.25),
            new SpringJoint(0.105, 0.78, 0.92)
    };
    private final Vec3[] previousSpringAngles = new Vec3[SPRING_JOINT_COUNT];
    private final Vec3[] currentSpringAngles = new Vec3[SPRING_JOINT_COUNT];
    private boolean initialized;
    private CompoundTag lastClientTag;
    private int lastFeelerContactTick = Integer.MIN_VALUE;

    public WormMotion() {
        for (int i = 0; i < NODE_COUNT; i++) {
            positions[i] = Vec3.ZERO;
            previousPositions[i] = Vec3.ZERO;
            previousOffsets[i] = Vec3.ZERO;
            currentOffsets[i] = Vec3.ZERO;
        }
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            previousSpringAngles[i] = Vec3.ZERO;
            currentSpringAngles[i] = Vec3.ZERO;
        }
    }

    public void tickServer(BobbitWormEntity entity, boolean swimming, boolean crawling, float crawlBlend) {
        this.tickServer(entity, swimming, crawling, crawlBlend, null);
    }

    public void tickServer(
            BobbitWormEntity entity,
            boolean swimming,
            boolean crawling,
            float crawlBlend,
            List<Vec3> headToTailTrail
    ) {
        this.tickServer(entity, swimming, crawling, crawlBlend, headToTailTrail, Double.NaN);
    }

    public void tickServer(
            BobbitWormEntity entity,
            boolean swimming,
            boolean crawling,
            float crawlBlend,
            List<Vec3> headToTailTrail,
            double trailSpeedCap
    ) {
        ensureInitialized(entity);
        previousHeading = currentHeading;
        currentHeading = normalizeDirection(entity.getLookAngle());
        previousCrawlBlend = currentCrawlBlend;
        currentCrawlBlend = Math.max(0.0F, Math.min(1.0F, crawlBlend));
        WormIndividuality individuality = entity.individuality();
        tickSpringJoints(entity, swimming, currentCrawlBlend, individuality);
        if (headToTailTrail != null && headToTailTrail.size() >= 2) {
            if (Double.isFinite(trailSpeedCap)) {
                WormShellPhysics.advanceAlongTailTrailWithSpeedCap(
                        positions, previousPositions, entity.position(), currentHeading,
                        headToTailTrail, trailSpeedCap
                );
            } else {
                WormShellPhysics.advanceAlongTailTrail(
                        positions, previousPositions, entity.position(), currentHeading,
                        headToTailTrail, entity.getDeltaMovement().length()
                );
            }
        } else {
            WormShellPhysics.advance(
                    entity, positions, previousPositions, entity.position(), currentHeading,
                    swimming, currentCrawlBlend, entity.getDeltaMovement().length(), entity.tickCount,
                    individuality.gaitPhase(), individuality.gaitFrequencyScale(), individuality.gaitAmplitudeScale()
            );
        }
    }

    public void applyContact(BobbitWormEntity entity, int nodeIndex, Vec3 correction) {
        applyContact(entity, nodeIndex, correction, 0.0);
    }

    public void applyContact(BobbitWormEntity entity, int nodeIndex, Vec3 correction, double compliance) {
        int index = Math.max(0, Math.min(NODE_COUNT - 1, nodeIndex));
        if (correction.lengthSqr() < 1.0E-12) {
            return;
        }

        Vec3 contactNormal = correction.normalize();
        if (index == 0) {
            Vec3 moved = entity.position().add(correction);
            entity.setPos(moved.x, moved.y, moved.z);
            positions[0] = moved;
            previousPositions[0] = moved;
            entity.setDeltaMovement(resolveContactVelocity(entity.getDeltaMovement(), contactNormal, compliance));
            return;
        }

        Vec3 velocity = positions[index].subtract(previousPositions[index]);
        positions[index] = positions[index].add(correction);
        previousPositions[index] = positions[index].subtract(
                resolveContactVelocity(velocity, contactNormal, compliance)
        );
    }

    static Vec3 resolveContactVelocity(Vec3 velocity, Vec3 contactNormal) {
        return resolveContactVelocity(velocity, contactNormal, 0.0);
    }

    static Vec3 resolveContactVelocity(Vec3 velocity, Vec3 contactNormal, double compliance) {
        double materialCompliance = Math.max(0.0, Math.min(1.0, compliance));
        double friction = CONTACT_FRICTION + materialCompliance * 0.34;
        double restitution = CONTACT_RESTITUTION * (1.0 - materialCompliance * 0.75);
        double normalVelocity = velocity.dot(contactNormal);
        Vec3 tangentVelocity = velocity
                .subtract(contactNormal.scale(normalVelocity))
                .scale(1.0 - friction);
        Vec3 resolvedNormalVelocity = contactNormal.scale(
                normalVelocity < 0.0
                        ? -normalVelocity * restitution
                        : normalVelocity
        );
        return tangentVelocity.add(resolvedNormalVelocity);
    }

    public void applyFlexibleContact(
            BobbitWormEntity entity,
            String attachment,
            Vec3 outwardDirection,
            double penetrationDepth,
            Vec3 contactPoint,
            Vec3 attachmentPivot,
            Quaternionf attachmentRotation
    ) {
        int jointIndex = springJointIndex(attachment);
        if (jointIndex < 0 || outwardDirection.lengthSqr() < 1.0E-10 || penetrationDepth <= 0.0) {
            return;
        }

        Vec3 torque = contactTorque(
                contactPoint,
                attachmentPivot,
                attachmentRotation,
                outwardDirection
        );
        if (torque.lengthSqr() < 1.0E-8) {
            return;
        }

        double gain = attachment.equals("tail_tip")
                ? 1.55
                : attachment.endsWith("_tip") ? 4.0 : 3.2;
        Vec3 impulse = clampVector(torque.scale(penetrationDepth * gain), 0.28);
        SpringJoint joint = springJoints[jointIndex];
        joint.velocity = clampVector(joint.velocity.add(impulse), 0.38);

        if (attachment.endsWith("_tip") && jointIndex > 0 && jointIndex < 6) {
            SpringJoint parent = springJoints[jointIndex - 1];
            Vec3 parentImpulse = rotate(impulse, parentAppendageRotation(jointIndex)).scale(0.34);
            parent.velocity = clampVector(parent.velocity.add(parentImpulse), 0.32);
        } else if (attachment.endsWith("_mid") && jointIndex < 6) {
            SpringJoint child = springJoints[jointIndex + 1];
            child.velocity = clampVector(child.velocity.add(impulse.scale(0.34)), 0.34);
        }
    }

    static Vec3 contactTorque(
            Vec3 contactPoint,
            Vec3 attachmentPivot,
            Quaternionf attachmentRotation,
            Vec3 outwardDirection
    ) {
        if (outwardDirection.lengthSqr() < 1.0E-10) {
            return Vec3.ZERO;
        }
        Quaternionf inverseAttachment = new Quaternionf(attachmentRotation).conjugate();
        Vec3 localForce = rotate(outwardDirection.normalize(), inverseAttachment);
        Vec3 localArm = rotate(contactPoint.subtract(attachmentPivot), inverseAttachment);
        return localArm.cross(localForce);
    }

    private Quaternionf parentAppendageRotation(int jointIndex) {
        Vec3 parentAngle = springJoints[jointIndex - 1].angle;
        return new Quaternionf().rotationZYX(
                (float) parentAngle.z,
                (float) parentAngle.y,
                (float) parentAngle.x
        );
    }

    public void recordFeelerEntityContact(BobbitWormEntity entity) {
        lastFeelerContactTick = entity.tickCount;
    }

    public boolean hasRecentFeelerContact(BobbitWormEntity entity, int maximumAgeTicks) {
        return lastFeelerContactTick != Integer.MIN_VALUE
                && entity.tickCount - lastFeelerContactTick <= Math.max(0, maximumAgeTicks);
    }

    public int lastFeelerContactTick() {
        return lastFeelerContactTick;
    }

    public static int springJointCount() {
        return SPRING_JOINT_COUNT;
    }

    private void tickSpringJoints(
            BobbitWormEntity entity, boolean swimming, float crawlBlend, WormIndividuality individuality
    ) {
        double speedActivity = Math.max(0.0, Math.min(1.0, entity.getDeltaMovement().length() / 0.19));
        double crawl = Math.max(0.0, Math.min(1.0, crawlBlend));
        double swimAmplitude = swimming ? 0.10 + speedActivity * 0.055 : 0.025;
        double crawlAmplitude = 0.075 + speedActivity * 0.035;
        double amplitude = (swimAmplitude + (crawlAmplitude - swimAmplitude) * crawl)
                * individuality.gaitAmplitudeScale();
        double frequency = (0.105 + (0.155 - 0.105) * crawl)
                * individuality.gaitFrequencyScale();
        double phaseOffset = individuality.gaitPhase();
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            SpringJoint joint = springJoints[i];
            double phase = entity.tickCount * frequency + phaseOffset + (i / 2) * 2.094;
            Vec3 swimWave = new Vec3(
                    Math.sin(phase) * amplitude * 0.55,
                    Math.sin(phase * 0.74 + 1.3) * amplitude * 0.42,
                    Math.cos(phase * 0.87 + 0.5) * amplitude * 0.80
            );
            Vec3 crawlWave = new Vec3(
                    Math.sin(phase) * amplitude * 0.42,
                    Math.sin(phase * 0.68 + 1.1) * amplitude * 0.16,
                    Math.cos(phase * 0.81 + 0.5) * amplitude * 0.62
            );
            Vec3 wave = swimWave.lerp(crawlWave, crawl);
            Vec3 target;
            if (i < 6 && (i & 1) == 1) {
                target = springJoints[i - 1].angle.scale(0.62).add(wave.scale(0.25));
            } else if (i < 6) {
                target = wave;
            } else {
                target = new Vec3(
                        Math.sin(phase) * 0.045,
                        Math.cos(phase * 0.83) * 0.025,
                        Math.sin(phase * 0.71 + 0.8) * 0.035
                );
            }
            SpringState next = stepSpring(
                    joint.angle,
                    joint.velocity,
                    target,
                    joint.stiffness,
                    joint.damping,
                    joint.maximumAngle
            );
            joint.angle = next.angle();
            joint.velocity = next.velocity();
        }
    }

    static SpringState stepSpring(
            Vec3 angle,
            Vec3 velocity,
            Vec3 target,
            double stiffness,
            double damping,
            double maximumAngle
    ) {
        Vec3 currentAngle = angle;
        Vec3 currentVelocity = velocity;
        double step = 1.0 / 3.0;
        for (int i = 0; i < 3; i++) {
            Vec3 acceleration = target.subtract(currentAngle).scale(stiffness)
                    .subtract(currentVelocity.scale(damping));
            currentVelocity = clampVector(currentVelocity.add(acceleration.scale(step)), 0.38);
            Vec3 rawAngle = currentAngle.add(currentVelocity.scale(step));
            Vec3 limitedAngle = clampVector(rawAngle, maximumAngle);
            currentVelocity = stopAtSpringLimits(currentVelocity, rawAngle, limitedAngle);
            currentAngle = limitedAngle;
        }
        return new SpringState(currentAngle, currentVelocity);
    }

    private static Vec3 stopAtSpringLimits(Vec3 velocity, Vec3 rawAngle, Vec3 limitedAngle) {
        return new Vec3(
                rawAngle.x != limitedAngle.x && velocity.x * rawAngle.x > 0.0 ? 0.0 : velocity.x,
                rawAngle.y != limitedAngle.y && velocity.y * rawAngle.y > 0.0 ? 0.0 : velocity.y,
                rawAngle.z != limitedAngle.z && velocity.z * rawAngle.z > 0.0 ? 0.0 : velocity.z
        );
    }

    record SpringState(Vec3 angle, Vec3 velocity) {
    }

    static float smoothTurnVelocity(float currentVelocity, float angularError, float maximumRate, float acceleration) {
        float brakingRate = (float) Math.sqrt(Math.max(0.0F, 2.0F * acceleration * Math.abs(angularError)));
        float targetVelocity = Math.copySign(Math.min(maximumRate, brakingRate), angularError);
        return currentVelocity + net.minecraft.util.Mth.clamp(targetVelocity - currentVelocity, -acceleration, acceleration);
    }

    static Vec3 approachVelocity(Vec3 current, Vec3 target, double maximumAcceleration) {
        Vec3 difference = target.subtract(current);
        double distance = difference.length();
        if (distance <= maximumAcceleration || distance < 1.0E-8) {
            return target;
        }
        return current.add(difference.scale(maximumAcceleration / distance));
    }

    private static Vec3 clampVector(Vec3 value, double limit) {
        return new Vec3(
                Math.max(-limit, Math.min(limit, value.x)),
                Math.max(-limit, Math.min(limit, value.y)),
                Math.max(-limit, Math.min(limit, value.z))
        );
    }

    private static int springJointIndex(String attachment) {
        return switch (attachment) {
            case "feel_1", "feel_1_mid" -> 0;
            case "feel_1_tip" -> 1;
            case "feel_2", "feel_2_mid" -> 2;
            case "feel_2_tip" -> 3;
            case "feel_3", "feel_3_mid" -> 4;
            case "feel_3_tip" -> 5;
            case "tail_tip" -> 6;
            default -> -1;
        };
    }

    private static Vec3 rotate(Vec3 value, Quaternionf rotation) {
        Vector3f vector = new Vector3f((float) value.x, (float) value.y, (float) value.z);
        rotation.transform(vector);
        return new Vec3(vector.x, vector.y, vector.z);
    }

    private static final class SpringJoint {
        private final double stiffness;
        private final double damping;
        private final double maximumAngle;
        private Vec3 angle = Vec3.ZERO;
        private Vec3 velocity = Vec3.ZERO;

        private SpringJoint(double stiffness, double damping, double maximumAngle) {
            this.stiffness = stiffness;
            this.damping = damping;
            this.maximumAngle = maximumAngle;
        }
    }

    public CompoundTag writeSyncData(BobbitWormEntity entity) {
        CompoundTag tag = new CompoundTag();
        Vec3 head = entity.position();
        for (int i = 1; i < NODE_COUNT; i++) {
            Vec3 offset = positions[i].subtract(head);
            tag.putDouble("x" + i, offset.x);
            tag.putDouble("y" + i, offset.y);
            tag.putDouble("z" + i, offset.z);
        }
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            Vec3 angle = springJoints[i].angle;
            tag.putDouble("a" + i + "x", angle.x);
            tag.putDouble("a" + i + "y", angle.y);
            tag.putDouble("a" + i + "z", angle.z);
        }
        tag.putDouble("hx", currentHeading.x);
        tag.putDouble("hy", currentHeading.y);
        tag.putDouble("hz", currentHeading.z);
        tag.putFloat("cb", currentCrawlBlend);
        tag.putFloat("jo", currentJawOpenAmount);
        return tag;
    }

    public void readSyncData(CompoundTag tag) {
        if (tag == null || tag.isEmpty() || tag.equals(lastClientTag)) {
            return;
        }

        boolean initialSync = lastClientTag == null;
        for (int i = 1; i < NODE_COUNT; i++) {
            Vec3 synchronizedOffset = new Vec3(
                    tag.getDouble("x" + i),
                    tag.getDouble("y" + i),
                    tag.getDouble("z" + i)
            );
            previousOffsets[i] = initialSync ? synchronizedOffset : currentOffsets[i];
            currentOffsets[i] = synchronizedOffset;
        }
        previousOffsets[0] = Vec3.ZERO;
        currentOffsets[0] = Vec3.ZERO;
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            Vec3 synchronizedAngle = new Vec3(
                    tag.getDouble("a" + i + "x"),
                    tag.getDouble("a" + i + "y"),
                    tag.getDouble("a" + i + "z")
            );
            previousSpringAngles[i] = initialSync ? synchronizedAngle : currentSpringAngles[i];
            currentSpringAngles[i] = synchronizedAngle;
        }
        Vec3 synchronizedHeading = normalizeDirection(new Vec3(
                tag.getDouble("hx"),
                tag.getDouble("hy"),
                tag.getDouble("hz")
        ));
        previousHeading = initialSync ? synchronizedHeading : currentHeading;
        currentHeading = synchronizedHeading;
        headingInitialized = true;
        float synchronizedBlend = Math.max(0.0F, Math.min(1.0F, tag.getFloat("cb")));
        previousCrawlBlend = initialSync ? synchronizedBlend : currentCrawlBlend;
        currentCrawlBlend = synchronizedBlend;
        float synchronizedJawOpen = Math.max(0.0F, Math.min(1.0F, tag.getFloat("jo")));
        previousJawOpenAmount = initialSync ? synchronizedJawOpen : currentJawOpenAmount;
        currentJawOpenAmount = synchronizedJawOpen;
        lastClientTag = tag.copy();
    }

    public void setJawOpenAmount(double amount) {
        this.previousJawOpenAmount = this.currentJawOpenAmount;
        this.currentJawOpenAmount = (float) Math.max(0.0, Math.min(1.0, amount));
    }

    public static Vec3 rotateOffsetToForward(
            Vec3 offset,
            Vec3 currentForward,
            float currentYaw,
            Vec3 desiredForward,
            float desiredYaw
    ) {
        Quaternionf currentFrame = rotationFromForward(currentForward, currentYaw);
        Quaternionf desiredFrame = rotationFromForward(desiredForward, desiredYaw);
        Quaternionf turn = desiredFrame.mul(new Quaternionf(currentFrame).invert());
        Vector3f rotated = new Vector3f((float) offset.x, (float) offset.y, (float) offset.z);
        turn.transform(rotated);
        return new Vec3(rotated.x, rotated.y, rotated.z);
    }

    public Vec3 nodePosition(BobbitWormEntity entity, int index, float partialTick) {
        int safeIndex = Math.max(0, Math.min(NODE_COUNT - 1, index));
        if (!entity.level().isClientSide) {
            ensureInitialized(entity);
            return positions[safeIndex];
        }

        Vec3 base = entity.getPosition(partialTick);
        if (safeIndex == 0) {
            return base;
        }
        return base.add(previousOffsets[safeIndex].lerp(currentOffsets[safeIndex], partialTick));
    }

    private void ensureInitialized(BobbitWormEntity entity) {
        if (initialized) {
            return;
        }

        Vec3 head = entity.position();
        Vec3 forward = normalizeDirection(entity.getLookAngle());
        previousHeading = forward;
        currentHeading = forward;
        headingInitialized = true;

        positions[0] = head;
        previousPositions[0] = head;
        for (int i = 1; i < NODE_COUNT; i++) {
            positions[i] = head.subtract(forward.scale(REST_LENGTH * i));
            previousPositions[i] = positions[i];
        }
        initialized = true;
    }

    public Quaternionf headRotation(BobbitWormEntity entity) {
        return headRotation(entity, 1.0F);
    }

    public Quaternionf headRotation(BobbitWormEntity entity, float partialTick) {
        ensureHeading(entity);
        Vec3 direction = entity.level().isClientSide
                ? smoothDirection(previousHeading, currentHeading, partialTick)
                : currentHeading;
        float blend = entity.level().isClientSide
                ? previousCrawlBlend + (currentCrawlBlend - previousCrawlBlend) * partialTick
                : currentCrawlBlend;
        return rollDorsalSideUp(
                rotationFromForward(direction, entity.getYRot()),
                direction,
                blend
        );
    }

    public Vec3 avoidSelfHeading(BobbitWormEntity entity, Vec3 requestedDirection) {
        ensureInitialized(entity);
        Vec3 head = entity.position();
        Vec3[] body = new Vec3[NODE_COUNT];
        System.arraycopy(positions, 0, body, 0, NODE_COUNT);
        body[0] = head;
        return avoidSelfHeading(head, requestedDirection, body);
    }

    static Vec3 avoidSelfHeading(Vec3 head, Vec3 requestedDirection, Vec3[] body) {
        Vec3 heading = normalizeDirection(requestedDirection);
        Vec3 avoidance = Vec3.ZERO;
        double avoidanceRadius = 2.35;
        double lookAhead = 5.5;
        for (int i = 2; i < body.length; i++) {
            Vec3 offset = body[i].subtract(head);
            double forwardDistance = offset.dot(heading);
            if (forwardDistance <= 0.0 || forwardDistance >= lookAhead) {
                continue;
            }
            Vec3 lateralOffset = offset.subtract(heading.scale(forwardDistance));
            double lateralDistance = lateralOffset.length();
            if (lateralDistance >= avoidanceRadius) {
                continue;
            }
            Vec3 away;
            if (lateralDistance < 1.0E-5) {
                away = heading.cross(new Vec3(0.0, 1.0, 0.0));
                if (away.lengthSqr() < 1.0E-8) {
                    away = heading.cross(new Vec3(1.0, 0.0, 0.0));
                }
            } else {
                away = lateralOffset.scale(-1.0 / lateralDistance);
            }
            double proximity = (avoidanceRadius - lateralDistance) / avoidanceRadius;
            double forwardWeight = 0.35 + 0.65 * (forwardDistance / lookAhead);
            avoidance = avoidance.add(away.normalize().scale(proximity * forwardWeight));
        }
        return normalizeDirection(heading.add(avoidance.scale(0.82)));
    }

    static Vec3 limitBendDirection(Vec3 previousDirection, Vec3 candidateDirection, double maximumAngle) {
        Vec3 previous = normalizeDirection(previousDirection);
        Vec3 candidate = normalizeDirection(candidateDirection);
        double dot = Math.max(-1.0, Math.min(1.0, previous.dot(candidate)));
        double minimumDot = Math.cos(maximumAngle);
        if (dot >= minimumDot) {
            return candidate;
        }
        Vec3 perpendicular = candidate.subtract(previous.scale(dot));
        if (perpendicular.lengthSqr() < 1.0E-8) {
            perpendicular = previous.cross(new Vec3(0.0, 1.0, 0.0));
            if (perpendicular.lengthSqr() < 1.0E-8) {
                perpendicular = previous.cross(new Vec3(1.0, 0.0, 0.0));
            }
        }
        return normalizeDirection(
                previous.scale(minimumDot).add(perpendicular.normalize().scale(Math.sin(maximumAngle)))
        );
    }

    private void ensureHeading(BobbitWormEntity entity) {
        if (headingInitialized) {
            return;
        }
        Vec3 direction = normalizeDirection(entity.getLookAngle());
        previousHeading = direction;
        currentHeading = direction;
        headingInitialized = true;
    }

    private static Vec3 smoothDirection(Vec3 from, Vec3 to, double amount) {
        Vec3 first = normalizeDirection(from);
        Vec3 second = normalizeDirection(to);
        double blend = Math.max(0.0, Math.min(1.0, amount));
        Vec3 mixed = first.lerp(second, blend);
        if (mixed.lengthSqr() < 1.0E-8) {
            return second;
        }
        return mixed.normalize();
    }

    private static Vec3 smoothDirection(Vec3 from, Vec3 to, float partialTick) {
        return smoothDirection(from, to, (double) partialTick);
    }

    private static Vec3 normalizeDirection(Vec3 direction) {
        return direction.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : direction.normalize();
    }

    public SegmentPose segmentPose(BobbitWormEntity entity, int segmentIndex, float partialTick) {
        int index = Math.max(0, Math.min(NODE_COUNT - 1, segmentIndex));
        Vec3 start = nodePosition(entity, index, partialTick);
        Vec3 end = index < NODE_COUNT - 1
                ? nodePosition(entity, index + 1, partialTick)
                : start.add(start.subtract(nodePosition(entity, index - 1, partialTick)));
        Vec3 direction = end.subtract(start);
        Vec3 forward = direction.lengthSqr() > 1.0E-8
                ? direction.scale(-1.0).normalize()
                : currentHeading;
        Quaternionf rotation = rotationFromForward(forward, entity.getYRot());
        float blend = entity.level().isClientSide
                ? previousCrawlBlend + (currentCrawlBlend - previousCrawlBlend) * partialTick
                : currentCrawlBlend;
        rotation = rollDorsalSideUp(rotation, forward, blend);
        return new SegmentPose(start, end, rotation);
    }

    public SegmentPose poseForBone(BobbitWormEntity entity, String boneName, float partialTick) {
        if ("head".equals(boneName)) {
            Vec3 start = nodePosition(entity, 0, partialTick);
            Vec3 direction = entity.level().isClientSide
                    ? smoothDirection(previousHeading, currentHeading, partialTick)
                    : currentHeading;
            return new SegmentPose(start, start.add(direction), headRotation(entity, partialTick));
        }
        int segmentIndex = linkIndexForBone(boneName);
        return segmentIndex < 0 ? null : segmentPose(entity, segmentIndex, partialTick);
    }

    public Quaternionf linkRotation(BobbitWormEntity entity, int linkIndex, float partialTick) {
        return segmentPose(entity, linkIndex, partialTick).rotation();
    }

    public record SegmentPose(Vec3 start, Vec3 end, Quaternionf rotation) {
        public SegmentPose {
            rotation = new Quaternionf(rotation);
        }

        @Override
        public Quaternionf rotation() {
            return new Quaternionf(this.rotation);
        }
    }

    public static int linkIndexForBone(String name) {
        return switch (name) {
            case "seg_02" -> 0;
            case "seg_03" -> 1;
            case "seg_4" -> 2;
            case "seg_05" -> 3;
            case "seg_06" -> 4;
            case "tail" -> 5;
            default -> -1;
        };
    }

    public static int contactNodeIndexForBone(String name) {
        return switch (name) {
            case "head" -> 0;
            case "seg_02" -> 1;
            case "seg_03" -> 2;
            case "seg_4" -> 3;
            case "seg_05" -> 4;
            case "seg_06", "tail" -> 5;
            default -> -1;
        };
    }

    public Vec3 appendageRotation(String name, BobbitWormEntity entity, float partialTick) {
        if ("feel_1".equals(name) || "feel_2".equals(name) || "feel_3".equals(name)) {
            return Vec3.ZERO;
        }
        if (name.startsWith("feel_")) {
            int joint = springJointIndex(name);
            if (joint < 0) {
                return Vec3.ZERO;
            }
            return entity.level().isClientSide
                    ? previousSpringAngles[joint].lerp(currentSpringAngles[joint], partialTick)
                    : springJoints[joint].angle;
        }

        if ("tail_tip".equals(name)) {
            return entity.level().isClientSide
                    ? previousSpringAngles[6].lerp(currentSpringAngles[6], partialTick)
                    : springJoints[6].angle;
        }

        double jawOpen = entity.level().isClientSide
                ? previousJawOpenAmount
                        + (currentJawOpenAmount - previousJawOpenAmount) * partialTick
                : currentJawOpenAmount;
        double openingDegrees = 24.0 * jawOpen;
        return switch (name) {
            case "jaw_l" -> new Vec3(Math.toRadians(-openingDegrees), 0.0, 0.0);
            case "jaw_r" -> new Vec3(Math.toRadians(openingDegrees), 0.0, 0.0);
            default -> Vec3.ZERO;
        };
    }

    public static Quaternionf bellyUpRotation(Vec3 forward, double blend) {
        return rollDorsalSideUp(rotationFromForward(forward), forward, blend);
    }

    public static Vec3 dorsalDirection(Vec3 forward, double blend) {
        return rotate(new Vec3(0.84654718, 0.00000000, 0.53231370), bellyUpRotation(forward, blend));
    }

    private static Quaternionf rollDorsalSideUp(
            Quaternionf baseRotation,
            Vec3 forward,
            double blend
    ) {
        double amount = Math.max(0.0, Math.min(1.0, blend));
        Vec3 axis = normalizeDirection(forward);
        Vec3 projectedUp = new Vec3(0.0, 1.0, 0.0)
                .subtract(axis.scale(axis.y));
        if (amount <= 1.0E-6 || projectedUp.lengthSqr() < 1.0E-6) {
            return new Quaternionf(baseRotation);
        }

        projectedUp = projectedUp.normalize();
        Vec3 dorsal = rotate(new Vec3(0.84654718, 0.00000000, 0.53231370), baseRotation);
        dorsal = dorsal.subtract(axis.scale(dorsal.dot(axis)));
        if (dorsal.lengthSqr() < 1.0E-8) {
            return new Quaternionf(baseRotation);
        }
        dorsal = dorsal.normalize();

        double dot = Math.max(-1.0, Math.min(1.0, dorsal.dot(projectedUp)));
        double angle = Math.atan2(axis.dot(dorsal.cross(projectedUp)), dot);
        Quaternionf roll = new Quaternionf().rotationAxis(
                (float) (angle * amount),
                (float) axis.x,
                (float) axis.y,
                (float) axis.z
        );
        return roll.mul(new Quaternionf(baseRotation));
    }

    public static Quaternionf rotationFromForward(Vec3 forward) {
        return rotationFromForward(forward, 0.0F);
    }

    public static Quaternionf rotationFromForward(Vec3 forward, float fallbackYawDegrees) {
        Vec3 safe = forward.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : forward.normalize();
        Quaternionf base = new Quaternionf().rotationTo(
                new Vector3f(0.0F, 1.0F, 0.0F),
                new Vector3f((float) safe.x, (float) safe.y, (float) safe.z)
        );

        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 geometricSide = safe.cross(worldUp);
        double horizontalStrength = geometricSide.length();
        double yaw = Math.toRadians(fallbackYawDegrees);
        Vec3 yawForward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        Vec3 yawSide = yawForward.cross(worldUp).normalize();
        Vec3 desiredSide;
        if (horizontalStrength < 0.20) {
            Vec3 yawSideProjected = yawSide.subtract(safe.scale(yawSide.dot(safe)));
            if (yawSideProjected.lengthSqr() < 1.0E-8) {
                yawSideProjected = yawSide;
            } else {
                yawSideProjected = yawSideProjected.normalize();
            }
            if (horizontalStrength < 1.0E-8) {
                desiredSide = yawSideProjected;
            } else {
                Vec3 geometricDirection = geometricSide.scale(1.0 / horizontalStrength);
                double angle = Math.atan2(
                        safe.dot(yawSideProjected.cross(geometricDirection)),
                        Math.max(-1.0, Math.min(1.0, yawSideProjected.dot(geometricDirection)))
                );
                double blend = horizontalStrength / 0.20;
                blend = blend * blend * (3.0 - 2.0 * blend);
                desiredSide = rotateAroundAxis(yawSideProjected, safe, angle * blend).normalize();
            }
        } else {
            desiredSide = geometricSide.scale(1.0 / horizontalStrength);
        }

        Vec3 modelDorsalAxis = new Vec3(0.84654718, 0.0, 0.53231370);
        Vec3 currentDorsal = rotate(modelDorsalAxis, base);
        currentDorsal = currentDorsal.subtract(safe.scale(currentDorsal.dot(safe))).normalize();
        double sideAngle = Math.atan2(
                safe.dot(currentDorsal.cross(desiredSide)),
                Math.max(-1.0, Math.min(1.0, currentDorsal.dot(desiredSide)))
        );
        Quaternionf rollCorrection = new Quaternionf().rotationAxis(
                (float) sideAngle,
                (float) safe.x,
                (float) safe.y,
                (float) safe.z
        );
        return rollCorrection.mul(base);
    }

    private static Vec3 rotateAroundAxis(Vec3 value, Vec3 axis, double angle) {
        double cosine = Math.cos(angle);
        double sine = Math.sin(angle);
        return value.scale(cosine)
                .add(axis.cross(value).scale(sine))
                .add(axis.scale(axis.dot(value) * (1.0 - cosine)));
    }

    public static double smoothNoise(double value) {
        double floor = Math.floor(value);
        double fraction = value - floor;
        double blend = fraction * fraction * (3.0 - 2.0 * fraction);
        double first = hashNoise((long) floor);
        double second = hashNoise((long) floor + 1L);
        return first + (second - first) * blend;
    }

    private static double hashNoise(long value) {
        long hash = value + 0x9E3779B97F4A7C15L;
        hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
        hash ^= hash >>> 31;
        return ((hash >>> 11) * 0x1.0p-52) - 1.0;
    }

    public static int nodeIndexForBone(String name) {
        return switch (name) {
            case "head", "seg_02" -> 0;
            case "seg_03" -> 1;
            case "seg_4" -> 2;
            case "seg_05" -> 3;
            case "seg_06" -> 4;
            case "tail" -> 5;
            default -> -1;
        };
    }
}
