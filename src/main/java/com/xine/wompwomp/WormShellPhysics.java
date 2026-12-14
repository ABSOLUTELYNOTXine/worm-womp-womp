package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

public final class WormShellPhysics {
    private static final int CONSTRAINT_PASSES = 12;
    private static final int CRAWL_CONSTRAINT_PASSES = 24;
    private static final double MAX_NODE_VELOCITY = 0.24;
    private static final double MAX_BEND_ANGLE = Math.toRadians(105.0);
    private static final double BURROW_BEND_ANGLE = Math.toRadians(55.0);
    private static final double BURROW_HEAD_BEND_ANGLE = Math.toRadians(78.0);
    private static final double BURROW_ENTRY_CURVE_SLACK = 0.42;
    static final double MAX_HEAD_SHELL_BEND_ANGLE = Math.toRadians(95.0);

    private WormShellPhysics() {
    }

    public static void advance(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 heading,
            boolean swimming,
            double speed,
            long tick,
            double phaseOffset
    ) {
        advance(null, positions, previousPositions, head, heading, swimming, 0.0, speed, tick, phaseOffset);
    }

    public static void advance(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 heading,
            boolean swimming,
            boolean crawling,
            double speed,
            long tick,
            double phaseOffset
    ) {
        advance(null, positions, previousPositions, head, heading, swimming,
                crawling ? 1.0 : 0.0, speed, tick, phaseOffset);
    }

    public static void advance(
            BobbitWormEntity entity,
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 heading,
            boolean swimming,
            double crawlBlend,
            double speed,
            long tick,
            double phaseOffset
    ) {
        advance(entity, positions, previousPositions, head, heading, swimming, crawlBlend,
                speed, tick, phaseOffset, 1.0, 1.0);
    }

    public static void advance(
            BobbitWormEntity entity,
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 heading,
            boolean swimming,
            double crawlBlend,
            double speed,
            long tick,
            double phaseOffset,
            double gaitFrequencyScale,
            double gaitAmplitudeScale
    ) {
        if (positions == null || previousPositions == null
                || positions.length != WormMotion.NODE_COUNT
                || previousPositions.length != WormMotion.NODE_COUNT) {
            throw new IllegalArgumentException("Shell physics requires exactly six current and previous nodes");
        }

        Vec3 forward = normalizeOr(heading, new Vec3(0.0, 0.0, -1.0));
        positions[0] = head;
        previousPositions[0] = head;

        double activity = clamp(speed / 0.105, 0.0, 1.0);
        double crawl = clamp(crawlBlend, 0.0, 1.0);
        double damping = lerp(swimming ? 0.91 : 0.82, 0.86, crawl);
        double swimmingWave = swimming ? 0.0045 + activity * 0.0065 : 0.00012;
        double crawlingWave = 0.018 + activity * 0.014;
        double baseWave = lerp(swimmingWave, crawlingWave, crawl)
                * clamp(gaitAmplitudeScale, 0.80, 1.20);
        double frequency = lerp(0.105, 0.19, crawl)
                * clamp(gaitFrequencyScale, 0.80, 1.20);
        double phaseSpacing = lerp(0.74, 1.06, crawl);

        for (int i = 1; i < positions.length; i++) {
            Vec3 current = positions[i];
            if (swimming) {
                current = new Vec3(current.x, head.y, current.z);
                previousPositions[i] = new Vec3(previousPositions[i].x, head.y, previousPositions[i].z);
            }
            Vec3 tangent = normalizeOr(positions[i - 1].subtract(current), forward);
            Vec3 referenceUp = Math.abs(tangent.y) > 0.92
                    ? new Vec3(1.0, 0.0, 0.0)
                    : new Vec3(0.0, 1.0, 0.0);
            Vec3 lateral = tangent.cross(referenceUp);
            if (lateral.lengthSqr() < 1.0E-8) {
                lateral = new Vec3(1.0, 0.0, 0.0);
            } else {
                lateral = lateral.normalize();
            }
            Vec3 vertical = normalizeOr(lateral.cross(tangent), new Vec3(0.0, 1.0, 0.0));

            Vec3 velocity = clampVector(current.subtract(previousPositions[i]).scale(damping), MAX_NODE_VELOCITY);
            previousPositions[i] = current;

            double progress = (double) i / (positions.length - 1);
            double envelope = 0.25 + progress * 0.75;
            double phase = tick * frequency - i * phaseSpacing + phaseOffset;
            double lateralDrive = Math.sin(phase) * baseWave * envelope;
            double crawlVertical = Math.max(0.0, Math.sin(phase * 0.78 + 1.15)) * baseWave * 0.20;
            double verticalDrive = swimming ? 0.0 : crawlVertical * envelope;
            Vec3 next = current
                    .add(velocity)
                    .add(lateral.scale(lateralDrive))
                    .add(vertical.scale(verticalDrive));
            positions[i] = swimming ? new Vec3(next.x, head.y, next.z) : next;
        }

        double blend = clamp(crawlBlend, 0.0, 1.0);
        double[] floorTargets = blend > 1.0E-6 && entity != null
                ? sampleSeafloorSupport(entity, positions)
                : null;
        solveShellConstraints(
                positions,
                previousPositions,
                head,
                forward,
                floorTargets,
                blend
        );
    }

    static void solveShellConstraints(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 forward,
            double[] floorTargets,
            double crawlBlend
    ) {
        int passes = floorTargets == null ? CONSTRAINT_PASSES : CRAWL_CONSTRAINT_PASSES;
        for (int pass = 0; pass < passes; pass++) {
            positions[0] = head;
            solveLinkDistances(positions, previousPositions, forward);
            solveHeadLinkLimit(positions, previousPositions, head, forward);
            solveBendLimits(positions, previousPositions, forward);
            if (floorTargets != null) {
                applySeafloorSupport(positions, previousPositions, floorTargets, crawlBlend);
            }
        }
        positions[0] = head;
    }

    static void solveBurrowConstraints(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 forward,
            Vec3 anchor,
            Vec3 tail
    ) {
        solveBurrowConstraints(null, positions, previousPositions, head, forward, anchor, tail);
    }

    static void solveBurrowConstraints(
            BobbitWormEntity entity,
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 forward,
            Vec3 anchor,
            Vec3 tail
    ) {
        if (positions.length != WormMotion.NODE_COUNT
                || previousPositions.length != WormMotion.NODE_COUNT) {
            throw new IllegalArgumentException("Burrow physics requires the complete articulated chain");
        }

        double pinnedSpan = head.distanceTo(anchor);
        double maximumReach = WormMotion.REST_LENGTH * 4.0;
        if (pinnedSpan >= maximumReach - 0.12
                && pinnedSpan <= maximumReach + 1.0E-6) {
            Vec3[] nearStraight = restingBurrowChain(
                    head,
                    anchor,
                    tail,
                    positions[1].subtract(head)
            );
            if (nearStraight != null) {
                Vec3 rearDirection = normalizeOr(
                        nearStraight[1].subtract(head),
                        forward.scale(-1.0)
                );
                double headAngle = Math.acos(clamp(
                        forward.scale(-1.0).dot(rearDirection),
                        -1.0,
                        1.0
                ));
                if (headAngle <= BURROW_HEAD_BEND_ANGLE + 1.0E-6) {
                    positions[0] = head;
                    previousPositions[0] = head;
                    positions[4] = anchor;
                    previousPositions[4] = anchor;
                    positions[5] = tail;
                    previousPositions[5] = tail;
                    for (int i = 1; i <= 3; i++) {
                        applyBurrowNodeCorrection(
                                positions,
                                previousPositions,
                                i,
                                nearStraight[i]
                        );
                    }
                    return;
                }
            }
        }

        boolean traceEnabled = entity != null && !entity.level().isClientSide && entity.isInBurrow();
        StringBuilder trace = traceEnabled ? new StringBuilder(12000) : null;
        boolean anomalous = false;

        for (int pass = 0; pass < 20; pass++) {
            positions[0] = head;
            positions[4] = anchor;
            positions[5] = tail;
            previousPositions[0] = head;
            previousPositions[4] = anchor;
            previousPositions[5] = tail;

            Vec3[] before = traceEnabled ? positions.clone() : null;
            Vec3 previousDirection = null;
            for (int i = 1; i <= 4; i++) {
                Vec3 fallback = i == 1 ? forward.scale(-1.0) : previousDirection;
                Vec3 candidate = normalizeOr(
                        positions[i].subtract(positions[i - 1]),
                        fallback
                );
                Vec3 direction = i == 1
                        ? constrainDirectionToCone(
                                forward.scale(-1.0),
                                candidate,
                                BURROW_HEAD_BEND_ANGLE
                        )
                        : limitBurrowBend(previousDirection, candidate);
                Vec3 corrected = positions[i - 1].add(
                        direction.scale(WormMotion.REST_LENGTH)
                );
                applyBurrowNodeCorrection(positions, previousPositions, i, corrected);
                previousDirection = direction;
            }
            if (traceEnabled) {
                appendSolverStage(trace, pass, 'F', before, positions);
                anomalous |= maximumLinkError(positions) > 0.035;
                before = positions.clone();
            }

            positions[4] = anchor;
            previousPositions[4] = anchor;
            positions[5] = tail;
            previousPositions[5] = tail;
            Vec3 previousReverseDirection = null;
            for (int i = 3; i >= 1; i--) {
                Vec3 fallback = previousReverseDirection == null
                        ? forward
                        : previousReverseDirection;
                Vec3 candidate = normalizeOr(
                        positions[i].subtract(positions[i + 1]),
                        fallback
                );
                Vec3 direction = previousReverseDirection == null
                        ? candidate
                        : limitBurrowBend(previousReverseDirection, candidate);
                Vec3 corrected = positions[i + 1].add(
                        direction.scale(WormMotion.REST_LENGTH)
                );
                applyBurrowNodeCorrection(positions, previousPositions, i, corrected);
                previousReverseDirection = direction;
            }

            positions[0] = head;
            previousPositions[0] = head;
            positions[4] = anchor;
            previousPositions[4] = anchor;
            positions[5] = tail;
            previousPositions[5] = tail;

            if (traceEnabled) {
                appendSolverStage(trace, pass, 'R', before, positions);
                anomalous |= maximumLinkError(positions) > 0.035;
            }

            if (maximumLinkError(positions) <= 0.004
                    && maximumBurrowBendError(positions) <= 1.0E-5
                    && maximumBurrowHeadBendError(positions, forward) <= 1.0E-5) {
                break;
            }
        }

        if (anomalous) {
            WormBurrowDiagnostics.solver(entity, "BURROW", trace.toString());
        }
    }

    static Vec3[] restingBurrowChain(
            Vec3 head,
            Vec3 anchor,
            Vec3 tail,
            Vec3 sideHint
    ) {
        Vec3[] chain = new Vec3[WormMotion.NODE_COUNT];
        chain[0] = head;
        chain[4] = anchor;
        chain[5] = tail;

        double linkLength = WormMotion.REST_LENGTH;
        double totalReach = linkLength * 4.0;
        Vec3 chord = anchor.subtract(head);
        double chordLength = chord.length();
        if (chordLength >= totalReach - 1.0E-7) {
            for (int i = 1; i < 4; i++) {
                chain[i] = head.lerp(anchor, i / 4.0);
            }
            return chain;
        }
        if (chordLength < 1.0E-7) {
            return null;
        }

        double minimumReach = burrowArcReach(BURROW_BEND_ANGLE, linkLength);
        if (chordLength < minimumReach - 1.0E-6) {
            return null;
        }

        double low = 0.0;
        double high = BURROW_BEND_ANGLE;
        for (int iteration = 0; iteration < 64; iteration++) {
            double angle = (low + high) * 0.5;
            double reach = burrowArcReach(angle, linkLength);
            if (reach > chordLength) {
                low = angle;
            } else {
                high = angle;
            }
        }

        double stepAngle = (low + high) * 0.5;
        double radius = linkLength / (2.0 * Math.sin(stepAngle * 0.5));
        Vec3 forward = chord.scale(1.0 / chordLength);
        Vec3 side = sideHint.subtract(forward.scale(sideHint.dot(forward)));
        if (side.lengthSqr() < 1.0E-8) {
            Vec3 reference = Math.abs(forward.y) < 0.92
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            side = reference.subtract(forward.scale(reference.dot(forward)));
        }
        side = normalizeOr(side, new Vec3(1.0, 0.0, 0.0));

        Vec3 center = head.lerp(anchor, 0.5)
                .subtract(side.scale(radius * Math.cos(stepAngle * 2.0)));
        double startAngle = Math.PI * 0.5 + stepAngle * 2.0;
        for (int i = 1; i < 4; i++) {
            double angle = startAngle - stepAngle * i;
            Vec3 offset = forward.scale(Math.cos(angle) * radius)
                    .add(side.scale(Math.sin(angle) * radius));
            chain[i] = center.add(offset);
        }
        return chain;
    }

    private static double burrowArcReach(double stepAngle, double linkLength) {
        if (stepAngle < 1.0E-8) {
            return linkLength * 4.0;
        }
        double radius = linkLength / (2.0 * Math.sin(stepAngle * 0.5));
        return 2.0 * radius * Math.sin(stepAngle * 2.0);
    }

    private static void applyBurrowNodeCorrection(
            Vec3[] positions,
            Vec3[] previousPositions,
            int index,
            Vec3 corrected
    ) {
        Vec3 correction = corrected.subtract(positions[index]);
        positions[index] = corrected;
        previousPositions[index] = previousPositions[index].add(correction);
    }

    private static double maximumBurrowBendError(Vec3[] positions) {
        double maximum = 0.0;
        for (int i = 1; i <= 3; i++) {
            Vec3 incoming = normalizeOr(
                    positions[i].subtract(positions[i - 1]),
                    new Vec3(0.0, 0.0, 1.0)
            );
            Vec3 outgoing = normalizeOr(
                    positions[i + 1].subtract(positions[i]),
                    incoming
            );
            double angle = Math.acos(clamp(incoming.dot(outgoing), -1.0, 1.0));
            maximum = Math.max(maximum, angle - BURROW_BEND_ANGLE);
        }
        return Math.max(0.0, maximum);
    }

    private static double maximumBurrowHeadBendError(Vec3[] positions, Vec3 forward) {
        Vec3 rearDirection = normalizeOr(
                positions[1].subtract(positions[0]),
                forward.scale(-1.0)
        );
        double angle = Math.acos(clamp(
                forward.scale(-1.0).dot(rearDirection),
                -1.0,
                1.0
        ));
        return Math.max(0.0, angle - BURROW_HEAD_BEND_ANGLE);
    }

    static boolean validateBurrowRestingPose() {
        Vec3 mouth = new Vec3(12.5, 64.0, -8.5);
        Vec3 anchor = mouth.add(0.0, -4.0 * WormMotion.REST_LENGTH, 0.0);
        Vec3 tail = mouth.add(0.0, -5.0 * WormMotion.REST_LENGTH, 0.0);
        double[] headOffsets = {0.0, -1.10, -1.50};
        Vec3 sideHint = new Vec3(1.0, 0.0, 0.0);

        for (double headOffset : headOffsets) {
            Vec3 head = mouth.add(0.0, headOffset, 0.0);
            Vec3[] positions = restingBurrowChain(head, anchor, tail, sideHint);
            if (positions == null) {
                return false;
            }
            Vec3[] previousPositions = positions.clone();
            Vec3 forward = normalizeOr(
                    head.subtract(positions[1]),
                    new Vec3(0.0, 1.0, 0.0)
            );
            solveBurrowConstraints(
                    positions,
                    previousPositions,
                    head,
                    forward,
                    anchor,
                    tail
            );
            if (maximumLinkError(positions) > 0.002
                    || maximumBurrowBendError(positions) > 1.0E-5
                    || maximumBurrowHeadBendError(positions, forward) > 1.0E-5
                    || positions[4].distanceToSqr(anchor) > 1.0E-10
                    || positions[5].distanceToSqr(tail) > 1.0E-10) {
                return false;
            }
        }
        return true;
    }

    static boolean validateBurrowEntryConstraintPath() {
        Vec3 mouth = new Vec3(12.5, 64.0, -8.5);
        Vec3 heading = new Vec3(1.0, 0.0, 0.0);
        Vec3 initialHead = mouth.add(heading.scale(WormMotion.REST_LENGTH * 5.0));
        Vec3 initialAnchor = mouth.add(heading.scale(WormMotion.REST_LENGTH));
        Vec3 initialTail = mouth;
        Vec3 targetAnchor = WormMotion.tailFirstEntryAnchor(mouth, WormMotion.NODE_COUNT - 2);
        Vec3 targetTail = WormMotion.tailFirstEntryAnchor(mouth, WormMotion.NODE_COUNT - 1);
        Vec3[] positions = WormMotion.straightBurrowChain(initialHead, initialTail);
        Vec3[] previousPositions = positions.clone();

        for (int stage = 0; stage < WormMotion.NODE_COUNT - 1; stage++) {
            for (int tick = 1; tick <= 30; tick++) {
                double rawProgress = tick / 30.0;
                double easedProgress = rawProgress * rawProgress * rawProgress
                        * (rawProgress * (rawProgress * 6.0 - 15.0) + 10.0);
                double progress = (stage + easedProgress) / (WormMotion.NODE_COUNT - 1);
                Vec3 head = initialHead.lerp(mouth, progress);
                WormMotion.BurrowAnchorPair entryAnchors =
                        WormMotion.interpolateBurrowEntryAnchors(
                                initialAnchor,
                                initialTail,
                                targetAnchor,
                                targetTail,
                                progress
                        );
                Vec3 anchor = entryAnchors.anchor();
                Vec3 tail = entryAnchors.tail();
                Vec3 forward = normalizeOr(
                        heading.scale(1.0 - progress).add(0.0, progress, 0.0),
                        heading
                );

                positions[0] = head;
                previousPositions[0] = head;
                positions[4] = anchor;
                previousPositions[4] = anchor;
                positions[5] = tail;
                previousPositions[5] = tail;

                Vec3 control = mouth.add(forward.scale(0.45)).add(0.0, 0.28, 0.0);
                for (int i = 1; i <= 3; i++) {
                    Vec3 current = positions[i];
                    Vec3 velocity = current.subtract(previousPositions[i]).scale(0.60);
                    previousPositions[i] = current;
                    double sample = i / 4.0;
                    Vec3 target = quadraticBezier(head, control, anchor, sample);
                    double springStrength = 0.30 + sample * 0.04;
                    positions[i] = current.add(velocity)
                            .add(target.subtract(current).scale(springStrength));
                }

                for (int pass = 0; pass < 4; pass++) {
                    solveBurrowConstraints(
                            positions,
                            previousPositions,
                            head,
                            forward,
                            anchor,
                            tail
                    );
                }

                double rearLinkError = Math.abs(anchor.distanceTo(tail) - WormMotion.REST_LENGTH);
                double linkError = maximumLinkError(positions);
                double bendError = maximumBurrowBendError(positions);
                double headBendError = maximumBurrowHeadBendError(positions, forward);
                if (rearLinkError > 1.0E-6
                        || linkError > 0.015
                        || bendError > Math.toRadians(0.15)
                        || headBendError > Math.toRadians(0.15)) {
                    System.out.printf(
                            java.util.Locale.ROOT,
                            "BURROW_ENTRY_VALIDATION_FAIL stage=%d tick=%d progress=%.5f rear=%.6f link=%.6f bendErrorDeg=%.5f headErrorDeg=%.5f nodes=%s%n",
                            stage,
                            tick,
                            progress,
                            rearLinkError,
                            linkError,
                            Math.toDegrees(bendError),
                            Math.toDegrees(headBendError),
                            WormMotion.diagnosticNodeSnapshot(positions, previousPositions)
                    );
                    return false;
                }
            }
        }
        return true;
    }

    private static void appendSolverStage(
            StringBuilder trace,
            int pass,
            char stage,
            Vec3[] before,
            Vec3[] after
    ) {
        trace.append(pass).append(stage).append("L=");
        for (int i = 1; i < after.length; i++) {
            if (i > 1) trace.append(',');
            double length = after[i].distanceTo(after[i - 1]);
            trace.append(String.format(java.util.Locale.ROOT, "%.3f", length));
        }
        trace.append("C=");
        boolean first = true;
        for (int i = 0; i < after.length; i++) {
            Vec3 correction = after[i].subtract(before[i]);
            if (correction.lengthSqr() < 1.0E-8) continue;
            if (!first) trace.append(',');
            first = false;
            trace.append(i).append(':')
                    .append(String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f",
                            correction.x, correction.y, correction.z));
        }
        trace.append(';');
    }

    private static double maximumLinkError(Vec3[] positions) {
        double maximum = 0.0;
        for (int i = 1; i < positions.length; i++) {
            maximum = Math.max(maximum,
                    Math.abs(positions[i].distanceTo(positions[i - 1]) - WormMotion.REST_LENGTH));
        }
        return maximum;
    }

    private static void solveBurrowHeadLinkLimit(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 forward
    ) {
        Vec3 rearDirection = positions[1].subtract(head);
        Vec3 limitedRearDirection = constrainDirectionToCone(
                forward.scale(-1.0),
                rearDirection,
                BURROW_HEAD_BEND_ANGLE
        );
        Vec3 correctedPosition = head.add(
                limitedRearDirection.scale(WormMotion.REST_LENGTH)
        );
        Vec3 correction = correctedPosition.subtract(positions[1]);
        positions[1] = correctedPosition;
        previousPositions[1] = previousPositions[1].add(correction);
    }

    private static void solveBurrowLinkDistances(Vec3[] positions, Vec3[] previousPositions, Vec3 forward) {
        for (int i = 1; i <= 4; i++) {
            Vec3 delta = positions[i].subtract(positions[i - 1]);
            double distance = delta.length();
            Vec3 direction = normalizeOr(delta,
                    i == 1 ? forward.scale(-1.0) : positions[i - 1].subtract(positions[i - 2]));
            double error = distance - WormMotion.REST_LENGTH;
            if (Math.abs(error) < 1.0E-7) continue;
            if (i == 1) {
                Vec3 correction = direction.scale(-error);
                positions[i] = positions[i].add(correction);
                previousPositions[i] = previousPositions[i].add(correction);
            } else if (i == 4) {
                Vec3 correction = direction.scale(error);
                positions[i - 1] = positions[i - 1].add(correction);
                previousPositions[i - 1] = previousPositions[i - 1].add(correction);
            } else {
                Vec3 correction = direction.scale(error * 0.5);
                positions[i - 1] = positions[i - 1].add(correction);
                previousPositions[i - 1] = previousPositions[i - 1].add(correction);
                Vec3 opposite = correction.scale(-1.0);
                positions[i] = positions[i].add(opposite);
                previousPositions[i] = previousPositions[i].add(opposite);
            }
        }
    }

    private static void solveBurrowBendLimits(Vec3[] positions, Vec3[] previousPositions, Vec3 forward) {
        for (int i = 2; i <= 4; i++) {
            Vec3 previousDirection = normalizeOr(
                    positions[i - 1].subtract(positions[i - 2]), forward.scale(-1.0));
            Vec3 direction = normalizeOr(
                    positions[i].subtract(positions[i - 1]), previousDirection);
            Vec3 limitedDirection = limitBurrowBend(previousDirection, direction);
            if (i == 4) {
                Vec3 corrected = positions[i].subtract(limitedDirection.scale(WormMotion.REST_LENGTH));
                Vec3 correction = corrected.subtract(positions[i - 1]);
                positions[i - 1] = corrected;
                previousPositions[i - 1] = previousPositions[i - 1].add(correction);
            } else {
                Vec3 corrected = positions[i - 1].add(limitedDirection.scale(WormMotion.REST_LENGTH));
                Vec3 correction = corrected.subtract(positions[i]);
                positions[i] = corrected;
                previousPositions[i] = previousPositions[i].add(correction);
            }
        }
    }

    static Vec3 tailFirstEntryHeadTarget(
            Vec3 mouth,
            Vec3 heading,
            Vec3 initialHead,
            int stage,
            double progress
    ) {
        int finalStage = WormMotion.NODE_COUNT - 2;
        int safeStage = Math.max(0, Math.min(finalStage, stage));
        double t = clamp(progress, 0.0, 1.0);
        Vec3 direction = normalizeOr(
                new Vec3(heading.x, 0.0, heading.z),
                new Vec3(0.0, 0.0, -1.0)
        );
        double chainLength = WormMotion.REST_LENGTH * finalStage;
        double curvedSpan = chainLength - BURROW_ENTRY_CURVE_SLACK;
        double anchorDepth = clamp(
                safeStage + t - 1.0,
                0.0,
                finalStage
        ) * WormMotion.REST_LENGTH;
        double horizontalDistance = Math.sqrt(Math.max(
                0.0,
                curvedSpan * curvedSpan - anchorDepth * anchorDepth
        ));

        if (safeStage == 0) {
            double initialDistance = Math.max(
                    curvedSpan,
                    initialHead.subtract(mouth).dot(direction)
            );
            horizontalDistance = lerp(initialDistance, curvedSpan, t);
        }

        double verticalProgress = safeStage == finalStage ? t : 0.0;
        return new Vec3(
                mouth.x + direction.x * horizontalDistance,
                lerp(initialHead.y, mouth.y, verticalProgress),
                mouth.z + direction.z * horizontalDistance
        );
    }

    static boolean validateTailFirstEntryPath() {
        Vec3 mouth = Vec3.ZERO;
        Vec3 heading = new Vec3(1.0, 0.0, 0.0);
        double segmentLength = WormMotion.REST_LENGTH;
        double chainLength = segmentLength * (WormMotion.NODE_COUNT - 2);
        double curvedSpan = chainLength - BURROW_ENTRY_CURVE_SLACK;
        Vec3 initialHead = heading.scale(segmentLength * (WormMotion.NODE_COUNT - 1));

        for (int stage = 0; stage < WormMotion.NODE_COUNT - 1; stage++) {
            for (int step = 0; step <= 10; step++) {
                double progress = step / 10.0;
                Vec3 head = tailFirstEntryHeadTarget(mouth, heading, initialHead, stage, progress);
                Vec3 anchor;
                if (stage == 0) {
                    anchor = heading.scale(segmentLength * (1.0 - progress));
                } else {
                    double depth = (stage + progress - 1.0) * segmentLength;
                    anchor = mouth.add(0.0, -depth, 0.0);
                }
                double expectedSpan = stage == 0
                        ? lerp(chainLength, curvedSpan, progress)
                        : Math.max(curvedSpan, anchor.distanceTo(mouth));
                if (Math.abs(head.distanceTo(anchor) - expectedSpan) > 1.0E-5) {
                    return false;
                }
            }
        }
        Vec3 finalHead = tailFirstEntryHeadTarget(
                mouth, heading, initialHead, WormMotion.NODE_COUNT - 2, 1.0
        );
        return finalHead.distanceTo(mouth) < 1.0E-6;
    }

    private static Vec3 limitBurrowBend(Vec3 previousDirection, Vec3 candidateDirection) {
        Vec3 previous = normalizeOr(previousDirection, new Vec3(0.0, 0.0, 1.0));
        Vec3 candidate = normalizeOr(candidateDirection, previous);
        double dot = clamp(previous.dot(candidate), -1.0, 1.0);
        double minimumDot = Math.cos(BURROW_BEND_ANGLE);
        if (dot >= minimumDot) {
            return candidate;
        }
        Vec3 perpendicular = candidate.subtract(previous.scale(dot));
        if (perpendicular.lengthSqr() < 1.0E-8) {
            Vec3 reference = Math.abs(previous.y) < 0.9
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            perpendicular = previous.cross(reference);
        }
        return normalizeOr(
                previous.scale(minimumDot)
                        .add(perpendicular.normalize().scale(Math.sin(BURROW_BEND_ANGLE))),
                previous
        );
    }

    static boolean validateBurrowBendMath() {
        Vec3 previous = new Vec3(1.0, 0.0, 0.0);
        Vec3 reversed = new Vec3(-1.0, 0.02, 0.0);
        Vec3 limited = limitBurrowBend(previous, reversed);
        double angle = Math.acos(clamp(previous.normalize().dot(limited.normalize()), -1.0, 1.0));
        return Math.abs(angle - BURROW_BEND_ANGLE) < 1.0E-6
                && Math.abs(limited.length() - 1.0) < 1.0E-6;
    }

    static Vec3 quadraticBezier(
            Vec3 start,
            Vec3 control,
            Vec3 end,
            double amount
    ) {
        double t = clamp(amount, 0.0, 1.0);
        double inverse = 1.0 - t;
        return start.scale(inverse * inverse)
                .add(control.scale(2.0 * inverse * t))
                .add(end.scale(t * t));
    }

    static boolean validateBurrowAnchorMath() {
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previous = new Vec3[WormMotion.NODE_COUNT];
        Vec3 head = new Vec3(0.0, 0.0, 0.0);
        Vec3 anchor = new Vec3(0.0, -4.0 * WormMotion.REST_LENGTH, 0.0);
        Vec3 tail = anchor.add(0.0, -WormMotion.REST_LENGTH, 0.0);
        for (int i = 0; i < positions.length; i++) {
            double fraction = i / 5.0;
            positions[i] = head.lerp(tail, fraction)
                    .add(Math.sin(i * 0.7) * 0.16, 0.0, Math.cos(i * 0.4) * 0.12);
            previous[i] = positions[i];
        }
        positions[4] = anchor;
        positions[5] = tail;
        solveBurrowConstraints(
                positions,
                previous,
                head,
                new Vec3(0.0, 1.0, 0.0),
                anchor,
                tail
        );
        if (positions[4].distanceToSqr(anchor) > 1.0E-10
                || positions[5].distanceToSqr(tail) > 1.0E-10) {
            return false;
        }
        for (int i = 1; i < positions.length; i++) {
            if (Math.abs(positions[i].distanceTo(positions[i - 1]) - WormMotion.REST_LENGTH) > 0.025) {
                return false;
            }
        }
        return true;
    }

    private static double[] sampleSeafloorSupport(
            BobbitWormEntity entity,
            Vec3[] positions
    ) {
        double[] targets = new double[positions.length];
        java.util.Arrays.fill(targets, Double.NaN);
        java.util.Map<Long, Double> sampledColumns = new java.util.HashMap<>();
        for (int i = 1; i < positions.length; i++) {
            Vec3 current = positions[i];
            Vec3 tangent = positions[i - 1].subtract(current);
            Vec3 horizontalTangent = new Vec3(tangent.x, 0.0, tangent.z);
            if (horizontalTangent.lengthSqr() < 1.0E-8) {
                horizontalTangent = new Vec3(0.0, 0.0, -1.0);
            } else {
                horizontalTangent = horizontalTangent.normalize();
            }
            Vec3 side = new Vec3(-horizontalTangent.z, 0.0, horizontalTangent.x);
            Vec3[] probes = {
                    current,
                    current.add(side.scale(1.05)),
                    current.subtract(side.scale(1.05)),
                    current.add(horizontalTangent.scale(0.78)),
                    current.subtract(horizontalTangent.scale(0.78))
            };

            double highestSupport = Double.NaN;
            for (Vec3 probe : probes) {
                int blockX = (int) Math.floor(probe.x);
                int blockZ = (int) Math.floor(probe.z);
                long key = ((long) blockX << 32) ^ (blockZ & 0xFFFFFFFFL);
                Double sampled = sampledColumns.get(key);
                if (sampled == null) {
                    sampled = WormSeafloorPathfinder.findSupportAnchorY(
                            entity, probe.x, probe.z, current.y, 3.0
                    );
                    sampledColumns.put(key, sampled);
                }
                if (Double.isFinite(sampled)
                        && (!Double.isFinite(highestSupport) || sampled > highestSupport)) {
                    highestSupport = sampled;
                }
            }
            targets[i] = highestSupport;
        }
        return targets;
    }

    private static double[] sampleFloorSupport(BobbitWormEntity entity, Vec3[] positions) {
        double[] targets = new double[positions.length];
        java.util.Arrays.fill(targets, Double.NaN);
        for (int i = 1; i < positions.length; i++) {
            Vec3 current = positions[i];
            targets[i] = WormSeafloorPathfinder.findSupportAnchorY(
                    entity,
                    current.x,
                    current.z,
                    current.y,
                    2.6
            );
        }
        return targets;
    }

    private static void applySeafloorSupport(
            Vec3[] positions,
            Vec3[] previousPositions,
            double[] floorTargets,
            double crawlBlend
    ) {
        for (int i = 1; i < positions.length; i++) {
            Vec3 current = positions[i];
            Vec3 supported = applyFloorSupport(current, floorTargets[i], crawlBlend);
            Vec3 correction = supported.subtract(current);
            positions[i] = supported;
            Vec3 previous = previousPositions[i].add(correction);
            if (correction.y > 0.0) {
                previous = new Vec3(previous.x, Math.min(previous.y, supported.y), previous.z);
            }
            previousPositions[i] = previous;
        }
    }

    private static void solveHeadLinkLimit(
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 head,
            Vec3 forward
    ) {
        Vec3 rearDirection = positions[1].subtract(head);
        Vec3 limitedRearDirection = constrainDirectionToCone(
                forward.scale(-1.0),
                rearDirection,
                MAX_HEAD_SHELL_BEND_ANGLE
        );
        Vec3 correctedPosition = head.add(limitedRearDirection.scale(WormMotion.REST_LENGTH));
        Vec3 correction = correctedPosition.subtract(positions[1]);
        positions[1] = correctedPosition;
        previousPositions[1] = previousPositions[1].add(correction);
    }

    static boolean validateConstraintProjectionVelocity() {
        Vec3 head = Vec3.ZERO;
        Vec3[] positions = new Vec3[WormMotion.NODE_COUNT];
        Vec3[] previous = new Vec3[WormMotion.NODE_COUNT];
        for (int i = 0; i < positions.length; i++) {
            positions[i] = new Vec3(i * WormMotion.REST_LENGTH + (i == 2 ? 0.34 : 0.0),
                    Math.sin(i * 0.8) * 0.42, Math.cos(i * 0.55) * 0.31);
            previous[i] = positions[i].subtract(new Vec3(0.012 * i, -0.006 * i, 0.004 * i));
        }
        positions[0] = head;
        previous[0] = head;
        Vec3[] before = new Vec3[positions.length];
        for (int i = 1; i < positions.length; i++) before[i] = positions[i].subtract(previous[i]);
        solveShellConstraints(positions, previous, head, new Vec3(1.0, 0.0, 0.0), null, 0.0);
        for (int i = 1; i < positions.length; i++) {
            if (positions[i].subtract(previous[i]).distanceTo(before[i]) > 1.0E-6) return false;
        }
        return true;
    }

    private static double lerp(double start, double end, double amount) {
        return start + (end - start) * clamp(amount, 0.0, 1.0);
    }

    static Vec3 applyFloorSupport(Vec3 position, double targetY, double crawlBlend) {
        double blend = clamp(crawlBlend, 0.0, 1.0);
        if (!Double.isFinite(targetY) || blend <= 1.0E-6) {
            return position;
        }
        double error = targetY - position.y;
        double correction = clamp(error, -0.0015, 0.30) * blend;
        return position.add(0.0, correction, 0.0);
    }

    static Vec3 constrainDirectionToCone(Vec3 axis, Vec3 candidate, double maximumAngle) {
        Vec3 normalizedAxis = normalizeOr(axis, new Vec3(0.0, 0.0, -1.0));
        Vec3 normalizedCandidate = normalizeOr(candidate, normalizedAxis);
        double angleLimit = clamp(maximumAngle, 0.0, Math.PI);
        double minimumDot = Math.cos(angleLimit);
        double dot = clamp(normalizedAxis.dot(normalizedCandidate), -1.0, 1.0);
        if (dot >= minimumDot) {
            return normalizedCandidate;
        }

        Vec3 perpendicular = normalizedCandidate.subtract(normalizedAxis.scale(dot));
        if (perpendicular.lengthSqr() < 1.0E-8) {
            Vec3 reference = Math.abs(normalizedAxis.y) < 0.9
                    ? new Vec3(0.0, 1.0, 0.0)
                    : new Vec3(1.0, 0.0, 0.0);
            perpendicular = normalizedAxis.cross(reference);
        }

        return normalizeOr(
                normalizedAxis.scale(minimumDot)
                        .add(perpendicular.normalize().scale(Math.sin(angleLimit))),
                normalizedAxis
        );
    }

    private static void solveLinkDistances(Vec3[] positions, Vec3[] previousPositions, Vec3 forward) {
        for (int i = 1; i < positions.length; i++) {
            Vec3 delta = positions[i].subtract(positions[i - 1]);
            double distance = delta.length();
            Vec3 direction = normalizeOr(delta,
                    i == 1 ? forward.scale(-1.0) : positions[i - 1].subtract(positions[i - 2]));
            double error = distance - WormMotion.REST_LENGTH;
            if (i == 1) {
                Vec3 correction = direction.scale(-error);
                positions[i] = positions[i].add(correction);
                previousPositions[i] = previousPositions[i].add(correction);
            } else {
                Vec3 correction = direction.scale(error * 0.5);
                positions[i - 1] = positions[i - 1].add(correction);
                previousPositions[i - 1] = previousPositions[i - 1].add(correction);
                Vec3 opposite = correction.scale(-1.0);
                positions[i] = positions[i].add(opposite);
                previousPositions[i] = previousPositions[i].add(opposite);
            }
        }
    }

    private static void solveBendLimits(Vec3[] positions, Vec3[] previousPositions, Vec3 forward) {
        for (int i = 2; i < positions.length; i++) {
            Vec3 previousDirection = normalizeOr(
                    positions[i - 1].subtract(positions[i - 2]), forward.scale(-1.0));
            Vec3 direction = normalizeOr(
                    positions[i].subtract(positions[i - 1]), previousDirection);
            Vec3 limitedDirection = limitBend(previousDirection, direction);
            Vec3 corrected = positions[i - 1].add(limitedDirection.scale(WormMotion.REST_LENGTH));
            Vec3 correction = corrected.subtract(positions[i]);
            positions[i] = corrected;
            previousPositions[i] = previousPositions[i].add(correction);
        }
    }

    private static Vec3 limitBend(Vec3 previousDirection, Vec3 candidateDirection) {
        Vec3 previous = normalizeOr(previousDirection, new Vec3(0.0, 0.0, 1.0));
        Vec3 candidate = normalizeOr(candidateDirection, previous);
        double dot = clamp(previous.dot(candidate), -1.0, 1.0);
        double minimumDot = Math.cos(MAX_BEND_ANGLE);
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
        return normalizeOr(
                previous.scale(minimumDot).add(perpendicular.normalize().scale(Math.sin(MAX_BEND_ANGLE))),
                previous
        );
    }

    private static Vec3 clampVector(Vec3 value, double maximumLength) {
        double length = value.length();
        if (!Double.isFinite(length) || length < 1.0E-8) {
            return Vec3.ZERO;
        }
        return length > maximumLength ? value.scale(maximumLength / length) : value;
    }

    private static Vec3 normalizeOr(Vec3 value, Vec3 fallback) {
        return value.lengthSqr() < 1.0E-8 ? fallback.normalize() : value.normalize();
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
