package com.xine.wompwomp;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class WormBurrowDiagnostics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "[WORM_DIAG]";
    private static final String PATH_PREFIX = "[WORM_PATH]";
    private static final String RENDER_PREFIX = "[WORM_RENDER]";
    private static final String HITBOX_PREFIX = "[WORM_HITBOX]";
    private static final String CONTACT_PREFIX = "[WORM_CONTACT]";
    private static final String SOLVER_PREFIX = "[WORM_SOLVER]";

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
                "{} t={} gt={} u={} m={} pos={} vel={} look={} rot={},{} box={} world={} state={} motion={}",
                PATH_PREFIX,
                entity.tickCount,
                entity.level().getGameTime(),
                entity.getUUID(),
                entity.diagnosticMotionMode(),
                formatVector(entity.position()),
                formatVector(entity.getDeltaMovement()),
                formatVector(entity.getLookAngle()),
                number(entity.getYRot()),
                number(entity.getXRot()),
                formatBounds(entity.getBoundingBox()),
                environmentSnapshot(entity),
                entity.diagnosticState(),
                entity.motion().diagnosticSnapshot(entity)
        );
    }

    public static void render(BobbitWormEntity entity, float partialTick) {
        if (entity == null || !entity.level().isClientSide || !entity.isAlive()) return;
        if (!entity.motion().shouldLogRenderTick(entity.tickCount)) return;
        LOGGER.info("{} t={} u={} data={}",
                RENDER_PREFIX, entity.tickCount, entity.getUUID(),
                entity.motion().renderDiagnosticSnapshot(entity, partialTick));
        LOGGER.info("{} t={} u={} data={}",
                HITBOX_PREFIX, entity.tickCount, entity.getUUID(),
                WormHitboxRig.diagnosticSnapshot(entity, partialTick));
    }

    public static void contact(BobbitWormEntity entity, String type, String details) {
        if (entity == null || entity.level().isClientSide) return;
        LOGGER.info("{} t={} u={} mode={} type={} {}",
                CONTACT_PREFIX, entity.tickCount, entity.getUUID(),
                entity.diagnosticMotionMode(), type, details);
    }

    public static void solver(BobbitWormEntity entity, String type, String trace) {
        if (entity == null || entity.level().isClientSide || trace == null || trace.isEmpty()) return;
        LOGGER.info("{} t={} u={} mode={} type={} trace={}",
                SOLVER_PREFIX, entity.tickCount, entity.getUUID(),
                entity.diagnosticMotionMode(), type, trace);
    }

    public static void worldEvent(ServerLevel level, BlockPos position, String details) {
        if (level == null) return;
        LOGGER.info("{} WORLD dimension={} pos={} details={}",
                PREFIX, level.dimension().location(), position, details);
    }

    public static String formatVector(Vec3 value) {
        if (value == null) return "null";
        return String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", value.x, value.y, value.z);
    }

    public static String formatBounds(AABB bounds) {
        if (bounds == null) return "null";
        return String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%.3f,%.3f",
                bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ);
    }

    private static String number(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }

    private static String environmentSnapshot(BobbitWormEntity entity) {
        StringBuilder result = new StringBuilder(512);
        for (int i = 0; i < WormMotion.NODE_COUNT; i++) {
            if (i > 0) result.append(';');
            Vec3 node = entity.motion().nodePosition(entity, i, 1.0F);
            BlockPos block = BlockPos.containing(node);
            result.append(i).append('@').append(block.getX()).append(',')
                    .append(block.getY()).append(',').append(block.getZ()).append('=');
            if (!entity.level().hasChunkAt(block)) {
                result.append("UNLOADED");
                continue;
            }
            result.append(entity.level().getBlockState(block))
                    .append('|').append(entity.level().getFluidState(block))
                    .append("|below=").append(entity.level().getBlockState(block.below()));
        }
        return result.toString();
    }
}
