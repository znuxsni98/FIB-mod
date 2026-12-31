package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.GeneSynthesizerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因合成器 PNG 纹理界面（三碎片汇聚催化反应条，零冗余 DNA 装饰）。
 */
public class GeneSynthesizerScreen extends AbstractContainerScreen<GeneSynthesizerMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/gene_synthesizer_gui.png");

    public GeneSynthesizerScreen(GeneSynthesizerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        gg.blit(GUI_TEX, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);

        // FE 能量条
        GeneGuiRenderer.drawEnergyBar(gg, x + 11, y + 22, 7, 48, menu.getEnergy(), menu.getMaxEnergy());

        // 催化合成进度条
        int col = menu.getProgress() > 0 ? 0xFF5CE6FF : 0xFF285F7D;
        GeneGuiRenderer.drawProgressBar(gg, x + 99, y + 39, 26, 6, menu.getProgress(), menu.getMaxProgress(), col);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 5, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        renderTooltip(gg, mouseX, mouseY);
        if (GeneGuiRenderer.isInside(mouseX, mouseY, leftPos + 10, topPos + 21, 9, 50)) {
            gg.renderTooltip(this.font, Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"), mouseX, mouseY);
        }
    }
}
