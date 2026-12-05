package com.fib.fib.gui.container.screen;

import com.fib.fib.gui.container.menu.TurretMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 炮塔物品栏界面。
 *
 * <p>没有专用贴图，直接用 {@code GuiGraphics.fill} 画底色与分区，
 * 避免再引入一张 PNG 资产。布局与 {@link TurretMenu} 的槽位坐标一一对应。</p>
 */
public class TurretScreen extends AbstractContainerScreen<TurretMenu> {

    /** 面板尺寸（与槽位布局匹配）。 */
    private static final int W = 176;
    private static final int H = 242;

    public TurretScreen(TurretMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = W;
        this.imageHeight = H;
        this.inventoryLabelY = H - 94;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // 主面板
        graphics.fill(x, y, x + W, y + H, 0xFF2B2F36);
        // 标题栏
        graphics.fill(x, y, x + W, y + 16, 0xFF3A404A);
        // 左侧功能槽区
        graphics.fill(x + 18, y + 12, x + 44, y + 132, 0xFF232830);
        // 右侧弹药区
        graphics.fill(x + 84, y + 24, x + 168, y + 84, 0xFF232830);
        // 玩家背包区
        graphics.fill(x + 4, y + 136, x + W - 4, y + H - 4, 0xFF232830);

        // 槽位小方框
        for (var slot : this.menu.slots) {
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF15181D);
            graphics.renderOutline(sx, sy, 18, 18, 0xFF4A525E);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }
}
