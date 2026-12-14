package com.xine.wompwomp;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ModelValidationMain {
    private ModelValidationMain() {
    }

    public static void main(String[] args) throws IOException {
        WormGeometry.validate();
        WormBurrowController.validateBurrowProfile();
        WormBurrowController.validateSuspiciousPatchScatter();
        validateBurrowPlanning();
        validateCaptureTether();
        validateBurrowPenetrationGuard();
        validateTailFirstBurrowEntry();
        if (!WormShellPhysics.validateConstraintProjectionVelocity()) {
            throw new IllegalStateException("Constraint projection must preserve segment velocity instead of injecting solver jitter");
        }
        if (!WormShellPhysics.validateBurrowAnchorMath()) {
            throw new IllegalStateException("Pinned burrow anchor must preserve both anchor nodes and all link lengths");
        }
        if (!WormShellPhysics.validateBurrowBendMath()) {
            throw new IllegalStateException("Burrow body bends must remain inside the smooth articulation limit");
        }
        if (!WormMotion.validateBurrowHeadingSmoothing()) {
            throw new IllegalStateException("Burrow heading must stay smooth even through a full reversal");
        }
        if (!WormMotion.validateBurrowExitAnchorPath()) {
            throw new IllegalStateException("Burrow exit anchors must pull the final body links out without opening a gap");
        }
        if (!WormMotion.validateBurrowAttackAnchorPath()) {
            throw new IllegalStateException("Attack anchors must release body slack without separating the rear links");
        }
        WormHitboxRig.validateBurrowFeelerRouting();
        if (!WormShellPhysics.validateBurrowRestingPose()) {
            throw new IllegalStateException("Resting burrow poses must preserve every body link while the head lowers into the shaft");
        }
        if (!WormShellPhysics.validateBurrowEntryConstraintPath()) {
            throw new IllegalStateException("The actual tail-first entry interpolation must preserve the pinned articulated chain");
        }
        WormHitboxRig.validateJawContactMath();
        WormHitboxRig.validateBurrowCollisionProfile();
        validateMandiblePose();
        validateCrawlFrameGeometry();
        validateGlowFaceRouting();
        WormHitboxRig.validate();
        WormHitboxRig.validateSelfCollisionMath();
        WormHitboxRig.validateExternalRepulsionMath();
        WormHitboxRig.validateInteractionRayMath();
        validateContactResponse();
        validateSpringResponse();
        validateFlexibleContactTorque();
        validateSmoothMovement();
        validatePathFollowing();
        validateChunkAwareCourse();
        validateStraightCrawlPlans();
        validateCrawlCoursePlanning();
        validateShellPhysics();
        validateCrawlShellPhysics();
        validateSwimmingPlaneSolver();
        validateCrawlVerticalHold();
        validateCrawlingBlockContactRouting();
        validateCrawlTerrainFollowing();
        validateObstacleBashStages();
        validateIndividualMovementProfiles();
        validateBellyUpOrientation();
        validateSwimBodyAxis();
        validateTurnBank();
        validateSeafloorPlanningMath();
        validateHeadTurnSafety();
        if (WormMotion.springJointCount() != 7) {
            throw new IllegalStateException("Expected six independently simulated feeler joints and a spring tail tip");
        }
        validateCollisionSnapshot();
        if (WormHitboxRig.groupCount() != 7
                || WormHitboxRig.interactionPartCount() != 45
                || WormHitboxRig.physicalPartCount() != 45) {
            throw new IllegalStateException("Expected seven model groups and 45 shared per-cube OBBs");
        }

        String[] segments = {
                "head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"
        };
        for (String segment : segments) {
            int node = WormMotion.nodeIndexForBone(segment);
            int contactNode = WormMotion.contactNodeIndexForBone(segment);
            if (node < 0 || contactNode < 0) {
                throw new IllegalStateException("Missing node mapping for " + segment);
            }
            if (!segment.equals("head") && WormMotion.linkIndexForBone(segment) < 0) {
                throw new IllegalStateException("Missing link mapping for " + segment);
            }
        }

        if (WormGeometry.model().textureWidth() != 512
                || WormGeometry.model().textureHeight() != 512) {
            throw new IllegalStateException("Unexpected base texture size");
        }

        String[] texturePaths = {
                "/assets/womp_womp/textures/entity/bobbit_worm.png",
                "/assets/womp_womp/textures/entity/bobbit_worm_glow.png"
        };
        StringBuilder textureErrors = new StringBuilder();
        for (String texturePath : texturePaths) {
            try {
                validateTexture(texturePath);
            } catch (IOException | RuntimeException failure) {
                if (textureErrors.length() > 0) {
                    textureErrors.append("; ");
                }
                textureErrors.append(texturePath).append(": ").append(failure.getMessage());
            }
        }
        if (textureErrors.length() > 0) {
            throw new IllegalStateException("Texture validation failed: " + textureErrors);
        }
        validateEmbeddedBaseTexture();

        System.out.println(
                "Worm Womp Womp model validation passed: 23 bones, 45 cubes, seven shared segment-pose groups, 45 oriented hitboxes, stable contact response, independent shell physics, articulated spring joints, OBB self-collision and immutable snapshots, "
                        + segments.length + " articulated sections, and two readable 512x512 PNG textures."
        );
    }

    private static void validateCaptureTether() {
        Vec3 current = Vec3.ZERO;
        Vec3 target = new Vec3(50.0, 0.0, 0.0);
        Vec3 velocity = WormCaptureController.playerTetherVelocity(current, target);
        if (!Double.isFinite(velocity.length()) || velocity.length() > 0.280001
                || velocity.length() >= target.distanceTo(current)) {
            throw new IllegalStateException("Captured player tether must be speed-limited for arbitrary position error");
        }
        Vec3 nearby = WormCaptureController.playerTetherVelocity(current, new Vec3(0.01, 0.0, 0.0));
        if (nearby.length() >= 0.01 || nearby.x <= 0.0) {
            throw new IllegalStateException("The jaw tether must converge without overshooting");
        }
    }

    private static void validateBurrowPenetrationGuard() {
        if (!WormBurrowController.isSafePenetrationStep(0.0, 0.001)
                || WormBurrowController.isSafePenetrationStep(0.0, 0.003)
                || !WormBurrowController.isSafePenetrationStep(0.08, 0.07)
                || !WormBurrowController.isSafePenetrationStep(0.08, 0.08)
                || WormBurrowController.isSafePenetrationStep(0.08, 0.081)) {
            throw new IllegalStateException("Burrow moves must not create or deepen block penetration");
        }
    }

    private static void validateTailFirstBurrowEntry() {
        Vec3 mouth = new Vec3(12.5, 64.0, -8.5);
        Vec3 targetHead = WormMotion.tailFirstEntryHead(mouth);
        Vec3 previousAnchor = WormMotion.tailFirstEntryAnchor(mouth, 0);
        Vec3 previousTail = WormMotion.tailFirstEntryAnchor(mouth, 1);
        double previousHeadProgress = 0.0;
        for (int stage = 0; stage < WormMotion.NODE_COUNT - 1; stage++) {
            Vec3 anchor = WormMotion.tailFirstEntryAnchor(mouth, stage);
            Vec3 tail = WormMotion.tailFirstEntryAnchor(mouth, stage + 1);
            if (Math.abs(anchor.distanceTo(tail) - WormMotion.REST_LENGTH) > 1.0E-8
                    || anchor.distanceTo(previousAnchor) > WormMotion.REST_LENGTH + 1.0E-8
                    || tail.distanceTo(previousTail) > WormMotion.REST_LENGTH + 1.0E-8) {
                throw new IllegalStateException(
                        "Tail-first entry must advance one connected segment at a time down the shaft"
                );
            }
            double headProgress = (stage + 1.0) / (WormMotion.NODE_COUNT - 1);
            if (headProgress <= previousHeadProgress
                    || Math.abs(headProgress - previousHeadProgress - 1.0 / (WormMotion.NODE_COUNT - 1)) > 1.0E-8) {
                throw new IllegalStateException("The head must back toward the opening one segment length per entry stage");
            }
            previousHeadProgress = headProgress;
            previousAnchor = anchor;
            previousTail = tail;
        }

        Vec3[] restingChain = WormMotion.straightBurrowChain(targetHead, previousTail);
        if (targetHead.distanceTo(mouth) > 1.0E-8
                || restingChain[4].distanceTo(previousAnchor) > 1.0E-8
                || restingChain[5].distanceTo(previousTail) > 1.0E-8) {
            throw new IllegalStateException("The head must remain at the opening while the tail is buried at the bottom of the chain");
        }
        for (int i = 0; i < restingChain.length - 1; i++) {
            if (Math.abs(restingChain[i].distanceTo(restingChain[i + 1]) - WormMotion.REST_LENGTH) > 1.0E-8) {
                throw new IllegalStateException("The resting burrow pose must keep all six model sections connected");
            }
        }
        if (WormMotion.REST_LENGTH * 5.0 >= WormBurrowController.SHAFT_DEPTH
                || previousTail.y >= mouth.y) {
            throw new IllegalStateException("The complete six-node body must fit inside the planned 3x3 shaft");
        }
    }

    private static void validateBurrowPlanning() {
        if (WormBurrowController.SHAFT_WIDTH != 3
                || WormBurrowController.SHAFT_DEPTH < 21
                || WormBurrowController.SHAFT_RADIUS != 1
                || WormBurrowController.BLOCKS_PER_LAYER != 9
                || WormBurrowController.requiredWaterHeight(2) != 7
                || WormBurrowController.requiredWaterHeight(3) != 10) {
            throw new IllegalStateException("The burrow must use a 3x3 shaft and one-block incremental excavation");
        }
    }

    private static void validateMandiblePose() {
        double leftTucked = WormMotion.mandibleTuckAngle("jaw_l", 1.0, 0.0);
        double rightTucked = WormMotion.mandibleTuckAngle("jaw_r", 1.0, 0.0);
        double leftBiting = WormMotion.mandibleTuckAngle("jaw_l", 0.0, 1.0);
        double rightBiting = WormMotion.mandibleTuckAngle("jaw_r", 0.0, 1.0);
        double maxillaLeft = WormMotion.maxillaTuckAngle("max_l", 1.0);
        double maxillaRight = WormMotion.maxillaTuckAngle("max_r", 1.0);

        if (leftTucked <= 0.0 || rightTucked >= 0.0
                || Math.abs(leftTucked + rightTucked) > 1.0E-8
                || leftBiting <= 0.0 || rightBiting >= 0.0
                || Math.abs(leftBiting + rightBiting) > 1.0E-8
                || maxillaLeft <= 0.0 || maxillaRight >= 0.0
                || Math.abs(maxillaLeft + maxillaRight) > 1.0E-8
                || WormMotion.mandibleTuckAngle("jaw_l", 0.0, 0.0) != 0.0
                || WormMotion.maxillaTuckAngle("max_l", 0.0) != 0.0) {
            throw new IllegalStateException("Mandibles and maxillae must retract, open symmetrically and close symmetrically");
        }
    }

    private static void validateContactResponse() {
        Vec3 normal = new Vec3(0.0, 1.0, 0.0);
        Vec3 inward = WormMotion.resolveContactVelocity(new Vec3(0.0, -1.0, 0.0), normal);
        Vec3 tangent = WormMotion.resolveContactVelocity(new Vec3(2.0, 0.0, 0.0), normal);
        Vec3 outward = WormMotion.resolveContactVelocity(new Vec3(0.0, 1.0, 0.0), normal);

        Vec3 compliantInward = WormMotion.resolveContactVelocity(
                new Vec3(0.0, -1.0, 0.0), normal, 1.0
        );
        Vec3 compliantTangent = WormMotion.resolveContactVelocity(
                new Vec3(2.0, 0.0, 0.0), normal, 1.0
        );

        if (Math.abs(inward.y - 0.025) > 1.0E-8
                || Math.abs(tangent.x - 1.68) > 1.0E-8
                || Math.abs(outward.y - 1.0) > 1.0E-8
                || Math.abs(compliantInward.y - 0.00625) > 1.0E-8
                || Math.abs(compliantTangent.x - 1.0) > 1.0E-8) {
            throw new IllegalStateException("Segment contact compliance, friction or restitution changed unexpectedly");
        }
    }

    private static void validateSpringResponse() {
        Vec3 angle = new Vec3(0.48, -0.22, 0.16);
        Vec3 velocity = Vec3.ZERO;
        for (int i = 0; i < 120; i++) {
            WormMotion.SpringState state = WormMotion.stepSpring(
                    angle, velocity, Vec3.ZERO, 0.075, 0.42, 1.05
            );
            angle = state.angle();
            velocity = state.velocity();
        }
        if (angle.length() > 0.002 || velocity.length() > 0.002) {
            throw new IllegalStateException("Damped feeler spring did not return smoothly to its rest pose");
        }

        WormMotion.SpringState flexibleResponse = WormMotion.stepSpring(
                Vec3.ZERO,
                new Vec3(0.25, 0.0, 0.0),
                Vec3.ZERO,
                0.075,
                0.42,
                1.05
        );
        if (flexibleResponse.angle().x < 0.16) {
            throw new IllegalStateException("Feeler spring is still too stiff to yield to contact");
        }

        WormMotion.SpringState bounded = WormMotion.stepSpring(
                Vec3.ZERO,
                new Vec3(2.0, -2.0, 2.0),
                Vec3.ZERO,
                0.075,
                0.42,
                1.05
        );
        if (Math.abs(bounded.angle().x) > 1.05
                || Math.abs(bounded.angle().y) > 1.05
                || Math.abs(bounded.angle().z) > 1.05) {
            throw new IllegalStateException("Spring joint exceeded its configured articulation limit");
        }
    }

    private static void validateFlexibleContactTorque() {
        Vec3 outwardTorque = WormMotion.contactTorque(
                new Vec3(1.0, 0.0, 0.0),
                Vec3.ZERO,
                new org.joml.Quaternionf(),
                new Vec3(0.0, 1.0, 0.0)
        );
        Vec3 reversedTorque = WormMotion.contactTorque(
                new Vec3(1.0, 0.0, 0.0),
                Vec3.ZERO,
                new org.joml.Quaternionf(),
                new Vec3(0.0, -1.0, 0.0)
        );
        if (Math.abs(outwardTorque.z - 1.0) > 1.0E-6
                || Math.abs(reversedTorque.z + 1.0) > 1.0E-6) {
            throw new IllegalStateException("Flexible appendage contact torque is not directed away from the contact force");
        }
    }

    private static void validateSmoothMovement() {
        float firstTurnStep = WormMotion.smoothTurnVelocity(0.0F, 90.0F, 2.8F, 0.34F);
        float brakingStep = WormMotion.smoothTurnVelocity(1.0F, -60.0F, 2.8F, 0.34F);
        Vec3 accelerated = WormMotion.approachVelocity(Vec3.ZERO, new Vec3(1.0, 0.0, 0.0), 0.0065);
        Vec3 braked = WormMotion.approachVelocity(new Vec3(0.1, 0.0, 0.0), Vec3.ZERO, 0.0075);
        Vec3[] body = {
                Vec3.ZERO,
                new Vec3(-1.0, 0.0, 0.0),
                new Vec3(2.0, 0.0, 0.0),
                new Vec3(1.0, 0.0, -1.0),
                new Vec3(0.0, 0.0, -2.0),
                new Vec3(-1.0, 0.0, -2.5)
        };
        Vec3 avoided = WormMotion.avoidSelfHeading(Vec3.ZERO, new Vec3(1.0, 0.0, 0.0), body);
        if (firstTurnStep <= 0.0F || firstTurnStep > 0.34F
                || brakingStep >= 1.0F
                || Math.abs(accelerated.x - 0.0065) > 1.0E-8
                || Math.abs(braked.x - 0.0925) > 1.0E-8
                || avoided.x >= 0.98) {
            throw new IllegalStateException("Smooth steering, acceleration or self-avoidance constraints failed");
        }
    }

    private static void validateHeadTurnSafety() {
        Vec3 facing = new Vec3(0.0, 0.0, -1.0);
        Vec3 diagonal = new Vec3(Math.sqrt(0.5), 0.0, -Math.sqrt(0.5));
        Vec3 sideways = new Vec3(1.0, 0.0, 0.0);
        Vec3 backwards = new Vec3(0.0, 0.0, 1.0);

        double directThrust = SwimSteering.forwardThrustScale(facing, facing);
        double diagonalThrust = SwimSteering.forwardThrustScale(facing, diagonal);
        double sideThrust = SwimSteering.forwardThrustScale(facing, sideways);
        double reverseThrust = SwimSteering.forwardThrustScale(facing, backwards);
        double straightCost = WormWaterPathfinder.calculateStepCost(
                new int[]{1, 0, 0}, new int[]{1, 0, 0}
        );
        double turningCost = WormWaterPathfinder.calculateStepCost(
                new int[]{1, 0, 0}, new int[]{0, 0, 1}
        );
        double verticalCost = WormWaterPathfinder.calculateStepCost(
                new int[]{1, 0, 0}, new int[]{0, 1, 0}
        );

        if (Math.abs(directThrust - 1.0) > 1.0E-8
                || Math.abs(diagonalThrust - 0.5) > 1.0E-8
                || sideThrust > 1.0E-8
                || reverseThrust > 1.0E-8) {
            throw new IllegalStateException("Forward thrust must decrease continuously with course misalignment");
        }
        if (!(straightCost < turningCost && turningCost < verticalCost)) {
            throw new IllegalStateException("Route search must prefer straight horizontal travel over turns and vertical detours");
        }

        Vec3 backwardsVelocity = SwimSteering.constrainVelocityToForward(
                new Vec3(0.0, 0.0, 0.10),
                facing
        );
        Vec3 lateralVelocity = SwimSteering.constrainVelocityToForward(
                new Vec3(0.10, 0.0, 0.0),
                facing
        );
        Vec3 forwardVelocity = SwimSteering.constrainVelocityToForward(
                new Vec3(0.10, 0.0, -0.05),
                facing
        );
        if (backwardsVelocity.lengthSqr() != 0.0
                || lateralVelocity.lengthSqr() != 0.0
                || Math.abs(forwardVelocity.z + 0.05) > 1.0E-8
                || Math.abs(forwardVelocity.x) > 1.0E-8) {
            throw new IllegalStateException("Swimming velocity must remain aligned with the head's forward axis");
        }
    }

    private static void validatePathFollowing() {
        List<Vec3> path = List.of(
                Vec3.ZERO,
                new Vec3(10.0, 0.0, 0.0),
                new Vec3(10.0, 0.0, 10.0)
        );

        SwimPathFollower.Sample first = SwimPathFollower.advance(
                path, new Vec3(4.0, 0.0, 0.0), 0, 0.0, 5.0
        );
        SwimPathFollower.Sample second = SwimPathFollower.advance(
                path, new Vec3(7.0, 0.0, 0.0), first.segmentIndex(), first.progress(), 5.0
        );
        SwimPathFollower.Sample third = SwimPathFollower.advance(
                path, new Vec3(8.0, 0.0, 0.0), second.segmentIndex(), second.progress(), 5.0
        );
        SwimPathFollower.Sample fourth = SwimPathFollower.advance(
                path, new Vec3(9.0, 0.0, 0.0), third.segmentIndex(), third.progress(), 5.0
        );

        Vec3 firstDirection = first.lookAheadTarget().subtract(new Vec3(4.0, 0.0, 0.0)).normalize();
        Vec3 secondDirection = second.lookAheadTarget().subtract(new Vec3(7.0, 0.0, 0.0)).normalize();
        Vec3 thirdDirection = third.lookAheadTarget().subtract(new Vec3(8.0, 0.0, 0.0)).normalize();
        Vec3 fourthDirection = fourth.lookAheadTarget().subtract(new Vec3(9.0, 0.0, 0.0)).normalize();

        if (first.progress() <= 0.0
                || second.progress() < first.progress()
                || third.progress() < second.progress()
                || fourth.progress() < third.progress()
                || firstDirection.dot(secondDirection) < 0.80
                || secondDirection.dot(thirdDirection) < 0.80
                || thirdDirection.dot(fourthDirection) < 0.80) {
            throw new IllegalStateException("Look-ahead path following introduced a discontinuous heading change");
        }

        SwimPathFollower.Sample nearEnd = SwimPathFollower.advance(
                path, new Vec3(10.0, 0.0, 9.5), 1, fourth.progress(), 5.0
        );
        if (!nearEnd.complete()) {
            throw new IllegalStateException("The route follower did not recognize the end of its path");
        }
    }

    private static void validateChunkAwareCourse() {
        Vec3 position = new Vec3(8.0, 24.0, 8.0);
        Vec3 heading = new Vec3(0.0, 0.0, 1.0);
        long seed = 0x1234ABCDL;
        int direction = 1;
        double accumulatedTurn = 0.0;
        boolean crossedChunkBoundary = false;

        if (ChunkAwareCourse.chunkCoordinate(-0.1) != -1
                || ChunkAwareCourse.chunkCoordinate(-16.1) != -2
                || ChunkAwareCourse.chunkCoordinate(15.99) != 0
                || ChunkAwareCourse.chunkCoordinate(31.99) != 1) {
            throw new IllegalStateException("Chunk coordinate calculation failed at positive or negative world positions");
        }

        for (int route = 0; route < 16; route++) {
            int startChunkX = ChunkAwareCourse.chunkCoordinate(position.x);
            int startChunkZ = ChunkAwareCourse.chunkCoordinate(position.z);
            List<ChunkAwareCourse.Plan> plans = ChunkAwareCourse.createPlans(
                    position,
                    heading,
                    direction,
                    seed,
                    route
            );
            if (plans.size() < 5) {
                throw new IllegalStateException("Open-water course planner did not produce enough obstacle alternatives");
            }

            ChunkAwareCourse.Plan plan = plans.get(0);
            if (plan.direction() != direction
                    || plan.arcDegrees() < ChunkAwareCourse.MIN_TURN_DEGREES
                    || plan.arcDegrees() > ChunkAwareCourse.MAX_TURN_DEGREES
                    || plan.radius() < ChunkAwareCourse.MIN_RADIUS
                    || plan.radius() > ChunkAwareCourse.MAX_RADIUS) {
                throw new IllegalStateException("Primary open-water course has an invalid turn or radius");
            }

            double courseLength = Math.toRadians(plan.arcDegrees()) * plan.radius();
            double chordLength = position.distanceTo(plan.targetPosition());
            if (courseLength < 11.0 || courseLength > 23.8
                    || chordLength < 10.9 || chordLength > 23.4) {
                throw new IllegalStateException("Open-water courses are not long enough to reduce turn frequency");
            }

            List<Vec3> curve = ChunkAwareCourse.createCurve(position, heading, plan);
            if (curve.size() != 25
                    || curve.get(0).distanceTo(position) > 1.0E-8
                    || curve.get(curve.size() - 1).distanceTo(plan.targetPosition()) > 1.0E-8) {
                throw new IllegalStateException("Open-water course curve has invalid endpoints or sampling");
            }

            Vec3 firstTangent = curve.get(1).subtract(curve.get(0)).normalize();
            Vec3 lastTangent = curve.get(curve.size() - 1)
                    .subtract(curve.get(curve.size() - 2))
                    .normalize();
            double alignment = Math.max(-1.0, Math.min(1.0, heading.dot(plan.endHeading())));
            double actualTurn = Math.toDegrees(Math.acos(alignment));
            double turnSign = heading.x * plan.endHeading().z - heading.z * plan.endHeading().x;
            if (firstTangent.dot(heading) < 0.99
                    || lastTangent.dot(plan.endHeading()) < 0.99
                    || actualTurn < 35.9
                    || actualTurn > 52.1
                    || turnSign * direction <= 0.1) {
                throw new IllegalStateException("Open-water course does not preserve its gradual turn and endpoint tangents");
            }

            for (Vec3 point : curve) {
                if (Math.abs(point.y - position.y) > 1.0E-8) {
                    throw new IllegalStateException("Ordinary open-water course unexpectedly changed altitude");
                }
                int pointChunkX = ChunkAwareCourse.chunkCoordinate(point.x);
                int pointChunkZ = ChunkAwareCourse.chunkCoordinate(point.z);
                if (pointChunkX != startChunkX || pointChunkZ != startChunkZ) {
                    crossedChunkBoundary = true;
                }
            }

            accumulatedTurn += actualTurn;
            position = plan.targetPosition();
            heading = plan.endHeading();
        }

        if (!crossedChunkBoundary || accumulatedTurn < 550.0 || accumulatedTurn > 850.0) {
            throw new IllegalStateException("Open-water navigation did not cross chunk borders with a gradual, sustained course");
        }

        List<ChunkAwareCourse.Plan> reversePlans = ChunkAwareCourse.createPlans(
                position,
                heading,
                -1,
                seed,
                17
        );
        ChunkAwareCourse.Plan reverse = reversePlans.get(0);
        double reverseTurn = Math.toDegrees(Math.acos(Math.max(-1.0,
                Math.min(1.0, heading.dot(reverse.endHeading())))));
        double reverseSign = heading.x * reverse.endHeading().z - heading.z * reverse.endHeading().x;
        if (reverse.direction() != -1
                || reverseTurn < 35.9
                || reverseTurn > 52.1
                || reverseSign >= -0.1) {
            throw new IllegalStateException("Open-water course cannot smoothly reverse its orbit direction");
        }

        ChunkAwareCourse.Plan repeat = ChunkAwareCourse.createPlans(
                position,
                heading,
                -1,
                seed,
                17
        ).get(0);
        if (repeat.targetPosition().distanceTo(reverse.targetPosition()) > 1.0E-8
                || repeat.endHeading().distanceTo(reverse.endHeading()) > 1.0E-8) {
            throw new IllegalStateException("Open-water course generation is not deterministic");
        }

        ChunkAwareCourse.Plan retry = ChunkAwareCourse.createPlans(
                position,
                heading,
                -1,
                seed,
                18
        ).get(0);
        if (retry.targetPosition().distanceTo(reverse.targetPosition()) < 0.01
                && Math.abs(retry.arcDegrees() - reverse.arcDegrees()) < 0.01
                && Math.abs(retry.radius() - reverse.radius()) < 0.01) {
            throw new IllegalStateException("A failed route retry must advance to a different deterministic course plan");
        }
    }

    private static void validateStraightCrawlPlans() {
        Vec3 start = new Vec3(7.5, 63.0, -12.5);
        Vec3 heading = new Vec3(0.6, 0.0, 0.8).normalize();
        List<ChunkAwareCourse.Plan> plans = ChunkAwareCourse.createCrawlPlans(
                start, heading, -1, 0x5A17L, 4, 6.0, 1.08
        );
        if (plans.size() < 5) {
            throw new IllegalStateException("Crawl routing must retain alternate obstacle routes");
        }

        ChunkAwareCourse.Plan primary = plans.get(0);
        Vec3 expectedTarget = start.add(heading.scale(28.0));
        if (primary.direction() != 0
                || Math.abs(primary.arcDegrees()) > 1.0E-8
                || Math.abs(primary.radius() - 28.0) > 1.0E-8
                || primary.targetPosition().distanceTo(expectedTarget) > 1.0E-8
                || primary.endHeading().subtract(heading).length() > 1.0E-8) {
            throw new IllegalStateException("The first unobstructed seafloor route must preserve a straight heading");
        }

        List<Vec3> curve = ChunkAwareCourse.createCurve(start, heading, primary);
        for (Vec3 point : curve) {
            Vec3 offset = point.subtract(start);
            double along = offset.dot(heading);
            Vec3 lateral = offset.subtract(heading.scale(along));
            if (along < -1.0E-8 || along > 28.0 + 1.0E-8
                    || lateral.length() > 1.0E-7
                    || Math.abs(point.y - start.y) > 1.0E-8) {
                throw new IllegalStateException(
                        "An unobstructed crawl course must remain on one straight horizontal line"
                );
            }
        }
        for (int i = 1; i < plans.size(); i++) {
            if (plans.get(i).arcDegrees() <= 0.0) {
                throw new IllegalStateException(
                        "Turning routes must remain available only as later obstacle alternatives"
                );
            }
        }
    }

    private static void validateCrawlCoursePlanning() {
        Vec3 position = new Vec3(8.0, 24.0, 8.0);
        Vec3 heading = new Vec3(0.0, 0.0, 1.0);
        List<ChunkAwareCourse.Plan> plans = ChunkAwareCourse.createCrawlPlans(
                position, heading, 1, 0x1234ABCDL, 7, 0.0, 1.0
        );
        if (plans.size() < 5
                || Math.abs(WormSeafloorPathfinder.CRAWL_OBSTACLE_LOOKAHEAD - 15.0) > 1.0E-8) {
            throw new IllegalStateException("Crawling must evaluate a minimum fifteen-block route horizon and retain four detours");
        }

        ChunkAwareCourse.Plan direct = plans.get(0);
        if (direct.direction() != 0
                || Math.abs(direct.arcDegrees()) > 1.0E-8
                || Math.abs(direct.radius() - 28.0) > 1.0E-8
                || direct.targetPosition().distanceTo(position.add(heading.scale(28.0))) > 1.0E-8
                || direct.endHeading().subtract(heading).length() > 1.0E-8) {
            throw new IllegalStateException("The first seafloor route must be a straight 28-block course");
        }

        for (int i = 1; i < plans.size(); i++) {
            ChunkAwareCourse.Plan plan = plans.get(i);
            double chord = position.distanceTo(plan.targetPosition());
            if (plan.arcDegrees() < 10.0 || plan.arcDegrees() > 20.0
                    || plan.radius() < 24.0 || plan.radius() > 29.0
                    || chord < 4.0 || chord > 12.0) {
                throw new IllegalStateException(
                        "Crawl detours must remain bounded alternatives after the straight route"
                );
            }
            List<Vec3> curve = ChunkAwareCourse.createCurve(position, heading, plan);
            Vec3 firstTangent = curve.get(1).subtract(curve.get(0)).normalize();
            Vec3 lastTangent = curve.get(curve.size() - 1)
                    .subtract(curve.get(curve.size() - 2)).normalize();
            if (firstTangent.dot(heading) < 0.995 || lastTangent.dot(plan.endHeading()) < 0.995) {
                throw new IllegalStateException("Crawl detours must preserve smooth entry and exit tangents");
            }
        }
    }

    private static void validateShellPhysics() {
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previousPositions = new Vec3[WormMotion.NODE_COUNT];
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            positions[i] = new Vec3(0.0, 0.0, WormMotion.REST_LENGTH * i);
            previousPositions[i] = positions[i];
        }

        Vec3 head = Vec3.ZERO;
        Vec3 heading = new Vec3(0.0, 0.0, -1.0);
        Vec3 previousFirstNode = positions[1];
        double maximumTailWave = 0.0;
        double maximumFirstNodeStep = 0.0;
        double minimumHeadAlignment = 1.0;
        for (int tick = 0; tick < 500; tick++) {
            double turnDegrees = tick < 100
                    ? 0.0
                    : tick < 280 ? (tick - 100) * 0.75 : 135.0;
            double turnRadians = Math.toRadians(turnDegrees);
            heading = new Vec3(Math.sin(turnRadians), 0.0, -Math.cos(turnRadians));
            head = head.add(heading.scale(0.05));
            WormShellPhysics.advance(
                    positions,
                    previousPositions,
                    head,
                    heading,
                    true,
                    0.05,
                    tick,
                    0.4
            );

            for (int i = 1; i < positions.length; i++) {
                Vec3 position = positions[i];
                if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) {
                    throw new IllegalStateException("Shell solver produced a non-finite body node");
                }
                double linkLength = position.distanceTo(positions[i - 1]);
                if (Math.abs(linkLength - WormMotion.REST_LENGTH) > 0.002) {
                    throw new IllegalStateException("Shell distance constraint drifted: " + linkLength);
                }
            }

            Vec3 shellForward = head.subtract(positions[1]).normalize();
            minimumHeadAlignment = Math.min(minimumHeadAlignment, shellForward.dot(heading));
            maximumFirstNodeStep = Math.max(maximumFirstNodeStep, positions[1].distanceTo(previousFirstNode));
            previousFirstNode = positions[1];

            Vec3 expectedTail = head.subtract(heading.scale(WormMotion.REST_LENGTH * (positions.length - 1)));
            maximumTailWave = Math.max(maximumTailWave, positions[positions.length - 1].distanceTo(expectedTail));
        }

        if (minimumHeadAlignment < Math.cos(WormShellPhysics.MAX_HEAD_SHELL_BEND_ANGLE) - 1.0E-5) {
            throw new IllegalStateException("The first shell link allowed the head to fold inside the body");
        }
        if (maximumFirstNodeStep > 0.35) {
            throw new IllegalStateException("The first shell link snapped during a gradual turn: " + maximumFirstNodeStep);
        }

        if (maximumTailWave < 0.12) {
            throw new IllegalStateException("Shell has no visible inertial secondary movement");
        }
    }

    private static void validateCrawlShellPhysics() {
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previousPositions = new Vec3[WormMotion.NODE_COUNT];
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            positions[i] = new Vec3(0.0, 0.0, WormMotion.REST_LENGTH * i);
            previousPositions[i] = positions[i];
        }

        Vec3 head = Vec3.ZERO;
        double maximumCrawlWave = 0.0;
        double maximumFirstLinkStep = 0.0;
        Vec3 previousFirst = positions[1];
        for (int tick = 0; tick < 360; tick++) {
            double turn = Math.toRadians(tick < 90 ? 0.0 : Math.min(105.0, (tick - 90) * 0.55));
            Vec3 heading = new Vec3(Math.sin(turn), 0.0, -Math.cos(turn));
            head = head.add(heading.scale(0.045));
            WormShellPhysics.advance(
                    positions,
                    previousPositions,
                    head,
                    heading,
                    false,
                    true,
                    0.064,
                    tick,
                    0.31
            );

            for (int i = 1; i < positions.length; i++) {
                if (!Double.isFinite(positions[i].x)
                        || !Double.isFinite(positions[i].y)
                        || !Double.isFinite(positions[i].z)) {
                    throw new IllegalStateException("Seafloor gait generated a non-finite body position");
                }
                double linkLength = positions[i].distanceTo(positions[i - 1]);
                if (Math.abs(linkLength - WormMotion.REST_LENGTH) > 0.002) {
                    throw new IllegalStateException("Crawl gait broke the articulated shell spacing: " + linkLength);
                }
            }

            Vec3 idealTail = head.subtract(heading.scale(WormMotion.REST_LENGTH * (positions.length - 1)));
            maximumCrawlWave = Math.max(
                    maximumCrawlWave,
                    positions[positions.length - 1].distanceTo(idealTail)
            );
            maximumFirstLinkStep = Math.max(maximumFirstLinkStep, positions[1].distanceTo(previousFirst));
            previousFirst = positions[1];
        }

        if (maximumCrawlWave < 0.18 || maximumFirstLinkStep > 0.32) {
            throw new IllegalStateException(
                    "The crawl gait must produce visible articulated movement without snapping: "
                            + maximumCrawlWave + "/" + maximumFirstLinkStep
            );
        }

        Vec3 supported = WormShellPhysics.applyFloorSupport(
                new Vec3(0.0, 4.0, 0.0),
                3.8,
                1.0
        );
        Vec3 blendedOut = WormShellPhysics.applyFloorSupport(
                new Vec3(0.0, 4.0, 0.0),
                3.8,
                0.0
        );
        Vec3 supportedHalfBlend = WormShellPhysics.applyFloorSupport(
                new Vec3(0.0, 4.0, 0.0),
                3.8,
                0.5
        );
        if (!(supported.y < 4.0 && supported.y > 3.995)
                || !(supportedHalfBlend.y < 4.0 && supportedHalfBlend.y > 3.995)
                || blendedOut.distanceTo(new Vec3(0.0, 4.0, 0.0)) > 1.0E-8) {
            throw new IllegalStateException("Floor support must settle downward gradually and respect the crawl blend");
        }

        Vec3[] supportedNodes = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previousNodes = new Vec3[WormMotion.NODE_COUNT];
        double[] floorTargets = new double[WormMotion.NODE_COUNT];
        for (int i = 0; i < supportedNodes.length; i++) {
            supportedNodes[i] = new Vec3(0.0, 2.0, WormMotion.REST_LENGTH * i);
            previousNodes[i] = supportedNodes[i];
            floorTargets[i] = 1.58 + Math.sin(i * 0.28) * 0.18;
        }
        Vec3 supportHead = supportedNodes[0];
        Vec3 forward = new Vec3(0.0, 0.0, -1.0);
        WormShellPhysics.solveShellConstraints(
                supportedNodes, previousNodes, supportHead, forward, floorTargets, 1.0
        );
        for (int i = 1; i < supportedNodes.length; i++) {
            double length = supportedNodes[i].distanceTo(supportedNodes[i - 1]);
            if (Math.abs(length - WormMotion.REST_LENGTH) > 0.002) {
                throw new IllegalStateException("Terrain support broke a shell link: " + length);
            }
        }
        double tailY = supportedNodes[supportedNodes.length - 1].y;
        if (!(tailY < 2.0 && tailY > 1.90)) {
            throw new IllegalStateException("Articulated shell must settle toward a lower floor without snapping: " + tailY);
        }
    }

    private static void validateSwimmingPlaneSolver() {
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previousPositions = new Vec3[WormMotion.NODE_COUNT];
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            positions[i] = new Vec3(0.12 * i, 4.0 + i * 0.18, -WormMotion.REST_LENGTH * i);
            previousPositions[i] = positions[i].subtract(new Vec3(0.0, 0.03 * i, 0.0));
        }

        Vec3 head = new Vec3(0.0, 4.0, 0.0);
        Vec3 heading = new Vec3(0.0, 0.0, -1.0);
        for (int tick = 0; tick < 120; tick++) {
            WormShellPhysics.advance(
                    positions, previousPositions, head, heading,
                    true, false, 0.05, tick, 0.2
            );
            for (int i = 1; i < positions.length; i++) {
                if (Math.abs(positions[i].y - head.y) > 1.0E-8
                        || Math.abs(previousPositions[i].y - head.y) > 1.0E-8
                        || Math.abs(positions[i].distanceTo(positions[i - 1]) - WormMotion.REST_LENGTH) > 0.002) {
                    throw new IllegalStateException(
                            "Open-water shell integration must remain level while maintaining each articulated link"
                    );
                }
            }
        }
    }

    private static void validateCrawlVerticalHold() {
        double anchorY = 64.0;
        double y = anchorY - 1.5;
        double maximumUpwardStep = 0.0;
        for (int tick = 0; tick < 160; tick++) {
            double velocity = WormCrawlController.verticalHoldVelocity(y, anchorY);
            if (velocity < 0.0 || velocity > WormCrawlController.maximumVerticalSpeed() + 1.0E-9) {
                throw new IllegalStateException("Crawl root upward correction exceeded its safe range");
            }
            maximumUpwardStep = Math.max(maximumUpwardStep, velocity);
            y += velocity;
        }
        if (Math.abs(y - anchorY) > 0.002
                || maximumUpwardStep > WormCrawlController.maximumVerticalSpeed() + 1.0E-9) {
            throw new IllegalStateException("Crawl root did not rise to its floor anchor: " + y);
        }

        double lowerAnchor = 63.0;
        double downwardY = 64.0;
        double maximumDownwardStep = 0.0;
        for (int tick = 0; tick < 160; tick++) {
            double velocity = WormCrawlController.verticalHoldVelocity(downwardY, lowerAnchor);
            if (velocity > 0.0 || velocity < -WormCrawlController.maximumDownwardSpeed() - 1.0E-9) {
                throw new IllegalStateException("Crawl root downward correction exceeded its safe range");
            }
            maximumDownwardStep = Math.max(maximumDownwardStep, -velocity);
            downwardY += velocity;
        }
        if (Math.abs(downwardY - lowerAnchor) > 0.002
                || maximumDownwardStep > WormCrawlController.maximumDownwardSpeed() + 1.0E-9) {
            throw new IllegalStateException("Crawl root did not settle onto a lower floor anchor: " + downwardY);
        }
        if (WormCrawlController.verticalHoldVelocity(64.0, Double.NaN) != 0.0
                || WormCrawlController.verticalHoldVelocity(64.0, 64.0) != 0.0) {
            throw new IllegalStateException("Floor hold failed to remain stable without a floor target");
        }

        double lead = WormCrawlController.leadFloorAnchorY(64.0, 65.0, 1.65);
        double downwardLead = WormCrawlController.leadFloorAnchorY(64.0, 63.0, 1.65);
        double pitch = WormCrawlController.terrainPitchRadians(64.0, 65.0, 1.65);
        if (!(lead > 64.0 && lead < 65.0)
                || downwardLead != 64.0
                || Math.abs(pitch) > WormCrawlController.maximumTerrainPitchRadians() + 1.0E-9) {
            throw new IllegalStateException("Terrain anticipation or head pitch exceeded its smooth limit");
        }
        double descentPitch = WormCrawlController.terrainPitchRadians(65.0, 64.0, 1.65);
        double fullSlopePitch = WormCrawlController.terrainPitchRadians(64.0, 65.0, 1.0);
        if (descentPitch >= 0.0
                || Math.abs(descentPitch) > WormCrawlController.maximumTerrainPitchRadians()
                || Math.abs(WormCrawlController.maximumTerrainPitchRadians() - Math.toRadians(45.0)) > 1.0E-8
                || Math.abs(fullSlopePitch - Math.toRadians(45.0)) > 1.0E-8) {
            throw new IllegalStateException("Head pitch must follow terrain up to the intended 45-degree slope limit");
        }
    }

    private static void validateCrawlingBlockContactRouting() {
        if (WormHitboxRig.shouldResolveBlockContacts(true)
                || !WormHitboxRig.shouldResolveBlockContacts(false)) {
            throw new IllegalStateException(
                    "Block collision must be fully disabled while crawling and restored while swimming"
            );
        }
    }

    private static void validateCrawlTerrainFollowing() {
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previous = new Vec3[WormMotion.NODE_COUNT];
        double[] ramp = new double[WormMotion.NODE_COUNT];
        for (int i = 0; i < positions.length; i++) {
            positions[i] = new Vec3(0.0, 0.0, WormMotion.REST_LENGTH * i);
            previous[i] = positions[i];
            ramp[i] = i == 0 ? Double.NaN : i * 0.14;
        }

        WormShellPhysics.solveShellConstraints(
                positions,
                previous,
                Vec3.ZERO,
                new Vec3(0.0, 0.0, -1.0),
                ramp,
                1.0
        );

        for (int i = 1; i < positions.length; i++) {
            if (positions[i].y < ramp[i] - 0.006) {
                throw new IllegalStateException(
                        "A body segment passed below the terrain support profile at node " + i
                );
            }
            double linkLength = positions[i].distanceTo(positions[i - 1]);
            if (Math.abs(linkLength - WormMotion.REST_LENGTH) > 0.025) {
                throw new IllegalStateException(
                        "Terrain following broke body articulation at node " + i + ": " + linkLength
                );
            }
        }

        Vec3 belowFloor = new Vec3(0.0, 3.0, 0.0);
        Vec3 projected = belowFloor;
        for (int i = 0; i < 4; i++) {
            projected = WormShellPhysics.applyFloorSupport(projected, 3.8, 1.0);
        }
        Vec3 blendedProjection = WormShellPhysics.applyFloorSupport(belowFloor, 3.8, 0.5);
        Vec3 aboveLowerFloor = WormShellPhysics.applyFloorSupport(new Vec3(0.0, 4.0, 0.0), 3.8, 1.0);
        if (projected.y < 3.8 - 1.0E-8
                || blendedProjection.y <= belowFloor.y
                || aboveLowerFloor.y >= 4.0
                || aboveLowerFloor.y < 3.995) {
            throw new IllegalStateException("Terrain support must gently push up or settle down onto real floor samples");
        }
    }

    private static void validateObstacleBashStages() {
        if (WormObstacleBreaker.crackStageForImpact(1) != 2
                || WormObstacleBreaker.crackStageForImpact(2) != 5
                || WormObstacleBreaker.crackStageForImpact(3) != -1
                || WormObstacleBreaker.crackStageForImpact(0) != -1) {
            throw new IllegalStateException("Obstacle strikes must progress through two crack stages and break on the third impact");
        }
    }

    private static void validateIndividualMovementProfiles() {
        java.util.UUID firstId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
        java.util.UUID secondId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000002");
        WormIndividuality first = WormIndividuality.from(firstId);
        WormIndividuality second = WormIndividuality.from(secondId);
        if (!first.equals(WormIndividuality.from(firstId)) || first.equals(second)) {
            throw new IllegalStateException("Movement traits must be deterministic per UUID and distinct between worms");
        }
        WormIndividuality[] profiles = new WormIndividuality[32];
        for (int i = 0; i < profiles.length; i++) {
            profiles[i] = WormIndividuality.from(new java.util.UUID(
                    0x123456789ABCDEFL + i * 7919L,
                    0xFEDCBA9876543210L - i * 104729L
            ));
            WormIndividuality p = profiles[i];
            if (p.swimSpeedScale() < 0.88 || p.swimSpeedScale() > 1.12
                    || p.crawlSpeedScale() < 0.88 || p.crawlSpeedScale() > 1.12
                    || p.swimTurnRateScale() < 0.78 || p.swimTurnRateScale() > 1.22
                    || p.crawlTurnRateScale() < 0.80 || p.crawlTurnRateScale() > 1.20
                    || p.turnAccelerationScale() < 0.82 || p.turnAccelerationScale() > 1.20
                    || p.swimLookAhead() < 2.45 || p.swimLookAhead() > 3.35
                    || p.crawlLookAhead() < 5.0 || p.crawlLookAhead() > 6.8
                    || p.gaitFrequencyScale() < 0.86 || p.gaitFrequencyScale() > 1.16
                    || p.gaitAmplitudeScale() < 0.88 || p.gaitAmplitudeScale() > 1.12
                    || p.initialDelayTicks() < 0 || p.initialDelayTicks() > 36
                    || p.initialRouteSequence() < 0 || p.initialRouteSequence() > 6
                    || Math.abs(p.turnBiasDegrees()) > 7.0
                    || p.radiusScale() < 0.88 || p.radiusScale() > 1.14
                    || p.gaitPhase() < 0.0 || p.gaitPhase() >= Math.PI * 2.0) {
                throw new IllegalStateException("Individual movement trait outside allowed range");
            }
        }
        if (profiles[0].gaitPhase() == profiles[1].gaitPhase()
                || profiles[0].swimSpeedScale() == profiles[1].swimSpeedScale()
                || profiles[0].crawlSpeedScale() == profiles[1].crawlSpeedScale()) {
            throw new IllegalStateException("Separate worms unexpectedly share synchronized movement traits");
        }
        List<ChunkAwareCourse.Plan> p1 = ChunkAwareCourse.createPlans(
                Vec3.ZERO, new Vec3(0.0, 0.0, 1.0), first.preferredCourseDirection(),
                firstId.getLeastSignificantBits(), first.initialRouteSequence(),
                first.turnBiasDegrees(), first.radiusScale()
        );
        List<ChunkAwareCourse.Plan> p2 = ChunkAwareCourse.createPlans(
                Vec3.ZERO, new Vec3(0.0, 0.0, 1.0), second.preferredCourseDirection(),
                secondId.getLeastSignificantBits(), second.initialRouteSequence(),
                second.turnBiasDegrees(), second.radiusScale()
        );
        if (Math.abs(p1.get(0).arcDegrees() - p2.get(0).arcDegrees()) < 0.05
                && Math.abs(p1.get(0).radius() - p2.get(0).radius()) < 0.05) {
            throw new IllegalStateException("Separate worms received identical course geometry");
        }
    }

    private static void validateBellyUpOrientation() {
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3[] headings = {
                new Vec3(0.0, 0.0, -1.0),
                new Vec3(0.0, 0.0, 1.0),
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(-1.0, 0.0, 0.0),
                new Vec3(0.6, 0.0, -0.8)
        };
        double[] crawlBlendValues = {0.0, 0.5, 1.0};
        for (Vec3 heading : headings) {
            for (double crawlBlend : crawlBlendValues) {
                Vec3 dorsal = WormMotion.dorsalDirection(heading, crawlBlend);
                if (dorsal.dot(worldUp) < 0.999) {
                    throw new IllegalStateException(
                            "The dorsal side must stay upright during swimming and crawling, independent of gait blending"
                    );
                }
            }
        }

        Vec3[] slopedHeadings = {
                new Vec3(0.0, 0.70710678, -0.70710678),
                new Vec3(0.0, -0.70710678, -0.70710678),
                new Vec3(0.5, 0.5, -0.70710678)
        };
        for (Vec3 heading : slopedHeadings) {
            Vec3 forward = heading.normalize();
            Vec3 expectedDorsal = worldUp.subtract(forward.scale(forward.dot(worldUp))).normalize();
            for (double crawlBlend : crawlBlendValues) {
                Vec3 actualDorsal = WormMotion.dorsalDirection(forward, crawlBlend);
                if (actualDorsal.dot(expectedDorsal) < 0.999) {
                    throw new IllegalStateException(
                            "The belly-down crawl frame must keep the dorsal side on the upper side of sloped terrain"
                    );
                }
            }
        }
    }

    private static void validateSwimBodyAxis() {
        Vec3 pitched = new Vec3(0.3, 0.8, -0.4);
        Vec3 swimming = WormMotion.directionForMode(pitched, false);
        Vec3 crawling = WormMotion.directionForMode(pitched, true);
        Vec3 expectedSwimming = new Vec3(pitched.x, 0.0, pitched.z).normalize();
        if (Math.abs(swimming.y) > 1.0E-8
                || swimming.subtract(expectedSwimming).length() > 1.0E-8
                || crawling.subtract(pitched.normalize()).length() > 1.0E-8) {
            throw new IllegalStateException(
                    "The swimming controller must remove pitch while seafloor crawling retains terrain pitch"
            );
        }

        for (Vec3 heading : new Vec3[]{
                new Vec3(0.0, 0.0, -1.0),
                new Vec3(0.6, 0.0, 0.8).normalize(),
                new Vec3(-0.7, 0.0, -0.3).normalize()
        }) {
            Quaternionf rotation = WormMotion.rotationFromForward(heading);
            Vector3f transformedForward = rotation.transform(new Vector3f(0.0F, 1.0F, 0.0F));
            Vec3 actualForward = new Vec3(
                    transformedForward.x,
                    transformedForward.y,
                    transformedForward.z
            );
            if (actualForward.subtract(heading).length() > 1.0E-6
                    || Math.abs(actualForward.y) > 1.0E-6) {
                throw new IllegalStateException(
                        "The model's longitudinal axis must stay level in open water: target="
                                + heading + ", actual=" + actualForward
                                + ", rotation=" + rotation
                );
            }
        }
    }

    private static void validateTurnBank() {
        Vec3 forward = new Vec3(0.0, 0.0, -1.0);
        Vec3 leftTurn = new Vec3(-0.5, 0.0, -0.8660254038);
        Vec3 rightTurn = new Vec3(0.5, 0.0, -0.8660254038);
        double leftBank = WormMotion.turnBankRadians(forward, leftTurn);
        double rightBank = WormMotion.turnBankRadians(forward, rightTurn);
        double ninetyDegreeBank = WormMotion.turnBankRadians(
                forward,
                new Vec3(1.0, 0.0, 0.0)
        );
        if (Math.abs(leftBank) < Math.toRadians(30.0)
                || Math.abs(leftBank) > WormMotion.maximumTurnBankRadians() + 1.0E-8
                || Math.abs(rightBank) < Math.toRadians(30.0)
                || Math.abs(leftBank + rightBank) > 1.0E-8
                || Math.abs(ninetyDegreeBank) < Math.toRadians(40.0)
                || Math.abs(ninetyDegreeBank - Math.copySign(
                        WormMotion.maximumTurnBankRadians(), ninetyDegreeBank
                )) > 1.0E-8
                || Math.abs(WormMotion.turnBankRadians(forward, forward)) > 1.0E-8) {
            throw new IllegalStateException(
                    "Body yaw turns must propagate into a smooth, bounded 30-42 degree bank across each segment"
            );
        }
    }

    private static void validateSeafloorPlanningMath() {
        WormSeafloorPathfinder.FloorSample sample =
                new WormSeafloorPathfinder.FloorSample(-2, 4, 62.0);
        Vec3 anchor = sample.anchor();
        if (Math.abs(anchor.x + 1.5) > 1.0E-8
                || Math.abs(anchor.z - 4.5) > 1.0E-8
                || Math.abs(anchor.y - 63.18) > 1.0E-8) {
            throw new IllegalStateException("Seafloor anchor does not preserve the sampled collision-shape surface");
        }
        if (!WormSeafloorPathfinder.canTraverseSurfaceChange(62.0, 63.0)
                || !WormSeafloorPathfinder.canTraverseSurfaceChange(62.0, 61.0)
                || WormSeafloorPathfinder.canTraverseSurfaceChange(62.0, 64.0)
                || WormSeafloorPathfinder.canTraverseSurfaceChange(62.0, 64.01)
                || WormSeafloorPathfinder.canTraverseSurfaceChange(62.0, Double.NaN)) {
            throw new IllegalStateException("Seafloor routing must allow one-block surface changes and reject two-block ledges");
        }
    }

    private static void validateCollisionSnapshot() {
        List<WormHitboxRig.WorldHitbox> backing = new ArrayList<>();
        WormHitboxRig.CollisionSnapshot snapshot = new WormHitboxRig.CollisionSnapshot(
                backing,
                new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
                12
        );
        backing.add(null);
        if (!snapshot.hitboxes().isEmpty() || snapshot.tick() != 12) {
            throw new IllegalStateException("Collision snapshot was not detached from its mutable source list");
        }

        try {
            snapshot.hitboxes().add(null);
            throw new IllegalStateException("Collision snapshot hitbox list is mutable");
        } catch (UnsupportedOperationException expected) {
        }
    }

    private static void validateCrawlFrameGeometry() {
        WormGeometry.Bone head = WormGeometry.findBone("head");
        if (head == null) {
            throw new IllegalStateException("Missing head bone for seafloor frame validation");
        }
        WormGeometry.Cube shell = null;
        for (WormGeometry.Cube cube : head.cubes()) {
            if ("shell".equals(cube.name())) {
                shell = cube;
                break;
            }
        }
        if (shell == null) {
            throw new IllegalStateException("Missing head shell for seafloor frame validation");
        }

        double verticalHalfExtentAfterRoll = Math.abs(shell.to().x - shell.from().x) / 32.0;
        double horizontalHalfExtentAfterRoll = Math.abs(shell.to().z - shell.from().z) / 32.0;
        if (WormSeafloorPathfinder.CRAWL_BODY_HALF_HEIGHT < verticalHalfExtentAfterRoll
                || WormSeafloorPathfinder.CRAWL_BODY_HALF_WIDTH < horizontalHalfExtentAfterRoll
                || WormSeafloorPathfinder.CRAWL_CLEARANCE_HEIGHT
                        - WormSeafloorPathfinder.CRAWL_BODY_HALF_HEIGHT < 0.05) {
            throw new IllegalStateException(
                    "Crawl floor anchor and clearance no longer fit the rolled Blockbench shell dimensions"
            );
        }
    }

    private static void validateGlowFaceRouting() {
        String[] tipBones = {"feel_1_tip", "feel_2_tip", "feel_3_tip"};
        String[] sideFaces = {"north", "south"};
        String[] otherFaces = {"east", "west", "up", "down"};

        for (String boneName : tipBones) {
            for (String faceName : sideFaces) {
                if (!WormGeometry.isEmissiveFace(boneName, "tip", faceName)) {
                    throw new IllegalStateException("A marked feeler-tip face is missing from the emissive pass");
                }
            }
            for (String faceName : otherFaces) {
                if (WormGeometry.isEmissiveFace(boneName, "tip", faceName)) {
                    throw new IllegalStateException("An unmarked feeler-tip face entered the emissive pass");
                }
            }
        }

        if (WormGeometry.isEmissiveFace("head", "shell", "north")
                || WormGeometry.isEmissiveFace("feel_1_mid", "mid", "north")
                || WormGeometry.isEmissiveFace("feel_1_tip", "tip", "east")
                || !(WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        > WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS)) {
            throw new IllegalStateException("The glow pass must stay on the outside of the six marked tip faces");
        }

        for (String boneName : tipBones) {
            for (String faceName : sideFaces) {
                if (!WormGeometry.shouldRenderTipSideFace(boneName, "tip", faceName, 1.0, false)
                        || !WormGeometry.shouldRenderTipSideFace(boneName, "tip", faceName, 1.0, true)
                        || WormGeometry.shouldRenderTipSideFace(boneName, "tip", faceName, -1.0, false)
                        || !WormGeometry.shouldRenderTipSideFace(boneName, "tip", faceName, -1.0, true)) {
                    throw new IllegalStateException(
                            "The base face may be camera-filtered, but the full-bright glow pass must draw both sides"
                    );
                }
            }
        }
        if (!WormGeometry.shouldRenderTipSideFace("head", "shell", "north", 1.0, false)
                || WormGeometry.shouldRenderTipSideFace("head", "shell", "north", 1.0, true)) {
            throw new IllegalStateException("The emissive pass must not add unmarked model surfaces");
        }
    }

    private static void validateTipGlowMask(BufferedImage image) {
        if (image.getWidth() != 512 || image.getHeight() != 512) {
            throw new IllegalStateException("The supplied feeler overlay must remain a 512x512 texture");
        }

        boolean[][] expectedMask = new boolean[image.getHeight()][image.getWidth()];
        int[] facePixelCounts = new int[6];
        String[] tipBones = {"feel_1_tip", "feel_2_tip", "feel_3_tip"};
        int faceIndex = 0;
        int expectedUvPixelCount = 0;

        for (String boneName : tipBones) {
            WormGeometry.Bone tip = WormGeometry.findBone(boneName);
            if (tip == null || tip.cubes().size() != 1) {
                throw new IllegalStateException("Expected one model cube for feeler tip " + boneName);
            }

            WormGeometry.Cube cube = tip.cubes().get(0);
            for (String faceName : new String[]{"north", "south"}) {
                WormGeometry.Face face = cube.faces().get(faceName);
                if (face == null) {
                    throw new IllegalStateException("Missing " + faceName + " overlay face for " + boneName);
                }

                int minU = (int) Math.floor(Math.min(face.u1(), face.u2()));
                int maxU = (int) Math.ceil(Math.max(face.u1(), face.u2()));
                int minV = (int) Math.floor(Math.min(face.v1(), face.v2()));
                int maxV = (int) Math.ceil(Math.max(face.v1(), face.v2()));

                if (minU < 0 || minV < 0 || maxU > image.getWidth() || maxV > image.getHeight()) {
                    throw new IllegalStateException("A feeler overlay UV face exceeds the texture bounds");
                }

                for (int y = minV; y < maxV; y++) {
                    for (int x = minU; x < maxU; x++) {
                        if (!expectedMask[y][x]) {
                            expectedMask[y][x] = true;
                            expectedUvPixelCount++;
                        }
                        int pixel = image.getRGB(x, y);
                        if ((pixel >>> 24) != 0) {
                            int red = (pixel >>> 16) & 255;
                            int green = (pixel >>> 8) & 255;
                            int blue = pixel & 255;
                            if (red >= 125 || green < 190 || blue < 195) {
                                throw new IllegalStateException("The supplied feeler overlay contains a non-cyan lit pixel");
                            }
                            facePixelCounts[faceIndex]++;
                        }
                    }
                }
                faceIndex++;
            }
        }

        int imageLitPixels = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) == 0) {
                    continue;
                }
                if (!expectedMask[y][x]) {
                    throw new IllegalStateException("The supplied glow overlay contains lit pixels outside the six feeler-tip UV faces");
                }
                imageLitPixels++;
            }
        }

        if (expectedUvPixelCount != 292 || imageLitPixels != 24) {
            throw new IllegalStateException(
                    "The supplied glow overlay must keep its 24 lit pixels inside the six original UV faces"
            );
        }
        for (int count : facePixelCounts) {
            if (count != 4) {
                throw new IllegalStateException(
                        "Each of the six feeler-tip faces must keep exactly four supplied overlay pixels"
                );
            }
        }
    }

    private static void validateEmbeddedBaseTexture() throws IOException {
        String modelPath = "/assets/womp_womp/models/entity/bobbit_worm.bbmodel";
        String texturePath = "/assets/womp_womp/textures/entity/bobbit_worm.png";
        String embeddedSource;
        try (InputStream modelInput = ModelValidationMain.class.getResourceAsStream(modelPath)) {
            if (modelInput == null) {
                throw new IllegalStateException("Missing packaged Blockbench source: " + modelPath);
            }
            com.google.gson.JsonObject model = com.google.gson.JsonParser.parseReader(
                    new java.io.InputStreamReader(
                            modelInput,
                            java.nio.charset.StandardCharsets.UTF_8
                    )
            ).getAsJsonObject();
            com.google.gson.JsonArray textures = model.getAsJsonArray("textures");
            if (textures == null || textures.isEmpty()) {
                throw new IllegalStateException("Packaged Blockbench source has no texture data");
            }
            embeddedSource = textures.get(0).getAsJsonObject().get("source").getAsString();
        }

        String prefix = "data:image/png;base64,";
        if (!embeddedSource.startsWith(prefix)) {
            throw new IllegalStateException("Embedded Blockbench base texture is not a PNG data URI");
        }
        byte[] embeddedBytes = java.util.Base64.getDecoder().decode(embeddedSource.substring(prefix.length()));
        try (InputStream textureInput = ModelValidationMain.class.getResourceAsStream(texturePath)) {
            if (textureInput == null) {
                throw new IllegalStateException("Missing runtime base texture: " + texturePath);
            }
            byte[] runtimeBytes = textureInput.readAllBytes();
            if (!java.util.Arrays.equals(embeddedBytes, runtimeBytes)) {
                throw new IllegalStateException(
                        "Embedded Blockbench base texture and runtime PNG are not byte-identical"
                );
            }
        }
    }

    private static void validateTexture(String path) throws IOException {
        try (InputStream input = ModelValidationMain.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing texture resource: " + path);
            }
            BufferedImage image = ImageIO.read(input);
            if (image == null || image.getWidth() != 512 || image.getHeight() != 512) {
                throw new IllegalStateException("Invalid or unreadable 512x512 texture: " + path);
            }
            if (path.endsWith("bobbit_worm_glow.png")) {
                validateTipGlowMask(image);
            }
        }
    }
}
