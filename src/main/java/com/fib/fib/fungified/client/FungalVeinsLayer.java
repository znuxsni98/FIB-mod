package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 身体感染体征第一层：表层菌丝脉络覆层
 * - 贴合玩家原版 PlayerModel 骨骼（外扩 0.025F），兼容所有玩家皮肤且不遮挡原版结构
 * - 1 -> 5 阶永久加深菌丝侵蚀脉络（即使 100% 稳定度也可见感染印记）
 * - 稳定度 <= 35% 触发灵魂方舟/图腾抽魂时，叠加青蓝灵魂能量自发光脉冲，体现「灵魂对抗菌丝」
 */
public class FungalVeinsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final ResourceLocation VEINS_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_veins.png");
    private static final ResourceLocation SOUL_VEINS_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_veins_soul.png");

    public FungalVeinsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (player.isSpectator() || player.isInvisible()) return;
        int stage = ClientFungifiedState.getStage();
        if (stage <= 0) return;

        float stability = ClientFungifiedState.getStability();
        boolean feral = ClientFungifiedState.isFeral();
        float stageAlpha = Mth.clamp(0.22F + stage * 0.13F + (feral ? 0.18F : 0.0F), 0.25F, 0.92F);

        poseStack.pushPose();
        // 轻微外扩贴合皮肤表面，避免 Z-fighting
        poseStack.scale(1.015F, 1.012F, 1.015F);

        PlayerModel<AbstractClientPlayer> model = this.getParentModel();
        VertexConsumer veinsVc = buffer.getBuffer(RenderType.entityTranslucent(VEINS_TEX));
        model.renderToBuffer(poseStack, veinsVc, packedLight, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, stageAlpha);

        // 灵魂对抗脉冲（稳定度 <= 35% 应急抽魂阶段）
        if (!feral && stability <= 35.0F) {
            float soulPulse = 0.35F + 0.55F * (0.5F + 0.5F * Mth.sin(ageInTicks * 0.35F));
            VertexConsumer soulVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(SOUL_VEINS_TEX));
            model.renderToBuffer(poseStack, soulVc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0.45F, 0.95F, 1.0F, soulPulse);
        }

        poseStack.popPose();
    }

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
            for (String skin : event.getSkins()) {
                LivingEntityRenderer<? extends Player, ?> renderer = event.getSkin(skin);
                if (renderer instanceof PlayerRenderer playerRenderer) {
                    playerRenderer.addLayer(new FungalVeinsLayer(playerRenderer));
                }
            }
        }
    }
}
