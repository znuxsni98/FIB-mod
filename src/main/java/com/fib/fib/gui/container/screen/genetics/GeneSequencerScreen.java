package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.network.GeneMachineActionPacket;
import com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因测序仪淡蓝生物科技 GUI（旋转 DNA + 六边形槽位 + 自定义非原版蓝图刻录按钮）。
 */
public class GeneSequencerScreen extends AbstractContainerScreen<GeneSequencerMenu> {

    public GeneSequencerScreen(GeneSequencerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFF62C3FF);
        GeneGuiRenderer.drawEnergyBar(gg, x + 10, y + 22, 10, 46, menu.getEnergy(), menu.getMaxEnergy());

        // 六边形测序与蓝图槽位
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 30, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 102, y + 30, 0xFF62C3FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 140, y + 30, 0xFFFFD866);

        // 旋转 DNA 扫描柱 + 测序进度条
        float speed = menu.getProgress() > 0 ? 4.8F : 1.8F;
        GeneGuiRenderer.drawRotatingDna(gg, x + 81, y + 20, 10, 32, speed, 0xFF62C3FF, 0xFF8CF5FF);
        GeneGuiRenderer.drawProgressBar(gg, x + 66, y + 54, 30, 7, menu.getProgress(), menu.getMaxProgress(), 0xFF62C3FF);

        // 自定义非原版“刻录蓝图”科技按钮
        boolean hoverCopy = GeneGuiRenderer.isInside(mouseX, mouseY, x + 100, y + 53, 64, 15);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + 100, y + 53, 64, 15,
                Component.translatable("gui.fib_mod.gene_sequencer.copy_blueprint"),
                false, hoverCopy, 0xFF62C3FF);

        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 8, y + 84, y + 142);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && GeneGuiRenderer.isInside((int) mouseX, (int) mouseY,
                this.leftPos + 100, this.topPos + 53, 64, 15)) {
            ModMessages.sendToServer(new GeneMachineActionPacket(
                    menu.blockEntity.getBlockPos(),
                    GeneMachineActionPacket.ACTION_SEQUENCER_COPY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
