package com.xine.wompwomp;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

public final class WormHitboxRig {
    private static final List<String> BODY_SECTIONS = List.of(
            "head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"
    );
    private static final List<SegmentHitboxGroup> GROUPS = createGroups();
    private static final Vec3[] WORLD_AXES = {
            new Vec3(1.0, 0.0, 0.0),
            new Vec3(0.0, 1.0, 0.0),
            new Vec3(0.0, 0.0, 1.0)
    };
    private static final double CONTACT_EPSILON = 0.002;
    private static final double MAX_BLOCK_CORRECTION = 0.35;

    private WormHitboxRig() {
    }

    private static List<SegmentHitboxGroup> createGroups() {
        WormGeometry.Bone body = WormGeometry.findBone("body");
        if (body == null) {
            throw new IllegalStateException("Missing Blockbench body group");
        }
        List<SegmentHitboxGroup> groups = new ArrayList<>();
        for (WormGeometry.Bone section : body.children()) {
            if (!BODY_SECTIONS.contains(section.name())) {
                continue;
            }
            int contactNode = WormMotion.contactNodeIndexForBone(section.name());
            if (contactNode < 0) {
                throw new IllegalStateException("Missing contact-node mapping for " + section.name());
            }
            groups.add(new SegmentHitboxGroup(groups.size(), section.name(), contactNode, section));
        }
        return List.copyOf(groups);
    }

    public static void validate() {
        if (GROUPS.size() != BODY_SECTIONS.size()) {
            throw new IllegalStateException("Expected seven model-derived hitbox groups");
        }
        if (interactionPartCount() != 45 || physicalPartCount() != 45) {
            throw new IllegalStateException("Expected one oriented hitbox for each of the 45 model cubes");
        }
        for (SegmentHitboxGroup group : GROUPS) {
            if (countCubes(group.bone()) == 0
                    || (!group.name().equals("head") && WormMotion.linkIndexForBone(group.name()) < 0)) {
                throw new IllegalStateException("Missing shared SegmentPose mapping for " + group.name());
            }
        }
    }

    public static int groupCount() {
        return GROUPS.size();
    }

    public static int interactionPartCount() {
        return GROUPS.stream().mapToInt(group -> countCubes(group.bone())).sum();
    }

    public static int physicalPartCount() {
        return interactionPartCount();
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
        List<WorldHitbox> result = new ArrayList<>(interactionPartCount());
        for (SegmentHitboxGroup group : GROUPS) {
            WormMotion.SegmentPose pose = entity.motion().poseForBone(entity, group.name(), partialTick);
            if (pose == null) {
                continue;
            }
            BoneTransform transform = new BoneTransform(pose.start(), pose.rotation());
            appendGroupVolumes(group, group.bone(), transform, entity, partialTick, volumeType, result);
        }
        return List.copyOf(result);
    }

    public static CollisionSnapshot scan(BobbitWormEntity entity) {
        List<WorldHitbox> hitboxes = transformPhysical(entity, 1.0F);
        if (hitboxes.isEmpty()) {
            return new CollisionSnapshot(List.of(), entity.getBoundingBox(), entity.tickCount);
        }
        AABB bounds = hitboxes.get(0).bounds();
        for (int i = 1; i < hitboxes.size(); i++) {
            bounds = bounds.minmax(hitboxes.get(i).bounds());
        }
        return new CollisionSnapshot(hitboxes, bounds, entity.tickCount);
    }

    public static boolean intersects(BobbitWormEntity entity, AABB targetBounds, float partialTick) {
        for (WorldHitbox hitbox : transform(entity, partialTick)) {
            if (hitbox.bounds().intersects(targetBounds) && hitbox.penetration(targetBounds).isPresent()) {
                return true;
            }
        }
        return false;
    }

    public static Optional<RayHit> raycastInteraction(
            BobbitWormEntity entity,
            Vec3 origin,
            Vec3 direction,
            double maxDistance,
            float partialTick
    ) {
        if (direction.lengthSqr() < 1.0E-10 || maxDistance <= 0.0) {
            return Optional.empty();
        }
        Vec3 rayDirection = direction.normalize();
        RayHit closest = null;
        for (WorldHitbox hitbox : transform(entity, partialTick)) {
            OptionalDouble distance = hitbox.rayDistance(origin, rayDirection, maxDistance);
            if (distance.isEmpty()) {
                continue;
            }
            double value = distance.getAsDouble();
            if (closest == null || value < closest.distance()) {
                closest = new RayHit(
                        hitbox.segment(),
                        hitbox.part(),
                        value,
                        origin.add(rayDirection.scale(value))
                );
            }
        }
        return Optional.ofNullable(closest);
    }

    private static void appendGroupVolumes(
            SegmentHitboxGroup group,
            WormGeometry.Bone bone,
            BoneTransform transform,
            BobbitWormEntity entity,
            float partialTick,
            VolumeType volumeType,
            List<WorldHitbox> result
    ) {
        for (WormGeometry.Cube cube : bone.cubes()) {
            result.add(createHitbox(
                    group,
                    result.size(),
                    cube,
                    bone,
                    transform,
                    volumeType
            ));
        }
        for (WormGeometry.Bone child : bone.children()) {
            Vec3 localOffset = child.origin().subtract(bone.origin()).scale(1.0 / 16.0);
            Vec3 childPosition = transform.position().add(rotate(localOffset, transform.rotation()));
            Quaternionf childRotation = new Quaternionf(transform.rotation()).mul(rotation(child.rotation()));
            Vec3 appendageRotation = entity.motion().appendageRotation(child.name(), entity, partialTick);
            childRotation.mul(rotationRadians(appendageRotation));
            appendGroupVolumes(
                    group,
                    child,
                    new BoneTransform(childPosition, childRotation),
                    entity,
                    partialTick,
                    volumeType,
                    result
            );
        }
    }

    private static WorldHitbox createHitbox(
            SegmentHitboxGroup group,
            int partIndex,
            WormGeometry.Cube cube,
            WormGeometry.Bone bone,
            BoneTransform transform,
            VolumeType volumeType
    ) {
        Vec3 rawSize = cube.to().subtract(cube.from());
        Vec3 size = new Vec3(Math.abs(rawSize.x), Math.abs(rawSize.y), Math.abs(rawSize.z));
        Quaternionf cubeRotation = rotation(cube.rotation());
        Vec3 cubeCenter = cube.from().add(cube.to()).scale(0.5);
        Vec3 pivotOffset = cube.origin().subtract(bone.origin()).scale(1.0 / 16.0);
        Vec3 localCubeCenter = cubeCenter.subtract(cube.origin()).scale(1.0 / 16.0);
        Vec3 localCenter = pivotOffset.add(rotate(localCubeCenter, cubeRotation));
        Vec3 worldCenter = transform.position().add(rotate(localCenter, transform.rotation()));
        Quaternionf worldRotation = new Quaternionf(transform.rotation()).mul(cubeRotation);
        return new WorldHitbox(
                group.name(),
                group.groupIndex(),
                group.contactNode(),
                partIndex,
                cube.name(),
                isBodyPart(cube) ? PartKind.BODY : PartKind.DETAIL,
                volumeType,
                worldCenter,
                size.scale(1.0 / 32.0),
                worldRotation
        );
    }

    private static boolean isBodyPart(WormGeometry.Cube cube) {
        return switch (cube.name()) {
            case "shell", "neck", "base" -> true;
            default -> false;
        };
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

                    Optional<Penetration> penetration = hitbox.penetration(worldShape);
                    if (penetration.isEmpty()) {
                        continue;
                    }

                    Penetration current = deepestByNode.get(hitbox.contactNode());
                    if (current == null || penetration.get().depth() > current.depth()) {
                        deepestByNode.put(hitbox.contactNode(), penetration.get());
                    }
                }
            }
        }

        for (Map.Entry<Integer, Penetration> entry : deepestByNode.entrySet()) {
            Penetration contact = entry.getValue();
            double correction = Math.min(MAX_BLOCK_CORRECTION, contact.depth() + CONTACT_EPSILON);
            motion.applyContact(entity, entry.getKey(), contact.normal().scale(-correction));
        }
    }

    private static int countCubes(WormGeometry.Bone bone) {
        int count = bone.cubes().size();
        for (WormGeometry.Bone child : bone.children()) {
            count += countCubes(child);
        }
        return count;
    }

    private static Quaternionf rotation(Vec3 degrees) {
        return new Quaternionf().rotationZYX(
                (float) Math.toRadians(degrees.z),
                (float) Math.toRadians(degrees.y),
                (float) Math.toRadians(degrees.x)
        );
    }

    private static Quaternionf rotationRadians(Vec3 radians) {
        return new Quaternionf().rotationZYX(
                (float) radians.z,
                (float) radians.y,
                (float) radians.x
        );
    }

    private static Vec3 rotate(Vec3 value, Quaternionf rotation) {
        Vector3f vector = new Vector3f((float) value.x, (float) value.y, (float) value.z);
        rotation.transform(vector);
        return new Vec3(vector.x, vector.y, vector.z);
    }

    private record SegmentHitboxGroup(
            int groupIndex,
            String name,
            int contactNode,
            WormGeometry.Bone bone
    ) {
    }

    public record CollisionSnapshot(List<WorldHitbox> hitboxes, AABB bounds, int tick) {
        public CollisionSnapshot {
            hitboxes = List.copyOf(hitboxes);
        }

        public static CollisionSnapshot empty() {
            return new CollisionSnapshot(List.of(), new AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0), -1);
        }
    }

    private record BoneTransform(Vec3 position, Quaternionf rotation) {
    }

    public record RayHit(String segment, String part, double distance, Vec3 position) {
    }

    public enum VolumeType {
        INTERACTION,
        PHYSICAL
    }

    public enum PartKind {
        BODY,
        DETAIL
    }

    public record Penetration(Vec3 normal, double depth) {
    }

    public static final class WorldHitbox {
        private final String segment;
        private final int segmentIndex;
        private final int contactNode;
        private final int partIndex;
        private final String part;
        private final PartKind kind;
        private final VolumeType volumeType;
        private final Vec3 center;
        private final Vec3 halfExtents;
        private final Vec3[] axes;
        private final AABB bounds;

        private WorldHitbox(
                String segment,
                int segmentIndex,
                int contactNode,
                int partIndex,
                String part,
                PartKind kind,
                VolumeType volumeType,
                Vec3 center,
                Vec3 halfExtents,
                Quaternionf rotation
        ) {
            this.segment = segment;
            this.segmentIndex = segmentIndex;
            this.contactNode = contactNode;
            this.partIndex = partIndex;
            this.part = part;
            this.kind = kind;
            this.volumeType = volumeType;
            this.center = center;
            this.halfExtents = halfExtents;
            this.axes = new Vec3[]{
                    rotate(WORLD_AXES[0], rotation).normalize(),
                    rotate(WORLD_AXES[1], rotation).normalize(),
                    rotate(WORLD_AXES[2], rotation).normalize()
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
            ).inflate(1.0E-5);
        }

        public String segment() {
            return segment;
        }

        public int segmentIndex() {
            return segmentIndex;
        }

        public int contactNode() {
            return contactNode;
        }

        public int partIndex() {
            return partIndex;
        }

        public String part() {
            return part;
        }

        public PartKind kind() {
            return kind;
        }

        public Vec3 halfExtents() {
            return halfExtents;
        }

        public Vec3 corner(int x, int y, int z) {
            return center
                    .add(axes[0].scale(halfExtents.x * x))
                    .add(axes[1].scale(halfExtents.y * y))
                    .add(axes[2].scale(halfExtents.z * z));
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

        public OptionalDouble rayDistance(Vec3 origin, Vec3 direction, double maxDistance) {
            Vec3 delta = origin.subtract(center);
            double near = 0.0;
            double far = maxDistance;
            double[] extents = {halfExtents.x, halfExtents.y, halfExtents.z};

            for (int i = 0; i < axes.length; i++) {
                Vec3 axis = axes[i];
                double projectedOrigin = delta.dot(axis);
                double projectedDirection = direction.dot(axis);
                double extent = extents[i];

                if (Math.abs(projectedDirection) < 1.0E-9) {
                    if (projectedOrigin < -extent || projectedOrigin > extent) {
                        return OptionalDouble.empty();
                    }
                    continue;
                }

                double first = (-extent - projectedOrigin) / projectedDirection;
                double second = (extent - projectedOrigin) / projectedDirection;
                if (first > second) {
                    double swap = first;
                    first = second;
                    second = swap;
                }
                near = Math.max(near, first);
                far = Math.min(far, second);
                if (near > far) {
                    return OptionalDouble.empty();
                }
            }

            return near <= maxDistance && far >= 0.0
                    ? OptionalDouble.of(Math.max(0.0, near))
                    : OptionalDouble.empty();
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
