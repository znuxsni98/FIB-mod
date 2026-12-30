package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.BioCloningVatMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 生物克隆舱淡蓝生物科技 GUI（旋转 DNA + 六边形胚胎培育槽位）。
 */
public class BioCloningVatScreen extends AbstractContainerScreen<BioCloningVatMenu> {

    public BioCloningVatScreen(BioCloningVatMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFF43F2B0);
        GeneGuiRenderer.drawEnergyBar(gg, x + 10, y + 22, 10, 46, menu.getEnergy(), menu.getMaxEnergy());

        // 六边形基因蓝图、营养质、胚胎槽位
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 24, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 48, 0xFF43F2B0);
        GeneGuiRenderer.drawHexSlot(gg, x + 76, y + 36, 0xFFFFD866);

        // 右侧旋转 DNA 培养舱 + 克隆进度条
        float speed = menu.getProgress() > 0 ? 3.8F : 1.5F;
        GeneGuiRenderer.drawRotatingDna(gg, x + 156, y + 22, 8, 44, speed, 0xFF43F2B0, 0xFF5CE1FF);
        GeneGuiRenderer.drawProgressBar(gg, x + 102, y + 40, 44, 9, menu.getProgress(), menu.getMaxProgress(), 0xFF43F2B0);

        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 8, y + 84, y + 142);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);

        int pct = menu.getProgress() * 100 / menu.getMaxProgress();
        Component status = pct > 0
                ? Component.translatable("gui.fib_mod.bio_cloning_vat.cloning", pct)
                : Component.translatable("gui.fib_mod.bio_cloning_vat.idle");
        gg.drawString(this.font, status, 102, 26, pct > 0 ? 0xFF43F2B0 : 0xFF8AB8CC, false);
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
