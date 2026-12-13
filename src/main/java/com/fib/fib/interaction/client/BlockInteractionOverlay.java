package com.fib.fib.interaction.client;

import com.fib.fib.interaction.BlockInteractionRule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * 方块交互准星圆环进度条 HUD（风格与 {@code NukeCallerOverlay} 保持一致）。
 */
public class BlockInteractionOverlay {

    public static final IGuiOverlay HUD = BlockInteractionOverlay::render;

    private static final int RADIUS = 13;
    private static final int SEGMENTS = 72;

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick,
                               int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        BlockInteractionClientHandler.ClientActiveState active = BlockInteractionClientHandler.getLocalActive();
        if (active == null) return;

        float progress = Math.min(1.0F, (active.elapsedTicks + partialTick) / (float) active.durationTicks);
        BlockInteractionRule rule = active.rule;
        int color = rule != null ? rule.ringColor : 0xFF55FF55;
        Component label = rule != null
                ? Component.translatable(rule.actionLabel)
                : Component.translatable("fib_mod.interaction.action.default");

        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        Font font = mc.font;

        // 围绕准星的平滑圆环底轨与进度弧
        drawArc(graphics, cx, cy, RADIUS, 1.0F, 0x55000000);
        drawArc(graphics, cx, cy, RADIUS - 1, 1.0F, 0x35FFFFFF);
        if (progress > 0.0F) {
            drawArc(graphics, cx, cy, RADIUS, progress, color);
            drawArc(graphics, cx, cy, RADIUS - 1, progress, color);
        }

        // 动作标签（圆环下方）
        int labelY = cy + RADIUS + 6;
        graphics.drawString(font, label, cx - font.width(label) / 2, labelY, 0xFFFFFF, true);

        // 剩余秒数（标签下方）
        float remainSec = Math.max(0.0F, (active.durationTicks - active.elapsedTicks - partialTick) / 20.0F);
        String timeStr = String.format("%.1fs", remainSec);
        graphics.drawString(font, timeStr, cx - font.width(timeStr) / 2, labelY + 10, 0xCCCCCC, true);
    }

    private static void drawArc(GuiGraphics graphics, int cx, int cy, int radius, float fraction, int color) {
        int steps = Math.max(1, (int) (SEGMENTS * Math.min(1.0F, fraction)));
        for (int i = 0; i <= steps; i++) {
            double angle = -Math.PI / 2.0D + (2.0D * Math.PI * i) / SEGMENTS;
            int px = cx + (int) Math.round(Math.cos(angle) * radius);
            int py = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(px, py, px + 2, py + 2, color);
        }
    }
}
