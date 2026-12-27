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
 * 亵渎之眼 Curios 渲染器：严格锁定在佩戴者脑后，渲染大范围诡异克系辉光与双层古神光晕。
 * <ul>
 *   <li>骨骼绑定：跟随 {@code humanoidModel.head}，固定悬浮在后脑勺外侧（{@code z = +0.38}，避开头盔不穿模）；</li>
 *   <li>宽幅诡异发光面：双层反向旋转的 {@link RenderType#eyes} 叠加辉光罩（直径 ~3.3 格），笼罩头肩轮廓；</li>
 *   <li>异常律动：外环慢转、内环反旋，并伴随周期性细微非欧抽搐（诡异窥视感）；</li>
 *   <li>若同时佩戴终末之环（{@code goety_revelation:halo_of_the_end}），自动收缩并压暗退居背景。</li>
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
        float baseScale = suppressedByEndHalo ? 0.68F : 1.0F;
        float alphaScale = suppressedByEndHalo ? 0.42F : 0.96F;
        float glowIntensity = suppressedByEndHalo ? 0.28F : 0.96F;

        float bob = Mth.sin(ageInTicks * 0.055F) * 0.025F;
        float pulse = 1.0F + Mth.sin(ageInTicks * 0.085F) * 0.04F;
        float glowPulse = 0.80F + 0.20F * Mth.sin(ageInTicks * 0.10F);

        // 诡异的偶发细微抽搐（每 ~3.5 秒短暂抖动一下，像古神透过躯壳窥视）
        float twitchCycle = ageInTicks % 72.0F;
        float twitchAmt = (twitchCycle < 3.5F) ? Mth.sin(twitchCycle * 7.5F) * 0.018F : 0.0F;
        float twitchRot = (twitchCycle < 3.5F) ? Mth.cos(twitchCycle * 9.0F) * 3.2F : 0.0F;

        poseStack.pushPose();

        // 严格跟随头部骨骼，确保无论转头、俯仰、潜行都牢牢固定在玩家脑后
        if (renderLayerParent.getModel() instanceof HumanoidModel<?> humanoidModel) {
            humanoidModel.head.translateAndRotate(poseStack);
        } else {
            ICurioRenderer.translateIfSneaking(poseStack, entity);
        }

        // 定位到脑后略上方（y = -0.34）且留出清晰悬空间隙（z = +0.38）
        poseStack.translate(twitchAmt, -0.34D + bob, 0.38D);
        poseStack.scale(baseScale, baseScale, baseScale);

        // 1A. 超宽底层猩红深紫放射晕轮（直径约 3.3 格，笼罩玩家头肩形成诡异压迫感）
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, 0.036D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 0.22F));
        float wideGlowHalf = 1.65F * (0.95F + 0.07F * glowPulse);
        int wR = Mth.clamp((int) (255.0F * glowIntensity * glowPulse), 0, 255);
        int wG = Mth.clamp((int) (175.0F * glowIntensity * glowPulse), 0, 255);
        int wB = Mth.clamp((int) (235.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(GLOW_HALO_TEX)),
                wideGlowHalf,
                wR, wG, wB, 255
        );
        poseStack.popPose();

        // 1B. 第二层反向慢旋晕轮（微倾 + 异相呼吸，制造非欧扭曲光影）
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, 0.022D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-ageInTicks * 0.42F + 28.0F + twitchRot));
        float midGlowHalf = 1.32F * (1.03F - 0.06F * glowPulse);
        int mR = Mth.clamp((int) (235.0F * glowIntensity * glowPulse), 0, 255);
        int mG = Mth.clamp((int) (125.0F * glowIntensity * glowPulse), 0, 255);
        int mB = Mth.clamp((int) (190.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(GLOW_HALO_TEX)),
                midGlowHalf,
                mR, mG, mB, 255
        );
        poseStack.popPose();

        // 2. 外环：黑曜猩红裂冠（放大至 0.86，气场压过头肩）+ 叠加辉光
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 0.52F));
        float outerHalf = 0.86F * pulse;
        int outerA = Mth.clamp((int) (alphaScale * 255.0F), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(OUTER_HALO_TEX)),
                outerHalf,
                255, 255, 255, outerA
        );
        poseStack.translate(0.0D, 0.0D, -0.005D);
        int shineOuter = Mth.clamp((int) (165.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(OUTER_HALO_TEX)),
                outerHalf * 1.02F,
                shineOuter, (int) (shineOuter * 0.82F), (int) (shineOuter * 0.78F), 255
        );
        poseStack.popPose();

        // 3. 内环：反向旋转古神法阵 + 偶发抽搐偏转 + 叠加圣光辉耀
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, -0.028D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-ageInTicks * 1.10F + twitchRot * 1.6F));
        float innerPulse = 1.0F + Mth.sin(ageInTicks * 0.13F + 1.2F) * 0.05F;
        float innerHalf = 0.58F * innerPulse;
        int innerA = Mth.clamp((int) (alphaScale * 0.95F * 255.0F), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(INNER_HALO_TEX)),
                innerHalf,
                255, 255, 255, innerA
        );
        poseStack.translate(0.0D, 0.0D, -0.005D);
        int shineInner = Mth.clamp((int) (200.0F * glowIntensity * glowPulse), 0, 255);
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.eyes(INNER_HALO_TEX)),
                innerHalf * 1.025F,
                shineInner, (int) (shineInner * 0.85F), (int) (shineInner * 0.70F), 255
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
