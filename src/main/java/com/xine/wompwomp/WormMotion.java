package com.xine.wompwomp;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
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

    public void tickServer(BobbitWormEntity entity, boolean swimming) {
        Vec3 head = entity.position();
        ensureInitialized(entity);
        previousHeading = currentHeading;
        currentHeading = smoothDirection(currentHeading, entity.getLookAngle(), 0.58);
        Vec3 forward = currentHeading;
        tickSpringJoints();

        previousPositions[0] = positions[0];
        positions[0] = head;
        double phase = (entity.getUUID().getLeastSignificantBits() & 0xFFFFL) * 0.00017;

        for (int i = 1; i < NODE_COUNT; i++) {
            Vec3 current = positions[i];
            Vec3 towardHead = positions[i - 1].subtract(current);
            if (towardHead.lengthSqr() < 1.0E-8) {
                towardHead = forward;
            }
            Vec3 tangent = towardHead.normalize();
            Vec3 lateral = tangent.cross(new Vec3(0.0, 1.0, 0.0));
            if (lateral.lengthSqr() < 1.0E-8) {
                lateral = new Vec3(1.0, 0.0, 0.0);
            } else {
                lateral = lateral.normalize();
            }
            Vec3 vertical = tangent.cross(lateral).normalize();

            Vec3 velocity = current.subtract(previousPositions[i]).scale(swimming ? 0.74 : 0.64);
            previousPositions[i] = current;
            Vec3 desired = positions[i - 1].subtract(tangent.scale(REST_LENGTH));
            double noiseTime = entity.tickCount * 0.013 + phase + i * 2.731;
            double lateralDrive = smoothNoise(noiseTime) * (swimming ? 0.0028 : 0.0012);
            double verticalDrive = smoothNoise(noiseTime + 13.17) * (swimming ? 0.0010 : 0.00045);
            Vec3 muscleForce = lateral.scale(lateralDrive).add(vertical.scale(verticalDrive));

            Vec3 predicted = current
                    .add(velocity)
                    .add(desired.subtract(current).scale(swimming ? 0.24 : 0.20))
                    .add(muscleForce);
            predicted = straightenTowardHeading(
                    predicted,
                    head,
                    forward,
                    i,
                    swimming ? 0.36 : 0.46
            );
            Vec3 link = predicted.subtract(positions[i - 1]);
            if (link.lengthSqr() < 1.0E-8) {
                link = tangent.scale(-REST_LENGTH);
            }
            Vec3 previousLinkDirection = i == 1
                    ? forward.scale(-1.0)
                    : positions[i - 1].subtract(positions[i - 2]).normalize();
            Vec3 limitedDirection = limitBendDirection(
                    previousLinkDirection,
                    link.normalize(),
                    Math.toRadians(34.0)
            );
            positions[i] = positions[i - 1].add(limitedDirection.scale(REST_LENGTH));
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
            Vec3 parentImpulse = rotate(impulse, parentAppendageRotation(jointIndex)).scale(0.22);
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

    private void tickSpringJoints() {
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            SpringJoint joint = springJoints[i];
            Vec3 target = i < 6 && (i & 1) == 1
                    ? springJoints[i - 1].angle.scale(0.55)
                    : Vec3.ZERO;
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

    static Vec3 straightenTowardHeading(
            Vec3 point,
            Vec3 head,
            Vec3 heading,
            int nodeIndex,
            double strength
    ) {
        int index = Math.max(0, Math.min(NODE_COUNT - 1, nodeIndex));
        Vec3 target = head.subtract(normalizeDirection(heading).scale(REST_LENGTH * index));
        double blend = Math.max(0.0, Math.min(1.0, strength));
        return point.lerp(target, blend);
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
        return tag;
    }

    public void readSyncData(CompoundTag tag) {
        if (tag == null || tag.equals(lastClientTag)) {
            return;
        }

        for (int i = 1; i < NODE_COUNT; i++) {
            previousOffsets[i] = currentOffsets[i];
            currentOffsets[i] = new Vec3(
                    tag.getDouble("x" + i),
                    tag.getDouble("y" + i),
                    tag.getDouble("z" + i)
            );
        }
        previousOffsets[0] = Vec3.ZERO;
        currentOffsets[0] = Vec3.ZERO;
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            previousSpringAngles[i] = currentSpringAngles[i];
            currentSpringAngles[i] = new Vec3(
                    tag.getDouble("a" + i + "x"),
                    tag.getDouble("a" + i + "y"),
                    tag.getDouble("a" + i + "z")
            );
        }
        previousHeading = currentHeading;
        currentHeading = normalizeDirection(new Vec3(
                tag.getDouble("hx"),
                tag.getDouble("hy"),
                tag.getDouble("hz")
        ));
        headingInitialized = true;
        lastClientTag = tag.copy();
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
        return rotationFromForward(direction);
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
        Quaternionf rotation = new Quaternionf();
        if (direction.lengthSqr() > 1.0E-8) {
            rotation.rotationTo(
                    new Vector3f(0.0F, -1.0F, 0.0F),
                    new Vector3f((float) direction.x, (float) direction.y, (float) direction.z).normalize()
            );
        }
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

        double tick = entity.tickCount + partialTick;
        double phase = (entity.getUUID().getLeastSignificantBits() & 0xFFFFL) * 0.00011;
        double speed = entity.getDeltaMovement().length();
        double a;
        double b;

        switch (name) {
            case "jaw_l" -> {
                a = smoothNoise(tick * 0.016 + phase + 43.2) * 1.4;
                b = 0.0;
            }
            case "jaw_r" -> {
                a = smoothNoise(tick * 0.016 + phase + 51.8) * 1.4;
                b = 0.0;
            }
            default -> {
                a = 0.0;
                b = 0.0;
            }
        }

        double activity = Math.min(1.0, speed * 4.0);
        return new Vec3(
                Math.toRadians(a * (0.7 + activity * 0.3)),
                Math.toRadians(b * (0.7 + activity * 0.3)),
                0.0
        );
    }

    public static Quaternionf rotationFromForward(Vec3 forward) {
        Vec3 safe = forward.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : forward.normalize();
        return new Quaternionf().rotationTo(
                new Vector3f(0.0F, 1.0F, 0.0F),
                new Vector3f((float) safe.x, (float) safe.y, (float) safe.z)
        );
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
