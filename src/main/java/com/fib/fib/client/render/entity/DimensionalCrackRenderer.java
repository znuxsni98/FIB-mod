package com.fib.fib.client.render.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.client.render.ModShaders;
import com.fib.fib.init.entity.custom.DimensionalCrackEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 维度裂缝渲染器（锯齿空间裂痕 + 多层深空视差版）。
 */
public class DimensionalCrackRenderer extends EntityRenderer<DimensionalCrackEntity> {

    private static final ResourceLocation STARS_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/dimensional_crack_stars.png");

    /** 空间畸变涟漪贴图，绑到着色器 Sampler1 */
    private static final ResourceLocation RIPPLE_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/dimensional_crack_ripple.png");

    /** 闪电细丝贴图，绑到着色器 Sampler2 */
    private static final ResourceLocation LIGHTNING_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/dimensional_crack_lightning.png");

    /** 半宽 / 半高（格）—— 与实体碰撞箱 2×3 对应 */
    private static final float HALF_W = 1.05F;
    private static final float HALF_H = 1.55F;

    /** 星空采样密度（每格 UV） */
    private static final float UV_PER_BLOCK = 0.28F;

    /** 四边形半边长（归一化单位），留足空间给上下尖刺裂纹与外围电弧 */
    private static final float QUAD_R = 2.05F;

    private static final int FULL_LIGHT = 15728880;

    // ==================== 深空视差参数 ====================
    private static final float VIEW_PARALLAX = 0.34F;
    private static final float MOVE_PARALLAX = 0.14F;
    private static final float NEBULA_DEPTH = 6.5F;

    private float parallaxU;
    private float parallaxV;

    public DimensionalCrackRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(DimensionalCrackEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {

        float openProgress = entity.getOpenProgress(partialTick);
        if (openProgress <= 0.0F) {
            return;
        }

        ShaderInstance shader = ModShaders.crackShader();
        if (shader == null) {
            return;
        }

        float time = entity.getAge() + partialTick;
        float ease = smoothstep(openProgress);

        poseStack.pushPose();

        // 以碰撞箱中心为裂缝中心
        poseStack.translate(0.0D, entity.getBbHeight() * 0.5D, 0.0D);
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));

        // 开启动画：先裂开一条极细的纵向空间缝隙，随后向两侧剧烈撕开
        float growX = 0.06F + 0.94F * (ease * ease);
        float growY = 0.26F + 0.74F * ease;
        float hw = HALF_W * growX;
        float hh = HALF_H * growY;

        updateParallax(entity);

        Matrix4f matrix = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        float openAlpha = Mth.clamp(ease * 1.55F, 0.0F, 1.0F);

        int prevTex1 = RenderSystem.getShaderTexture(1);
        int prevTex2 = RenderSystem.getShaderTexture(2);
        try {
            bindLinearTexture(1, RIPPLE_TEXTURE);
            bindLinearTexture(2, LIGHTNING_TEXTURE);

            shader.safeGetUniform("CrackTime").set(time);
            shader.safeGetUniform("CrackParU").set(parallaxU);
            shader.safeGetUniform("CrackParV").set(parallaxV);
            // 随开裂尺寸同步缩放 UV，避免开裂初期星空被横向压扁
            shader.safeGetUniform("CrackScaleU").set(hw * UV_PER_BLOCK);
            shader.safeGetUniform("CrackScaleV").set(hh * UV_PER_BLOCK);
            shader.safeGetUniform("CrackAlpha").set(openAlpha);

            // 若外部模组封装了 MultiBufferSource，则退回主 BufferSource 以确保两遍立即 flush 不串态
            MultiBufferSource.BufferSource immediate =
                    bufferSource instanceof MultiBufferSource.BufferSource bs
                            ? bs
                            : Minecraft.getInstance().renderBuffers().bufferSource();

            // 第一遍：锯齿裂口内部深空虚空（写深度，遮挡后方实体）
            shader.safeGetUniform("CrackMode").set(0.0F);
            emitQuad(immediate.getBuffer(ModShaders.crackCoreRenderType()), matrix, normal, hw, hh);
            immediate.endBatch(ModShaders.crackCoreRenderType());

            // 第二遍：锯齿撕裂边 + 分支细裂纹 + 动态电弧（不写深度）
            shader.safeGetUniform("CrackMode").set(1.0F);
            emitQuad(immediate.getBuffer(ModShaders.crackGlowRenderType()), matrix, normal, hw, hh);
            immediate.endBatch(ModShaders.crackGlowRenderType());
        } finally {
            RenderSystem.setShaderTexture(1, prevTex1);
            RenderSystem.setShaderTexture(2, prevTex2);
        }

        poseStack.popPose();

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static void bindLinearTexture(int slot, ResourceLocation texture) {
        AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(texture);
        if (tex != null) {
            tex.setFilter(true, false);
        }
        RenderSystem.setShaderTexture(slot, texture);
    }

    private void emitQuad(VertexConsumer consumer, Matrix4f matrix, Matrix3f normal, float hw, float hh) {
        quadVertex(consumer, matrix, normal, -QUAD_R, -QUAD_R, hw, hh);
        quadVertex(consumer, matrix, normal, QUAD_R, -QUAD_R, hw, hh);
        quadVertex(consumer, matrix, normal, QUAD_R, QUAD_R, hw, hh);
        quadVertex(consumer, matrix, normal, -QUAD_R, QUAD_R, hw, hh);
    }

    private void quadVertex(VertexConsumer consumer, Matrix4f matrix, Matrix3f normal,
                            float u, float v, float hw, float hh) {
        consumer.vertex(matrix, u * hw, v * hh, 0.0F)
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(FULL_LIGHT)
                .normal(normal, 0.0F, 0.0F, 1.0F)
                .endVertex();
    }

    private void updateParallax(DimensionalCrackEntity entity) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();

        float yawRad = -entity.getYRot() * Mth.DEG_TO_RAD;
        float rightX = Mth.cos(yawRad);
        float rightZ = -Mth.sin(yawRad);

        float camYaw = camera.getYRot() * Mth.DEG_TO_RAD;
        float camPitch = camera.getXRot() * Mth.DEG_TO_RAD;
        float cosPitch = Mth.cos(camPitch);
        float lookX = -Mth.sin(camYaw) * cosPitch;
        float lookY = -Mth.sin(camPitch);
        float lookZ = Mth.cos(camYaw) * cosPitch;

        float viewU = lookX * rightX + lookZ * rightZ;
        float viewV = lookY;

        Vector3f cam = camera.getPosition().toVector3f();
        float cx = (float) entity.getX();
        float cy = (float) (entity.getY() + entity.getBbHeight() * 0.5D);
        float cz = (float) entity.getZ();

        float dx = cam.x - cx;
        float dy = cam.y - cy;
        float dz = cam.z - cz;

        float moveU = dx * rightX + dz * rightZ;
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float moveFactor = MOVE_PARALLAX * (NEBULA_DEPTH / (NEBULA_DEPTH + dist));

        parallaxU = -(moveU * moveFactor + viewU * VIEW_PARALLAX);
        parallaxV = (dy * moveFactor + viewV * VIEW_PARALLAX);
    }

    private static float smoothstep(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    @Override
    public ResourceLocation getTextureLocation(DimensionalCrackEntity entity) {
        return STARS_TEXTURE;
    }
}
