package com.xine.wompwomp;

import java.util.UUID;

public record WormIndividuality(
        double swimSpeedScale, double crawlSpeedScale,
        double swimTurnRateScale, double crawlTurnRateScale, double turnAccelerationScale,
        double swimLookAhead, double crawlLookAhead,
        double gaitFrequencyScale, double gaitAmplitudeScale, double gaitPhase,
        double turnBiasDegrees, double radiusScale,
        int initialDelayTicks, int initialRouteSequence, int preferredCourseDirection
) {
    public static WormIndividuality from(UUID uuid) {
        if (uuid == null) throw new IllegalArgumentException("Movement profile requires an entity UUID");
        return new WormIndividuality(
                range(uuid, 0x243F6A8885A308D3L, 0.88, 1.12),
                range(uuid, 0x13198A2E03707344L, 0.88, 1.12),
                range(uuid, 0xA4093822299F31D0L, 0.78, 1.22),
                range(uuid, 0x082EFA98EC4E6C89L, 0.80, 1.20),
                range(uuid, 0x452821E638D01377L, 0.82, 1.20),
                range(uuid, 0xBE5466CF34E90C6CL, 2.45, 3.35),
                range(uuid, 0xC0AC29B7C97C50DDL, 1.55, 2.20),
                range(uuid, 0x3F84D5B5B5470917L, 0.86, 1.16),
                range(uuid, 0x9216D5D98979FB1BL, 0.88, 1.12),
                range(uuid, 0xD1310BA698DFB5ACL, 0.0, Math.PI * 2.0),
                range(uuid, 0x2FFD72DBD01ADFB7L, -7.0, 7.0),
                range(uuid, 0xB8E1AFED6A267E96L, 0.88, 1.14),
                (int) Math.floor(range(uuid, 0xBA7C9045F12C7F99L, 0.0, 36.999)),
                (int) Math.floor(range(uuid, 0x24A19947B3916CF7L, 0.0, 7.0)),
                range(uuid, 0x0801F2E2858EFC16L, 0.0, 1.0) < 0.5 ? -1 : 1
        );
    }

    private static double range(UUID uuid, long salt, double minimum, double maximum) {
        long value = uuid.getMostSignificantBits()
                ^ Long.rotateLeft(uuid.getLeastSignificantBits(), 23)
                ^ salt;
        value += 0x9E3779B97F4A7C15L;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        value ^= value >>> 31;
        double unit = (value >>> 11) * 0x1.0p-53;
        return minimum + (maximum - minimum) * unit;
    }
}
