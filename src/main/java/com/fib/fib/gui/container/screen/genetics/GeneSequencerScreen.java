package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.network.GeneMachineActionPacket;
import com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因测序仪 PNG 纹理界面（横向光学波形/条码扫描窗 + 蓝图拓印按钮，零冗余 DNA 装饰）。
 */
public class GeneSequencerScreen extends AbstractContainerScreen<GeneSequencerMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/gene_sequencer_gui.png");

    private static final int COPY_BTN_X = 124;
    private static final int COPY_BTN_Y = 53;
    private static final int COPY_BTN_W = 42;
    private static final int COPY_BTN_H = 14;

    public GeneSequencerScreen(GeneSequencerMenu menu, Inventory inv, Component title) {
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
        GeneGuiRenderer.drawEnergyBar(gg, x + 11, y + 22, 8, 48, menu.getEnergy(), menu.getMaxEnergy());

        // 中央横向光学波形与扫描光束
        int wx = x + 65;
        int wy = y + 25;
        int ww = 32;
        int wh = 26;
        boolean running = menu.getProgress() > 0;
        double t = System.currentTimeMillis() / (running ? 160.0D : 650.0D);
        int midY = wy + wh / 2;
        for (int dx = 1; dx < ww - 1; dx += 2) {
            double amp = running ? 9.0D : 3.5D;
            int barH = (int) Math.abs(Math.sin(t + dx * 0.35D) * amp) + 1;
            int col = running ? 0xFF4DE8E0 : 0xFF285F6B;
            gg.fill(wx + dx, midY - barH, wx + dx + 1, midY + barH, col);
        }
        if (running) {
            int scanX = wx + 1 + (int) ((System.currentTimeMillis() / 45L) % (ww - 2));
            gg.fill(scanX, wy + 1, scanX + 1, wy + wh - 1, 0xCC99FFFF);
        }

        // 底部测序进度条
        GeneGuiRenderer.drawProgressBar(gg, x + 45, y + 57, 72, 6, menu.getProgress(), menu.getMaxProgress(), 0xFF4DE8E0);

        // 蓝图拓印按钮
        boolean hoverCopy = GeneGuiRenderer.isInside(mouseX, mouseY, x + COPY_BTN_X, y + COPY_BTN_Y, COPY_BTN_W, COPY_BTN_H);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + COPY_BTN_X, y + COPY_BTN_Y, COPY_BTN_W, COPY_BTN_H,
                Component.translatable("gui.fib_mod.sequencer.copy"), true, hoverCopy, 0xFF69B4FF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && GeneGuiRenderer.isInside((int) mouseX, (int) mouseY,
                leftPos + COPY_BTN_X, topPos + COPY_BTN_Y, COPY_BTN_W, COPY_BTN_H)) {
            ModMessages.sendToServer(new GeneMachineActionPacket(
                    menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SEQUENCER_COPY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
        if (GeneGuiRenderer.isInside(mouseX, mouseY, leftPos + 10, topPos + 21, 10, 50)) {
            gg.renderTooltip(this.font, Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"), mouseX, mouseY);
        }
    }
}
