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
    private static final double BURROW_BODY_COLLISION_SCALE = 0.68;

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
        if (interactionPartCount() != 45 || physicalPartCount() != 45 || shellPartCount() != 6) {
            throw new IllegalStateException("Expected 45 model hitboxes, including all six articulated shell colliders");
        }
        if (WormMotion.springJointCount() != 7) {
            throw new IllegalStateException("Expected six feeler joints and one flexible tail-tip joint");
        }
        if (complianceFor("seg_03", "seg_03", "shell", PartKind.BODY).lengthSqr() != 0.0
                || complianceFor("tail", "tail", "base", PartKind.BODY).lengthSqr() != 0.0) {
            throw new IllegalStateException("All structural body volumes must have block-like zero compliance");
        }
        for (String attachment : new String[]{
                "feel_1_mid", "feel_1_tip", "feel_2_mid", "feel_2_tip",
                "feel_3_mid", "feel_3_tip", "tail_tip"
        }) {
            if (WormGeometry.findBone(attachment) == null) {
                throw new IllegalStateException("Missing articulated flexible part: " + attachment);
            }
        }
        for (SegmentHitboxGroup group : GROUPS) {
            if (countCubes(group.bone()) == 0
                    || (!group.name().equals("head") && WormMotion.linkIndexForBone(group.name()) < 0)) {
                throw new IllegalStateException("Missing shared SegmentPose mapping for " + group.name());
            }
            validateDamageClassification(group.name(), group.bone());
        }
        if (classifyDamage("head", "head", "shell") != DamageClass.SHELL
                || classifyDamage("seg_03", "seg_03", "shell") != DamageClass.SHELL
                || classifyDamage("tail", "tail", "base") != DamageClass.DETAIL
                || classifyDamage("head", "jaw_l", "tip") != DamageClass.IMMUNE
                || classifyDamage("head", "max_r", "max_tip") != DamageClass.IMMUNE) {
            throw new IllegalStateException("Per-part damage routing does not match the documented shell, detail and protected jaw classes");
        }
    }

    private static void validateDamageClassification(String segment, WormGeometry.Bone bone) {
        for (WormGeometry.Cube cube : bone.cubes()) {
            classifyDamage(segment, bone.name(), cube.name());
        }
        for (WormGeometry.Bone child : bone.children()) {
            validateDamageClassification(segment, child);
        }
    }

    public static DamageClass classifyDamage(String segment, String attachment, String part) {
        if ("jaw_l".equals(attachment) || "jaw_r".equals(attachment)
                || "max_l".equals(attachment) || "max_r".equals(attachment)) {
            return DamageClass.IMMUNE;
        }
        if ("shell".equals(part)) {
            return "tail".equals(segment) ? DamageClass.DETAIL : DamageClass.SHELL;
        }
        return switch (part) {
            case "collar", "rail_l", "rail_r", "arm_a", "arm_b", "tip",
                    "root", "inner", "max_root", "max_tip", "base", "mid", "neck" ->
                    DamageClass.DETAIL;
            default -> throw new IllegalStateException(
                    "No explicit per-part damage classification for " + segment + "/" + attachment + "/" + part
            );
        };
    }

    public static void validateExternalRepulsionMath() {
        WorldHitbox oriented = new WorldHitbox(
                "seg_03", 2, 1, 0, "shell", "seg_03",
                PartKind.BODY, Vec3.ZERO, VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.85, 0.40, 0.25),
                new Quaternionf().rotationY((float) Math.toRadians(38.0))
        );
        AABB mobHitbox = new AABB(0.58, -0.16, -0.15, 0.94, 0.16, 0.15);
        Optional<ExternalRepulsion> contact =
                calculateExternalRepulsion(List.of(oriented), mobHitbox);
        Optional<ExternalRepulsion> separated =
                calculateExternalRepulsion(List.of(oriented), new AABB(3.0, 0.0, 0.0, 3.5, 0.5, 0.5));

        if (contact.isEmpty()
                || contact.get().contactCount() != 1
                || contact.get().deepestPenetration() <= 0.0
                || contact.get().vector().lengthSqr() <= 1.0E-8
                || contact.get().vector().x <= 0.0
                || contact.get().vector().length() > 0.401
                || separated.isPresent()) {
            throw new IllegalStateException(
                    "External mob repulsion must use the exact OBB contact normal and remain empty outside the model hitboxes"
            );
        }

        WorldHitbox detail = new WorldHitbox(
                "seg_03", 2, 1, 1, "rail_l", "seg_03",
                PartKind.DETAIL, new Vec3(0.1, 0.1, 0.1), VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.85, 0.40, 0.25), new Quaternionf()
        );
        Optional<ExternalRepulsion> shellOnly = calculateShellRepulsion(
                List.of(oriented, detail), mobHitbox
        );
        Optional<ExternalRepulsion> detailOnly = calculateShellRepulsion(
                List.of(detail), mobHitbox
        );
        if (shellOnly.isEmpty()
                || shellOnly.get().contactCount() != 1
                || shellOnly.get().vector().x <= 0.0
                || detailOnly.isPresent()
                || shellPartCount() != 6) {
            throw new IllegalStateException(
                    "All six named shell OBBs must form the dedicated external collision surface"
            );
        }
    }

    public static void validateSelfCollisionMath() {
        WorldHitbox first = new WorldHitbox(
                "head", 0, 0, 0, "shell", "head",
                PartKind.BODY, new Vec3(0.10, 0.20, 0.30), VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(1.0, 1.0, 1.0), new Quaternionf()
        );
        WorldHitbox overlapping = new WorldHitbox(
                "seg_4", 3, 2, 1, "shell", "seg_4",
                PartKind.BODY, new Vec3(0.20, 0.30, 0.40), VolumeType.PHYSICAL,
                new Vec3(1.25, 0.0, 0.0), new Vec3(1.0, 1.0, 1.0), new Quaternionf()
        );
        WorldHitbox separated = new WorldHitbox(
                "tail", 6, 5, 2, "shell", "tail",
                PartKind.BODY, new Vec3(0.20, 0.30, 0.40), VolumeType.PHYSICAL,
                new Vec3(3.0, 0.0, 0.0), new Vec3(1.0, 1.0, 1.0), new Quaternionf()
        );
        Optional<Penetration> overlap = first.penetration(overlapping);
        if (overlap.isEmpty() || Math.abs(overlap.get().depth() - 0.75) > 1.0E-6
                || first.penetration(separated).isPresent()
                || !first.isRigidShell()
                || Math.abs(first.supportPoint(overlap.orElseThrow().normal()).x - 1.0) > 1.0E-6
                || Math.abs(overlapping.supportPoint(overlap.orElseThrow().normal().scale(-1.0)).x - 0.25) > 1.0E-6
                || Math.abs(first.directionalCompliance(new Vec3(1.0, 0.0, 0.0)) - 0.10) > 1.0E-6
                || Math.abs(first.directionalCompliance(new Vec3(0.0, 1.0, 0.0)) - 0.20) > 1.0E-6) {
            throw new IllegalStateException("Oriented self-collision, rigid shell, contact points or directional compliance validation failed");
        }
        WorldHitbox adjacentBody = new WorldHitbox(
                "seg_02", 1, 1, 3, "shell", "seg_02",
                PartKind.BODY, new Vec3(0.1, 0.2, 0.3), VolumeType.PHYSICAL,
                new Vec3(0.5, 0.0, 0.0), new Vec3(1.0, 1.0, 1.0), new Quaternionf()
        );
        WorldHitbox feelerMid = new WorldHitbox(
                "head", 0, 0, 4, "mid", "feel_1_mid",
                PartKind.FLEXIBLE, new Vec3(0.5, 0.5, 0.5), VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.5, 0.5, 0.5), new Quaternionf()
        );
        WorldHitbox feelerTip = new WorldHitbox(
                "head", 0, 0, 5, "tip", "feel_1_tip",
                PartKind.FLEXIBLE, new Vec3(0.7, 0.7, 0.7), VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.5, 0.5, 0.5), new Quaternionf()
        );
        WorldHitbox otherFeeler = new WorldHitbox(
                "head", 0, 0, 6, "tip", "feel_2_tip",
                PartKind.FLEXIBLE, new Vec3(0.7, 0.7, 0.7), VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.5, 0.5, 0.5), new Quaternionf()
        );
        WorldHitbox detailOnAnotherSection = new WorldHitbox(
                "tail", 6, 5, 7, "rail_l", "tail",
                PartKind.DETAIL, new Vec3(0.1, 0.1, 0.1), VolumeType.PHYSICAL,
                new Vec3(2.0, 0.0, 0.0), new Vec3(0.4, 0.4, 0.4), new Quaternionf()
        );
        WorldHitbox detailOnSameSection = new WorldHitbox(
                "head", 0, 0, 8, "rail_l", "head",
                PartKind.DETAIL, new Vec3(0.1, 0.1, 0.1), VolumeType.PHYSICAL,
                new Vec3(2.0, 0.0, 0.0), new Vec3(0.4, 0.4, 0.4), new Quaternionf()
        );
        if (shouldSkipSelfPair(first, adjacentBody)
                || shouldSkipSelfPair(feelerMid, otherFeeler)
                || !shouldSkipSelfPair(feelerMid, feelerTip)
                || shouldSkipSelfPair(feelerMid, first)
                || shouldSkipSelfPair(feelerMid, overlapping)
                || shouldSkipSelfPair(first, detailOnAnotherSection)
                || !shouldSkipSelfPair(first, detailOnSameSection)) {
            throw new IllegalStateException(
                    "Shell OBBs must repel hitboxes on other articulated sections without fighting their own attached geometry"
            );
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

    public static int shellPartCount() {
        return GROUPS.stream().mapToInt(group -> countCubesNamed(group.bone(), "shell")).sum();
    }

    public static List<WorldHitbox> transform(BobbitWormEntity entity, float partialTick) {
        return transform(entity, partialTick, VolumeType.INTERACTION);
    }

    public static List<WorldHitbox> transformPhysical(BobbitWormEntity entity, float partialTick) {
        return transform(entity, partialTick, VolumeType.PHYSICAL);
    }

    private static boolean isJawHitbox(WorldHitbox hitbox) {
        return "jaw_l".equals(hitbox.attachment()) || "jaw_r".equals(hitbox.attachment());
    }

    static boolean jawHitboxTouches(WorldHitbox hitbox, AABB targetBounds) {
        return isJawHitbox(hitbox)
                && hitbox.bounds().intersects(targetBounds)
                && hitbox.penetration(targetBounds).isPresent();
    }

    public static void validateJawContactMath() {
        WorldHitbox jaw = new WorldHitbox(
                "head", 0, 0, 0, "tip", "jaw_l",
                PartKind.DETAIL, Vec3.ZERO, VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.30, 0.20, 0.40), new Quaternionf()
        );
        AABB touching = new AABB(-0.12, -0.12, 0.25, 0.12, 0.12, 0.55);
        AABB separated = new AABB(1.0, -0.12, 0.25, 1.25, 0.12, 0.55);
        WorldHitbox shell = new WorldHitbox(
                "head", 0, 1, 1, "shell", "head",
                PartKind.BODY, Vec3.ZERO, VolumeType.PHYSICAL,
                Vec3.ZERO, new Vec3(0.30, 0.20, 0.40), new Quaternionf()
        );
        if (!jawHitboxTouches(jaw, touching)
                || jawHitboxTouches(jaw, separated)
                || jawHitboxTouches(shell, touching)) {
            throw new IllegalStateException("Burrow capture must use actual jaw OBB contact, not an estimated point");
        }
    }

    public static Vec3 jawCenter(BobbitWormEntity entity, float partialTick) {
        Vec3 center = Vec3.ZERO;
        int count = 0;
        for (WorldHitbox hitbox : transformPhysical(entity, partialTick)) {
            if (!isJawHitbox(hitbox)) {
                continue;
            }
            center = center.add(hitbox.center());
            count++;
        }
        return count == 0 ? entity.position() : center.scale(1.0 / count);
    }

    public static boolean jawsTouching(BobbitWormEntity entity, AABB targetBounds) {
        for (WorldHitbox hitbox : transformPhysical(entity, 1.0F)) {
            if (!"jaw_l".equals(hitbox.attachment()) && !"jaw_r".equals(hitbox.attachment())) {
                continue;
            }
            if (hitbox.bounds().intersects(targetBounds)
                    && hitbox.penetration(targetBounds).isPresent()) {
                return true;
            }
        }
        return false;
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

    public static String diagnosticSnapshot(BobbitWormEntity entity, float partialTick) {
        List<WorldHitbox> interaction = transform(entity, partialTick);
        List<WorldHitbox> physical = transformPhysical(entity, partialTick);
        StringBuilder result = new StringBuilder(physical.size() * 230);
        result.append("count=").append(interaction.size()).append('/').append(physical.size())
                .append(" parts=");
        int count = Math.min(interaction.size(), physical.size());
        for (int i = 0; i < count; i++) {
            if (i > 0) result.append(';');
            WorldHitbox iBox = interaction.get(i);
            WorldHitbox pBox = physical.get(i);
            result.append(pBox.partIndex()).append(':')
                    .append(pBox.segmentIndex()).append('/')
                    .append(pBox.contactNode()).append('/')
                    .append(pBox.segment()).append('/')
                    .append(pBox.attachment()).append('/')
                    .append(pBox.part()).append('/')
                    .append(pBox.kind()).append('/')
                    .append(pBox.damageClass())
                    .append("|I=");
            appendDiagnosticVector(result, iBox.center());
            result.append('~');
            appendDiagnosticVector(result, iBox.halfExtents());
            result.append("|P=");
            appendDiagnosticVector(result, pBox.center());
            result.append('~');
            appendDiagnosticVector(result, pBox.halfExtents());
            result.append("|X=");
            appendDiagnosticVector(result, pBox.axis(0));
            result.append('/');
            appendDiagnosticVector(result, pBox.axis(1));
            result.append('/');
            appendDiagnosticVector(result, pBox.axis(2));
            result.append("|C=");
            appendDiagnosticVector(result, pBox.compliance());
            result.append("|A=");
            appendDiagnosticBounds(result, pBox.bounds());
        }
        return result.toString();
    }

    private static void appendDiagnosticVector(StringBuilder result, Vec3 value) {
        result.append(String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f",
                value.x, value.y, value.z));
    }

    private static void appendDiagnosticBounds(StringBuilder result, AABB bounds) {
        result.append(String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%.3f,%.3f",
                bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ));
    }

    public static boolean intersects(BobbitWormEntity entity, AABB targetBounds, float partialTick) {
        for (WorldHitbox hitbox : transform(entity, partialTick)) {
            if (hitbox.bounds().intersects(targetBounds) && hitbox.penetration(targetBounds).isPresent()) {
                return true;
            }
        }
        return false;
    }

    public static Optional<ExternalRepulsion> calculateExternalRepulsion(
            List<WorldHitbox> hitboxes,
            AABB targetBounds
    ) {
        Vec3 accumulated = Vec3.ZERO;
        Vec3 strongestNormal = Vec3.ZERO;
        double totalWeight = 0.0;
        double deepestPenetration = 0.0;
        int contactCount = 0;

        for (WorldHitbox hitbox : hitboxes) {
            if (!hitbox.bounds().intersects(targetBounds)) {
                continue;
            }
            Optional<Penetration> penetration = hitbox.penetration(targetBounds);
            if (penetration.isEmpty()) {
                continue;
            }

            Penetration contact = penetration.get();
            double weight = Math.min(0.65, contact.depth());
            accumulated = accumulated.add(contact.normal().scale(weight));
            totalWeight += weight;
            contactCount++;
            if (contact.depth() > deepestPenetration) {
                deepestPenetration = contact.depth();
                strongestNormal = contact.normal();
            }
        }

        if (contactCount == 0) {
            return Optional.empty();
        }

        Vec3 direction = accumulated.lengthSqr() > 1.0E-8
                ? accumulated.normalize()
                : strongestNormal;
        double averageWeight = totalWeight / contactCount;
        double strength = Math.min(
                0.40,
                deepestPenetration * 0.70 + averageWeight * 0.30 + CONTACT_EPSILON
        );
        return Optional.of(new ExternalRepulsion(
                direction.scale(strength),
                contactCount,
                deepestPenetration
        ));
    }

    public static Optional<ExternalRepulsion> calculateShellRepulsion(
            List<WorldHitbox> hitboxes,
            AABB targetBounds
    ) {
        List<WorldHitbox> shellHitboxes = hitboxes.stream()
                .filter(WorldHitbox::isShellCollider)
                .toList();
        return calculateExternalRepulsion(shellHitboxes, targetBounds);
    }

    public static Optional<RayHit> raycastInteraction(
            BobbitWormEntity entity,
            Vec3 origin,
            Vec3 direction,
            double maxDistance,
            float partialTick
    ) {
        return raycastHitboxes(transform(entity, partialTick), origin, direction, maxDistance);
    }

    private static Optional<RayHit> raycastHitboxes(
            List<WorldHitbox> hitboxes,
            Vec3 origin,
            Vec3 direction,
            double maxDistance
    ) {
        if (direction.lengthSqr() < 1.0E-10 || maxDistance <= 0.0) {
            return Optional.empty();
        }
        Vec3 rayDirection = direction.normalize();
        RayHit closest = null;
        for (WorldHitbox hitbox : hitboxes) {
            OptionalDouble distance = hitbox.rayDistance(origin, rayDirection, maxDistance);
            if (distance.isEmpty()) {
                continue;
            }
            double value = distance.getAsDouble();
            if (closest == null || value < closest.distance()) {
                closest = new RayHit(
                        hitbox.segment(),
                        hitbox.part(),
                        hitbox.attachment(),
                        hitbox.damageClass(),
                        value,
                        origin.add(rayDirection.scale(value))
                );
            }
        }
        return Optional.ofNullable(closest);
    }

    public static void validateInteractionRayMath() {
        WorldHitbox farther = new WorldHitbox(
                "seg_02", 1, 0, 1, "shell", "seg_02",
                PartKind.BODY, Vec3.ZERO, VolumeType.INTERACTION,
                new Vec3(0.0, 0.0, -4.0), new Vec3(0.5, 0.5, 0.5), new Quaternionf()
        );
        WorldHitbox nearer = new WorldHitbox(
                "head", 0, 0, 0, "shell", "head",
                PartKind.BODY, Vec3.ZERO, VolumeType.INTERACTION,
                new Vec3(0.0, 0.0, -2.0), new Vec3(0.5, 0.5, 0.5), new Quaternionf()
        );
        WorldHitbox rotated = new WorldHitbox(
                "seg_03", 2, 1, 2, "shell", "seg_03",
                PartKind.BODY, Vec3.ZERO, VolumeType.INTERACTION,
                new Vec3(0.0, 0.0, -6.0), new Vec3(0.5, 0.5, 0.5),
                new Quaternionf().rotationY((float) Math.toRadians(35.0))
        );

        Optional<RayHit> nearest = raycastHitboxes(
                List.of(farther, nearer, rotated),
                Vec3.ZERO,
                new Vec3(0.0, 0.0, -1.0),
                8.0
        );
        Optional<RayHit> emptySpace = raycastHitboxes(
                List.of(farther, nearer, rotated),
                new Vec3(0.8, 0.0, 0.0),
                new Vec3(0.0, 0.0, -1.0),
                8.0
        );
        Optional<RayHit> tooFar = raycastHitboxes(
                List.of(nearer),
                Vec3.ZERO,
                new Vec3(0.0, 0.0, -1.0),
                1.0
        );

        if (nearest.isEmpty()
                || !"head".equals(nearest.get().segment())
                || nearest.get().damageClass() != DamageClass.SHELL
                || Math.abs(nearest.get().distance() - 1.5) > 1.0E-6
                || emptySpace.isPresent()
                || tooFar.isPresent()) {
            throw new IllegalStateException(
                    "Interaction ray must select the nearest exact OBB, ignore empty space and obey its range limit"
            );
        }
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
                    entity,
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

    private static Vec3 scaleBurrowCrossSection(Vec3 value) {
        return new Vec3(
                value.x * BURROW_BODY_COLLISION_SCALE,
                value.y,
                value.z * BURROW_BODY_COLLISION_SCALE
        );
    }

    public static void validateBurrowCollisionProfile() {
        double modelHalfWidthX = 35.0 / 32.0;
        double modelHalfWidthZWithRails = 61.0 / 32.0;
        double originalDiagonal = Math.sqrt(2.0) * (modelHalfWidthX + modelHalfWidthZWithRails);
        double burrowDiagonal = originalDiagonal * BURROW_BODY_COLLISION_SCALE;
        Vec3 scaled = scaleBurrowCrossSection(new Vec3(1.0, 2.0, 3.0));
        if (originalDiagonal <= 3.0
                || burrowDiagonal >= 3.0
                || Math.abs(scaled.x - BURROW_BODY_COLLISION_SCALE) > 1.0E-7
                || Math.abs(scaled.y - 2.0) > 1.0E-7
                || Math.abs(scaled.z - 3.0 * BURROW_BODY_COLLISION_SCALE) > 1.0E-7) {
            throw new IllegalStateException("Burrow collision proxy must fit a 3x3 shaft without shortening the body axis");
        }
    }

    private static WorldHitbox createHitbox(
            SegmentHitboxGroup group,
            int partIndex,
            WormGeometry.Cube cube,
            WormGeometry.Bone bone,
            BoneTransform transform,
            BobbitWormEntity entity,
            VolumeType volumeType
    ) {
        Vec3 rawSize = cube.to().subtract(cube.from());
        Vec3 size = new Vec3(Math.abs(rawSize.x), Math.abs(rawSize.y), Math.abs(rawSize.z));
        Quaternionf cubeRotation = rotation(cube.rotation());
        Vec3 cubeCenter = cube.from().add(cube.to()).scale(0.5);
        Vec3 pivotOffset = cube.origin().subtract(bone.origin()).scale(1.0 / 16.0);
        Vec3 localCubeCenter = cubeCenter.subtract(cube.origin()).scale(1.0 / 16.0);
        Vec3 localCenter = pivotOffset.add(rotate(localCubeCenter, cubeRotation));
        boolean useBurrowCollisionProfile = volumeType == VolumeType.PHYSICAL
                && entity.isInBurrow()
                && bone.name().equals(group.name());
        if (useBurrowCollisionProfile) {
            localCenter = scaleBurrowCrossSection(localCenter);
            size = scaleBurrowCrossSection(size);
        }
        Vec3 worldCenter = transform.position().add(rotate(localCenter, transform.rotation()));
        Quaternionf worldRotation = new Quaternionf(transform.rotation()).mul(cubeRotation);
        String attachment = bone.name();
        PartKind kind = isFlexibleAttachment(attachment)
                ? PartKind.FLEXIBLE
                : isBodyPart(cube) ? PartKind.BODY : PartKind.DETAIL;
        return new WorldHitbox(
                group.name(),
                group.groupIndex(),
                group.contactNode(),
                partIndex,
                cube.name(),
                attachment,
                kind,
                complianceFor(group.name(), attachment, cube.name(), kind),
                volumeType,
                worldCenter,
                size.scale(1.0 / 32.0),
                worldRotation,
                transform.position(),
                transform.rotation()
        );
    }

    private static boolean isFlexibleAttachment(String name) {
        return "tail_tip".equals(name)
                || "feel_1".equals(name) || "feel_2".equals(name) || "feel_3".equals(name)
                || name.endsWith("_mid") && name.startsWith("feel_")
                || name.endsWith("_tip") && name.startsWith("feel_");
    }

    private static Vec3 complianceFor(String segment, String attachment, String part, PartKind kind) {
        if (kind == PartKind.FLEXIBLE) {
            if ("tail_tip".equals(attachment)) {
                return new Vec3(0.96, 0.82, 0.96);
            }
            if (attachment.endsWith("_tip")) {
                return new Vec3(0.78, 0.62, 0.78);
            }
            if (attachment.endsWith("_mid")) {
                return new Vec3(0.56, 0.44, 0.56);
            }
            return new Vec3(0.38, 0.30, 0.38);
        }
        if (kind == PartKind.BODY) {
            return Vec3.ZERO;
        }
        return switch (segment) {
            case "head" -> new Vec3(0.035, 0.025, 0.035);
            case "seg_02" -> new Vec3(0.065, 0.050, 0.065);
            case "seg_03" -> new Vec3(0.100, 0.080, 0.100);
            case "seg_4" -> new Vec3(0.145, 0.115, 0.145);
            case "seg_05" -> new Vec3(0.190, 0.155, 0.190);
            case "seg_06" -> new Vec3(0.245, 0.195, 0.245);
            case "tail" -> new Vec3(0.310, 0.250, 0.310);
            default -> new Vec3(0.10, 0.10, 0.10);
        };
    }

    private static boolean isBodyPart(WormGeometry.Cube cube) {
        return switch (cube.name()) {
            case "shell", "neck", "base" -> true;
            default -> false;
        };
    }

    public static void resolveSelfContacts(BobbitWormEntity entity, WormMotion motion) {
        for (int pass = 0; pass < 2; pass++) {
            List<WorldHitbox> hitboxes = transformPhysical(entity, 1.0F);
            Map<ContactPair, SelfContact> deepestContacts = new HashMap<>();

            for (int i = 0; i < hitboxes.size(); i++) {
                WorldHitbox first = hitboxes.get(i);
                for (int j = i + 1; j < hitboxes.size(); j++) {
                    WorldHitbox second = hitboxes.get(j);
                    if (shouldSkipSelfPair(first, second)) {
                        continue;
                    }
                    if (!first.bounds().intersects(second.bounds())) {
                        continue;
                    }

                    Optional<Penetration> penetration = first.penetration(second);
                    if (penetration.isEmpty()) {
                        continue;
                    }

                    ContactPair pair = new ContactPair(
                            first.segmentIndex(),
                            second.segmentIndex(),
                            first.attachment(),
                            second.attachment()
                    );
                    SelfContact current = deepestContacts.get(pair);
                    if (current == null || penetration.get().depth() > current.penetration().depth()) {
                        deepestContacts.put(pair, new SelfContact(first, second, penetration.get()));
                    }
                }
            }

            for (SelfContact contact : deepestContacts.values()) {
                WorldHitbox first = contact.first();
                WorldHitbox second = contact.second();
                Penetration overlap = contact.penetration();

                if (pass > 0 && (first.isFlexible() || second.isFlexible())) {
                    continue;
                }
                WormBurrowDiagnostics.contact(
                        entity,
                        "SELF",
                        "pass=" + pass
                                + " first=" + first.segment() + "/" + first.attachment() + "/" + first.part()
                                + "/node=" + first.contactNode() + "/" + first.kind()
                                + " second=" + second.segment() + "/" + second.attachment() + "/" + second.part()
                                + "/node=" + second.contactNode() + "/" + second.kind()
                                + " depth=" + contactNumber(overlap.depth())
                                + " normal=" + WormBurrowDiagnostics.formatVector(overlap.normal())
                );

                if (first.isShellCollider() && !second.isShellCollider() && !second.isFlexible()) {
                    pushOtherSectionFromShell(entity, motion, second, overlap.normal(), overlap.depth());
                } else if (second.isShellCollider() && !first.isShellCollider() && !first.isFlexible()) {
                    pushOtherSectionFromShell(entity, motion, first, overlap.normal().scale(-1.0), overlap.depth());
                } else if (first.kind() == PartKind.BODY && second.kind() == PartKind.BODY) {
                    double firstCompliance = first.directionalCompliance(overlap.normal());
                    double secondCompliance = second.directionalCompliance(overlap.normal().scale(-1.0));
                    double firstMobility = first.isRigidShell() ? 0.0 : firstCompliance;
                    double secondMobility = second.isRigidShell() ? 0.0 : secondCompliance;
                    double totalMobility = firstMobility + secondMobility;
                    double firstShare = totalMobility <= 1.0E-8 ? 0.5 : firstMobility / totalMobility;
                    double secondShare = totalMobility <= 1.0E-8 ? 0.5 : secondMobility / totalMobility;
                    double correctionLimit = first.isRigidShell() && second.isRigidShell() ? 0.08 : 0.24;
                    double correction = Math.min(correctionLimit, overlap.depth() + CONTACT_EPSILON);
                    Vec3 firstCorrection = overlap.normal().scale(-correction * firstShare);
                    Vec3 secondCorrection = overlap.normal().scale(correction * secondShare);
                    motion.applyContact(entity, first.contactNode(), firstCorrection, firstCompliance);
                    motion.applyContact(entity, second.contactNode(), secondCorrection, secondCompliance);
                } else if (first.isFlexible() && second.kind() == PartKind.BODY) {
                    motion.applyFlexibleContact(
                            entity,
                            first.attachment(),
                            overlap.normal().scale(-1.0),
                            overlap.depth(),
                            first.supportPoint(overlap.normal()),
                            first.attachmentPivot(),
                            first.attachmentRotation()
                    );
                } else if (second.isFlexible() && first.kind() == PartKind.BODY) {
                    motion.applyFlexibleContact(
                            entity,
                            second.attachment(),
                            overlap.normal(),
                            overlap.depth(),
                            second.supportPoint(overlap.normal().scale(-1.0)),
                            second.attachmentPivot(),
                            second.attachmentRotation()
                    );
                } else if (first.isFlexible() && second.isFlexible()) {
                    motion.applyFlexibleContact(
                            entity,
                            first.attachment(),
                            overlap.normal().scale(-1.0),
                            overlap.depth(),
                            first.supportPoint(overlap.normal()),
                            first.attachmentPivot(),
                            first.attachmentRotation()
                    );
                    motion.applyFlexibleContact(
                            entity,
                            second.attachment(),
                            overlap.normal(),
                            overlap.depth(),
                            second.supportPoint(overlap.normal().scale(-1.0)),
                            second.attachmentPivot(),
                            second.attachmentRotation()
                    );
                }
            }
        }
    }

    private static void pushOtherSectionFromShell(
            BobbitWormEntity entity,
            WormMotion motion,
            WorldHitbox other,
            Vec3 outward,
            double penetrationDepth
    ) {
        double correction = Math.min(0.24, penetrationDepth + CONTACT_EPSILON);
        motion.applyContact(
                entity,
                other.contactNode(),
                outward.normalize().scale(correction),
                other.directionalCompliance(outward)
        );
    }

    private static boolean shouldSkipSelfPair(WorldHitbox first, WorldHitbox second) {
        if (first.isShellCollider() || second.isShellCollider()) {
            if (first.isFlexible() || second.isFlexible()) {
                return false;
            }
            return first.segmentIndex() == second.segmentIndex();
        }

        if (first.kind() == PartKind.BODY && second.kind() == PartKind.BODY) {
            if (first.isRigidShell() && second.isRigidShell()) {
                return first.segmentIndex() == second.segmentIndex();
            }
            return Math.abs(first.segmentIndex() - second.segmentIndex()) <= 1;
        }

        if (first.isFlexible() && second.isFlexible()) {
            int firstChain = feelerChainIndex(first.attachment());
            int secondChain = feelerChainIndex(second.attachment());
            if (firstChain >= 0 && firstChain == secondChain) {
                return Math.abs(feelerLinkIndex(first.attachment())
                        - feelerLinkIndex(second.attachment())) <= 1;
            }
            return false;
        }

        if (first.isFlexible() && second.kind() == PartKind.BODY) {
            return !second.isRigidShell()
                    && Math.abs(first.segmentIndex() - second.segmentIndex()) <= 1;
        }
        if (second.isFlexible() && first.kind() == PartKind.BODY) {
            return !first.isRigidShell()
                    && Math.abs(first.segmentIndex() - second.segmentIndex()) <= 1;
        }
        return true;
    }

    private static int feelerChainIndex(String attachment) {
        if (attachment.startsWith("feel_1")) {
            return 1;
        }
        if (attachment.startsWith("feel_2")) {
            return 2;
        }
        if (attachment.startsWith("feel_3")) {
            return 3;
        }
        return -1;
    }

    private static int feelerLinkIndex(String attachment) {
        if (attachment.endsWith("_tip")) {
            return 2;
        }
        if (attachment.endsWith("_mid")) {
            return 1;
        }
        return 0;
    }

    private record ContactPair(
            int firstGroup,
            int secondGroup,
            String firstAttachment,
            String secondAttachment
    ) {
    }

    private record SelfContact(
            WorldHitbox first,
            WorldHitbox second,
            Penetration penetration
    ) {
    }

    public static boolean isBurrowAnchorClear(BobbitWormEntity entity) {
        for (WorldHitbox hitbox : transformPhysical(entity, 1.0F)) {
            if (hitbox.contactNode() < 4 || hitbox.isFlexible()) {
                continue;
            }
            AABB bounds = hitbox.bounds();
            int minX = net.minecraft.util.Mth.floor(bounds.minX);
            int minY = net.minecraft.util.Mth.floor(bounds.minY);
            int minZ = net.minecraft.util.Mth.floor(bounds.minZ);
            int maxX = net.minecraft.util.Mth.floor(bounds.maxX);
            int maxY = net.minecraft.util.Mth.floor(bounds.maxY);
            int maxZ = net.minecraft.util.Mth.floor(bounds.maxZ);

            for (BlockPos mutable : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                BlockPos position = mutable.immutable();
                VoxelShape shape = entity.level().getBlockState(position).getCollisionShape(
                        entity.level(),
                        position,
                        CollisionContext.of(entity)
                );
                if (shape.isEmpty()) {
                    continue;
                }
                for (AABB local : shape.toAabbs()) {
                    AABB world = local.move(position.getX(), position.getY(), position.getZ());
                    if (bounds.intersects(world) && hitbox.penetration(world).isPresent()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static double maxBurrowPenetrationDepth(BobbitWormEntity entity) {
        return maxBurrowPenetrationDepth(entity, Integer.MAX_VALUE);
    }

    private static double maxBurrowPenetrationDepth(BobbitWormEntity entity, int maximumContactNode) {
        double maximumDepth = 0.0;
        for (WorldHitbox hitbox : transformPhysical(entity, 1.0F)) {
            if (hitbox.isFlexible() || hitbox.contactNode() > maximumContactNode) {
                continue;
            }
            AABB bounds = hitbox.bounds();
            int minX = net.minecraft.util.Mth.floor(bounds.minX);
            int minY = net.minecraft.util.Mth.floor(bounds.minY);
            int minZ = net.minecraft.util.Mth.floor(bounds.minZ);
            int maxX = net.minecraft.util.Mth.floor(bounds.maxX);
            int maxY = net.minecraft.util.Mth.floor(bounds.maxY);
            int maxZ = net.minecraft.util.Mth.floor(bounds.maxZ);
            for (BlockPos mutable : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                BlockPos position = mutable.immutable();
                VoxelShape shape = entity.level().getBlockState(position).getCollisionShape(
                        entity.level(),
                        position,
                        CollisionContext.of(entity)
                );
                if (shape.isEmpty()) {
                    continue;
                }
                for (AABB local : shape.toAabbs()) {
                    AABB world = local.move(position.getX(), position.getY(), position.getZ());
                    if (!bounds.intersects(world)) {
                        continue;
                    }
                    Optional<Penetration> penetration = hitbox.penetration(world);
                    if (penetration.isPresent()) {
                        maximumDepth = Math.max(maximumDepth, penetration.get().depth());
                    }
                }
            }
        }
        return maximumDepth;
    }

    public static double burrowAnchorPenetrationDepth(BobbitWormEntity entity) {
        return maxBurrowPenetrationDepth(entity);
    }

    public static double burrowEntryPenetrationDepth(BobbitWormEntity entity) {
        return maxBurrowPenetrationDepth(entity);
    }

    public static double burrowLeadingBodyPenetrationDepth(BobbitWormEntity entity) {
        return maxBurrowPenetrationDepth(entity, 3);
    }

    public static boolean isBurrowFeelerAttachment(String attachment) {
        return attachment != null && attachment.startsWith("feel_");
    }

    public static void validateBurrowFeelerRouting() {
        if (!isBurrowFeelerAttachment("feel_1")
                || !isBurrowFeelerAttachment("feel_2_mid")
                || !isBurrowFeelerAttachment("feel_3_tip")
                || isBurrowFeelerAttachment("tail_tip")
                || isBurrowFeelerAttachment("head")) {
            throw new IllegalStateException("Burrow contact routing must keep only the three feeler chains interactive");
        }
    }

    public static int resolveBurrowFeelerBlockContacts(BobbitWormEntity entity, WormMotion motion) {
        if (!entity.isInBurrow() || entity.isBurrowDigging()) {
            return 0;
        }

        Map<String, BlockContact> deepestByFeeler = new HashMap<>();
        for (WorldHitbox hitbox : transformPhysical(entity, 1.0F)) {
            if (!hitbox.isFlexible() || !isBurrowFeelerAttachment(hitbox.attachment())) {
                continue;
            }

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
                        entity.level(), blockPos, CollisionContext.of(entity)
                );
                if (shape.isEmpty()) continue;

                for (AABB localShape : shape.toAabbs()) {
                    AABB worldShape = localShape.move(
                            blockPos.getX(), blockPos.getY(), blockPos.getZ()
                    );
                    if (!bounds.intersects(worldShape)) continue;
                    Optional<Penetration> penetration = hitbox.penetration(worldShape);
                    if (penetration.isEmpty()) continue;
                    BlockContact current = deepestByFeeler.get(hitbox.attachment());
                    if (current == null || penetration.get().depth() > current.penetration().depth()) {
                        deepestByFeeler.put(
                                hitbox.attachment(),
                                new BlockContact(hitbox, penetration.get(), blockPos, state.toString())
                        );
                    }
                }
            }
        }

        for (BlockContact contact : deepestByFeeler.values()) {
            Penetration penetration = contact.penetration();
            WormBurrowDiagnostics.contact(
                    entity,
                    "BURROW_FEELER_BLOCK",
                    "attachment=" + contact.hitbox().attachment()
                            + " segment=" + contact.hitbox().segment()
                            + " part=" + contact.hitbox().part()
                            + " block=" + contact.blockPosition()
                            + " state=" + contact.blockState()
                            + " depth=" + contactNumber(penetration.depth())
                            + " normal=" + WormBurrowDiagnostics.formatVector(penetration.normal())
            );
            motion.applyFlexibleContact(
                    entity,
                    contact.hitbox().attachment(),
                    penetration.normal().scale(-1.0),
                    penetration.depth(),
                    contact.hitbox().supportPoint(penetration.normal()),
                    contact.hitbox().attachmentPivot(),
                    contact.hitbox().attachmentRotation()
            );
        }
        if (!deepestByFeeler.isEmpty()) {
            WormBurrowDiagnostics.event(
                    entity,
                    "WormHitboxRig.resolveBurrowFeelerBlockContacts",
                    "contactCount=" + deepestByFeeler.size()
                            + " feelers=" + deepestByFeeler.keySet()
            );
        }
        return deepestByFeeler.size();
    }

    public static void resolveBlockContacts(BobbitWormEntity entity, WormMotion motion) {
        if (entity.isInBurrow() || !shouldResolveBlockContacts(entity.isCrawling())) {
            return;
        }

        int passes = entity.isInBurrow() ? 8 : 1;
        for (int pass = 0; pass < passes; pass++) {
            Map<Integer, BlockContact> deepestByNode = new HashMap<>();
            Map<String, BlockContact> flexibleContacts = new HashMap<>();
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

                        if (hitbox.isFlexible()) {
                            BlockContact current = flexibleContacts.get(hitbox.attachment());
                            if (current == null || penetration.get().depth() > current.penetration().depth()) {
                                flexibleContacts.put(
                                        hitbox.attachment(),
                                        new BlockContact(hitbox, penetration.get(), blockPos, state.toString())
                                );
                            }
                        } else {
                            int contactNode = hitbox.contactNode();
                            if (entity.isInBurrow() && motion.isBurrowAnchorActive() && contactNode == 4) {
                                contactNode = 3;
                            }
                            BlockContact current = deepestByNode.get(contactNode);
                            if (current == null || penetration.get().depth() > current.penetration().depth()) {
                                deepestByNode.put(
                                        contactNode,
                                        new BlockContact(hitbox, penetration.get(), blockPos, state.toString())
                                );
                            }
                        }
                    }
                }
            }

            if (deepestByNode.isEmpty() && flexibleContacts.isEmpty()) {
                break;
            }

            for (Map.Entry<Integer, BlockContact> entry : deepestByNode.entrySet()) {
                BlockContact blockContact = entry.getValue();
                Penetration contact = blockContact.penetration();
                Vec3 correctionDirection = contact.normal().scale(-1.0);
                double correction = Math.min(MAX_BLOCK_CORRECTION, contact.depth() + CONTACT_EPSILON);
                WormBurrowDiagnostics.contact(
                        entity,
                        "BLOCK_NODE",
                        "node=" + entry.getKey()
                                + " segment=" + blockContact.hitbox().segment()
                                + " attachment=" + blockContact.hitbox().attachment()
                                + " part=" + blockContact.hitbox().part()
                                + " block=" + blockContact.blockPosition()
                                + " state=" + blockContact.blockState()
                                + " depth=" + contactNumber(contact.depth())
                                + " normal=" + WormBurrowDiagnostics.formatVector(contact.normal())
                                + " correction=" + WormBurrowDiagnostics.formatVector(correctionDirection.scale(correction))
                                + " compliance=" + WormBurrowDiagnostics.formatVector(blockContact.hitbox().compliance())
                );
                motion.applyContact(
                        entity,
                        entry.getKey(),
                        correctionDirection.scale(correction),
                        blockContact.hitbox().directionalCompliance(correctionDirection)
                );
            }

            for (BlockContact contact : flexibleContacts.values()) {
                Penetration penetration = contact.penetration();
                WormBurrowDiagnostics.contact(
                        entity,
                        "BLOCK_FLEXIBLE",
                        "attachment=" + contact.hitbox().attachment()
                                + " segment=" + contact.hitbox().segment()
                                + " part=" + contact.hitbox().part()
                                + " block=" + contact.blockPosition()
                                + " state=" + contact.blockState()
                                + " depth=" + contactNumber(penetration.depth())
                                + " normal=" + WormBurrowDiagnostics.formatVector(penetration.normal())
                );
                motion.applyFlexibleContact(
                        entity,
                        contact.hitbox().attachment(),
                        penetration.normal().scale(-1.0),
                        penetration.depth(),
                        contact.hitbox().supportPoint(penetration.normal()),
                        contact.hitbox().attachmentPivot(),
                        contact.hitbox().attachmentRotation()
                );
            }
        }
    }

    static boolean shouldResolveBlockContacts(boolean crawling) {
        return !crawling;
    }

    private record BlockContact(
            WorldHitbox hitbox,
            Penetration penetration,
            BlockPos blockPosition,
            String blockState
    ) {
    }

    private static String contactNumber(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }

    private static int countCubes(WormGeometry.Bone bone) {
        int count = bone.cubes().size();
        for (WormGeometry.Bone child : bone.children()) {
            count += countCubes(child);
        }
        return count;
    }

    private static int countCubesNamed(WormGeometry.Bone bone, String name) {
        int count = (int) bone.cubes().stream().filter(cube -> name.equals(cube.name())).count();
        for (WormGeometry.Bone child : bone.children()) {
            count += countCubesNamed(child, name);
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

    public record RayHit(
            String segment,
            String part,
            String attachment,
            DamageClass damageClass,
            double distance,
            Vec3 position
    ) {
    }

    public record ExternalRepulsion(Vec3 vector, int contactCount, double deepestPenetration) {
    }

    public enum DamageClass {
        IMMUNE(0.0F),
        SHELL(3.0F),
        DETAIL(1.0F);

        private final float damage;

        DamageClass(float damage) {
            this.damage = damage;
        }

        public float damage() {
            return damage;
        }
    }

    public enum VolumeType {
        INTERACTION,
        PHYSICAL
    }

    public enum PartKind {
        BODY,
        DETAIL,
        FLEXIBLE
    }

    public record Penetration(Vec3 normal, double depth) {
    }

    public static final class WorldHitbox {
        private final String segment;
        private final int segmentIndex;
        private final int contactNode;
        private final int partIndex;
        private final String part;
        private final String attachment;
        private final DamageClass damageClass;
        private final PartKind kind;
        private final Vec3 compliance;
        private final VolumeType volumeType;
        private final Vec3 center;
        private final Vec3 halfExtents;
        private final Vec3 attachmentPivot;
        private final Quaternionf attachmentRotation;
        private final Vec3[] axes;
        private final AABB bounds;

        private WorldHitbox(
                String segment,
                int segmentIndex,
                int contactNode,
                int partIndex,
                String part,
                String attachment,
                PartKind kind,
                Vec3 compliance,
                VolumeType volumeType,
                Vec3 center,
                Vec3 halfExtents,
                Quaternionf rotation
        ) {
            this(
                    segment, segmentIndex, contactNode, partIndex, part, attachment, kind,
                    compliance, volumeType, center, halfExtents, rotation, center, rotation
            );
        }

        private WorldHitbox(
                String segment,
                int segmentIndex,
                int contactNode,
                int partIndex,
                String part,
                String attachment,
                PartKind kind,
                Vec3 compliance,
                VolumeType volumeType,
                Vec3 center,
                Vec3 halfExtents,
                Quaternionf rotation,
                Vec3 attachmentPivot,
                Quaternionf attachmentRotation
        ) {
            this.segment = segment;
            this.segmentIndex = segmentIndex;
            this.contactNode = contactNode;
            this.partIndex = partIndex;
            this.part = part;
            this.attachment = attachment;
            this.damageClass = classifyDamage(segment, attachment, part);
            this.kind = kind;
            this.compliance = compliance;
            this.volumeType = volumeType;
            this.center = center;
            this.halfExtents = halfExtents;
            this.attachmentPivot = attachmentPivot;
            this.attachmentRotation = new Quaternionf(attachmentRotation);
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

        public DamageClass damageClass() {
            return damageClass;
        }

        public String attachment() {
            return attachment;
        }

        public boolean isFlexible() {
            return kind == PartKind.FLEXIBLE;
        }

        public boolean isShellCollider() {
            return "shell".equals(part);
        }

        public boolean isRigidShell() {
            return kind == PartKind.BODY;
        }

        public Vec3 attachmentPivot() {
            return attachmentPivot;
        }

        public Quaternionf attachmentRotation() {
            return new Quaternionf(attachmentRotation);
        }

        public Vec3 supportPoint(Vec3 direction) {
            return center
                    .add(axes[0].scale((direction.dot(axes[0]) >= 0.0 ? 1.0 : -1.0) * halfExtents.x))
                    .add(axes[1].scale((direction.dot(axes[1]) >= 0.0 ? 1.0 : -1.0) * halfExtents.y))
                    .add(axes[2].scale((direction.dot(axes[2]) >= 0.0 ? 1.0 : -1.0) * halfExtents.z));
        }

        public double directionalCompliance(Vec3 direction) {
            if (direction.lengthSqr() < 1.0E-10) {
                return (compliance.x + compliance.y + compliance.z) / 3.0;
            }
            Vec3 unit = direction.normalize();
            double x = Math.abs(unit.dot(axes[0]));
            double y = Math.abs(unit.dot(axes[1]));
            double z = Math.abs(unit.dot(axes[2]));
            double total = Math.max(1.0E-8, x + y + z);
            return (compliance.x * x + compliance.y * y + compliance.z * z) / total;
        }

        public Vec3 compliance() {
            return compliance;
        }

        public Vec3 halfExtents() {
            return halfExtents;
        }

        public Vec3 axis(int index) {
            return axes[Math.max(0, Math.min(2, index))];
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

        public Optional<Penetration> penetration(WorldHitbox other) {
            Vec3 delta = other.center.subtract(center);
            Penetration best = null;
            for (Vec3 axis : axes) {
                best = testAxis(axis, delta, other, best);
                if (best == PenetrationSentinel.NO_CONTACT) {
                    return Optional.empty();
                }
            }
            for (Vec3 axis : other.axes) {
                best = testAxis(axis, delta, other, best);
                if (best == PenetrationSentinel.NO_CONTACT) {
                    return Optional.empty();
                }
            }
            for (Vec3 firstAxis : axes) {
                for (Vec3 secondAxis : other.axes) {
                    Vec3 cross = firstAxis.cross(secondAxis);
                    if (cross.lengthSqr() < 1.0E-10) {
                        continue;
                    }
                    best = testAxis(cross.normalize(), delta, other, best);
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
                WorldHitbox other,
                Penetration currentBest
        ) {
            if (rawAxis.lengthSqr() < 1.0E-10) {
                return currentBest;
            }
            Vec3 axis = rawAxis.normalize();
            double firstRadius = halfExtents.x * Math.abs(axis.dot(axes[0]))
                    + halfExtents.y * Math.abs(axis.dot(axes[1]))
                    + halfExtents.z * Math.abs(axis.dot(axes[2]));
            double secondRadius = other.halfExtents.x * Math.abs(axis.dot(other.axes[0]))
                    + other.halfExtents.y * Math.abs(axis.dot(other.axes[1]))
                    + other.halfExtents.z * Math.abs(axis.dot(other.axes[2]));
            double signedDistance = delta.dot(axis);
            double overlap = firstRadius + secondRadius - Math.abs(signedDistance);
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
