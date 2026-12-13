package com.xine.wompwomp;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class WormMotion {
    public static final int NODE_COUNT = 6;
    public static final double REST_LENGTH = 37.0 / 16.0;
    private static final double BURROW_ATTACK_ANCHOR_RELEASE = REST_LENGTH * 1.25;
    private static final double CONTACT_FRICTION = 0.16;
    private static final double CONTACT_RESTITUTION = 0.025;
    private static final double MAX_TURN_BANK_ANGLE = Math.toRadians(42.0);
    private static final double TURN_BANK_GAIN = 1.10;
    private static final Vec3 MODEL_DORSAL_AXIS = new Vec3(1.0, 0.0, 0.0);

    private final Vec3[] positions = new Vec3[NODE_COUNT];
    private final Vec3[] previousPositions = new Vec3[NODE_COUNT];
    private final Vec3[] previousOffsets = new Vec3[NODE_COUNT];
    private final Vec3[] currentOffsets = new Vec3[NODE_COUNT];
    private Vec3 previousHeading = new Vec3(0.0, 0.0, -1.0);
    private Vec3 currentHeading = new Vec3(0.0, 0.0, -1.0);
    private boolean headingInitialized;
    private float previousCrawlBlend;
    private float currentCrawlBlend;
    private float previousJawTuckBlend = 1.0F;
    private float currentJawTuckBlend = 1.0F;
    private float previousJawCloseBlend;
    private float currentJawCloseBlend;
    private float previousMaxillaTuckBlend = 1.0F;
    private float currentMaxillaTuckBlend = 1.0F;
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
    private final Vec3[] diagnosticLastVelocities = new Vec3[NODE_COUNT];
    private final Vec3[] diagnosticLastAccelerations = new Vec3[NODE_COUNT];
    private boolean diagnosticHistoryInitialized;
    private int lastDiagnosticRenderTick = Integer.MIN_VALUE;
    private boolean initialized;
    private boolean burrowAnchorInitialized;
    private CompoundTag lastClientTag;
    private int lastFeelerContactTick = Integer.MIN_VALUE;

    public WormMotion() {
        for (int i = 0; i < NODE_COUNT; i++) {
            positions[i] = Vec3.ZERO;
            previousPositions[i] = Vec3.ZERO;
            previousOffsets[i] = Vec3.ZERO;
            currentOffsets[i] = Vec3.ZERO;
            diagnosticLastVelocities[i] = Vec3.ZERO;
            diagnosticLastAccelerations[i] = Vec3.ZERO;
        }
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            previousSpringAngles[i] = Vec3.ZERO;
            currentSpringAngles[i] = Vec3.ZERO;
        }
    }

    public void tickServer(BobbitWormEntity entity, boolean swimming, boolean crawling, float crawlBlend) {
        ensureInitialized(entity);
        previousHeading = crawling ? currentHeading : horizontalDirection(currentHeading);
        currentHeading = directionForMode(entity.getLookAngle(), crawling);
        previousCrawlBlend = crawling ? currentCrawlBlend : 0.0F;
        currentCrawlBlend = crawling ? Math.max(0.0F, Math.min(1.0F, crawlBlend)) : 0.0F;
        WormIndividuality individuality = entity.individuality();
        tickSpringJoints(entity, swimming, currentCrawlBlend, individuality);
        WormShellPhysics.advance(
                entity, positions, previousPositions, entity.position(), currentHeading,
                !crawling, currentCrawlBlend, entity.getDeltaMovement().length(), entity.tickCount,
                individuality.gaitPhase(), individuality.gaitFrequencyScale(), individuality.gaitAmplitudeScale()
        );
    }

    public void freezeServerPose(BobbitWormEntity entity) {
        ensureInitialized(entity);
        Vec3 head = entity.position();
        positions[0] = head;
        previousPositions[0] = head;
        for (int i = 1; i < NODE_COUNT; i++) {
            previousPositions[i] = positions[i];
        }
        previousHeading = currentHeading;
        headingInitialized = true;
        previousCrawlBlend = 0.0F;
        currentCrawlBlend = 0.0F;
    }

    public void setMandiblePose(float jawTuckBlend, float jawCloseBlend, float maxillaTuckBlend) {
        this.previousJawTuckBlend = this.currentJawTuckBlend;
        this.previousJawCloseBlend = this.currentJawCloseBlend;
        this.previousMaxillaTuckBlend = this.currentMaxillaTuckBlend;
        this.currentJawTuckBlend = clampBlend(jawTuckBlend);
        this.currentJawCloseBlend = clampBlend(jawCloseBlend);
        this.currentMaxillaTuckBlend = clampBlend(maxillaTuckBlend);
    }

    public void tickBurrowServer(
            BobbitWormEntity entity,
            Vec3 heading,
            Vec3 opening,
            Vec3 tailAnchor,
            boolean anchorEnabled,
            Vec3 anchorPosition,
            Vec3 anchorTailPosition,
            double swayAmount,
            float jawTuckBlend,
            float jawCloseBlend,
            float maxillaTuckBlend
    ) {
        ensureInitialized(entity);
        Vec3 direction = approachDirection(
                currentHeading,
                normalizeDirection(heading),
                Math.toRadians(15.0)
        );
        previousHeading = currentHeading;
        currentHeading = direction;
        headingInitialized = true;
        previousCrawlBlend = currentCrawlBlend;
        currentCrawlBlend = 0.0F;
        setMandiblePose(jawTuckBlend, jawCloseBlend, maxillaTuckBlend);

        Vec3 head = entity.position();
        positions[0] = head;
        previousPositions[0] = head;

        if (anchorEnabled) {
            if (!burrowAnchorInitialized) {
                positions[4] = anchorPosition;
                previousPositions[4] = anchorPosition;
                positions[5] = anchorTailPosition;
                previousPositions[5] = anchorTailPosition;
                burrowAnchorInitialized = true;
            }
            positions[4] = anchorPosition;
            positions[5] = anchorTailPosition;
            previousPositions[4] = anchorPosition;
            previousPositions[5] = anchorTailPosition;

            boolean entering = entity.isBurrowEntering();
            boolean retracting = entity.isBurrowRetracting();
            boolean attacking = entity.isBurrowAttackAnchorActive() && !retracting;
            double attackBlend = attacking
                    ? entity.burrowAnchorProgressForPreview()
                    : 1.0;
            if (entity.isBurrowResting()) {
                Vec3 look = entity.getLookAngle();
                Vec3 sideHint = new Vec3(-look.z, 0.0, look.x);
                if (sideHint.lengthSqr() < 1.0E-8) {
                    sideHint = new Vec3(1.0, 0.0, 0.0);
                }
                Vec3[] restingChain = WormShellPhysics.restingBurrowChain(
                        head,
                        anchorPosition,
                        anchorTailPosition,
                        sideHint
                );
                if (restingChain == null) {
                    restingChain = straightBurrowChain(head, anchorTailPosition);
                }
                direction = normalizeDirection(head.subtract(restingChain[1]));
                previousHeading = direction;
                currentHeading = direction;
                for (int i = 1; i < NODE_COUNT; i++) {
                    positions[i] = restingChain[i];
                    previousPositions[i] = restingChain[i];
                }
            } else {
                boolean exiting = entity.isBurrowExiting();
                double controlReach = entering
                        ? 0.45
                        : attacking ? 0.25 + attackBlend * 0.75
                        : exiting ? 0.32
                        : retracting ? 0.32
                        : 0.65;
                double controlHeight = entering ? 0.28 : exiting ? 0.18 : retracting ? 0.18 : 0.40;
                Vec3 control = opening.add(direction.scale(controlReach)).add(0.0, controlHeight, 0.0);
                for (int i = 1; i <= 3; i++) {
                    Vec3 current = positions[i];
                    double progress = i / 4.0;
                    double velocityRetention = entering
                            ? 0.60
                            : attacking ? 0.32
                            : retracting ? 0.10
                            : exiting ? 0.35
                            : 0.35;
                    Vec3 velocity = current.subtract(previousPositions[i]).scale(velocityRetention);
                    previousPositions[i] = current;
                    Vec3 target = quadraticBezier(head, control, anchorPosition, progress);
                    double springStrength = entering
                            ? 0.30 + progress * 0.04
                            : attacking ? (0.12 + (0.36 + progress * 0.055 - 0.12) * attackBlend)
                            : exiting ? 0.34 + progress * 0.07
                            : retracting ? 0.12 + progress * 0.03 : 0.16;
                    positions[i] = current
                            .add(velocity)
                            .add(target.subtract(current).scale(springStrength));
                }
            }
            WormShellPhysics.solveBurrowConstraints(
                    entity,
                    positions,
                    previousPositions,
                    head,
                    direction,
                    anchorPosition,
                    anchorTailPosition
            );
        } else {
            burrowAnchorInitialized = false;
            for (int i = 1; i < NODE_COUNT; i++) {
                Vec3 current = positions[i];
                Vec3 velocity = current.subtract(previousPositions[i]).scale(0.80);
                previousPositions[i] = current;

                double progress = (double) i / (NODE_COUNT - 1);
                Vec3 target = quadraticBezier(head, opening, tailAnchor, progress);
                double phase = entity.tickCount * 0.075 + i * 0.86;
                Vec3 sway = new Vec3(
                        Math.sin(phase) * swayAmount * progress,
                        Math.sin(phase * 0.63 + 0.8) * swayAmount * progress * 0.18,
                        Math.cos(phase * 0.91) * swayAmount * progress * 0.72
                );
                target = target.add(sway);
                double springStrength = 0.16;
                positions[i] = current
                        .add(velocity)
                        .add(target.subtract(current).scale(springStrength));
            }

            WormShellPhysics.solveShellConstraints(
                    positions,
                    previousPositions,
                    head,
                    currentHeading,
                    null,
                    0.0
            );
        }
        tickSpringJoints(entity, false, 0.0F, entity.individuality());
    }

    public void constrainBurrowChain(
            BobbitWormEntity entity,
            Vec3 anchorPosition,
            Vec3 anchorTailPosition
    ) {
        if (!initialized) {
            return;
        }
        if (burrowAnchorInitialized) {
            WormShellPhysics.solveBurrowConstraints(
                    entity,
                    positions,
                    previousPositions,
                    entity.position(),
                    currentHeading,
                    anchorPosition,
                    anchorTailPosition
            );
        } else {
            WormShellPhysics.solveShellConstraints(
                    positions,
                    previousPositions,
                    entity.position(),
                    currentHeading,
                    null,
                    0.0
            );
        }
    }

    public void activateBurrowAnchor(BobbitWormEntity entity) {
        ensureInitialized(entity);
        burrowAnchorInitialized = true;
    }

    public BurrowPreview previewBurrowHeadPosition(
            BobbitWormEntity entity,
            Vec3 candidateHead,
            Vec3 anchorPosition,
            Vec3 anchorTailPosition,
            Vec3 requestedHeading
    ) {
        ensureInitialized(entity);
        Vec3[] savedPositions = positions.clone();
        Vec3[] savedPreviousPositions = previousPositions.clone();
        boolean savedAnchorState = burrowAnchorInitialized;
        Vec3 savedEntityPosition = entity.position();
        Vec3 savedPreviousHeading = previousHeading;
        Vec3 savedCurrentHeading = currentHeading;
        boolean savedHeadingInitialized = headingInitialized;
        try {
            entity.setPos(candidateHead.x, candidateHead.y, candidateHead.z);
            positions[0] = candidateHead;
            previousPositions[0] = candidateHead;
            positions[4] = anchorPosition;
            positions[5] = anchorTailPosition;
            previousPositions[4] = anchorPosition;
            previousPositions[5] = anchorTailPosition;
            burrowAnchorInitialized = true;
            previousHeading = currentHeading;
            currentHeading = approachDirection(
                    currentHeading,
                    normalizeDirection(requestedHeading),
                    Math.toRadians(15.0)
            );
            headingInitialized = true;
            WormShellPhysics.solveBurrowConstraints(
                    entity,
                    positions,
                    previousPositions,
                    candidateHead,
                    currentHeading,
                    anchorPosition,
                    anchorTailPosition
            );

            double maximumLinkError = 0.0;
            boolean finite = true;
            for (int i = 1; i < NODE_COUNT; i++) {
                Vec3 position = positions[i];
                finite &= Double.isFinite(position.x)
                        && Double.isFinite(position.y)
                        && Double.isFinite(position.z);
                maximumLinkError = Math.max(
                        maximumLinkError,
                        Math.abs(position.distanceTo(positions[i - 1]) - REST_LENGTH)
                );
            }
            double penetration = WormHitboxRig.burrowLeadingBodyPenetrationDepth(entity);
            finite &= Double.isFinite(penetration);
            if (maximumLinkError > 0.05 || penetration > 0.10 || !finite) {
}
            return new BurrowPreview(penetration, maximumLinkError, finite);
        } finally {
            System.arraycopy(savedPositions, 0, positions, 0, NODE_COUNT);
            System.arraycopy(savedPreviousPositions, 0, previousPositions, 0, NODE_COUNT);
            burrowAnchorInitialized = savedAnchorState;
            previousHeading = savedPreviousHeading;
            currentHeading = savedCurrentHeading;
            headingInitialized = savedHeadingInitialized;
            entity.setPos(savedEntityPosition.x, savedEntityPosition.y, savedEntityPosition.z);
        }
    }

    public static Vec3 burrowExitAnchor(
            Vec3 initialAnchor,
            Vec3 initialTail,
            Vec3 initialHead,
            Vec3 currentHead,
            Vec3 exitDirection,
            double progress,
            int nodeIndex
    ) {
        double amount = Math.max(0.0, Math.min(1.0, progress));
        Vec3 horizontalDirection = normalizeDirection(new Vec3(exitDirection.x, 0.0, exitDirection.z));
        Vec3 startTailAxis = normalizeDirection(initialTail.subtract(initialAnchor));
        Vec3 endTailAxis = horizontalDirection.scale(-1.0);
        Vec3 tailAxis = normalizeDirection(startTailAxis.scale(1.0 - amount).add(endTailAxis.scale(amount)));
        Vec3 startHeadAxis = normalizeDirection(initialHead.subtract(initialAnchor));
        Vec3 headAxis = normalizeDirection(
                startHeadAxis.scale(1.0 - amount).add(horizontalDirection.scale(amount))
        );
        double startSpan = initialHead.distanceTo(initialAnchor);
        double span = startSpan + (REST_LENGTH * 4.0 - startSpan) * amount;
        Vec3 anchor = currentHead.subtract(headAxis.scale(span));
        return nodeIndex == 5 ? anchor.add(tailAxis.scale(REST_LENGTH)) : anchor;
    }

    static Vec3 burrowAttackAnchor(Vec3 initialAnchor, double progress) {
        double amount = Math.max(0.0, Math.min(1.0, progress));
        return initialAnchor.add(0.0, BURROW_ATTACK_ANCHOR_RELEASE * amount, 0.0);
    }

    static boolean validateBurrowAttackAnchorPath() {
        Vec3 initialAnchor = new Vec3(0.0, 0.0, 0.0);
        Vec3 initialTail = new Vec3(0.0, -REST_LENGTH, 0.0);
        for (int step = 0; step <= 100; step++) {
            double progress = step / 100.0;
            Vec3 anchor = burrowAttackAnchor(initialAnchor, progress);
            Vec3 tail = burrowAttackAnchor(initialTail, progress);
            if (Math.abs(anchor.distanceTo(tail) - REST_LENGTH) > 1.0E-8
                    || !Double.isFinite(anchor.x + anchor.y + anchor.z + tail.x + tail.y + tail.z)) {
                return false;
            }
            if (step == 0 && (anchor.distanceTo(initialAnchor) > 1.0E-8
                    || tail.distanceTo(initialTail) > 1.0E-8)) {
                return false;
            }
            if (step == 100
                    && Math.abs(anchor.y - BURROW_ATTACK_ANCHOR_RELEASE) > 1.0E-8) {
                return false;
            }
        }
        return burrowAttackAnchor(initialAnchor, -1.0).distanceTo(initialAnchor) < 1.0E-8
                && burrowAttackAnchor(initialAnchor, 2.0).y == BURROW_ATTACK_ANCHOR_RELEASE;
    }

    public static boolean validateBurrowExitAnchorPath() {
        Vec3 initialHead = new Vec3(0.0, 6.0, 0.0);
        Vec3 initialAnchor = new Vec3(0.0, 0.0, 0.0);
        Vec3 initialTail = new Vec3(0.0, -REST_LENGTH, 0.0);
        Vec3 exitDirection = new Vec3(1.0, 0.0, 0.0);
        Vec3 firstAnchor = burrowExitAnchor(
                initialAnchor, initialTail, initialHead, initialHead, exitDirection, 0.0, 4
        );
        Vec3 firstTail = burrowExitAnchor(
                initialAnchor, initialTail, initialHead, initialHead, exitDirection, 0.0, 5
        );
        if (firstAnchor.distanceTo(initialAnchor) > 1.0E-8
                || firstTail.distanceTo(initialTail) > 1.0E-8) {
            return false;
        }
        for (int step = 0; step <= 100; step++) {
            double progress = step / 100.0;
            Vec3 head = initialHead.add(progress * 12.0, progress * 4.0, 0.0);
            Vec3 anchor = burrowExitAnchor(
                    initialAnchor, initialTail, initialHead, head, exitDirection, progress, 4
            );
            Vec3 tail = burrowExitAnchor(
                    initialAnchor, initialTail, initialHead, head, exitDirection, progress, 5
            );
            if (Math.abs(anchor.distanceTo(tail) - REST_LENGTH) > 1.0E-6
                    || !Double.isFinite(anchor.x + anchor.y + anchor.z + tail.x + tail.y + tail.z)) {
                return false;
            }
            if (step == 100
                    && (anchor.distanceTo(head.subtract(exitDirection.scale(REST_LENGTH * 4.0))) > 1.0E-6
                    || tail.distanceTo(head.subtract(exitDirection.scale(REST_LENGTH * 5.0))) > 1.0E-6)) {
                return false;
            }
        }
        return true;
    }

    record BurrowAnchorPair(Vec3 anchor, Vec3 tail) {
    }

    public record BurrowPreview(double penetrationDepth, double maximumLinkError, boolean finite) {
    }

    public double burrowAnchorPenetrationDepth(
            BobbitWormEntity entity,
            Vec3 anchorPosition,
            Vec3 tailPosition,
            double proposedProgress
    ) {
        ensureInitialized(entity);
        Vec3[] savedPositions = positions.clone();
        Vec3[] savedPreviousPositions = previousPositions.clone();
        boolean savedAnchorState = burrowAnchorInitialized;
        double savedProgress = entity.burrowAnchorProgressForPreview();
        try {
            Vec3 head = entity.position();
            positions[0] = head;
            previousPositions[0] = head;
            positions[4] = anchorPosition;
            positions[5] = tailPosition;
            previousPositions[4] = anchorPosition;
            previousPositions[5] = tailPosition;
            burrowAnchorInitialized = true;
            entity.setBurrowAnchorProgressForPreview(proposedProgress);
            WormShellPhysics.solveBurrowConstraints(
                    positions,
                    previousPositions,
                    head,
                    currentHeading,
                    anchorPosition,
                    tailPosition
            );
            return WormHitboxRig.burrowAnchorPenetrationDepth(entity);
        } finally {
            System.arraycopy(savedPositions, 0, positions, 0, NODE_COUNT);
            System.arraycopy(savedPreviousPositions, 0, previousPositions, 0, NODE_COUNT);
            burrowAnchorInitialized = savedAnchorState;
            entity.setBurrowAnchorProgressForPreview(savedProgress);
        }
    }

    public double burrowEntryPenetrationDepth(
            BobbitWormEntity entity,
            Vec3 headPosition,
            Vec3 anchorPosition,
            Vec3 tailPosition
    ) {
        ensureInitialized(entity);
        Vec3[] savedPositions = positions.clone();
        Vec3[] savedPreviousPositions = previousPositions.clone();
        boolean savedAnchorState = burrowAnchorInitialized;
        try {
            positions[0] = headPosition;
            positions[4] = anchorPosition;
            positions[5] = tailPosition;
            previousPositions[0] = headPosition;
            previousPositions[4] = anchorPosition;
            previousPositions[5] = tailPosition;
            burrowAnchorInitialized = true;
            WormShellPhysics.solveBurrowConstraints(
                    positions,
                    previousPositions,
                    headPosition,
                    currentHeading,
                    anchorPosition,
                    tailPosition
            );
            return WormHitboxRig.burrowEntryPenetrationDepth(entity);
        } finally {
            System.arraycopy(savedPositions, 0, positions, 0, NODE_COUNT);
            System.arraycopy(savedPreviousPositions, 0, previousPositions, 0, NODE_COUNT);
            burrowAnchorInitialized = savedAnchorState;
        }
    }

    static boolean validateBurrowHeadingSmoothing() {
        Vec3 current = new Vec3(0.0, 0.0, -1.0);
        Vec3 requested = new Vec3(1.0, 0.0, 0.0);
        Vec3 advanced = approachDirection(current, requested, Math.toRadians(15.0));
        double angle = Math.acos(Math.max(-1.0, Math.min(
                1.0,
                current.normalize().dot(advanced.normalize())
        )));
        Vec3 reversed = approachDirection(
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(-1.0, 0.0, 0.0),
                Math.toRadians(15.0)
        );
        double reverseAngle = Math.acos(Math.max(-1.0, Math.min(1.0, reversed.x)));
        return angle > Math.toRadians(14.0)
                && angle <= Math.toRadians(15.001)
                && reverseAngle > Math.toRadians(14.0)
                && reverseAngle <= Math.toRadians(15.001);
    }

    private static Vec3 approachDirection(Vec3 current, Vec3 requested, double maximumTurn) {
        Vec3 from = normalizeDirection(current);
        Vec3 to = normalizeDirection(requested);
        double dot = Math.max(-1.0, Math.min(1.0, from.dot(to)));
        double angle = Math.acos(dot);
        if (angle <= maximumTurn || angle < 1.0E-7) {
            return to;
        }

        Vec3 axis = from.cross(to);
        if (axis.lengthSqr() < 1.0E-8) {
            Vec3 reference = Math.abs(from.y) < 0.9
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            axis = from.cross(reference);
        }
        axis = axis.normalize();
        Quaternionf rotation = new Quaternionf().rotationAxis(
                (float) maximumTurn,
                (float) axis.x,
                (float) axis.y,
                (float) axis.z
        );
        Vector3f result = rotation.transform(new Vector3f(
                (float) from.x,
                (float) from.y,
                (float) from.z
        ));
        return normalizeDirection(new Vec3(result.x, result.y, result.z));
    }

    public boolean canPlaceBurrowAnchor(
            BobbitWormEntity entity,
            Vec3 anchorPosition,
            Vec3 tailPosition,
            double proposedProgress
    ) {
        ensureInitialized(entity);
        Vec3 oldAnchor = positions[4];
        Vec3 oldTail = positions[5];
        Vec3 oldPreviousAnchor = previousPositions[4];
        Vec3 oldPreviousTail = previousPositions[5];
        boolean oldAnchorState = burrowAnchorInitialized;
        double oldProgress = entity.burrowAnchorProgressForPreview();

        try {
            positions[4] = anchorPosition;
            positions[5] = tailPosition;
            previousPositions[4] = anchorPosition;
            previousPositions[5] = tailPosition;
            burrowAnchorInitialized = true;
            entity.setBurrowAnchorProgressForPreview(proposedProgress);
            return WormHitboxRig.isBurrowAnchorClear(entity);
        } finally {
            positions[4] = oldAnchor;
            positions[5] = oldTail;
            previousPositions[4] = oldPreviousAnchor;
            previousPositions[5] = oldPreviousTail;
            burrowAnchorInitialized = oldAnchorState;
            entity.setBurrowAnchorProgressForPreview(oldProgress);
        }
    }

    public boolean isBurrowAnchorActive() {
        return burrowAnchorInitialized;
    }

    private static Vec3 quadraticBezier(Vec3 start, Vec3 control, Vec3 end, double amount) {
        double t = Math.max(0.0, Math.min(1.0, amount));
        double inverse = 1.0 - t;
        return start.scale(inverse * inverse)
                .add(control.scale(2.0 * inverse * t))
                .add(end.scale(t * t));
    }

    private static float clampBlend(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    public static double mandibleTuckAngle(String name, double tuckBlend, double closeBlend) {
        double side = "jaw_l".equals(name) ? 1.0 : "jaw_r".equals(name) ? -1.0 : 0.0;
        if (side == 0.0) {
            return 0.0;
        }
        double tuck = clampBlend((float) tuckBlend);
        double close = clampBlend((float) closeBlend);
        return side * (Math.toRadians(58.0) * tuck + Math.toRadians(27.0) * close);
    }

    public static double maxillaTuckAngle(String name, double tuckBlend) {
        double side = "max_l".equals(name) ? 1.0 : "max_r".equals(name) ? -1.0 : 0.0;
        return side * Math.toRadians(52.0) * clampBlend((float) tuckBlend);
    }

    private static double lerp(double start, double end, double amount) {
        return start + (end - start) * Math.max(0.0, Math.min(1.0, amount));
    }

    public void applyContact(BobbitWormEntity entity, int nodeIndex, Vec3 correction) {
        applyContact(entity, nodeIndex, correction, 0.0);
    }

    public void applyContact(BobbitWormEntity entity, int nodeIndex, Vec3 correction, double compliance) {
        int index = Math.max(0, Math.min(NODE_COUNT - 1, nodeIndex));
        if (burrowAnchorInitialized && (index == 4 || index == 5)) {
            return;
        }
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
            joint.target = target;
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
        private Vec3 target = Vec3.ZERO;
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
        tag.putFloat("jt", currentJawTuckBlend);
        tag.putFloat("jc", currentJawCloseBlend);
        tag.putFloat("mt", currentMaxillaTuckBlend);
        tag.putBoolean("br", entity.isInBurrow());
        return tag;
    }

    public void readSyncData(CompoundTag tag) {
        if (tag == null || tag.isEmpty() || tag.equals(lastClientTag)) {
            return;
        }

        boolean initialSync = lastClientTag == null;
        float synchronizedBlend = Math.max(0.0F, Math.min(1.0F, tag.getFloat("cb")));
        boolean synchronizedCrawling = synchronizedBlend > 1.0E-6F;
        boolean synchronizedBurrowed = tag.getBoolean("br");
        float synchronizedJawTuck = clampBlend(tag.getFloat("jt"));
        float synchronizedJawClose = clampBlend(tag.getFloat("jc"));
        float synchronizedMaxillaTuck = clampBlend(tag.getFloat("mt"));
        previousJawTuckBlend = initialSync ? synchronizedJawTuck : currentJawTuckBlend;
        previousJawCloseBlend = initialSync ? synchronizedJawClose : currentJawCloseBlend;
        previousMaxillaTuckBlend = initialSync ? synchronizedMaxillaTuck : currentMaxillaTuckBlend;
        currentJawTuckBlend = synchronizedJawTuck;
        currentJawCloseBlend = synchronizedJawClose;
        currentMaxillaTuckBlend = synchronizedMaxillaTuck;
        for (int i = 1; i < NODE_COUNT; i++) {
            Vec3 synchronizedOffset = new Vec3(
                    tag.getDouble("x" + i),
                    tag.getDouble("y" + i),
                    tag.getDouble("z" + i)
            );
            previousOffsets[i] = initialSync || (!synchronizedCrawling && !synchronizedBurrowed)
                    ? synchronizedOffset
                    : currentOffsets[i];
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
        Vec3 synchronizedHeading = directionForMode(new Vec3(
                tag.getDouble("hx"),
                tag.getDouble("hy"),
                tag.getDouble("hz")
        ), synchronizedCrawling || synchronizedBurrowed);
        previousHeading = initialSync || (!synchronizedCrawling && !synchronizedBurrowed)
                ? synchronizedHeading
                : currentHeading;
        currentHeading = synchronizedHeading;
        headingInitialized = true;
        previousCrawlBlend = initialSync || !synchronizedCrawling ? synchronizedBlend : currentCrawlBlend;
        currentCrawlBlend = synchronizedBlend;
        lastClientTag = tag.copy();
    }

    public Vec3 renderHeading(float partialTick) {
        return smoothDirection(previousHeading, currentHeading, partialTick);
    }

    static Vec3 tailFirstEntryHead(Vec3 mouth) {
        return mouth;
    }

    static Vec3 tailFirstEntryAnchor(Vec3 mouth, int depth) {
        return mouth.add(0.0, -REST_LENGTH * depth, 0.0);
    }

    static BurrowAnchorPair interpolateBurrowEntryAnchors(
            Vec3 initialAnchor,
            Vec3 initialTail,
            Vec3 targetAnchor,
            Vec3 targetTail,
            double progress
    ) {
        double amount = Math.max(0.0, Math.min(1.0, progress));
        Vec3 initialAxis = normalizeDirection(initialAnchor.subtract(initialTail));
        Vec3 targetAxis = normalizeDirection(targetAnchor.subtract(targetTail));
        Vec3 axis = interpolateDirection(initialAxis, targetAxis, amount);
        Vec3 initialCenter = initialAnchor.add(initialTail).scale(0.5);
        Vec3 targetCenter = targetAnchor.add(targetTail).scale(0.5);
        Vec3 center = initialCenter.lerp(targetCenter, amount);
        Vec3 halfLink = axis.scale(REST_LENGTH * 0.5);
        return new BurrowAnchorPair(center.add(halfLink), center.subtract(halfLink));
    }

    private static Vec3 interpolateDirection(Vec3 from, Vec3 to, double progress) {
        Vec3 start = normalizeDirection(from);
        Vec3 end = normalizeDirection(to);
        double dot = Math.max(-1.0, Math.min(1.0, start.dot(end)));
        if (dot > 0.9995) {
            return normalizeDirection(start.lerp(end, progress));
        }

        Vec3 rotationAxis = start.cross(end);
        double angle;
        if (rotationAxis.lengthSqr() < 1.0E-8) {
            Vec3 reference = Math.abs(start.y) < 0.9
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            rotationAxis = normalizeDirection(start.cross(reference));
            angle = Math.PI * progress;
        } else {
            rotationAxis = rotationAxis.normalize();
            angle = Math.acos(dot) * progress;
        }

        return normalizeDirection(
                start.scale(Math.cos(angle))
                        .add(rotationAxis.cross(start).scale(Math.sin(angle)))
        );
    }

    static Vec3[] straightBurrowChain(Vec3 head, Vec3 tail) {
        Vec3[] chain = new Vec3[NODE_COUNT];
        for (int i = 0; i < NODE_COUNT; i++) {
            chain[i] = head.lerp(tail, (double) i / (NODE_COUNT - 1));
        }
        return chain;
    }

    public String compactNodePositions(BobbitWormEntity entity) {
        ensureInitialized(entity);
        positions[0] = entity.position();
        StringBuilder result = new StringBuilder(160);
        for (int i = 0; i < NODE_COUNT; i++) {
            if (i > 0) result.append(';');
            Vec3 position = positions[i];
            result.append(String.format(
                    java.util.Locale.ROOT,
                    "%.3f,%.3f,%.3f",
                    position.x,
                    position.y,
                    position.z
            ));
        }
        return result.toString();
    }

    public String diagnosticSnapshot(BobbitWormEntity entity) {
        ensureInitialized(entity);
        positions[0] = entity.position();
        StringBuilder result = new StringBuilder(3600);
        result.append("N=");
        for (int i = 0; i < NODE_COUNT; i++) {
            if (i > 0) result.append(';');
            Vec3 velocity = i == 0 ? entity.getDeltaMovement()
                    : positions[i].subtract(previousPositions[i]);
            Vec3 acceleration = diagnosticHistoryInitialized
                    ? velocity.subtract(diagnosticLastVelocities[i]) : Vec3.ZERO;
            Vec3 jerk = diagnosticHistoryInitialized
                    ? acceleration.subtract(diagnosticLastAccelerations[i]) : Vec3.ZERO;
            result.append(i).append(':')
                    .append(formatDiagnosticVector(positions[i])).append('@')
                    .append(formatDiagnosticVector(velocity)).append('^')
                    .append(formatDiagnosticVector(acceleration)).append('~')
                    .append(formatDiagnosticVector(jerk));
            diagnosticLastVelocities[i] = velocity;
            diagnosticLastAccelerations[i] = acceleration;
        }
        diagnosticHistoryInitialized = true;

        result.append(" L=");
        for (int i = 1; i < NODE_COUNT; i++) {
            if (i > 1) result.append(';');
            double length = positions[i].distanceTo(positions[i - 1]);
            result.append(i - 1).append(':')
                    .append(number(length)).append('/')
                    .append(number(length - REST_LENGTH));
        }

        result.append(" B=");
        for (int i = 1; i < NODE_COUNT - 1; i++) {
            if (i > 1) result.append(';');
            Vec3 incoming = positions[i].subtract(positions[i - 1]);
            Vec3 outgoing = positions[i + 1].subtract(positions[i]);
            double angle = incoming.lengthSqr() < 1.0E-10 || outgoing.lengthSqr() < 1.0E-10
                    ? 0.0
                    : Math.toDegrees(Math.acos(clampDiagnostic(
                            incoming.normalize().dot(outgoing.normalize()), -1.0, 1.0)));
            result.append(i).append(':').append(number(angle));
        }

        result.append(" H=").append(formatDiagnosticVector(previousHeading))
                .append('>').append(formatDiagnosticVector(currentHeading)).append(" HQ=");
        appendDiagnosticQuaternion(result, headRotation(entity, 1.0F));

        String[] bones = {"head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"};
        result.append(" S=");
        for (int i = 0; i < bones.length; i++) {
            if (i > 0) result.append(';');
            SegmentPose pose = poseForBone(entity, bones[i], 1.0F);
            result.append(bones[i]).append('@')
                    .append(formatDiagnosticVector(pose.start())).append('>')
                    .append(formatDiagnosticVector(pose.end())).append(':');
            appendDiagnosticQuaternion(result, pose.rotation());
        }

        result.append(" J=");
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            if (i > 0) result.append(';');
            SpringJoint joint = springJoints[i];
            result.append(i).append(':')
                    .append(formatDiagnosticVector(joint.target)).append('/')
                    .append(formatDiagnosticVector(joint.angle)).append('@')
                    .append(formatDiagnosticVector(joint.velocity));
        }

        String[] attachments = {
                "feel_1_mid", "feel_1_tip", "feel_2_mid", "feel_2_tip",
                "feel_3_mid", "feel_3_tip", "tail_tip",
                "jaw_l", "jaw_r", "max_l", "max_r"
        };
        result.append(" A=");
        for (int i = 0; i < attachments.length; i++) {
            if (i > 0) result.append(';');
            result.append(attachments[i]).append(':')
                    .append(formatDiagnosticVector(appendageRotation(attachments[i], entity, 1.0F)));
        }

        result.append(" M=").append(number(currentCrawlBlend)).append(',')
                .append(number(currentJawTuckBlend)).append(',')
                .append(number(currentJawCloseBlend)).append(',')
                .append(number(currentMaxillaTuckBlend));
        return result.toString();
    }

    public boolean shouldLogRenderTick(int tick) {
        if (lastDiagnosticRenderTick == tick) return false;
        lastDiagnosticRenderTick = tick;
        return true;
    }

    public String renderDiagnosticSnapshot(BobbitWormEntity entity, float partialTick) {
        StringBuilder result = new StringBuilder(3600);
        Vec3 renderPosition = entity.getPosition(partialTick);
        Quaternionf head = headRotation(entity, partialTick);
        Quaternionf inverseHead = new Quaternionf(head).conjugate();
        Vec3 bodyOrigin = renderPosition.add(rotate(new Vec3(0.0, -55.5 / 16.0, 0.0), head));
        result.append("partial=").append(number(partialTick))
                .append(" pos=").append(formatDiagnosticVector(renderPosition))
                .append(" body=").append(formatDiagnosticVector(bodyOrigin)).append(" headQ=");
        appendDiagnosticQuaternion(result, head);

        result.append(" N=");
        for (int i = 0; i < NODE_COUNT; i++) {
            if (i > 0) result.append(';');
            Vec3 node = nodePosition(entity, i, partialTick);
            result.append(i).append(':').append(formatDiagnosticVector(node))
                    .append('@').append(formatDiagnosticVector(node.subtract(renderPosition)));
        }

        String[] bones = {"head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"};
        result.append(" B=");
        for (int i = 0; i < bones.length; i++) {
            if (i > 0) result.append(';');
            SegmentPose pose = poseForBone(entity, bones[i], partialTick);
            Vec3 localOffset = rotate(pose.start().subtract(bodyOrigin), inverseHead).scale(16.0);
            Quaternionf localRotation = new Quaternionf(inverseHead).mul(pose.rotation());
            result.append(bones[i]).append('@')
                    .append(formatDiagnosticVector(pose.start())).append('>')
                    .append(formatDiagnosticVector(pose.end())).append("|o=")
                    .append(formatDiagnosticVector(localOffset)).append("|w=");
            appendDiagnosticQuaternion(result, pose.rotation());
            result.append("|l=");
            appendDiagnosticQuaternion(result, localRotation);
        }

        result.append(" J=");
        for (int i = 0; i < SPRING_JOINT_COUNT; i++) {
            if (i > 0) result.append(';');
            Vec3 rendered = previousSpringAngles[i].lerp(currentSpringAngles[i], partialTick);
            result.append(i).append(':')
                    .append(formatDiagnosticVector(previousSpringAngles[i])).append('>')
                    .append(formatDiagnosticVector(currentSpringAngles[i])).append('@')
                    .append(formatDiagnosticVector(rendered));
        }

        String[] attachments = {
                "feel_1_mid", "feel_1_tip", "feel_2_mid", "feel_2_tip",
                "feel_3_mid", "feel_3_tip", "tail_tip",
                "jaw_l", "jaw_r", "max_l", "max_r"
        };
        result.append(" A=");
        for (int i = 0; i < attachments.length; i++) {
            if (i > 0) result.append(';');
            result.append(attachments[i]).append(':')
                    .append(formatDiagnosticVector(appendageRotation(attachments[i], entity, partialTick)));
        }

        result.append(" HD=").append(formatDiagnosticVector(previousHeading))
                .append('>').append(formatDiagnosticVector(currentHeading))
                .append(" blend=").append(number(previousCrawlBlend))
                .append('>').append(number(currentCrawlBlend));
        return result.toString();
    }

    static String diagnosticNodeSnapshot(Vec3[] positions, Vec3[] previousPositions) {
        StringBuilder nodes = new StringBuilder();
        StringBuilder links = new StringBuilder();
        for (int i = 0; i < positions.length; i++) {
            if (i > 0) {
                nodes.append(';');
                links.append(';');
                Vec3 link = positions[i].subtract(positions[i - 1]);
                links.append(i - 1).append(':').append(number(link.length()))
                        .append('/').append(number(link.length() - REST_LENGTH));
            }
            nodes.append(i).append(':').append(formatDiagnosticVector(positions[i]))
                    .append('@').append(formatDiagnosticVector(positions[i].subtract(previousPositions[i])));
        }
        return "nodes=[pos@velocity " + nodes + "] links=[length/error " + links + "]";
    }

    private static double clampDiagnostic(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static String number(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }

    private static void appendDiagnosticQuaternion(StringBuilder output, Quaternionf value) {
        output.append(String.format(java.util.Locale.ROOT, "%.5f,%.5f,%.5f,%.5f",
                value.x, value.y, value.z, value.w));
    }

    private static String formatDiagnosticVector(Vec3 value) {
        return String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f",
                value.x, value.y, value.z);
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
        Vec3 forward = directionForMode(entity.getLookAngle(), entity.isCrawling());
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
        Quaternionf rotation = rotationFromForward(direction);
        Vec3 nextLink = nodePosition(entity, 0, partialTick)
                .subtract(nodePosition(entity, 1, partialTick));
        return applyTurnBank(rotation, direction, turnBankRadians(direction, nextLink));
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
        Vec3 direction = directionForMode(entity.getLookAngle(), entity.isCrawling());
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
        Quaternionf rotation = rotationFromForward(forward);
        Vec3 incoming = index == 0
                ? currentHeading
                : nodePosition(entity, index - 1, partialTick).subtract(start);
        rotation = applyTurnBank(rotation, forward, turnBankRadians(incoming, forward));
        if (index == 4) {
            double braceAngle = Math.toRadians(37.5) * entity.burrowAttackAnchorBlend();
            if (braceAngle > 1.0E-5) {
                rotation.mul(new Quaternionf().rotationX((float) braceAngle));
            }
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

        double jawTuck = entity.level().isClientSide
                ? lerp(previousJawTuckBlend, currentJawTuckBlend, partialTick)
                : currentJawTuckBlend;
        double jawClose = entity.level().isClientSide
                ? lerp(previousJawCloseBlend, currentJawCloseBlend, partialTick)
                : currentJawCloseBlend;
        double maxillaTuck = entity.level().isClientSide
                ? lerp(previousMaxillaTuckBlend, currentMaxillaTuckBlend, partialTick)
                : currentMaxillaTuckBlend;

        if ("jaw_l".equals(name) || "jaw_r".equals(name)) {
            return new Vec3(
                    mandibleTuckAngle(name, jawTuck, jawClose),
                    0.0,
                    0.0
            );
        }
        if ("max_l".equals(name) || "max_r".equals(name)) {
            return new Vec3(maxillaTuckAngle(name, maxillaTuck), 0.0, 0.0);
        }

        return Vec3.ZERO;
    }

    public static double turnBankRadians(Vec3 incoming, Vec3 outgoing) {
        Vec3 first = horizontalDirection(incoming);
        Vec3 second = horizontalDirection(outgoing);
        double dot = Math.max(-1.0, Math.min(1.0, first.dot(second)));
        double signedTurn = Math.atan2(
                first.z * second.x - first.x * second.z,
                dot
        );
        double bank = -signedTurn * TURN_BANK_GAIN;
        return Math.max(-MAX_TURN_BANK_ANGLE, Math.min(MAX_TURN_BANK_ANGLE, bank));
    }

    public static double maximumTurnBankRadians() {
        return MAX_TURN_BANK_ANGLE;
    }

    static Vec3 directionForMode(Vec3 direction, boolean crawling) {
        return crawling ? normalizeDirection(direction) : horizontalDirection(direction);
    }

    private static Vec3 horizontalDirection(Vec3 value) {
        Vec3 horizontal = new Vec3(value.x, 0.0, value.z);
        return horizontal.lengthSqr() < 1.0E-8
                ? new Vec3(0.0, 0.0, -1.0)
                : horizontal.normalize();
    }

    private static Quaternionf applyTurnBank(
            Quaternionf baseRotation,
            Vec3 forward,
            double bankRadians
    ) {
        if (!Double.isFinite(bankRadians) || Math.abs(bankRadians) < 1.0E-6) {
            return new Quaternionf(baseRotation);
        }
        Vec3 axis = normalizeDirection(forward);
        Quaternionf bank = new Quaternionf().rotationAxis(
                (float) bankRadians,
                (float) axis.x,
                (float) axis.y,
                (float) axis.z
        );
        return bank.mul(new Quaternionf(baseRotation));
    }

    public static Quaternionf bellyUpRotation(Vec3 forward, double blend) {
        return rotationFromForward(forward);
    }

    public static Vec3 dorsalDirection(Vec3 forward, double blend) {
        return rotate(MODEL_DORSAL_AXIS, bellyUpRotation(forward, blend));
    }

    public static Quaternionf rotationFromForward(Vec3 forward) {
        Vec3 safe = normalizeDirection(forward);
        Quaternionf alignment = new Quaternionf().rotationTo(
                new Vector3f(0.0F, 1.0F, 0.0F),
                new Vector3f((float) safe.x, (float) safe.y, (float) safe.z)
        );

        Vec3 desiredUp = new Vec3(0.0, 1.0, 0.0)
                .subtract(safe.scale(safe.y));
        if (desiredUp.lengthSqr() < 1.0E-8) {
            Vec3 fallback = Math.abs(safe.z) < 0.9
                    ? new Vec3(0.0, 0.0, 1.0)
                    : new Vec3(1.0, 0.0, 0.0);
            desiredUp = fallback.subtract(safe.scale(fallback.dot(safe)));
        }
        desiredUp = desiredUp.normalize();

        Vec3 currentUp = rotate(MODEL_DORSAL_AXIS, alignment);
        currentUp = currentUp.subtract(safe.scale(currentUp.dot(safe)));
        if (currentUp.lengthSqr() < 1.0E-8) {
            return alignment;
        }
        currentUp = currentUp.normalize();

        double twistAngle = Math.atan2(
                safe.dot(currentUp.cross(desiredUp)),
                Math.max(-1.0, Math.min(1.0, currentUp.dot(desiredUp)))
        );
        Quaternionf twist = new Quaternionf().rotationAxis(
                (float) twistAngle,
                (float) safe.x,
                (float) safe.y,
                (float) safe.z
        );
        return twist.mul(alignment);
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
