package com.xine.wompwomp;

public final class WormCrawlController {
    private static final double VERTICAL_GAIN = 0.22;
    private static final double MAX_UPWARD_SPEED = 0.055;
    private static final double MAX_DOWNWARD_SPEED = 0.040;
    private static final double VERTICAL_DEAD_ZONE = 0.001;
    private static final double MAX_TERRAIN_PITCH = Math.toRadians(45.0);
    private static final double MAX_ANTICIPATION_PITCH = Math.toRadians(30.0);

    private WormCrawlController() {
    }

    public static double verticalHoldVelocity(double currentY, double floorAnchorY) {
        if (!Double.isFinite(currentY) || !Double.isFinite(floorAnchorY)) {
            return 0.0;
        }
        double error = floorAnchorY - currentY;
        if (Math.abs(error) <= VERTICAL_DEAD_ZONE) {
            return 0.0;
        }
        return clamp(error * VERTICAL_GAIN, -MAX_DOWNWARD_SPEED, MAX_UPWARD_SPEED);
    }

    public static double leadFloorAnchorY(double currentAnchorY, double aheadAnchorY, double lookAhead) {
        if (!Double.isFinite(currentAnchorY) || !Double.isFinite(aheadAnchorY)) {
            return currentAnchorY;
        }
        double riseAhead = aheadAnchorY - currentAnchorY;
        if (riseAhead <= 0.0) {
            return currentAnchorY;
        }
        double maximumLead = Math.tan(MAX_ANTICIPATION_PITCH) * Math.max(0.0, lookAhead);
        return currentAnchorY + Math.min(riseAhead, maximumLead);
    }

    public static double terrainPitchRadians(
            double currentSurfaceY,
            double targetSurfaceY,
            double horizontalDistance
    ) {
        if (!Double.isFinite(currentSurfaceY) || !Double.isFinite(targetSurfaceY)) {
            return 0.0;
        }
        return clamp(
                Math.atan2(targetSurfaceY - currentSurfaceY, Math.max(0.25, horizontalDistance)),
                -MAX_TERRAIN_PITCH,
                MAX_TERRAIN_PITCH
        );
    }

    public static double maximumVerticalSpeed() {
        return MAX_UPWARD_SPEED;
    }

    public static double maximumDownwardSpeed() {
        return MAX_DOWNWARD_SPEED;
    }

    public static double maximumTerrainPitchRadians() {
        return MAX_TERRAIN_PITCH;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
