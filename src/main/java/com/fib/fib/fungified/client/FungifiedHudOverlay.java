package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 真菌化原生客户端 HUD、低生物质饥饿警告与不稳定滤镜层：
 * - 直接复用整合包现有 kubejs:textures/gui/biomass_bar_{background,overlay,tentacle}.png 美术资源
 * - 触手覆层（biomass_bar_tentacle.png）透明度随不稳定度动态脉动
 * - 生物质条下方叠加 3px 灵魂青蓝「主体稳定度」细槽（应急抽魂时闪烁）
 * - 生物质 <= 5 时渲染脉冲红字饥饿警示（原 hunger_text.js，不依赖 VisualJS）
 * - 稳定度低于 60% 或生物质 <= 5 时叠加全屏暗红菌丝暗角滤镜与失控脉动
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FungifiedHudOverlay {

    private static final ResourceLocation TEX_BG =
            new ResourceLocation("kubejs", "textures/gui/biomass_bar_background.png");
    private static final ResourceLocation TEX_FILL =
            new ResourceLocation("kubejs", "textures/gui/biomass_bar_overlay.png");
    private static final ResourceLocation TEX_TENTACLE =
            new ResourceLocation("kubejs", "textures/gui/biomass_bar_tentacle.png");

    private static float hungerFade = 0.0F;

    private FungifiedHudOverlay() {}

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("fungified_hud", OVERLAY);
    }

    public static final IGuiOverlay OVERLAY = (gui, gg, partialTick, screenW, screenH) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (mc.screen != null && !(mc.screen instanceof ChatScreen)) return;
        int stage = ClientFungifiedState.getStage();
        if (stage <= 0) {
            hungerFade = 0.0F;
            return;
        }

        int biomass = ClientFungifiedState.getBiomass();
        float stability = ClientFungifiedState.getStability();
        float instability = ClientFungifiedState.getInstabilityRatio();
        boolean feral = ClientFungifiedState.isFeral();
        boolean starving = biomass <= 5;
        float time = (mc.player.tickCount + partialTick) * 0.12F;

        hungerFade = Mth.clamp(hungerFade + (starving ? 0.05F : -0.05F), 0.0F, 1.0F);

        // 1. 不稳定 / 饥饿视觉暗角滤镜
        if (stability < 60.0F || feral || hungerFade > 0.02F) {
            float effectiveStab = Math.min(stability, 60.0F * (1.0F - hungerFade * 0.7F));
            renderInstabilityVignette(gg, screenW, screenH, effectiveStab, feral, time);
        }

        // 2. 低生物质饥饿警示文本（原 hunger_text.js）
        if (hungerFade > 0.02F) {
            float pulse = 0.72F + 0.28F * Mth.sin(time * 2.4F);
            int alpha = Math.max(8, Math.min(255, (int) (hungerFade * pulse * 255.0F)));
            int color = (alpha << 24) | 0xFF5555;
            String warn = Component.translatable("gui.fungified.hunger.text").getString();
            gg.pose().pushPose();
            gg.pose().translate(screenW / 2.0F, screenH / 2.0F + 50.0F, 0.0F);
            gg.pose().scale(1.6F, 1.6F, 1.0F);
            int tw = mc.font.width(warn);
            gg.drawString(mc.font, warn, -tw / 2, 0, color, true);
            gg.pose().popPose();
        }

        // 3. 左下角生物质条（沿用原 160x16 美术资源）
        int x = 12;
        int y = screenH - 22;
        int maxBio = Math.max(1, ClientFungifiedState.getMaxBiomass());
        float bioPct = Mth.clamp((float) biomass / maxBio, 0.0F, 1.0F);

        RenderSystem.enableBlend();
        gg.blit(TEX_BG, x, y, 0, 0, 160, 16, 160, 16);

        int fillW = Math.round(154 * bioPct);
        if (fillW > 0) {
            gg.blit(TEX_FILL, x + 3, y, 0, 0, fillW, 16, 154, 16);
        }

        float tentacleAlpha = Math.max(bioPct > 0.50F ? 0.60F : 0.0F, instability * (0.65F + 0.35F * Mth.sin(time * (1.0F + instability * 2.0F))));
        if (tentacleAlpha > 0.02F) {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, Mth.clamp(tentacleAlpha, 0.0F, 1.0F));
            gg.blit(TEX_TENTACLE, x, y, 0, 0, 160, 16, 160, 16);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        RenderSystem.disableBlend();

        // 4. 生物质条下方 3px 灵魂青蓝「主体稳定度」细槽
        int barY = y + 17;
        gg.fill(x + 3, barY, x + 157, barY + 3, 0xCC12161E);
        int stabW = Math.round(154 * Mth.clamp(stability / 100.0F, 0.0F, 1.0F));
        int stabColor;
        if (feral) {
            stabColor = 0xFFFF1E2D;
        } else if (stability <= 35.0F) {
            stabColor = (Mth.sin(time * 3.0F) > 0) ? 0xFF3BF0FF : 0xFFE63946;
        } else {
            stabColor = 0xFF3CE0D0;
        }
        if (stabW > 0) {
            gg.fill(x + 3, barY, x + 3 + stabW, barY + 3, stabColor);
        }

        // 5. 进化阶位与生物质数值文本
        int maxEvo = ClientFungifiedState.getMaxEvolution();
        String evoStr = maxEvo < 0 ? "∞ / ∞" : (ClientFungifiedState.getEvolution() + " / " + maxEvo);
        String stageName = Component.translatable("stage.fungified." + stage).getString();
        gg.drawString(mc.font, stageName + "  [" + evoStr + "]", x + 4, y - 10, 0xFFE8D5D5, true);
        gg.drawString(mc.font, biomass + "/" + maxBio, x + 166, y + 2, 0xFFD97B7B, true);
        gg.drawString(mc.font, Math.round(stability) + "%", x + 166, barY - 3, stabColor, true);
    };

    private static void renderInstabilityVignette(GuiGraphics gg, int w, int h, float stability, boolean feral, float time) {
        float severity = feral ? 1.0F : Mth.clamp((60.0F - stability) / 60.0F, 0.0F, 1.0F);
        float pulse = 0.78F + 0.22F * Mth.sin(time * (feral ? 3.5F : 1.6F));
        int alpha = (int) (severity * pulse * (feral ? 145 : 95));
        int edgeCol = (alpha << 24) | (feral ? 0x6A0610 : 0x4A0812);
        int clearCol = feral ? 0x006A0610 : 0x004A0812;

        int bandH = Math.max(24, (int) (h * (0.14F + 0.14F * severity)));
        int bandW = Math.max(28, (int) (w * (0.10F + 0.10F * severity)));

        gg.fillGradient(0, 0, w, bandH, edgeCol, clearCol);
        gg.fillGradient(0, h - bandH, w, h, clearCol, edgeCol);
        int sideAlpha = (alpha / 2) << 24;
        int sideCol = sideAlpha | (feral ? 0x52040C : 0x38060E);
        gg.fill(0, 0, bandW / 2, h, sideCol);
        gg.fill(w - bandW / 2, 0, w, h, sideCol);
    }
}
