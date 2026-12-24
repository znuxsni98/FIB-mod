package com.fib.fib.client.render.entity;

import com.fib.fib.init.entity.custom.TripwireAnchorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 绊线锚点与连线渲染器：绘制金属岩钉，并在配对的两个锚点之间拉出细钢丝绊线。
 */
public class TripwireAnchorRenderer extends EntityRenderer<TripwireAnchorEntity> {

    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    public TripwireAnchorRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(TripwireAnchorEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        // 已连线的主锚点即使一端在视野外也要继续渲染整条绊线
        if (entity.hasPartner() && entity.isPrimaryRenderer()) {
            return true;
        }
        return super.shouldRender(entity, frustum, camX, camY, camZ);
    }

    @Override
    public void render(TripwireAnchorEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        // 1. 渲染锚点金属钉
        VertexConsumer solid = buffer.getBuffer(RenderType.entitySolid(WHITE_TEX));
        float s = 0.055F;
        drawCube(solid, mat, norm, -s, -s, -s, s, s, s, 95, 102, 110, packedLight);

        // 2. 若为主锚点且已配对，绘制绷紧的细绊线
        if (entity.hasPartner() && entity.isPrimaryRenderer()) {
            Vec3 partner = entity.getPartnerPos();
            float dx = (float) (partner.x - entity.getX());
            float dy = (float) (partner.y - entity.getY());
            float dz = (float) (partner.z - entity.getZ());

            VertexConsumer line = buffer.getBuffer(RenderType.lines());
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float nx = len > 1e-4F ? dx / len : 0.0F;
            float ny = len > 1e-4F ? dy / len : 1.0F;
            float nz = len > 1e-4F ? dz / len : 0.0F;

            line.vertex(mat, 0.0F, 0.0F, 0.0F)
                    .color(190, 196, 204, 215)
                    .normal(norm, nx, ny, nz)
                    .endVertex();
            line.vertex(mat, dx, dy, dz)
                    .color(190, 196, 204, 215)
                    .normal(norm, nx, ny, nz)
                    .endVertex();
        }

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void drawCube(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 int r, int g, int b, int light) {
        quad(vc, mat, norm, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, r, g, b, light);
        quad(vc, mat, norm, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, r, g, b, light);
        quad(vc, mat, norm, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1, r, g, b, light);
        quad(vc, mat, norm, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1, r, g, b, light);
        quad(vc, mat, norm, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0, r, g, b, light);
        quad(vc, mat, norm, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0, r, g, b, light);
    }

    private static void quad(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz, int r, int g, int b, int light) {
        v(vc, mat, norm, x0, y0, z0, 0, 0, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x1, y1, z1, 0, 1, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x2, y2, z2, 1, 1, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x3, y3, z3, 1, 0, nx, ny, nz, r, g, b, light);
    }

    private static void v(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                          float x, float y, float z, float u, float v,
                          float nx, float ny, float nz, int r, int g, int b, int light) {
        vc.vertex(mat, x, y, z).color(r, g, b, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(TripwireAnchorEntity entity) {
        return WHITE_TEX;
    }
}
