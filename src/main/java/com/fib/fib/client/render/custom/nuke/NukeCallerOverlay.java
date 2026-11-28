package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.init.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * 呼叫器 HUD：锁定圆圈进度条、目标坐标、倒计时、自由视角提示。
 *
 * <p>只要手持呼叫器就显示，<b>不要求进入自由视角</b>——这样普通视角下
 * 长按右键也能看到圆圈进度。</p>
 */
public class NukeCallerOverlay {

    public static final IGuiOverlay HUD = NukeCallerOverlay::render;

    /** 圆圈半径。 */
    /** 圆圈半径（比原先小，避免遮挡视野）。 */
    private static final int RADIUS = 8;
    /** 圆圈相对准星的右上偏移。 */
    private static final int RING_OFFSET_X = 22;
    private static final int RING_OFFSET_Y = 22;
    /** 圆圈段数（越多越平滑）。 */
    private static final int SEGMENTS = 64;

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick,
                               int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }

        // 倒计时与手持无关：指令触发的核弹也要显示，所以先画倒计时再判断手持
        boolean holdingCaller = player.getMainHandItem().is(ModItems.NUKE_CALLER.get())
                || player.getOffhandItem().is(ModItems.NUKE_CALLER.get());

        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        Font font = mc.font;

        // ---------- 倒计时（任何人、任何手持状态都显示） ----------
        renderCountdown(font, graphics, cx);

        if (!holdingCaller) {
            return;
        }

        int progress = NukeCallerClientHandler.lockProgress;
        BlockPos aim = NukeCallerClientHandler.aimPos;
        boolean freeCam = NukeCallerClientHandler.freeCam;

        // 爆炸范围圈已改为世界空间渲染（见 BlastRangeRenderer），不再画在 HUD 上

        // 圆圈画在准星右上方，不遮挡十字
        int ringX = cx + RING_OFFSET_X;
        int ringY = cy - RING_OFFSET_Y;

        // ---------- 准星中心点 ----------
        graphics.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFFFFFF);

        // ---------- 圆圈进度条（右上方，小尺寸） ----------
        drawArc(graphics, ringX, ringY, RADIUS, 1.0F, 0x40FFFFFF);
        if (progress > 0) {
            drawArc(graphics, ringX, ringY, RADIUS, progress / 100.0F, 0xFF55FF55);
        }

        // ---------- 进度百分比（贴在圆圈下方） ----------
        if (progress > 0 || NukeCallerClientHandler.lockActive) {
            String pct = progress + "%";
            graphics.drawString(font, pct, ringX - font.width(pct) / 2, ringY + RADIUS + 3,
                    0xFFFF55, true);
        }

        // 文字统一从圆圈的右侧开始，避免和准星重叠
        int textX = ringX + RADIUS + 6;

        // ---------- 爆炸高度（滚轮调节） ----------
        if (freeCam) {
            int bh = NukeCallerClientHandler.blastHeight;
            String blastText = String.format("爆炸高度 +%d 格%s",
                    bh, bh == 0 ? "（地表）" : "");
            graphics.drawString(font, blastText, textX, ringY - 24, 0xFF8844, true);

            // 绝对坐标也标一下，方便对表
            String absY = String.format("实际 Y=%d", (int) NukeCallerClientHandler.blastCenterY());
            graphics.drawString(font, absY, textX, ringY - 12, 0xAAAAAA, true);
        }

        // ---------- 目标坐标 ----------
        if (aim != null) {
            String pos = String.format("%d %d %d", aim.getX(), aim.getY(), aim.getZ());
            graphics.drawString(font, pos, textX, ringY, 0x55FF55, true);
            double dist = player.position().distanceTo(Vec3.atCenterOf(aim));
            graphics.drawString(font, String.format("%.0fm", dist), textX, ringY + 11, 0xAAAAAA, true);
        } else {
            graphics.drawString(font, Component.translatable("fib_mod.caller.no_target"),
                    textX, ringY, 0xFF5555, true);
        }

        // ---------- 操作提示 ----------
        // 文案里的键名一律从 KeyMapping 实时取，玩家改键后不会再对不上
        MutableComponent hint = freeCam
                ? Component.translatable("fib_mod.caller.hint_freecam",
                        NukeCallerClientHandler.keyName(NukeCallerClientHandler.KEY_CAM_UP),
                        NukeCallerClientHandler.keyName(NukeCallerClientHandler.KEY_CAM_DOWN),
                        Component.translatable("key.mouse.right"),
                        NukeCallerClientHandler.keyName(NukeCallerClientHandler.KEY_FREECAM))
                : Component.translatable("fib_mod.caller.hint",
                        Component.translatable("key.mouse.right"),
                        NukeCallerClientHandler.keyName(NukeCallerClientHandler.KEY_FREECAM));
        graphics.drawString(font, hint, cx - font.width(hint) / 2,
                cy + 34, 0xCCCCCC, true);
    }

    /**
     * 剩余时间倒计时：锁定完成后出现在屏幕上方中央。
     * 数据来自服务端同步的 {@link NukeCallerClientHandler#countdownTicks}。
     */
    private static void renderCountdown(Font font, GuiGraphics graphics, int cx) {
        long remain = NukeCallerClientHandler.countdownTicks;
        if (remain < 0) {
            return;
        }
        long totalSeconds = (remain + 19) / 20;
        String time = String.format("%d:%02d", totalSeconds / 60, totalSeconds % 60);

        MutableComponent text = Component.translatable("fib_mod.caller.countdown_hud", time);
        int width = font.width(text);
        int x = cx - width / 2;
        int y = 12;

        graphics.fill(x - 6, y - 4, x + width + 6, y + 13, 0x88000000);
        graphics.renderOutline(x - 6, y - 4, width + 12, 17, 0xFFAA3333);

        int color = totalSeconds <= 30 ? 0xFF5555 : 0xFFAA00;
        graphics.drawString(font, text, x, y, color, true);
    }

    /**
     * 用矩形近似画一段圆弧。
     *
     * @param progress 0~1，从正上方顺时针填充
     */
    private static void drawArc(GuiGraphics graphics, int cx, int cy, int radius,
                                float progress, int color) {
        float clamped = Math.max(0.0F, Math.min(1.0F, progress));
        int segments = Math.max(1, (int) (SEGMENTS * clamped));
        for (int i = 0; i < segments; i++) {
            double angle = -Math.PI / 2.0D + (Math.PI * 2.0D) * i / SEGMENTS;
            int x = cx + (int) Math.round(Math.cos(angle) * radius);
            int y = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(x - 1, y - 1, x + 1, y + 1, color);
        }
    }

    /**
     * 画出核爆各层范围的同心圆，<b>与实际 3D 半径贴合</b>。
     *
     * <p>关键在于透视投影：相机在爆心正上方 <b>D</b> 格处垂直向下看，
     * 半径 R 格的圆在屏幕上的像素半径是</p>
     * <pre>
     *   r_px = (R / D) × (屏幕半高 / tan(FOV/2))
     * </pre>
     * <p>之前用的是 {@code R / 相机高度 × 屏幕半高}，漏掉了 FOV 因子，
     * 而且「相机高度」用的是相对玩家的高度而不是到爆心平面的真实距离，
     * 于是圈的大小与地面上的实际范围对不上。</p>
     *
     * <p>这里的 D 取「相机 Y − 爆心 Y」，即相机到爆炸平面的真实垂直距离。</p>
     */
    private static void drawBlastRanges(GuiGraphics graphics, Minecraft mc, BlockPos aim,
                                        int screenWidth, int screenHeight) {
        // 相机到「爆炸平面」的真实垂直距离
        double camY = NukeCallerClientHandler.eyeYForProjection();
        double blastY = NukeCallerClientHandler.blastCenterY();
        double depth = Math.max(1.0D, camY - blastY);

        // 透视因子：屏幕半高 / tan(FOV/2)
        double fovDeg = mc.options.fov().get();
        double fovRad = Math.toRadians(fovDeg);
        double halfH = screenHeight / 2.0D;
        double focal = halfH / Math.tan(fovRad / 2.0D);

        int cx = screenWidth / 2;
        int cy = screenHeight / 2;

        double[] radii = {8.0D, 16.0D, 60.0D, 80.0D, 100.0D, 160.0D};
        int[] colors = {
                0xFFFFFFFF, 0xFFFF5533, 0xFF9BC53D, 0xFF33CCCC, 0xFF8866FF, 0xFFAA88FF
        };

        for (int i = 0; i < radii.length; i++) {
            double radiusPxExact = (radii[i] / depth) * focal;
            int radiusPx = (int) Math.round(radiusPxExact);
            if (radiusPx < 3 || radiusPx > Math.max(screenWidth, screenHeight) * 3) {
                continue;
            }
            drawCircleOutline(graphics, cx, cy, radiusPx, colors[i]);

            // 最外圈标个半径数值，方便核对
            if (i == radii.length - 1 || radiusPx < 60) {
                String label = (int) radii[i] + "m";
                graphics.drawString(mc.font, label,
                        cx + radiusPx + 2, cy + 2, colors[i], true);
            }
        }
    }

    /** 画一圈虚线圆（比实心圆更不挡视野）。 */
    private static void drawCircleOutline(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        int steps = Math.max(24, Math.min(360, (int) (radius * 1.5D)));
        for (int i = 0; i < steps; i++) {
            // 虚线段：画 3 个点跳 2 个
            if (i % 5 >= 3) {
                continue;
            }
            double angle = Math.PI * 2.0D * i / steps;
            int x = cx + (int) Math.round(Math.cos(angle) * radius);
            int y = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }
}
