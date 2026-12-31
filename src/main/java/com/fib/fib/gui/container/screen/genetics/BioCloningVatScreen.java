package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.BioCloningVatMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 生物克隆槽 PNG 纹理界面（右侧竖直玻璃营养液缸与上升气泡，零冗余 DNA 装饰）。
 */
public class BioCloningVatScreen extends AbstractContainerScreen<BioCloningVatMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/bio_cloning_vat_gui.png");

    public BioCloningVatScreen(BioCloningVatMenu menu, Inventory inv, Component title) {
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

        // 右侧竖直营养液培养缸实时液面与气泡
        int vatX = x + 107;
        int vatY = y + 22;
        int vatW = 54;
        int vatH = 48;
        int prog = menu.getProgress();
        int maxP = menu.getMaxProgress();
        float pct = maxP > 0 ? Mth.clamp((float) prog / (float) maxP, 0.0F, 1.0F) : 0.0F;
        int liquidH = prog > 0 ? Math.max(8, Math.round(vatH * pct)) : 10;
        int topLiquidY = vatY + vatH - liquidH;

        gg.fillGradient(vatX, topLiquidY, vatX + vatW, vatY + vatH, 0xCC2BE8A6, 0xDD137C69);
        gg.fill(vatX, topLiquidY, vatX + vatW, topLiquidY + 1, 0xEE99FFDF);

        // 动态上升气泡
        long now = System.currentTimeMillis() / (prog > 0 ? 75L : 220L);
        for (int b = 0; b < 5; b++) {
            int bx = vatX + 7 + (b * 10);
            int span = Math.max(4, liquidH - 4);
            int by = vatY + vatH - 3 - (int) ((now + b * 7L) % span);
            if (by > topLiquidY + 1) {
                gg.fill(bx, by, bx + 2, by + 2, 0xAAAEFFE8);
            }
        }

        // 进度百分比
        int pctInt = Math.round(pct * 100.0F);
        gg.drawCenteredString(this.font, pctInt + "%", vatX + vatW / 2, vatY + 20, 0xFFE6FFF7);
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
