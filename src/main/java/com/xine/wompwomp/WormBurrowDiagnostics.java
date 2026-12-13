package com.xine.wompwomp;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

public final class WormBurrowDiagnostics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "[WORM_DIAG]";
    private static final String PATH_PREFIX = "[WORM_PATH]";

    private WormBurrowDiagnostics() {
    }

    public static void event(BobbitWormEntity entity, String path, String details) {
        if (entity == null || entity.level().isClientSide) return;
        LOGGER.info("{} EVENT path={} uuid={} tick={} state={} details={}",
                PREFIX, path, entity.getUUID(), entity.tickCount, entity.diagnosticState(), details);
    }

    public static void path(BobbitWormEntity entity) {
        if (entity == null || entity.level().isClientSide || !entity.isAlive()) return;
        LOGGER.info(
                "{} t={} u={} m={} r={},{} P={}",
                PATH_PREFIX,
                entity.tickCount,
                entity.getUUID(),
                entity.diagnosticMotionMode(),
                String.format(java.util.Locale.ROOT, "%.1f", entity.getYRot()),
                String.format(java.util.Locale.ROOT, "%.1f", entity.getXRot()),
                entity.motion().compactNodePositions(entity)
        );
    }

    public static void worldEvent(ServerLevel level, BlockPos position, String details) {
        if (level == null) return;
        LOGGER.info("{} WORLD dimension={} pos={} details={}",
                PREFIX, level.dimension().location(), position, details);
    }
}
