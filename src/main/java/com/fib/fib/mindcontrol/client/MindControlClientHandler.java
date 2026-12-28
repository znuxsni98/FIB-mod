package com.fib.fib.mindcontrol.client;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.PsychicDominatorItem;
import com.fib.fib.network.packet.SyncMindControlStatePacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 心灵控制仪客户端处理器。
 * <ul>
 *   <li>当本地玩家处于被心灵控制状态时：渲染屏幕四周淡紫色呼吸边缘（类似反胃值 0 时的绿色边缘）并接管移动/视角；</li>
 *   <li>当本地玩家手持心灵控制仪时：在右下角显示当前模式与已控单位数量 HUD。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class MindControlClientHandler {

    private static boolean controlled = false;
    private static int remainingTicks = 0;
    private static int maxTicks = 200;
    private static boolean hasSteerTarget = false;
    private static double targetX = 0.0;
    private static double targetY = 0.0;
    private static double targetZ = 0.0;
    private static boolean attackMode = false;
    private static int ownedControlledCount = 0;

    private MindControlClientHandler() {
    }

    public static void applySyncPacket(SyncMindControlStatePacket pkt) {
        controlled = pkt.controlled;
        remainingTicks = pkt.remainingTicks;
        maxTicks = Math.max(1, pkt.maxTicks);
        hasSteerTarget = pkt.hasSteerTarget;
        targetX = pkt.targetX;
        targetY = pkt.targetY;
        targetZ = pkt.targetZ;
        attackMode = pkt.attackMode;
        ownedControlledCount = pkt.ownedControlledCount;
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        controlled = false;
        remainingTicks = 0;
        hasSteerTarget = false;
        ownedControlledCount = 0;
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!controlled) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        Input input = event.getInput();
        input.shiftKeyDown = false;
        input.leftImpulse = 0.0F;
        input.forwardImpulse = 0.0F;
        input.jumping = false;

        if (!hasSteerTarget) return;

        double dx = targetX - player.getX();
        double dy = targetY - player.getY();
        double dz = targetZ - player.getZ();
        double horizDistSqr = dx * dx + dz * dz;

        if (horizDistSqr > 2.25) {
            float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
            player.setYRot(Mth.rotLerp(0.18F, player.getYRot(), targetYaw));
            input.forwardImpulse = 1.0F;
            if (player.horizontalCollision && player.onGround()) {
                input.jumping = true;
            }
        }
        if (attackMode && horizDistSqr <= 12.25 && Math.abs(dy) <= 3.0 && player.tickCount % 16 == 0) {
            player.swing(player.getUsedItemHand());
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) return;

        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        // 1. 被心灵控制时：绘制屏幕四周淡紫色呼吸渐变边框（中心透明，类似反胃边缘）
        if (controlled && remainingTicks > 0) {
            float fadeOut = remainingTicks < 30 ? (remainingTicks / 30.0F) : 1.0F;
            float pulse = 0.80F + 0.20F * Mth.sin((player.tickCount + event.getPartialTick()) * 0.22F);
            float alphaFactor = Mth.clamp(fadeOut * pulse, 0.0F, 1.0F);
            renderLavenderEdgeVignette(g, sw, sh, alphaFactor);

            Component label = Component.translatable("hud.fib_mod.mind_controlled",
                    String.format("%.1f", remainingTicks / 20.0F));
            int lw = mc.font.width(label);
            int color = ((int) (alphaFactor * 255) << 24) | 0xE2A6FF;
            g.drawString(mc.font, label, (sw - lw) / 2, 18, color, true);
        }

        // 2. 手持心灵控制仪时：右下角显示当前模式与已控数量
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        ItemStack held = main.getItem() instanceof PsychicDominatorItem ? main
                : (off.getItem() instanceof PsychicDominatorItem ? off : ItemStack.EMPTY);
        if (!held.isEmpty()) {
            PsychicDominatorItem.Mode mode = PsychicDominatorItem.getMode(held);
            Component modeText = Component.translatable("hud.fib_mod.psychic_dominator.mode",
                    Component.translatable(mode.langKey).withStyle(mode.color));
            Component countText = Component.translatable("hud.fib_mod.psychic_dominator.count",
                    ownedControlledCount);
            int w = Math.max(mc.font.width(modeText), mc.font.width(countText)) + 14;
            int bx = sw - w - 10;
            int by = sh - 38;
            g.fill(bx, by, bx + w, by + 28, 0x991A1026);
            g.renderOutline(bx, by, w, 28, 0xCCB86BFF);
            g.drawString(mc.font, modeText, bx + 7, by + 5, 0xFFEEDDFF, false);
            g.drawString(mc.font, countText, bx + 7, by + 16, 0xFFCFA8FF, false);
        }
    }

    /**
     * 以多层渐隐带宽绘制屏幕四周淡紫色边缘，中心保持完全清晰透明。
     */
    private static void renderLavenderEdgeVignette(GuiGraphics g, int w, int h, float intensity) {
        RenderSystem.enableBlend();
        int borderDepth = Math.min(54, Math.min(w, h) / 4);
        int steps = 12;
        for (int i = 0; i < steps; i++) {
            float t = 1.0F - (float) i / (float) steps; // 1.0 最外圈 -> 0.0 内圈
            int alpha = Math.round(t * t * 135.0F * intensity);
            if (alpha <= 0) continue;
            // 淡紫色 #B855FF -> 内圈更偏粉紫 #D896FF
            int rgb = i < steps / 2 ? 0xB855FF : 0xD896FF;
            int argb = (alpha << 24) | rgb;
            int inset = Math.round(((float) i / (float) steps) * borderDepth);
            int thick = Math.max(2, borderDepth / steps + 1);

            // 上 / 下 / 左 / 右
            g.fill(inset, inset, w - inset, inset + thick, argb);
            g.fill(inset, h - inset - thick, w - inset, h - inset, argb);
            g.fill(inset, inset + thick, inset + thick, h - inset - thick, argb);
            g.fill(w - inset - thick, inset + thick, w - inset, h - inset - thick, argb);
        }
    }
}
