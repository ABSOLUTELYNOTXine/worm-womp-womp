package com.xine.wompwomp.client;

import com.xine.wompwomp.BobbitWormEntity;
import com.xine.wompwomp.WormGeometry;
import com.xine.wompwomp.WormMotion;
import com.xine.wompwomp.WormHitboxRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;


public final class WormRenderer extends EntityRenderer<BobbitWormEntity> {
    private static final ResourceLocation BASE_TEXTURE =
            new ResourceLocation("womp_womp", "textures/entity/bobbit_worm.png");
    private static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation("womp_womp", "textures/entity/bobbit_worm_glow.png");

    private final WormGeometry.Model model;

    public WormRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = WormGeometry.model();
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(BobbitWormEntity entity) {
        return BASE_TEXTURE;
    }

    @Override
    public void render(
            BobbitWormEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        WormGeometry.Bone body = WormGeometry.findBone("body");
        if (body == null) {
            return;
        }

        Quaternionf headRotation = entity.motion().headRotation(entity, partialTick);
        Quaternionf inverseHead = new Quaternionf(headRotation).conjugate();
        Vec3 bodyOffset = rotate(new Vec3(0.0, -55.5 / 16.0, 0.0), headRotation);
        poseStack.pushPose();
        poseStack.translate(bodyOffset.x, bodyOffset.y, bodyOffset.z);
        poseStack.mulPose(headRotation);
        poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        int hurtOverlay = LivingEntityRenderer.getOverlayCoords(entity, partialTick);
        RenderType baseRenderType = RenderType.entityCutoutNoCull(BASE_TEXTURE);
        RenderType glowRenderType = RenderType.eyes(GLOW_TEXTURE);
        renderBody(body, entity, partialTick, poseStack, bufferSource,
                packedLight, hurtOverlay, inverseHead, false);
        if (bufferSource instanceof MultiBufferSource.BufferSource batchSource) {
            batchSource.endBatch(baseRenderType);
        }
        renderBody(body, entity, partialTick, poseStack, bufferSource,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, inverseHead, true);
        if (bufferSource instanceof MultiBufferSource.BufferSource batchSource) {
            batchSource.endBatch(glowRenderType);
        }

        poseStack.popPose();
        renderDebugHitboxes(entity, partialTick, poseStack, bufferSource);
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private void renderDebugHitboxes(
            BobbitWormEntity entity,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        if (!Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()) {
            return;
        }

        VertexConsumer lines = bufferSource.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();
        Vec3 origin = entity.getPosition(partialTick);
        int[][] edges = {
                {0, 1}, {0, 2}, {1, 3}, {2, 3},
                {4, 5}, {4, 6}, {5, 7}, {6, 7},
                {0, 4}, {1, 5}, {2, 6}, {3, 7}
        };

        for (WormHitboxRig.WorldHitbox hitbox : WormHitboxRig.transform(entity, partialTick)) {
            Vec3[] corners = new Vec3[8];
            for (int i = 0; i < corners.length; i++) {
                corners[i] = hitbox.corner(
                        (i & 1) == 0 ? -1 : 1,
                        (i & 2) == 0 ? -1 : 1,
                        (i & 4) == 0 ? -1 : 1
                ).subtract(origin);
            }

            int red = hitbox.kind() == WormHitboxRig.PartKind.BODY ? 45 : 255;
            int green = hitbox.kind() == WormHitboxRig.PartKind.BODY
                    ? 220
                    : hitbox.kind() == WormHitboxRig.PartKind.FLEXIBLE ? 105 : 170;
            int blue = hitbox.kind() == WormHitboxRig.PartKind.BODY
                    ? 90
                    : hitbox.kind() == WormHitboxRig.PartKind.FLEXIBLE ? 12 : 35;
            for (int[] edge : edges) {
                drawHitboxLine(lines, pose, corners[edge[0]], corners[edge[1]], red, green, blue);
            }
        }
    }

    private static void drawHitboxLine(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 first,
            Vec3 second,
            int red,
            int green,
            int blue
    ) {
        consumer.vertex(pose.pose(), (float) first.x, (float) first.y, (float) first.z)
                .color(red, green, blue, 255)
                .normal(pose.normal(), 0.0F, 1.0F, 0.0F)
                .endVertex();
        consumer.vertex(pose.pose(), (float) second.x, (float) second.y, (float) second.z)
                .color(red, green, blue, 255)
                .normal(pose.normal(), 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private void renderBody(
            WormGeometry.Bone body,
            BobbitWormEntity entity,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            Quaternionf inverseHead,
            boolean emissive
    ) {
        ResourceLocation texture = emissive ? GLOW_TEXTURE : BASE_TEXTURE;
        RenderType renderType = emissive
                ? RenderType.eyes(texture)
                : RenderType.entityCutoutNoCull(texture);
        VertexConsumer consumer = bufferSource.getBuffer(renderType);

        for (WormGeometry.Bone child : body.children()) {
            WormMotion.SegmentPose segmentPose =
                    entity.motion().poseForBone(entity, child.name(), partialTick);
            if (segmentPose != null) {
                Vec3 bodyOrigin = entity.getPosition(partialTick)
                        .add(rotate(new Vec3(0.0, -55.5 / 16.0, 0.0),
                                entity.motion().headRotation(entity, partialTick)));
                Vec3 localOffset = rotate(segmentPose.start().subtract(bodyOrigin), inverseHead).scale(16.0);
                Quaternionf localRotation = new Quaternionf(inverseHead).mul(segmentPose.rotation());

                poseStack.pushPose();
                poseStack.translate(localOffset.x, localOffset.y, localOffset.z);
                poseStack.mulPose(localRotation);
                renderBoneContents(
                        child, entity, partialTick, poseStack, consumer,
                        packedLight, packedOverlay, emissive
                );
                poseStack.popPose();
            } else {
                poseStack.pushPose();
                translatePivot(poseStack, child.origin().subtract(body.origin()));
                applyRotation(poseStack, child.rotation());
                renderBoneContents(
                        child, entity, partialTick, poseStack, consumer,
                        packedLight, packedOverlay, emissive
                );
                poseStack.popPose();
            }
        }
    }

    private void renderBoneContents(
            WormGeometry.Bone bone,
            BobbitWormEntity entity,
            float partialTick,
            PoseStack poseStack,
            VertexConsumer consumer,
            int packedLight,
            int packedOverlay,
            boolean emissive
    ) {
        for (WormGeometry.Cube cube : bone.cubes()) {
            poseStack.pushPose();
            Vec3 cubePivot = cube.origin().subtract(bone.origin());
            translatePivot(poseStack, cubePivot);
            applyRotation(poseStack, cube.rotation());
            translatePivot(poseStack, cubePivot.scale(-1.0));
            renderCube(cube, bone.origin(), bone.name(), poseStack, consumer, packedLight, packedOverlay, emissive);
            poseStack.popPose();
        }

        for (WormGeometry.Bone child : bone.children()) {
            poseStack.pushPose();
            translatePivot(poseStack, child.origin().subtract(bone.origin()));
            applyRotation(poseStack, child.rotation());

            Vec3 appendage = entity.motion().appendageRotation(child.name(), entity, partialTick);
            if (appendage.lengthSqr() > 0.0) {
                poseStack.mulPose(new Quaternionf().rotationZYX(
                        (float) appendage.z,
                        (float) appendage.y,
                        (float) appendage.x
                ));
            }

            renderBoneContents(child, entity, partialTick, poseStack, consumer, packedLight, packedOverlay, emissive);
            poseStack.popPose();
        }
    }

    private void renderCube(
            WormGeometry.Cube cube,
            Vec3 boneOrigin,
            String boneName,
            PoseStack poseStack,
            VertexConsumer consumer,
            int packedLight,
            int packedOverlay,
            boolean emissive
    ) {
        Vec3 from = cube.from().subtract(boneOrigin);
        Vec3 to = cube.to().subtract(boneOrigin);
        boolean flatX = Math.abs(cube.to().x - cube.from().x) < 1.0E-4;
        boolean flatY = Math.abs(cube.to().y - cube.from().y) < 1.0E-4;
        boolean flatZ = Math.abs(cube.to().z - cube.from().z) < 1.0E-4;

        renderFace(boneName, cube.name(), "north", cube.faces().get("north"), new Vec3[]{
                new Vec3(to.x, to.y, from.z),
                new Vec3(from.x, to.y, from.z),
                new Vec3(from.x, from.y, from.z),
                new Vec3(to.x, from.y, from.z)
        }, new Vec3(0.0, 0.0, -1.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatZ ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);

        renderFace(boneName, cube.name(), "east", cube.faces().get("east"), new Vec3[]{
                new Vec3(to.x, to.y, from.z),
                new Vec3(to.x, to.y, to.z),
                new Vec3(to.x, from.y, to.z),
                new Vec3(to.x, from.y, from.z)
        }, new Vec3(1.0, 0.0, 0.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatX ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);

        renderFace(boneName, cube.name(), "south", cube.faces().get("south"), new Vec3[]{
                new Vec3(from.x, to.y, to.z),
                new Vec3(to.x, to.y, to.z),
                new Vec3(to.x, from.y, to.z),
                new Vec3(from.x, from.y, to.z)
        }, new Vec3(0.0, 0.0, 1.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatZ ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);

        renderFace(boneName, cube.name(), "west", cube.faces().get("west"), new Vec3[]{
                new Vec3(from.x, to.y, to.z),
                new Vec3(from.x, to.y, from.z),
                new Vec3(from.x, from.y, from.z),
                new Vec3(from.x, from.y, to.z)
        }, new Vec3(-1.0, 0.0, 0.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatX ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);

        renderFace(boneName, cube.name(), "up", cube.faces().get("up"), new Vec3[]{
                new Vec3(from.x, to.y, from.z),
                new Vec3(to.x, to.y, from.z),
                new Vec3(to.x, to.y, to.z),
                new Vec3(from.x, to.y, to.z)
        }, new Vec3(0.0, 1.0, 0.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatY ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);

        renderFace(boneName, cube.name(), "down", cube.faces().get("down"), new Vec3[]{
                new Vec3(from.x, from.y, to.z),
                new Vec3(to.x, from.y, to.z),
                new Vec3(to.x, from.y, from.z),
                new Vec3(from.x, from.y, from.z)
        }, new Vec3(0.0, -1.0, 0.0),
                emissive ? WormGeometry.EMISSIVE_FACE_OFFSET_PIXELS
                        : flatY ? WormGeometry.BASE_FLAT_FACE_OFFSET_PIXELS : 0.0,
                poseStack, consumer, packedLight, packedOverlay, emissive);
    }

    private void renderFace(
            String boneName,
            String cubeName,
            String faceName,
            WormGeometry.Face face,
            Vec3[] vertices,
            Vec3 normal,
            double surfaceOffset,
            PoseStack poseStack,
            VertexConsumer consumer,
            int packedLight,
            int packedOverlay,
            boolean emissive
    ) {
        if (face == null) {
            return;
        }
        double normalDotTowardCamera = 0.0;
        if (WormGeometry.isEmissiveFace(boneName, cubeName, faceName)) {
            normalDotTowardCamera = cameraFacingDot(poseStack, vertices, normal);
        }
        if (!WormGeometry.shouldRenderTipSideFace(
                boneName,
                cubeName,
                faceName,
                normalDotTowardCamera,
                emissive
        )) {
            return;
        }
        Vec3 edgeA = vertices[1].subtract(vertices[0]);
        Vec3 edgeB = vertices[3].subtract(vertices[0]);
        if (edgeA.cross(edgeB).lengthSqr() < 1.0E-10) {
            return;
        }

        float u1 = (float) (face.u1() / model.textureWidth());
        float v1 = (float) (face.v1() / model.textureHeight());
        float u2 = (float) (face.u2() / model.textureWidth());
        float v2 = (float) (face.v2() / model.textureHeight());
        float[][] uv = {
                {u1, v1},
                {u2, v1},
                {u2, v2},
                {u1, v2}
        };

        PoseStack.Pose pose = poseStack.last();
        for (int i = 0; i < 4; i++) {
            Vec3 point = vertices[i].add(normal.scale(surfaceOffset));
            consumer.vertex(
                            pose.pose(),
                            (float) point.x,
                            (float) point.y,
                            (float) point.z
                    )
                    .color(255, 255, 255, 255)
                    .uv(uv[i][0], uv[i][1])
                    .overlayCoords(emissive ? OverlayTexture.NO_OVERLAY : packedOverlay)
                    .uv2(packedLight)
                    .normal(
                            pose.normal(),
                            (float) normal.x,
                            (float) normal.y,
                            (float) normal.z
                    )
                    .endVertex();
        }
    }

    private static double cameraFacingDot(
            PoseStack poseStack,
            Vec3[] faceVertices,
            Vec3 localNormal
    ) {
        Vector3f cameraPosition = new Vector3f();
        new Matrix4f(poseStack.last().pose())
                .invert()
                .transformPosition(cameraPosition);

        Vec3 faceCenter = faceVertices[0]
                .add(faceVertices[1])
                .add(faceVertices[2])
                .add(faceVertices[3])
                .scale(0.25);
        Vec3 towardCamera = new Vec3(
                cameraPosition.x - faceCenter.x,
                cameraPosition.y - faceCenter.y,
                cameraPosition.z - faceCenter.z
        );
        if (towardCamera.lengthSqr() < 1.0E-10) {
            return 0.0;
        }
        return localNormal.normalize().dot(towardCamera.normalize());
    }

    private static Vec3 rotate(Vec3 value, Quaternionf rotation) {
        Vector3f vector = new Vector3f((float) value.x, (float) value.y, (float) value.z);
        rotation.transform(vector);
        return new Vec3(vector.x, vector.y, vector.z);
    }

    private static void translatePivot(PoseStack poseStack, Vec3 pivotPixels) {
        poseStack.translate(pivotPixels.x, pivotPixels.y, pivotPixels.z);
    }

    private static void applyRotation(PoseStack poseStack, Vec3 degrees) {
        if (degrees.lengthSqr() <= 1.0E-8) {
            return;
        }
        poseStack.mulPose(new Quaternionf().rotationZYX(
                (float) Math.toRadians(degrees.z),
                (float) Math.toRadians(degrees.y),
                (float) Math.toRadians(degrees.x)
        ));
    }


}
