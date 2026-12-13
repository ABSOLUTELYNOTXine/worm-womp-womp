#!/usr/bin/env python3
"""Apply 0.5.3 smoothness / confined / soft-material patches. Idempotent."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]


def replace_once(path: Path, old: str, new: str, label: str) -> None:
    text = path.read_text(encoding="utf-8")
    if new.strip() in text and old not in text:
        print(f"SKIP already applied: {label}")
        return
    if old not in text:
        print(f"FAIL missing anchor: {label}", file=sys.stderr)
        sys.exit(1)
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"OK {label}")


def patch_entity() -> None:
    path = ROOT / "src/main/java/com/xine/wompwomp/BobbitWormEntity.java"

    replace_once(
        path,
        "    private float crawlBlend;\n    private float yawVelocity;\n    private float pitchVelocity;\n",
        "    private float crawlBlend;\n    private float yawVelocity;\n    private float pitchVelocity;\n"
        "    /** True while body is pressed into diggable soft terrain. */\n"
        "    private boolean confined;\n"
        "    private int confinedTicks;\n",
        "entity fields",
    )

    replace_once(
        path,
        "        this.tickSwimBehavior();\n"
        "        float targetCrawlBlend = this.swimState == SwimState.CRAWLING ? 1.0F : 0.0F;\n"
        "        this.crawlBlend = approach(this.crawlBlend, targetCrawlBlend, 0.05F);\n"
        "        this.motion.tickServer(\n"
        "                this,\n"
        "                this.swimState == SwimState.SWIMMING,\n"
        "                this.swimState == SwimState.CRAWLING,\n"
        "                this.crawlBlend\n"
        "        );\n"
        "        WormHitboxRig.resolveSelfContacts(this, this.motion);\n"
        "        WormHitboxRig.resolveBlockContacts(this, this.motion);\n",
        "        this.tickSwimBehavior();\n"
        "        this.updateConfinedState();\n"
        "        float targetCrawlBlend = this.swimState == SwimState.CRAWLING ? 1.0F : 0.0F;\n"
        "        // Slightly slower blend = smoother swim↔crawl posture transition\n"
        "        this.crawlBlend = approach(this.crawlBlend, targetCrawlBlend, 0.035F);\n"
        "        this.motion.tickServer(\n"
        "                this,\n"
        "                this.swimState == SwimState.SWIMMING,\n"
        "                this.swimState == SwimState.CRAWLING,\n"
        "                this.crawlBlend\n"
        "        );\n"
        "        // Self-collision against compressed dig volume causes zigzag folds.\n"
        "        if (!this.confined) {\n"
        "            WormHitboxRig.resolveSelfContacts(this, this.motion);\n"
        "        }\n"
        "        WormHitboxRig.resolveBlockContacts(this, this.motion);\n",
        "entity tick",
    )

    replace_once(
        path,
        "    public boolean isCrawling() {\n"
        "        return this.swimState == SwimState.CRAWLING;\n"
        "    }\n",
        "    public boolean isCrawling() {\n"
        "        return this.swimState == SwimState.CRAWLING;\n"
        "    }\n\n"
        "    public boolean isConfined() {\n"
        "        return this.confined;\n"
        "    }\n\n"
        "    /**\n"
        "     * Detect when several body samples sit inside diggable soft blocks.\n"
        "     * Used to switch shell physics into a non-folding confined mode.\n"
        "     */\n"
        "    private void updateConfinedState() {\n"
        "        int softHits = 0;\n"
        "        int samples = 0;\n"
        "        Vec3 origin = this.position();\n"
        "        Vec3 back = this.getLookAngle();\n"
        "        if (back.lengthSqr() < 1.0E-8) {\n"
        "            back = new Vec3(0.0, 0.0, -1.0);\n"
        "        } else {\n"
        "            back = back.normalize().scale(-1.0);\n"
        "        }\n"
        "        double[] distances = {0.0, 1.15, 2.3, 3.45, 4.6};\n"
        "        for (double distance : distances) {\n"
        "            Vec3 sample = origin.add(back.scale(distance));\n"
        "            BlockPos pos = BlockPos.containing(sample.x, sample.y, sample.z);\n"
        "            samples++;\n"
        "            if (WormBurrowMaterials.isDiggable(this.level().getBlockState(pos))) {\n"
        "                softHits++;\n"
        "            }\n"
        "            samples++;\n"
        "            if (WormBurrowMaterials.isDiggable(this.level().getBlockState(pos.below()))) {\n"
        "                softHits++;\n"
        "            }\n"
        "        }\n"
        "        if (samples > 0 && softHits >= 3) {\n"
        "            this.confined = true;\n"
        "            this.confinedTicks = 14;\n"
        "        } else if (this.confinedTicks > 0) {\n"
        "            this.confinedTicks--;\n"
        "            this.confined = true;\n"
        "        } else {\n"
        "            this.confined = false;\n"
        "        }\n"
        "    }\n",
        "entity isConfined",
    )


def patch_shell() -> None:
    path = ROOT / "src/main/java/com/xine/wompwomp/WormShellPhysics.java"

    replace_once(
        path,
        "    public static void advance(\n"
        "            BobbitWormEntity entity,\n"
        "            Vec3[] positions,\n"
        "            Vec3[] previousPositions,\n"
        "            Vec3 head,\n"
        "            Vec3 heading,\n"
        "            boolean swimming,\n"
        "            double crawlBlend,\n"
        "            double speed,\n"
        "            long tick,\n"
        "            double phaseOffset,\n"
        "            double gaitFrequencyScale,\n"
        "            double gaitAmplitudeScale\n"
        "    ) {\n"
        "        if (positions == null || previousPositions == null\n"
        "                || positions.length != WormMotion.NODE_COUNT\n"
        "                || previousPositions.length != WormMotion.NODE_COUNT) {\n"
        "            throw new IllegalArgumentException(\"Shell physics requires exactly six current and previous nodes\");\n"
        "        }\n\n"
        "        Vec3 forward = normalizeOr(heading, new Vec3(0.0, 0.0, -1.0));\n"
        "        positions[0] = head;\n"
        "        previousPositions[0] = head;\n\n"
        "        double activity = clamp(speed / 0.105, 0.0, 1.0);\n"
        "        double crawl = clamp(crawlBlend, 0.0, 1.0);\n"
        "        double damping = lerp(swimming ? 0.91 : 0.82, 0.86, crawl);\n"
        "        double swimmingWave = swimming ? 0.0045 + activity * 0.0065 : 0.00012;\n"
        "        double crawlingWave = 0.018 + activity * 0.014;\n"
        "        double baseWave = lerp(swimmingWave, crawlingWave, crawl)\n"
        "                * clamp(gaitAmplitudeScale, 0.80, 1.20);\n"
        "        double frequency = lerp(0.105, 0.19, crawl)\n"
        "                * clamp(gaitFrequencyScale, 0.80, 1.20);\n"
        "        double phaseSpacing = lerp(0.74, 1.06, crawl);\n\n"
        "        for (int i = 1; i < positions.length; i++) {\n",
        "    public static void advance(\n"
        "            BobbitWormEntity entity,\n"
        "            Vec3[] positions,\n"
        "            Vec3[] previousPositions,\n"
        "            Vec3 head,\n"
        "            Vec3 heading,\n"
        "            boolean swimming,\n"
        "            double crawlBlend,\n"
        "            double speed,\n"
        "            long tick,\n"
        "            double phaseOffset,\n"
        "            double gaitFrequencyScale,\n"
        "            double gaitAmplitudeScale\n"
        "    ) {\n"
        "        boolean confined = entity != null && entity.isConfined();\n"
        "        if (positions == null || previousPositions == null\n"
        "                || positions.length != WormMotion.NODE_COUNT\n"
        "                || previousPositions.length != WormMotion.NODE_COUNT) {\n"
        "            throw new IllegalArgumentException(\"Shell physics requires exactly six current and previous nodes\");\n"
        "        }\n\n"
        "        Vec3 forward = normalizeOr(heading, new Vec3(0.0, 0.0, -1.0));\n"
        "        positions[0] = head;\n"
        "        previousPositions[0] = head;\n\n"
        "        double activity = clamp(speed / 0.105, 0.0, 1.0);\n"
        "        double crawl = clamp(crawlBlend, 0.0, 1.0);\n"
        "        double damping = lerp(swimming ? 0.91 : 0.82, 0.86, crawl);\n"
        "        if (confined) {\n"
        "            // Kill residual velocity that otherwise folds the chain in tight sand.\n"
        "            damping = 0.58;\n"
        "        }\n"
        "        double swimmingWave = swimming ? 0.0045 + activity * 0.0065 : 0.00012;\n"
        "        double crawlingWave = 0.018 + activity * 0.014;\n"
        "        double baseWave = lerp(swimmingWave, crawlingWave, crawl)\n"
        "                * clamp(gaitAmplitudeScale, 0.80, 1.20);\n"
        "        if (confined) {\n"
        "            baseWave *= 0.06;\n"
        "        }\n"
        "        double frequency = lerp(0.105, 0.19, crawl)\n"
        "                * clamp(gaitFrequencyScale, 0.80, 1.20);\n"
        "        double phaseSpacing = lerp(0.74, 1.06, crawl);\n\n"
        "        if (confined) {\n"
        "            // Sequential chain placement: each node follows the previous at REST_LENGTH.\n"
        "            // Avoids free Verlet + constraint fighting that creates zigzag folds.\n"
        "            for (int i = 1; i < positions.length; i++) {\n"
        "                Vec3 previous = positions[i - 1];\n"
        "                Vec3 current = positions[i];\n"
        "                Vec3 desired = previous.subtract(forward.scale(WormMotion.REST_LENGTH));\n"
        "                previousPositions[i] = current;\n"
        "                positions[i] = current.lerp(desired, 0.52);\n"
        "            }\n"
        "        } else for (int i = 1; i < positions.length; i++) {\n",
        "shell advance confined",
    )

    replace_once(
        path,
        "        double blend = clamp(crawlBlend, 0.0, 1.0);\n"
        "        double[] floorTargets = blend > 1.0E-6 && entity != null\n"
        "                ? sampleSeafloorSupport(entity, positions)\n"
        "                : null;\n"
        "        solveShellConstraints(\n"
        "                positions,\n"
        "                previousPositions,\n"
        "                head,\n"
        "                forward,\n"
        "                floorTargets,\n"
        "                blend\n"
        "        );\n"
        "    }\n",
        "        double blend = clamp(crawlBlend, 0.0, 1.0);\n"
        "        // Floor support fights dig placement — skip while confined.\n"
        "        double[] floorTargets = (!confined && blend > 1.0E-6 && entity != null)\n"
        "                ? sampleSeafloorSupport(entity, positions)\n"
        "                : null;\n"
        "        solveShellConstraints(\n"
        "                positions,\n"
        "                previousPositions,\n"
        "                head,\n"
        "                forward,\n"
        "                floorTargets,\n"
        "                blend,\n"
        "                confined\n"
        "        );\n"
        "    }\n",
        "shell constraint call",
    )

    replace_once(
        path,
        "    static void solveShellConstraints(\n"
        "            Vec3[] positions,\n"
        "            Vec3[] previousPositions,\n"
        "            Vec3 head,\n"
        "            Vec3 forward,\n"
        "            double[] floorTargets,\n"
        "            double crawlBlend\n"
        "    ) {\n"
        "        int passes = floorTargets == null ? CONSTRAINT_PASSES : CRAWL_CONSTRAINT_PASSES;\n"
        "        for (int pass = 0; pass < passes; pass++) {\n"
        "            positions[0] = head;\n"
        "            solveLinkDistances(positions, forward);\n"
        "            solveHeadLinkLimit(positions, previousPositions, head, forward);\n"
        "            solveBendLimits(positions, forward);\n"
        "            if (floorTargets != null) {\n"
        "                applySeafloorSupport(positions, previousPositions, floorTargets, crawlBlend);\n"
        "            }\n"
        "        }\n"
        "        positions[0] = head;\n"
        "    }\n",
        "    static void solveShellConstraints(\n"
        "            Vec3[] positions,\n"
        "            Vec3[] previousPositions,\n"
        "            Vec3 head,\n"
        "            Vec3 forward,\n"
        "            double[] floorTargets,\n"
        "            double crawlBlend\n"
        "    ) {\n"
        "        solveShellConstraints(positions, previousPositions, head, forward, floorTargets, crawlBlend, false);\n"
        "    }\n\n"
        "    static void solveShellConstraints(\n"
        "            Vec3[] positions,\n"
        "            Vec3[] previousPositions,\n"
        "            Vec3 head,\n"
        "            Vec3 forward,\n"
        "            double[] floorTargets,\n"
        "            double crawlBlend,\n"
        "            boolean confined\n"
        "    ) {\n"
        "        int passes = confined\n"
        "                ? 8\n"
        "                : (floorTargets == null ? CONSTRAINT_PASSES : CRAWL_CONSTRAINT_PASSES);\n"
        "        for (int pass = 0; pass < passes; pass++) {\n"
        "            positions[0] = head;\n"
        "            solveLinkDistances(positions, forward);\n"
        "            if (confined) {\n"
        "                // Link lengths only — bend cones re-introduce zigzags in tight volumes.\n"
        "                solveConfinedChain(positions, forward);\n"
        "            } else {\n"
        "                solveHeadLinkLimit(positions, previousPositions, head, forward);\n"
        "                solveBendLimits(positions, forward);\n"
        "            }\n"
        "            if (floorTargets != null) {\n"
        "                applySeafloorSupport(positions, previousPositions, floorTargets, crawlBlend);\n"
        "            }\n"
        "        }\n"
        "        positions[0] = head;\n"
        "    }\n\n"
        "    private static void solveConfinedChain(Vec3[] positions, Vec3 forward) {\n"
        "        for (int i = 1; i < positions.length; i++) {\n"
        "            Vec3 prev = positions[i - 1];\n"
        "            Vec3 delta = positions[i].subtract(prev);\n"
        "            Vec3 direction = normalizeOr(\n"
        "                    delta,\n"
        "                    i == 1 ? forward.scale(-1.0) : positions[i - 1].subtract(positions[i - 2])\n"
        "            );\n"
        "            positions[i] = prev.add(direction.scale(WormMotion.REST_LENGTH));\n"
        "        }\n"
        "    }\n",
        "shell solve confined",
    )


def patch_hitbox() -> None:
    path = ROOT / "src/main/java/com/xine/wompwomp/WormHitboxRig.java"

    replace_once(
        path,
        "    public static void resolveBlockContacts(BobbitWormEntity entity, WormMotion motion) {\n"
        "        if (!shouldResolveBlockContacts(entity.isCrawling())) {\n"
        "            return;\n"
        "        }\n"
        "        Map<Integer, BlockContact> deepestByNode = new HashMap<>();\n"
        "        Map<String, BlockContact> flexibleContacts = new HashMap<>();\n",
        "    public static void resolveBlockContacts(BobbitWormEntity entity, WormMotion motion) {\n"
        "        boolean crawling = entity.isCrawling();\n"
        "        boolean confined = entity.isConfined();\n"
        "        if (!shouldResolveBlockContacts(crawling, confined)) {\n"
        "            return;\n"
        "        }\n"
        "        Map<Integer, BlockContact> deepestByNode = new HashMap<>();\n"
        "        Map<String, BlockContact> flexibleContacts = new HashMap<>();\n",
        "hitbox resolve header",
    )

    replace_once(
        path,
        "                BlockState state = entity.level().getBlockState(blockPos);\n"
        "                VoxelShape shape = state.getCollisionShape(\n"
        "                        entity.level(),\n"
        "                        blockPos,\n"
        "                        CollisionContext.of(entity)\n"
        "                );\n"
        "                if (shape.isEmpty()) {\n"
        "                    continue;\n"
        "                }\n\n"
        "                for (AABB localShape : shape.toAabbs()) {\n",
        "                BlockState state = entity.level().getBlockState(blockPos);\n"
        "                VoxelShape shape = state.getCollisionShape(\n"
        "                        entity.level(),\n"
        "                        blockPos,\n"
        "                        CollisionContext.of(entity)\n"
        "                );\n"
        "                if (shape.isEmpty()) {\n"
        "                    continue;\n"
        "                }\n\n"
        "                double materialSoftness = WormBurrowMaterials.softness(state);\n"
        "                boolean diggable = materialSoftness > 0.0;\n"
        "                // Plain crawl still skips hard body-vs-block contacts (0.4.8 policy).\n"
        "                // Soft diggable materials stay active so the body can settle into sand.\n"
        "                if (crawling && !confined && !diggable && !hitbox.isFlexible()) {\n"
        "                    continue;\n"
        "                }\n\n"
        "                for (AABB localShape : shape.toAabbs()) {\n",
        "hitbox soft material gate",
    )

    replace_once(
        path,
        "                    if (hitbox.isFlexible()) {\n"
        "                        BlockContact current = flexibleContacts.get(hitbox.attachment());\n"
        "                        if (current == null || penetration.get().depth() > current.penetration().depth()) {\n"
        "                            flexibleContacts.put(\n"
        "                                    hitbox.attachment(),\n"
        "                                    new BlockContact(hitbox, penetration.get())\n"
        "                            );\n"
        "                        }\n"
        "                    } else {\n"
        "                        BlockContact current = deepestByNode.get(hitbox.contactNode());\n"
        "                        if (current == null || penetration.get().depth() > current.penetration().depth()) {\n"
        "                            deepestByNode.put(\n"
        "                                    hitbox.contactNode(),\n"
        "                                    new BlockContact(hitbox, penetration.get())\n"
        "                            );\n"
        "                        }\n"
        "                    }\n",
        "                    Penetration overlap = penetration.get();\n"
        "                    if (hitbox.isFlexible()) {\n"
        "                        BlockContact current = flexibleContacts.get(hitbox.attachment());\n"
        "                        if (current == null || overlap.depth() > current.penetration().depth()) {\n"
        "                            flexibleContacts.put(\n"
        "                                    hitbox.attachment(),\n"
        "                                    new BlockContact(hitbox, overlap, state)\n"
        "                            );\n"
        "                        }\n"
        "                    } else {\n"
        "                        BlockContact current = deepestByNode.get(hitbox.contactNode());\n"
        "                        if (current == null || overlap.depth() > current.penetration().depth()) {\n"
        "                            deepestByNode.put(\n"
        "                                    hitbox.contactNode(),\n"
        "                                    new BlockContact(hitbox, overlap, state)\n"
        "                            );\n"
        "                        }\n"
        "                    }\n",
        "hitbox contact store",
    )

    replace_once(
        path,
        "        for (Map.Entry<Integer, BlockContact> entry : deepestByNode.entrySet()) {\n"
        "            BlockContact blockContact = entry.getValue();\n"
        "            Penetration contact = blockContact.penetration();\n"
        "            Vec3 correctionDirection = contact.normal().scale(-1.0);\n"
        "            double correction = Math.min(MAX_BLOCK_CORRECTION, contact.depth() + CONTACT_EPSILON);\n"
        "            motion.applyContact(\n"
        "                    entity,\n"
        "                    entry.getKey(),\n"
        "                    correctionDirection.scale(correction),\n"
        "                    blockContact.hitbox().directionalCompliance(correctionDirection)\n"
        "            );\n"
        "        }\n\n"
        "        for (BlockContact contact : flexibleContacts.values()) {\n"
        "            Penetration penetration = contact.penetration();\n"
        "            motion.applyFlexibleContact(\n"
        "                    entity,\n"
        "                    contact.hitbox().attachment(),\n"
        "                    penetration.normal().scale(-1.0),\n"
        "                    penetration.depth(),\n"
        "                    contact.hitbox().supportPoint(penetration.normal()),\n"
        "                    contact.hitbox().attachmentPivot(),\n"
        "                    contact.hitbox().attachmentRotation()\n"
        "            );\n"
        "        }\n"
        "    }\n\n"
        "    static boolean shouldResolveBlockContacts(boolean crawling) {\n"
        "        return !crawling;\n"
        "    }\n\n"
        "    private record BlockContact(WorldHitbox hitbox, Penetration penetration) {\n"
        "    }\n",
        "        for (Map.Entry<Integer, BlockContact> entry : deepestByNode.entrySet()) {\n"
        "            BlockContact blockContact = entry.getValue();\n"
        "            Penetration contact = blockContact.penetration();\n"
        "            BlockState state = blockContact.state();\n"
        "            double soft = WormBurrowMaterials.softness(state);\n"
        "            double scale = WormBurrowMaterials.correctionScale(state);\n"
        "            if (confined && soft > 0.0) {\n"
        "                scale *= 0.35;\n"
        "            }\n"
        "            double allowed = WormBurrowMaterials.maxAllowedPenetration(state);\n"
        "            // Only correct penetration beyond the soft allowance.\n"
        "            double effectiveDepth = soft > 0.0\n"
        "                    ? Math.max(0.0, contact.depth() - allowed)\n"
        "                    : contact.depth();\n"
        "            if (effectiveDepth <= CONTACT_EPSILON * 0.5) {\n"
        "                continue;\n"
        "            }\n"
        "            Vec3 correctionDirection = contact.normal().scale(-1.0);\n"
        "            double correction = Math.min(MAX_BLOCK_CORRECTION, effectiveDepth + CONTACT_EPSILON) * scale;\n"
        "            if (correction <= 1.0E-6) {\n"
        "                continue;\n"
        "            }\n"
        "            double compliance = Math.max(\n"
        "                    blockContact.hitbox().directionalCompliance(correctionDirection),\n"
        "                    soft * 0.85\n"
        "            );\n"
        "            motion.applyContact(\n"
        "                    entity,\n"
        "                    entry.getKey(),\n"
        "                    correctionDirection.scale(correction),\n"
        "                    compliance\n"
        "            );\n"
        "        }\n\n"
        "        for (BlockContact contact : flexibleContacts.values()) {\n"
        "            Penetration penetration = contact.penetration();\n"
        "            double soft = WormBurrowMaterials.softness(contact.state());\n"
        "            double depth = penetration.depth();\n"
        "            if (soft > 0.0) {\n"
        "                depth *= WormBurrowMaterials.correctionScale(contact.state());\n"
        "            }\n"
        "            if (depth <= 1.0E-5) {\n"
        "                continue;\n"
        "            }\n"
        "            motion.applyFlexibleContact(\n"
        "                    entity,\n"
        "                    contact.hitbox().attachment(),\n"
        "                    penetration.normal().scale(-1.0),\n"
        "                    depth,\n"
        "                    contact.hitbox().supportPoint(penetration.normal()),\n"
        "                    contact.hitbox().attachmentPivot(),\n"
        "                    contact.hitbox().attachmentRotation()\n"
        "            );\n"
        "        }\n"
        "    }\n\n"
        "    static boolean shouldResolveBlockContacts(boolean crawling) {\n"
        "        return shouldResolveBlockContacts(crawling, false);\n"
        "    }\n\n"
        "    static boolean shouldResolveBlockContacts(boolean crawling, boolean confined) {\n"
        "        // Always enter the loop; hard-block skip is handled per-hitbox above.\n"
        "        return true;\n"
        "    }\n\n"
        "    private record BlockContact(WorldHitbox hitbox, Penetration penetration, BlockState state) {\n"
        "        private BlockContact(WorldHitbox hitbox, Penetration penetration) {\n"
        "            this(hitbox, penetration, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());\n"
        "        }\n"
        "    }\n",
        "hitbox soft correction",
    )


def patch_version() -> None:
    path = ROOT / "gradle.properties"
    replace_once(
        path,
        "mod_version=0.5.2\n",
        "mod_version=0.5.3\n",
        "version bump",
    )


def main() -> None:
    patch_entity()
    patch_shell()
    patch_hitbox()
    patch_version()
    print("All 0.5.3 patches applied.")


if __name__ == "__main__":
    main()
