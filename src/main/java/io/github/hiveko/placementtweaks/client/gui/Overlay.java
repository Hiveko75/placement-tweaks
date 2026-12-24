package io.github.hiveko.placementtweaks.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hiveko.placementtweaks.client.feature.PlacementFeature;
import io.github.hiveko.placementtweaks.config.PlacementTweaksConfig;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import io.github.hiveko.placementtweaks.client.feature.SlabPreview;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class Overlay {
    private final Minecraft client;
    private final PlacementTweaksConfig config;

    public Overlay(Minecraft client, PlacementTweaksConfig config) {
        this.client = client;
        this.config = config;
    }

    public static void drawBox(PoseStack.Pose entry, VertexConsumer vertexConsumer, float x1, float y1, float z1, float x2, float y2, float z2, int color) {
        vertexConsumer.addVertex(entry, x1, y2, z1).setColor(color);
        vertexConsumer.addVertex(entry, x1, y2, z2).setColor(color);
        vertexConsumer.addVertex(entry, x2, y2, z2).setColor(color);
        vertexConsumer.addVertex(entry, x2, y2, z1).setColor(color);

        vertexConsumer.addVertex(entry, x1, y2, z1).setColor(color);
        vertexConsumer.addVertex(entry, x2, y2, z1).setColor(color);
        vertexConsumer.addVertex(entry, x2, y1, z1).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z1).setColor(color);

        vertexConsumer.addVertex(entry, x2, y2, z2).setColor(color);
        vertexConsumer.addVertex(entry, x1, y2, z2).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z2).setColor(color);
        vertexConsumer.addVertex(entry, x2, y1, z2).setColor(color);

        vertexConsumer.addVertex(entry, x1, y2, z2).setColor(color);
        vertexConsumer.addVertex(entry, x1, y2, z1).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z1).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z2).setColor(color);

        vertexConsumer.addVertex(entry, x2, y1, z2).setColor(color);
        vertexConsumer.addVertex(entry, x2, y1, z1).setColor(color);
        vertexConsumer.addVertex(entry, x2, y2, z1).setColor(color);
        vertexConsumer.addVertex(entry, x2, y2, z2).setColor(color);

        vertexConsumer.addVertex(entry, x2, y1, z1).setColor(color);
        vertexConsumer.addVertex(entry, x2, y1, z2).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z2).setColor(color);
        vertexConsumer.addVertex(entry, x1, y1, z1).setColor(color);
    }

    public void render(LevelSubmitContext context) {
        var target = PlacementFeature.getCurrentTarget();
        if (!config.render3d || target == null || !PlacementFeature.canReachAround(client)) {
            return;
        }

        VoxelShape shape = SlabPreview.shape(target.half());
        var bounds = shape.bounds();
        SubmitNodeCollector submitNodeCollector = context.submitNodeCollector();

        Vec3 cameraPos = context.levelState().cameraRenderState.pos;

        if (config.indicator3DStyle != 1) {
            int colorSolid;
            if (target.clear()) {
                colorSolid = config.indicatorColor3DSolid;
            } else {
                colorSolid = config.indicatorColor3DObstructedSolid;
            }

            submitNodeCollector.submitCustomGeometry(
                    context.poseStack(),
                    RenderTypes.debugFilledBox(),
                    (pose, buffer) -> drawBox(
                            pose,
                            buffer,
                            (float) (target.pos().getX() - cameraPos.x()),
                            (float) (target.pos().getY() - cameraPos.y() + bounds.minY),
                            (float) (target.pos().getZ() - cameraPos.z()),
                            (float) (target.pos().getX() - cameraPos.x() + 1),
                            (float) (target.pos().getY() - cameraPos.y() + bounds.maxY),
                            (float) (target.pos().getZ() - cameraPos.z() + 1),
                            colorSolid
                    )
            );
        }

        if (config.indicator3DStyle != 2) {
            int colorOutline;
            if (target.clear()) {
                colorOutline = config.indicatorColor3DOutline;
            } else {
                colorOutline = config.indicatorColor3DObstructedOutline;
            }
            float a = ((colorOutline >> 24) & 0xFF) / 255f;
            float r = ((colorOutline >> 16) & 0xFF) / 255f;
            float g = ((colorOutline >> 8) & 0xFF) / 255f;
            float b = (colorOutline & 0xFF) / 255f;
            context.poseStack().pushPose();
            context.poseStack().translate(
                    target.pos().getX() - cameraPos.x(),
                    target.pos().getY() - cameraPos.y(),
                    target.pos().getZ() - cameraPos.z()
            );
            submitNodeCollector.submitShapeOutline(
                    context.poseStack(),
                    shape,
                    RenderTypes.lines(),
                    ARGB.colorFromFloat(a, r, g, b),
                    config.indicator3DThickness,
                    false
            );
            context.poseStack().popPose();
        }
    }
}
