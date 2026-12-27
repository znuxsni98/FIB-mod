package com.fib.fib.client.render.curio;

import com.fib.fib.FIBMod;
import com.fib.fib.compat.enigmaticeye.BlasphemousEyeEvents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * 亵渎之眼 Curios 渲染器：严格锁定在佩戴者脑后，渲染带叠加辉光氛围的克系古神双层光晕。
 * <ul>
 *   <li>骨骼绑定：跟随 {@code humanoidModel.head}，固定悬浮在后脑勺外侧（{@code z = +0.38}，避开头盔不穿模）；</li>
 *   <li>氛围辉光层：使用 {@link RenderType#eyes} 叠加混合（Additive）渲染猩红暗金放射晕轮与高光叠加，黑暗环境下真正发光；</li>
 *   <li>双层结构：外环黑曜裂冠顺时针慢转，内环神圣古神法阵反向旋转，均带呼吸律动；</li>
 *   <li>若同时佩戴终末之环（{@code goety_revelation:halo_of_the_end}），自动收缩并减弱辉光退居背景。</li>
 * </ul>
 */
public class BlasphemousEyeHaloRenderer implements ICurioRenderer {

    private static final ResourceLocation GLOW_HALO_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/curio/blasphemous_eye_halo_glow.png");
    private static final ResourceLocation OUTER_HALO_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/curio/blasphemous_eye_halo.png");
    private static final ResourceLocation INNER_HALO_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/curio/blasphemous_eye_halo_inner.png");

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack,
            SlotContext slotContext,
            PoseStack poseStack,
            RenderLayerParent<T, M> renderLayerParent,
            MultiBufferSource buffer,
            int light,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        LivingEntity entity = slotContext.entity();
        if (entity == null || entity.isInvisible()) {
            return;
        }

        boolean suppressedByEndHalo = BlasphemousEyeEvents.isWearingHaloOfTheEnd(entity);
        float baseScale = suppressedByEndHalo ? 0.72F : 1.0F;
        float alphaScale = suppressedByEndHalo ? 0.42F : 0.96F;
        float glowIntensity = suppressedByEndHalo ? 0.30F : 0.85F;

        float bob = Mth.sin(ageInTicks * 0.06F) * 0.022F;
        float pulse = 1.0F + Mth.sin(ageInTicks * 0.09F) * 0.035F;
        float glowPulse = 0.82F + 0.18F * Mth.sin(ageInTicks * 0.11F);

        poseStack.pushPose();

        // 严格跟随头部骨骼，确保无论转头、俯仰、潜行都牢牢固定在玩家脑后
        if (renderLayerParent.getModel() instanceof HumanoidModel<?> humanoidModel) {
            humanoidModel.head.translateAndRotate(poseStack);
        } else {
            ICurioRenderer.translateIfSneaking(poseStack, entity);
        }

        // 头部模型范围 y ∈ [-0.50, 0.00]、z ∈ [-0.25, +0.25]（头盔后缘约 +0.28）
        // 定位到脑后略上方（y = -0.34）且留出清晰悬空间隙（z = +0.38）
        poseStack.translate(0.0D, -0.34D + bob, 0.38D);
        poseStack.scale(baseScale, baseScale, baseScale);

        // 1. 底层叠加辉光晕轮（RenderType.eyes = Additive 叠加发光，营造真实光晕氛围）
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, 0.028D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 0.25F));
        float glowHalf = 1.05F * (0.96F + 0.06F * glowPulse);
        int gR = Mth.clamp((int) (255.0F * glowIntensity * glowPulse), 0, 255);
        int gG = Mth.clamp((int) (210.0F * glowIntensity * glowPulse), 0, 255);
        int gB = Mth.clamp((int) (220.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(GLOW_HALO_TEX)),
                glowHalf,
                gR, gG, gB, 255
        );
        poseStack.popPose();

        // 2. 外环：黑曜猩红裂冠 + 叠加微光提亮
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 0.55F));
        float outerHalf = 0.72F * pulse;
        int outerA = Mth.clamp((int) (alphaScale * 255.0F), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(OUTER_HALO_TEX)),
                outerHalf,
                255, 255, 255, outerA
        );
        // 叠加发光层：让外环四方竖瞳与暗金裂纹在暗处真正泛光
        poseStack.translate(0.0D, 0.0D, -0.004D);
        int shineOuter = Mth.clamp((int) (135.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(OUTER_HALO_TEX)),
                outerHalf * 1.015F,
                shineOuter, (int) (shineOuter * 0.85F), (int) (shineOuter * 0.80F), 255
        );
        poseStack.popPose();

        // 3. 内环：反向旋转古神法阵 + 叠加圣光辉耀
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, -0.026D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-ageInTicks * 1.15F));
        float innerPulse = 1.0F + Mth.sin(ageInTicks * 0.14F + 1.2F) * 0.045F;
        float innerHalf = 0.48F * innerPulse;
        int innerA = Mth.clamp((int) (alphaScale * 0.94F * 255.0F), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(INNER_HALO_TEX)),
                innerHalf,
                255, 255, 255, innerA
        );
        poseStack.translate(0.0D, 0.0D, -0.004D);
        int shineInner = Mth.clamp((int) (175.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(INNER_HALO_TEX)),
                innerHalf * 1.02F,
                shineInner, (int) (shineInner * 0.88F), (int) (shineInner * 0.72F), 255
        );
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void renderDoubleSidedQuad(
            PoseStack poseStack, VertexConsumer consumer, float halfSize, int r, int g, int b, int a) {
        PoseStack.Pose entry = poseStack.last();
        Matrix4f pose = entry.pose();
        Matrix3f normal = entry.normal();

        // 正面（朝向背后观察者）
        consumer.vertex(pose, -halfSize, -halfSize, 0.0F).color(r, g, b, a)
                .uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, -halfSize, halfSize, 0.0F).color(r, g, b, a)
                .uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, halfSize, halfSize, 0.0F).color(r, g, b, a)
                .uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, halfSize, -halfSize, 0.0F).color(r, g, b, a)
                .uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();

        // 背面（朝向前方观察者）
        consumer.vertex(pose, halfSize, -halfSize, 0.0F).color(r, g, b, a)
                .uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, halfSize, halfSize, 0.0F).color(r, g, b, a)
                .uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -halfSize, halfSize, 0.0F).color(r, g, b, a)
                .uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -halfSize, -halfSize, 0.0F).color(r, g, b, a)
                .uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
    }
}
