package com.fib.fib.client.render.entity;

import com.fib.fib.init.entity.custom.MineShrapnelEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 地雷炽热金属破片渲染器。
 */
public class MineShrapnelRenderer extends EntityRenderer<MineShrapnelEntity> {

    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    public MineShrapnelRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(MineShrapnelEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        Vec3 vel = entity.getDeltaMovement();
        float vyaw = (float) (Mth.atan2(vel.x, vel.z) * (180.0 / Math.PI));
        float horiz = (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        float pitch = (float) (Mth.atan2(vel.y, horiz) * (180.0 / Math.PI));

        poseStack.mulPose(Axis.YP.rotationDegrees(vyaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTicks) * 55.0F));

        VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        int fullBright = 0x00F000F0;
        float len = 0.22F;
        float wid = 0.055F;

        // 炽热橙黄金属破片
        vc.vertex(mat, 0, 0, len).color(255, 240, 175, 255).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, -wid, 0, 0).color(255, 165, 55, 255).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, 0, 0, -len * 0.8F).color(185, 70, 35, 255).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, wid, 0, 0).color(255, 165, 55, 255).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, 0, 0, len).color(255, 240, 175, 255).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, -wid, 0).color(255, 165, 55, 255).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, 0, -len * 0.8F).color(185, 70, 35, 255).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, wid, 0).color(255, 165, 55, 255).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullBright).normal(norm, 1, 0, 0).endVertex();

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(MineShrapnelEntity entity) {
        return WHITE_TEX;
    }
}
