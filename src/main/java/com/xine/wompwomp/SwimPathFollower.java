package com.xine.wompwomp;

import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class SwimPathFollower {
    private static final double PROGRESS_BACKTRACK_TOLERANCE = 0.35;
    private static final double END_DISTANCE = 0.85;

    private final List<Vec3> path;
    private final double[] cumulative;

    public SwimPathFollower(List<Vec3> path) {
        this.path = List.copyOf(path);
        this.cumulative = cumulativeLengths(this.path);
    }

    public Sample advance(
            Vec3 position,
            int currentSegment,
            double currentProgress,
            double lookAheadDistance
    ) {
        if (this.path.size() < 2) {
            return new Sample(position, 0, 0.0, true);
        }
        return advance(this.path, this.cumulative, position,
                currentSegment, currentProgress, lookAheadDistance);
    }

    static Sample advance(
            List<Vec3> path,
            Vec3 position,
            int currentSegment,
            double currentProgress,
            double lookAheadDistance
    ) {
        if (path == null || path.size() < 2) {
            return new Sample(position, 0, 0.0, true);
        }
        return advance(path, cumulativeLengths(path), position,
                currentSegment, currentProgress, lookAheadDistance);
    }

    private static Sample advance(
            List<Vec3> path,
            double[] cumulative,
            Vec3 position,
            int currentSegment,
            double currentProgress,
            double lookAheadDistance
    ) {
        double totalLength = cumulative[cumulative.length - 1];
        int lastSegment = path.size() - 2;
        int startSegment = Math.max(0, Math.min(lastSegment, currentSegment));
        int firstCandidate = Math.max(0, startSegment - 1);
        int lastCandidate = Math.min(lastSegment, startSegment + 4);

        Projection nearest = findNearestForwardProjection(
                path,
                cumulative,
                position,
                currentProgress,
                firstCandidate,
                lastCandidate
        );
        if (nearest == null) {
            nearest = findNearestForwardProjection(
                    path,
                    cumulative,
                    position,
                    currentProgress,
                    startSegment,
                    lastSegment
            );
        }

        double progress = currentProgress;
        int segment = startSegment;
        if (nearest != null) {
            progress = Math.max(currentProgress, nearest.distanceAlongPath());
            segment = nearest.segmentIndex();
        }
        progress = Math.max(0.0, Math.min(totalLength, progress));

        double remaining = totalLength - progress;
        Vec3 target = pointAtDistance(path, cumulative,
                Math.min(totalLength, progress + Math.max(0.1, lookAheadDistance)));
        return new Sample(target, segment, progress, remaining <= END_DISTANCE);
    }

    private static Projection findNearestForwardProjection(
            List<Vec3> path,
            double[] cumulative,
            Vec3 position,
            double currentProgress,
            int firstSegment,
            int lastSegment
    ) {
        Projection best = null;
        double bestDistanceSqr = Double.POSITIVE_INFINITY;

        for (int i = firstSegment; i <= lastSegment; i++) {
            Vec3 start = path.get(i);
            Vec3 end = path.get(i + 1);
            Vec3 delta = end.subtract(start);
            double lengthSqr = delta.lengthSqr();
            double length = Math.sqrt(lengthSqr);
            if (length < 1.0E-8) {
                continue;
            }

            double along = Math.max(0.0, Math.min(1.0,
                    position.subtract(start).dot(delta) / lengthSqr));
            double distanceAlong = cumulative[i] + along * length;
            if (distanceAlong < currentProgress - PROGRESS_BACKTRACK_TOLERANCE) {
                continue;
            }

            Vec3 projected = start.add(delta.scale(along));
            double distanceSqr = position.distanceToSqr(projected);
            if (distanceSqr < bestDistanceSqr) {
                bestDistanceSqr = distanceSqr;
                best = new Projection(i, distanceAlong);
            }
        }
        return best;
    }

    private static Vec3 pointAtDistance(List<Vec3> path, double[] cumulative, double distance) {
        for (int i = 0; i < path.size() - 1; i++) {
            double segmentStart = cumulative[i];
            double segmentEnd = cumulative[i + 1];
            if (distance <= segmentEnd || i == path.size() - 2) {
                double length = segmentEnd - segmentStart;
                if (length < 1.0E-8) {
                    return path.get(i + 1);
                }
                double amount = Math.max(0.0, Math.min(1.0, (distance - segmentStart) / length));
                return path.get(i).lerp(path.get(i + 1), amount);
            }
        }
        return path.get(path.size() - 1);
    }

    private static double[] cumulativeLengths(List<Vec3> path) {
        double[] result = new double[path.size()];
        for (int i = 1; i < path.size(); i++) {
            result[i] = result[i - 1] + path.get(i - 1).distanceTo(path.get(i));
        }
        return result;
    }

    private record Projection(int segmentIndex, double distanceAlongPath) {
    }

    public record Sample(
            Vec3 lookAheadTarget,
            int segmentIndex,
            double progress,
            boolean complete
    ) {
    }
}
