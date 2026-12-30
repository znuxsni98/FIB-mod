package com.fib.fib.gui.container.screen.genetics;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 基因工程实验室统一淡蓝生物科技 GUI 渲染器：
 * <ul>
 *   <li>淡蓝冰青全息边框与微网格面板（零原版石砖/原版按钮风格）。</li>
 *   <li>六边形科技槽位（Hex Slot）。</li>
 *   <li>实时 3D 旋转像素 DNA 双螺旋动画。</li>
 *   <li>自定义光效按钮、能量条与生物波形进度条。</li>
 * </ul>
 */
public final class GeneGuiRenderer {

    // 统一淡蓝生物科技配色（Light-Blue Bio-Tech Lab）
    public static final int COL_BG_OUTER = 0xE8D8EEFA;
    public static final int COL_BG_PANEL = 0xF2102234;
    public static final int COL_BG_SOFT_BLUE = 0xF217314A;
    public static final int COL_HEADER = 0xFF1D4363;
    public static final int COL_BORDER_GLOW = 0xFF6CE5FF;
    public static final int COL_BORDER_DIM = 0xFF2B6F94;
    public static final int COL_GRID = 0x226CE5FF;
    public static final int COL_SLOT_BG = 0xFF0B1926;
    public static final int COL_SLOT_HEX_LINE = 0xFF56CCF2;
    public static final int COL_TEXT_TITLE = 0xFFEAF9FF;
    public static final int COL_TEXT_SUB = 0xFF9AD9F5;

    private GeneGuiRenderer() {}

    /**
     * 绘制淡蓝生物科技主面板（外层冰蓝微光框 + 科技暗蓝玻璃内底 + 细网格 + 顶部光带标题栏 + 四角高亮）。
     */
    public static void drawBioPanel(GuiGraphics gg, int x, int y, int w, int h, int accentColor) {
        // 外投影与柔和冰蓝边框
        gg.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xAA0A1622);
        gg.fill(x, y, x + w, y + h, COL_BG_SOFT_BLUE);
        // 顶部渐变冰蓝柔光区
        gg.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF1D3E5C, 0xFF102437);

        // 细微科技网格（每 12px）
        for (int gx = x + 12; gx < x + w - 4; gx += 12) {
            gg.fill(gx, y + 18, gx + 1, y + h - 4, COL_GRID);
        }
        for (int gy = y + 24; gy < y + h - 4; gy += 12) {
            gg.fill(x + 4, gy, x + w - 4, gy + 1, COL_GRID);
        }

        // 标题栏
        gg.fillGradient(x + 2, y + 2, x + w - 2, y + 17, 0xFF285C84, 0xFF1B3F5E);
        gg.fill(x + 2, y + 17, x + w - 2, y + 18, accentColor);

        // 外边框 + 四角冰蓝光角
        gg.renderOutline(x, y, w, h, COL_BORDER_DIM);
        gg.renderOutline(x + 1, y + 1, w - 2, h - 2, 0x4488E5FF);
        drawCornerBracket(gg, x, y, 8, 1, 1, accentColor);
        drawCornerBracket(gg, x + w - 1, y, 8, -1, 1, accentColor);
        drawCornerBracket(gg, x, y + h - 1, 8, 1, -1, accentColor);
        drawCornerBracket(gg, x + w - 1, y + h - 1, 8, -1, -1, accentColor);
    }

    private static void drawCornerBracket(GuiGraphics gg, int cx, int cy, int len, int dx, int dy, int col) {
        int x1 = Math.min(cx, cx + dx * len);
        int x2 = Math.max(cx, cx + dx * len) + 1;
        gg.fill(x1, cy, x2, cy + 1, col);
        int y1 = Math.min(cy, cy + dy * len);
        int y2 = Math.max(cy, cy + dy * len) + 1;
        gg.fill(cx, y1, cx + 1, y2, col);
    }

    /**
     * 绘制六边形科技槽位（用于所有基因机器核心物品槽）。
     * {@code (sx, sy)} 为 Minecraft 16×16 Slot 的左上角坐标。
     */
    public static void drawHexSlot(GuiGraphics gg, int sx, int sy, int accentColor) {
        int cx = sx + 8;
        int cy = sy + 8;
        int r = 11;

        // 逐行扫描填充正六边形内部（平顶六边形）
        for (int dy = -r; dy <= r; dy++) {
            int absY = Math.abs(dy);
            int halfW = absY <= 5 ? r : Math.max(4, r - (absY - 5) * 2 + 1);
            int py = cy + dy;
            if (absY == r) {
                gg.fill(cx - halfW, py, cx + halfW + 1, py + 1, accentColor);
            } else {
                gg.fill(cx - halfW, py, cx + halfW + 1, py + 1, COL_SLOT_BG);
                // 左右斜边发光轮廓
                gg.fill(cx - halfW, py, cx - halfW + 1, py + 1, accentColor);
                gg.fill(cx + halfW, py, cx + halfW + 1, py + 1, accentColor);
            }
        }
        // 内层柔和微光
        gg.fill(sx, sy, sx + 16, sy + 1, 0x336CE5FF);
        gg.fill(sx, sy + 15, sx + 16, sy + 16, 0x226CE5FF);
    }

    /**
     * 绘制玩家背包/快捷栏精简冰蓝槽位。
     */
    public static void drawInvSlot(GuiGraphics gg, int sx, int sy) {
        gg.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xCC0D1E2E);
        gg.renderOutline(sx - 1, sy - 1, 18, 18, 0xFF285575);
        gg.fill(sx, sy, sx + 16, sy + 1, 0x227CE8FF);
    }

    /**
     * 绘制玩家标准 3×9 背包 + 1×9 快捷栏槽位底框。
     */
    public static void drawPlayerInventorySlots(GuiGraphics gg, int startX, int invY, int hotbarY) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawInvSlot(gg, startX + col * 18, invY + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawInvSlot(gg, startX + col * 18, hotbarY);
        }
    }

    /**
     * 实时 3D 旋转像素 DNA 双螺旋动画。
     */
    public static void drawRotatingDna(GuiGraphics gg, int cx, int topY, int radiusX, int height,
                                       float speed, int strandACol, int strandBCol) {
        double phase = (System.currentTimeMillis() / 1000.0D) * speed;
        int step = 3;
        for (int dy = 0; dy < height; dy += step) {
            double angle = phase + (dy * 0.16D);
            double sinA = Math.sin(angle);
            double cosA = Math.cos(angle);
            int xA = cx + (int) Math.round(sinA * radiusX);
            int xB = cx - (int) Math.round(sinA * radiusX);
            int py = topY + dy;

            // 碱基对横梯（每隔 6px 画一条半透明冰蓝连接横杆）
            if (dy % 6 == 0) {
                int minX = Math.min(xA, xB);
                int maxX = Math.max(xA, xB);
                if (maxX - minX > 2) {
                    int rungCol = cosA >= 0 ? 0x997CE8FF : 0x5548A8D8;
                    gg.fill(minX + 1, py + 1, maxX, py + 2, rungCol);
                }
            }

            // 按深度（cosA）先后绘制两条链的发光像素点
            int backCol = cosA >= 0 ? dimColor(strandBCol) : dimColor(strandACol);
            int frontCol = cosA >= 0 ? strandACol : strandBCol;
            int backX = cosA >= 0 ? xB : xA;
            int frontX = cosA >= 0 ? xA : xB;

            gg.fill(backX - 1, py, backX + 1, py + 2, backCol);
            gg.fill(frontX - 1, py, frontX + 2, py + 2, frontCol);
            gg.fill(frontX, py, frontX + 1, py + 1, 0xEEFFFFFF);
        }
    }

    private static int dimColor(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = ((argb >>> 16) & 0xFF) * 6 / 10;
        int g = ((argb >>> 8) & 0xFF) * 6 / 10;
        int b = (argb & 0xFF) * 6 / 10;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * 绘制发光 FE 能量条。
     */
    public static void drawEnergyBar(GuiGraphics gg, int x, int y, int w, int h, int energy, int maxEnergy) {
        gg.fill(x, y, x + w, y + h, COL_SLOT_BG);
        gg.renderOutline(x, y, w, h, COL_BORDER_DIM);
        int innerH = h - 2;
        int fillH = maxEnergy > 0 ? Mth.clamp((int) ((long) energy * innerH / maxEnergy), 0, innerH) : 0;
        if (fillH > 0) {
            gg.fillGradient(x + 1, y + h - 1 - fillH, x + w - 1, y + h - 1, 0xFF5CF2FF, 0xFF1EC98B);
            gg.fill(x + 2, y + h - 1 - fillH, x + 3, y + h - 1, 0x88FFFFFF);
        }
    }

    /**
     * 绘制生物波形进度条。
     */
    public static void drawProgressBar(GuiGraphics gg, int x, int y, int w, int h, int progress, int maxProgress, int fillCol) {
        gg.fill(x, y, x + w, y + h, COL_SLOT_BG);
        gg.renderOutline(x, y, w, h, COL_BORDER_DIM);
        int innerW = w - 2;
        int progW = maxProgress > 0 ? Mth.clamp((int) ((long) progress * innerW / maxProgress), 0, innerW) : 0;
        if (progW > 0) {
            gg.fill(x + 1, y + 1, x + 1 + progW, y + h - 1, fillCol);
            gg.fill(x + 1, y + 1, x + 1 + progW, y + 2, 0x66FFFFFF);
        }
    }

    /**
     * 绘制自定义非原版淡蓝科技按钮。
     */
    public static void drawSciFiButton(GuiGraphics gg, Font font, int x, int y, int w, int h,
                                       Component label, boolean active, boolean hovered, int accentCol) {
        int bgTop = active ? (hovered ? 0xFF2B6F99 : 0xFF1E5275) : (hovered ? 0xFF20425C : 0xFF132A3E);
        int bgBot = active ? (hovered ? 0xFF1D4F70 : 0xFF153B56) : 0xFF0E1F2E;
        int border = active ? accentCol : (hovered ? 0xFF5CD6FF : COL_BORDER_DIM);

        gg.fillGradient(x, y, x + w, y + h, bgTop, bgBot);
        gg.renderOutline(x, y, w, h, border);
        if (active) {
            gg.fill(x + 1, y + 1, x + w - 1, y + 2, 0x55FFFFFF);
        }

        int tw = font.width(label);
        int tx = x + (w - tw) / 2;
        int ty = y + (h - 8) / 2;
        int textCol = active ? 0xFFFFFFFF : (hovered ? 0xFFD9F7FF : 0xFF96C7E0);
        gg.drawString(font, label, tx, ty, textCol, false);
    }

    public static boolean isInside(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
