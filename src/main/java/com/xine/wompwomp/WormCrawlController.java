package com.xine.wompwomp;

public final class WormCrawlController {
    private static final double VERTICAL_GAIN = 0.22;
    private static final double MAX_VERTICAL_SPEED = 0.055;
    private static final double VERTICAL_DEAD_ZONE = 0.001;

    private WormCrawlController() {
    }

    public static double verticalHoldVelocity(double currentY, double floorAnchorY) {
        if (!Double.isFinite(currentY) || !Double.isFinite(floorAnchorY)) return 0.0;
        double error = floorAnchorY - currentY;
        if (Math.abs(error) <= VERTICAL_DEAD_ZONE) return 0.0;
        return Math.max(-MAX_VERTICAL_SPEED, Math.min(MAX_VERTICAL_SPEED, error * VERTICAL_GAIN));
    }

    public static double maximumVerticalSpeed() {
        return MAX_VERTICAL_SPEED;
    }
}
