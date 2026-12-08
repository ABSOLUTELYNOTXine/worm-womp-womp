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
    private boolean initialized;
    private CompoundTag lastClientTag;

    public WormMotion() {
        for (int i = 0; i < NODE_COUNT; i++) {
            positions[i] = Vec3.ZERO;
            previousPositions[i] = Vec3.ZERO;
            previousOffsets[i] = Vec3.ZERO;
            currentOffsets[i] = Vec3.ZERO;
        }
    }

    public void tickServer(BobbitWormEntity entity, boolean swimming) {
        Vec3 head = entity.position();
        Vec3 forward = entity.getLookAngle();
        if (forward.lengthSqr() < 1.0E-8) {
            forward = new Vec3(0.0, 0.0, -1.0);
        } else {
            forward = forward.normalize();
        }

        ensureInitialized(entity);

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

            Vec3 velocity = current.subtract(previousPositions[i]).scale(swimming ? 0.84 : 0.76);
            previousPositions[i] = current;
            Vec3 desired = positions[i - 1].subtract(tangent.scale(REST_LENGTH));
            double noiseTime = entity.tickCount * 0.013 + phase + i * 2.731;
            double lateralDrive = smoothNoise(noiseTime) * (swimming ? 0.010 : 0.004);
            double verticalDrive = smoothNoise(noiseTime + 13.17) * (swimming ? 0.0035 : 0.0018);
            Vec3 muscleForce = lateral.scale(lateralDrive).add(vertical.scale(verticalDrive));

            Vec3 predicted = current
                    .add(velocity)
                    .add(desired.subtract(current).scale(swimming ? 0.19 : 0.14))
                    .add(muscleForce);
            Vec3 link = predicted.subtract(positions[i - 1]);
            if (link.lengthSqr() < 1.0E-8) {
                link = tangent.scale(-REST_LENGTH);
            }
            positions[i] = positions[i - 1].add(link.normalize().scale(REST_LENGTH));
        }
    }

    public void applyContact(BobbitWormEntity entity, int nodeIndex, Vec3 correction) {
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
            entity.setDeltaMovement(resolveContactVelocity(entity.getDeltaMovement(), contactNormal));
            return;
        }

        Vec3 velocity = positions[index].subtract(previousPositions[index]);
        positions[index] = positions[index].add(correction);
        previousPositions[index] = positions[index].subtract(
                resolveContactVelocity(velocity, contactNormal)
        );
    }

    private static Vec3 resolveContactVelocity(Vec3 velocity, Vec3 contactNormal) {
        double normalVelocity = velocity.dot(contactNormal);
        Vec3 tangentVelocity = velocity
                .subtract(contactNormal.scale(normalVelocity))
                .scale(1.0 - CONTACT_FRICTION);
        Vec3 resolvedNormalVelocity = contactNormal.scale(
                normalVelocity < 0.0
                        ? -normalVelocity * CONTACT_RESTITUTION
                        : normalVelocity
        );
        return tangentVelocity.add(resolvedNormalVelocity);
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
        Vec3 forward = entity.getLookAngle();
        if (forward.lengthSqr() < 1.0E-8) {
            forward = new Vec3(0.0, 0.0, -1.0);
        } else {
            forward = forward.normalize();
        }

        positions[0] = head;
        previousPositions[0] = head;
        for (int i = 1; i < NODE_COUNT; i++) {
            positions[i] = head.subtract(forward.scale(REST_LENGTH * i));
            previousPositions[i] = positions[i];
        }
        initialized = true;
    }

    public Quaternionf headRotation(BobbitWormEntity entity) {
        Vec3 direction = entity.getLookAngle();
        if (direction.lengthSqr() < 1.0E-8) {
            direction = new Vec3(0.0, 0.0, -1.0);
        }
        return rotationFromForward(direction);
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
            Vec3 direction = entity.getLookAngle();
            return new SegmentPose(start, start.add(direction), headRotation(entity));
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
        double tick = entity.tickCount + partialTick;
        double phase = (entity.getUUID().getLeastSignificantBits() & 0xFFFFL) * 0.00011;
        double speed = entity.getDeltaMovement().length();
        double a;
        double b;

        switch (name) {
            case "feel_1" -> {
                a = smoothNoise(tick * 0.027 + phase + 2.1) * 5.2;
                b = smoothNoise(tick * 0.021 + phase + 8.7) * 3.0;
            }
            case "feel_2" -> {
                a = smoothNoise(tick * 0.024 + phase + 13.5) * 4.6;
                b = smoothNoise(tick * 0.019 + phase + 19.2) * 3.6;
            }
            case "feel_3" -> {
                a = smoothNoise(tick * 0.023 + phase + 27.4) * 4.8;
                b = smoothNoise(tick * 0.020 + phase + 31.1) * 3.2;
            }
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
