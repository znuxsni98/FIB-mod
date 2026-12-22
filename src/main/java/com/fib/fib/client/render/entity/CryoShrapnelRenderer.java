package com.fib.fib.client.render.entity;

import com.fib.fib.init.entity.custom.CryoShrapnelEntity;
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
 * 冰冻炸弹高速冰钢破片渲染器：沿速度矢量定向并自旋的发光菱形冰刃。
 */
public class CryoShrapnelRenderer extends EntityRenderer<CryoShrapnelEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("minecraft", "textures/block/blue_ice.png");

    public CryoShrapnelRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(CryoShrapnelEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();

        Vec3 vel = entity.getDeltaMovement();
        float yaw = (float) (Mth.atan2(vel.x, vel.z) * (180.0 / Math.PI));
        float horiz = (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        float pitch = (float) (Mth.atan2(vel.y, horiz) * (180.0 / Math.PI));

        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTicks) * 42.0F));

        VertexConsumer vc = buffer.getBuffer(RenderType.entityTranslucent(TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        // 细长菱形冰钢破片（前后尖锐，十字交叉双片，全亮便于高速辨识）
        int fullBright = 0x00F000F0;
        float len = 0.28F;
        float wid = 0.085F;

        drawDiamond(vc, mat, norm, len, wid, true, fullBright);
        drawDiamond(vc, mat, norm, len, wid, false, fullBright);

        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void drawDiamond(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                    float len, float wid, boolean vertical, int light) {
        float x1 = vertical ? 0.0F : -wid;
        float y1 = vertical ? -wid : 0.0F;
        float x2 = vertical ? 0.0F : wid;
        float y2 = vertical ? wid : 0.0F;
        float nx = vertical ? 1.0F : 0.0F;
        float ny = vertical ? 0.0F : 1.0F;

        // 正面
        vertex(vc, mat, norm, 0.0F, 0.0F, len, 0.5F, 0.0F, nx, ny, 0.0F, light, 220, 248, 255, 240);
        vertex(vc, mat, norm, x1, y1, 0.0F, 0.0F, 0.5F, nx, ny, 0.0F, light, 145, 225, 255, 240);
        vertex(vc, mat, norm, 0.0F, 0.0F, -len * 0.85F, 0.5F, 1.0F, nx, ny, 0.0F, light, 90, 185, 245, 240);
        vertex(vc, mat, norm, x2, y2, 0.0F, 1.0F, 0.5F, nx, ny, 0.0F, light, 145, 225, 255, 240);

        // 背面
        vertex(vc, mat, norm, 0.0F, 0.0F, len, 0.5F, 0.0F, -nx, -ny, 0.0F, light, 220, 248, 255, 240);
        vertex(vc, mat, norm, x2, y2, 0.0F, 1.0F, 0.5F, -nx, -ny, 0.0F, light, 145, 225, 255, 240);
        vertex(vc, mat, norm, 0.0F, 0.0F, -len * 0.85F, 0.5F, 1.0F, -nx, -ny, 0.0F, light, 90, 185, 245, 240);
        vertex(vc, mat, norm, x1, y1, 0.0F, 0.0F, 0.5F, -nx, -ny, 0.0F, light, 145, 225, 255, 240);
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                               float x, float y, float z, float u, float v,
                               float nx, float ny, float nz, int light,
                               int r, int g, int b, int a) {
        vc.vertex(mat, x, y, z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, nx, ny, nz)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(CryoShrapnelEntity entity) {
        return TEXTURE;
    }
}
