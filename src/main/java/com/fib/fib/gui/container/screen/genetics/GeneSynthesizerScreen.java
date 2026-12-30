package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.GeneSynthesizerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因重组催化仪淡蓝生物科技 GUI（旋转 DNA + 六边形催化槽位）。
 */
public class GeneSynthesizerScreen extends AbstractContainerScreen<GeneSynthesizerMenu> {

    public GeneSynthesizerScreen(GeneSynthesizerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFFC58CFF);
        GeneGuiRenderer.drawEnergyBar(gg, x + 10, y + 22, 10, 46, menu.getEnergy(), menu.getMaxEnergy());

        // 3 个碎片输入六边形槽 + 催化剂六边形槽 + 输出六边形槽
        GeneGuiRenderer.drawHexSlot(gg, x + 34, y + 22, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 56, y + 22, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 78, y + 22, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 56, y + 48, 0xFFC58CFF);
        GeneGuiRenderer.drawHexSlot(gg, x + 134, y + 34, 0xFF69F0AE);

        // 旋转高能重组 DNA + 进度条
        float speed = menu.getProgress() > 0 ? 5.5F : 2.0F;
        GeneGuiRenderer.drawRotatingDna(gg, x + 160, y + 22, 7, 44, speed, 0xFFC58CFF, 0xFF5CE1FF);
        GeneGuiRenderer.drawProgressBar(gg, x + 100, y + 38, 28, 8, menu.getProgress(), menu.getMaxProgress(), 0xFFC58CFF);

        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 8, y + 84, y + 142);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);
        gg.drawString(this.font, Component.translatable("gui.fib_mod.gene_synthesizer.catalyst"), 78, 52, 0xFFD9A8FF, false);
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
