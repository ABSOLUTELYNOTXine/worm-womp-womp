package com.xine.wompwomp;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class WormBurrowDiagnostics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "[WORM_DIAG]";

    private WormBurrowDiagnostics() {
    }

    public static void event(BobbitWormEntity entity, String path, String details) {
        if (entity == null || entity.level().isClientSide) return;
        LOGGER.info("{} EVENT path={} uuid={} tick={} state={} details={}",
                PREFIX, path, entity.getUUID(), entity.tickCount, entity.diagnosticState(), details);
    }

    public static void trace(
            BobbitWormEntity entity,
            String stage,
            Vec3 anchorTarget,
            Vec3 tailTarget,
            Vec3 heading,
            String motionSnapshot
    ) {
        if (entity == null || entity.level().isClientSide || !entity.isInBurrow()) return;
        LOGGER.info(
                "{} TRACE stage={} uuid={} tick={} state={} head={} anchorTarget={} tailTarget={} heading={} look={} yaw={} pitch={} entityDelta={} target={} motion={}",
                PREFIX,
                stage,
                entity.getUUID(),
                entity.tickCount,
                entity.diagnosticState(),
                entity.position(),
                anchorTarget,
                tailTarget,
                heading,
                entity.getLookAngle(),
                entity.getYRot(),
                entity.getXRot(),
                entity.getDeltaMovement(),
                entity.diagnosticTargetDetails(),
                motionSnapshot
        );
    }

    public static void solverPeak(
            BobbitWormEntity entity,
            int pass,
            double maximumLinkError,
            Vec3[] positions,
            Vec3[] previousPositions,
            Vec3 anchor,
            Vec3 tail,
            Vec3 heading
    ) {
        if (entity == null || entity.level().isClientSide || maximumLinkError <= 0.10) return;
        LOGGER.info(
                "{} SOLVER_PEAK uuid={} tick={} state={} pass={} maxLinkError={} head={} anchorTarget={} tailTarget={} heading={} motion={}",
                PREFIX,
                entity.getUUID(),
                entity.tickCount,
                entity.diagnosticState(),
                pass,
                maximumLinkError,
                entity.position(),
                anchor,
                tail,
                heading,
                WormMotion.diagnosticNodeSnapshot(positions, previousPositions)
        );
    }

    public static void preview(
            BobbitWormEntity entity,
            Vec3 candidateHead,
            Vec3 anchor,
            Vec3 tail,
            Vec3 heading,
            double penetration,
            double maximumLinkError,
            String nodeSnapshot
    ) {
        if (entity == null || entity.level().isClientSide) return;
        LOGGER.info(
                "{} PREVIEW uuid={} tick={} state={} candidateHead={} anchorTarget={} tailTarget={} heading={} penetration={} maxLinkError={} motion={}",
                PREFIX,
                entity.getUUID(),
                entity.tickCount,
                entity.diagnosticState(),
                candidateHead,
                anchor,
                tail,
                heading,
                penetration,
                maximumLinkError,
                nodeSnapshot
        );
    }

    public static void tick(BobbitWormEntity entity, String path) {
        if (entity == null || entity.level().isClientSide || !entity.isInBurrow()) return;
        LOGGER.info("{} TICK path={} uuid={} tick={} state={} motion={}",
                PREFIX, path, entity.getUUID(), entity.tickCount,
                entity.diagnosticState(), entity.motion().diagnosticSnapshot(entity));
    }

    public static void worldEvent(ServerLevel level, BlockPos position, String details) {
        if (level == null) return;
        LOGGER.info("{} WORLD dimension={} pos={} details={}",
                PREFIX, level.dimension().location(), position, details);
    }
}
