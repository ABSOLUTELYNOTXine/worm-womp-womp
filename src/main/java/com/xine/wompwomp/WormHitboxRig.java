package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class WormHitboxRig {
    private static final List<String> SEGMENT_NAMES = List.of(
            "head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"
    );
    private static final Vec3[] WORLD_AXES = {
            new Vec3(1.0, 0.0, 0.0),
            new Vec3(0.0, 1.0, 0.0),
            new Vec3(0.0, 0.0, 1.0)
    };

    private WormHitboxRig() {
    }

    public static void validate() {
        for (String name : SEGMENT_NAMES) {
            WormGeometry.Bone bone = WormGeometry.findBone(name);
            if (bone == null) {
                throw new IllegalStateException("Missing hitbox bone: " + name);
            }
            boolean hasVolume = bone.cubes().stream().anyMatch(cube -> {
                Vec3 size = cube.to().subtract(cube.from());
                return size.x >= 0.05 && size.y >= 0.05 && size.z >= 0.05;
            });
            if (!hasVolume || primaryBodyCube(bone) == null) {
                throw new IllegalStateException("Segment is missing interaction or physical volume: " + name);
            }
        }
    }

    public static List<WorldHitbox> transform(BobbitWormEntity entity, float partialTick) {
        return transform(entity, partialTick, VolumeType.INTERACTION);
    }

    public static List<WorldHitbox> transformPhysical(BobbitWormEntity entity, float partialTick) {
        return transform(entity, partialTick, VolumeType.PHYSICAL);
    }

    private static List<WorldHitbox> transform(
            BobbitWormEntity entity,
            float partialTick,
            VolumeType volumeType
    ) {
        List<WorldHitbox> result = new ArrayList<>();

        for (String name : SEGMENT_NAMES) {
            WormGeometry.Bone bone = WormGeometry.findBone(name);
            if (bone == null) {
                continue;
            }

            int nodeIndex = WormMotion.nodeIndexForBone(name);
            Vec3 bonePosition = entity.motion().nodePosition(entity, nodeIndex, partialTick);
            int linkIndex = WormMotion.linkIndexForBone(name);
            Quaternionf boneRotation = linkIndex < 0
                    ? entity.motion().headRotation(entity)
                    : entity.motion().linkRotation(entity, linkIndex, partialTick);

            List<WormGeometry.Cube> selectedCubes;
            if (volumeType == VolumeType.PHYSICAL) {
                WormGeometry.Cube primary = primaryBodyCube(bone);
                selectedCubes = primary == null ? List.of() : List.of(primary);
            } else {
                selectedCubes = bone.cubes();
            }

            for (WormGeometry.Cube cube : selectedCubes) {
                Vec3 size = cube.to().subtract(cube.from());
                if (size.x < 0.05 || size.y < 0.05 || size.z < 0.05) {
                    continue;
                }

                Quaternionf cubeRotation = rotation(cube.rotation());
                Vec3 cubeCenter = cube.from().add(cube.to()).scale(0.5);
                Vec3 pivotOffset = cube.origin().subtract(bone.origin());
                Vec3 rotatedCenter = rotate(cubeCenter.subtract(cube.origin()).scale(1.0 / 16.0), cubeRotation);
                Vec3 localCenter = pivotOffset.scale(1.0 / 16.0).add(rotatedCenter);
                Vec3 worldCenter = bonePosition.add(rotate(localCenter, boneRotation));
                Quaternionf worldRotation = new Quaternionf(boneRotation).mul(cubeRotation);

                result.add(new WorldHitbox(
                        name,
                        WormMotion.contactNodeIndexForBone(name),
                        cube.name(),
                        volumeType,
                        worldCenter,
                        size.scale(1.0 / 32.0),
                        worldRotation
                ));
            }
        }

        return List.copyOf(result);
    }

    private static WormGeometry.Cube primaryBodyCube(WormGeometry.Bone bone) {
        WormGeometry.Cube primary = null;
        double largestVolume = 0.0;
        for (WormGeometry.Cube cube : bone.cubes()) {
            Vec3 size = cube.to().subtract(cube.from());
            if (size.x < 0.05 || size.y < 0.05 || size.z < 0.05) {
                continue;
            }
            double volume = size.x * size.y * size.z;
            if (volume > largestVolume) {
                largestVolume = volume;
                primary = cube;
            }
        }
        return primary;
    }

    public static void resolveBlockContacts(BobbitWormEntity entity, WormMotion motion) {
        Map<Integer, Penetration> deepestByNode = new HashMap<>();

        for (WorldHitbox hitbox : transformPhysical(entity, 1.0F)) {
            AABB bounds = hitbox.bounds();
            int minX = net.minecraft.util.Mth.floor(bounds.minX);
            int minY = net.minecraft.util.Mth.floor(bounds.minY);
            int minZ = net.minecraft.util.Mth.floor(bounds.minZ);
            int maxX = net.minecraft.util.Mth.floor(bounds.maxX);
            int maxY = net.minecraft.util.Mth.floor(bounds.maxY);
            int maxZ = net.minecraft.util.Mth.floor(bounds.maxZ);

            for (BlockPos mutable : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                BlockPos blockPos = mutable.immutable();
                BlockState state = entity.level().getBlockState(blockPos);
                VoxelShape shape = state.getCollisionShape(
                        entity.level(),
                        blockPos,
                        CollisionContext.of(entity)
                );
                if (shape.isEmpty()) {
                    continue;
                }

                for (AABB localShape : shape.toAabbs()) {
                    AABB worldShape = localShape.move(
                            blockPos.getX(),
                            blockPos.getY(),
                            blockPos.getZ()
                    );
                    if (!bounds.intersects(worldShape)) {
                        continue;
                    }

                    var penetration = hitbox.penetration(worldShape);
                    if (penetration.isEmpty()) {
                        continue;
                    }

                    Penetration current = deepestByNode.get(hitbox.segmentIndex());
                    if (current == null || penetration.get().depth() > current.depth()) {
                        deepestByNode.put(hitbox.segmentIndex(), penetration.get());
                    }
                }
            }
        }

        for (Map.Entry<Integer, Penetration> entry : deepestByNode.entrySet()) {
            Penetration contact = entry.getValue();
            double correctionDepth = Math.min(0.35, contact.depth() + 0.002);
            motion.applyContact(entity, entry.getKey(), contact.normal().scale(-correctionDepth));
        }
    }

    private static Quaternionf rotation(Vec3 degrees) {
        return new Quaternionf().rotationXYZ(
                (float) Math.toRadians(degrees.x),
                (float) Math.toRadians(degrees.y),
                (float) Math.toRadians(degrees.z)
        );
    }

    private static Vec3 rotate(Vec3 value, Quaternionf rotation) {
        Vector3f vector = new Vector3f((float) value.x, (float) value.y, (float) value.z);
        rotation.transform(vector);
        return new Vec3(vector.x, vector.y, vector.z);
    }

    public enum VolumeType {
        INTERACTION,
        PHYSICAL
    }

    public record Penetration(Vec3 normal, double depth) {
    }

    public static final class WorldHitbox {
        private final String segment;
        private final int segmentIndex;
        private final String part;
        private final VolumeType volumeType;
        private final Vec3 center;
        private final Vec3 halfExtents;
        private final Vec3[] axes;
        private final AABB bounds;

        private WorldHitbox(
                String segment,
                int segmentIndex,
                String part,
                VolumeType volumeType,
                Vec3 center,
                Vec3 halfExtents,
                Quaternionf rotation
        ) {
            this.segment = segment;
            this.segmentIndex = segmentIndex;
            this.part = part;
            this.volumeType = volumeType;
            this.center = center;
            this.halfExtents = halfExtents;
            this.axes = new Vec3[]{
                    rotate(WORLD_AXES[0], rotation),
                    rotate(WORLD_AXES[1], rotation),
                    rotate(WORLD_AXES[2], rotation)
            };

            double extentX = Math.abs(axes[0].x) * halfExtents.x
                    + Math.abs(axes[1].x) * halfExtents.y
                    + Math.abs(axes[2].x) * halfExtents.z;
            double extentY = Math.abs(axes[0].y) * halfExtents.x
                    + Math.abs(axes[1].y) * halfExtents.y
                    + Math.abs(axes[2].y) * halfExtents.z;
            double extentZ = Math.abs(axes[0].z) * halfExtents.x
                    + Math.abs(axes[1].z) * halfExtents.y
                    + Math.abs(axes[2].z) * halfExtents.z;
            this.bounds = new AABB(
                    center.x - extentX, center.y - extentY, center.z - extentZ,
                    center.x + extentX, center.y + extentY, center.z + extentZ
            );
        }

        public String segment() {
            return segment;
        }

        public int segmentIndex() {
            return segmentIndex;
        }

        public String part() {
            return part;
        }

        public VolumeType volumeType() {
            return volumeType;
        }

        public Vec3 center() {
            return center;
        }

        public AABB bounds() {
            return bounds;
        }

        public Optional<Penetration> penetration(AABB other) {
            Vec3 otherCenter = other.getCenter();
            Vec3 delta = otherCenter.subtract(center);
            Vec3 otherHalf = new Vec3(
                    other.getXsize() * 0.5,
                    other.getYsize() * 0.5,
                    other.getZsize() * 0.5
            );

            Penetration best = null;
            for (Vec3 axis : WORLD_AXES) {
                best = testAxis(axis, delta, otherHalf, best);
                if (best == PenetrationSentinel.NO_CONTACT) {
                    return Optional.empty();
                }
            }
            for (Vec3 axis : axes) {
                best = testAxis(axis, delta, otherHalf, best);
                if (best == PenetrationSentinel.NO_CONTACT) {
                    return Optional.empty();
                }
            }
            for (Vec3 worldAxis : WORLD_AXES) {
                for (Vec3 hitboxAxis : axes) {
                    Vec3 cross = worldAxis.cross(hitboxAxis);
                    if (cross.lengthSqr() < 1.0E-10) {
                        continue;
                    }
                    best = testAxis(cross.normalize(), delta, otherHalf, best);
                    if (best == PenetrationSentinel.NO_CONTACT) {
                        return Optional.empty();
                    }
                }
            }

            return Optional.ofNullable(best);
        }

        private Penetration testAxis(
                Vec3 rawAxis,
                Vec3 delta,
                Vec3 otherHalf,
                Penetration currentBest
        ) {
            if (rawAxis.lengthSqr() < 1.0E-10) {
                return currentBest;
            }

            Vec3 axis = rawAxis.normalize();
            double boxRadius = otherHalf.x * Math.abs(axis.x)
                    + otherHalf.y * Math.abs(axis.y)
                    + otherHalf.z * Math.abs(axis.z);
            double wormRadius = halfExtents.x * Math.abs(axis.dot(axes[0]))
                    + halfExtents.y * Math.abs(axis.dot(axes[1]))
                    + halfExtents.z * Math.abs(axis.dot(axes[2]));
            double signedDistance = delta.dot(axis);
            double overlap = boxRadius + wormRadius - Math.abs(signedDistance);

            if (overlap <= 1.0E-7) {
                return PenetrationSentinel.NO_CONTACT;
            }

            if (currentBest == PenetrationSentinel.NO_CONTACT) {
                return currentBest;
            }
            if (currentBest == null || overlap < currentBest.depth()) {
                Vec3 normal = signedDistance >= 0.0 ? axis : axis.scale(-1.0);
                return new Penetration(normal, overlap);
            }
            return currentBest;
        }
    }

    private static final class PenetrationSentinel {
        private static final Penetration NO_CONTACT = new Penetration(Vec3.ZERO, -1.0);
    }
}
