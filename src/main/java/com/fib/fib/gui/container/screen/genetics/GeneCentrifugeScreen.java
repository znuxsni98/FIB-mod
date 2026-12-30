package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.GeneCentrifugeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因离心提纯机淡蓝生物科技 GUI（旋转 DNA + 六边形槽位）。
 */
public class GeneCentrifugeScreen extends AbstractContainerScreen<GeneCentrifugeMenu> {

    public GeneCentrifugeScreen(GeneCentrifugeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFF56E1FF);
        GeneGuiRenderer.drawEnergyBar(gg, x + 10, y + 22, 10, 46, menu.getEnergy(), menu.getMaxEnergy());

        // 4 个六边形机器槽位
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 22, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 48, 0xFF43F2B0);
        GeneGuiRenderer.drawHexSlot(gg, x + 116, y + 22, 0xFF5CE1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 116, y + 48, 0xFFFFB74D);

        // 中央旋转 DNA + 提纯进度条
        float speed = menu.getProgress() > 0 ? 5.2F : 1.6F;
        GeneGuiRenderer.drawRotatingDna(gg, x + 88, y + 20, 12, 34, speed, 0xFF5CE1FF, 0xFF43F2B0);
        GeneGuiRenderer.drawProgressBar(gg, x + 68, y + 58, 40, 7, menu.getProgress(), menu.getMaxProgress(), 0xFF56E1FF);

        // 右侧装饰旋转微型螺旋
        GeneGuiRenderer.drawRotatingDna(gg, x + 154, y + 24, 8, 40, 2.0F, 0x8856E1FF, 0x8843F2B0);

        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 8, y + 84, y + 142);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        renderTooltip(gg, mouseX, mouseY);

        if (GeneGuiRenderer.isInside(mouseX, mouseY, this.leftPos + 10, this.topPos + 22, 10, 46)) {
            gg.renderTooltip(this.font,
                    Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"),
                    mouseX, mouseY);
        }
    }
}
