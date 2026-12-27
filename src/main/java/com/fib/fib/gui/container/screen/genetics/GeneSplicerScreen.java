package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.network.GeneMachineActionPacket;
import com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu;
import com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因剪辑台暗色实验终端 GUI：支持切换“剔除坏基因”与“拆解碎片”两种模式。
 */
public class GeneSplicerScreen extends AbstractContainerScreen<GeneSplicerMenu> {

    private Button btnPurge;
    private Button btnDissect;

    public GeneSplicerScreen(GeneSplicerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void init() {
        super.init();
        btnPurge = addRenderableWidget(Button.builder(
                        Component.translatable("gui.fib_mod.gene_splicer.mode_purge"),
                        b -> ModMessages.sendToServer(new GeneMachineActionPacket(
                                menu.blockEntity.getBlockPos(),
                                GeneMachineActionPacket.ACTION_SPLICER_PURGE)))
                .bounds(this.leftPos + 34, this.topPos + 52, 62, 16)
                .build());

        btnDissect = addRenderableWidget(Button.builder(
                        Component.translatable("gui.fib_mod.gene_splicer.mode_dissect"),
                        b -> ModMessages.sendToServer(new GeneMachineActionPacket(
                                menu.blockEntity.getBlockPos(),
                                GeneMachineActionPacket.ACTION_SPLICER_DISSECT)))
                .bounds(this.leftPos + 100, this.topPos + 52, 62, 16)
                .build());

        updateButtonStates();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtonStates();
    }

    private void updateButtonStates() {
        if (btnPurge != null && btnDissect != null) {
            boolean isPurge = menu.getMode() == GeneSplicerBlockEntity.MODE_PURGE;
            btnPurge.active = !isPurge;
            btnDissect.active = isPurge;
        }
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        gg.fill(x, y, x + imageWidth, y + imageHeight, 0xFF161C24);
        gg.renderOutline(x, y, imageWidth, imageHeight, 0xFF395066);
        gg.fill(x + 2, y + 2, x + imageWidth - 2, y + 16, 0xFF1E2936);

        // FE 能量槽
        int eX = x + 12;
        int eY = y + 20;
        int eW = 12;
        int eH = 48;
        gg.fill(eX, eY, eX + eW, eY + eH, 0xFF0D1117);
        gg.renderOutline(eX, eY, eW, eH, 0xFF395066);
        int fillH = (int) ((long) menu.getEnergy() * (eH - 2) / menu.getMaxEnergy());
        if (fillH > 0) {
            gg.fill(eX + 1, eY + eH - 1 - fillH, eX + eW - 1, eY + eH - 1, 0xFF2ED573);
        }

        // 槽位底框
        drawSlotBox(gg, x + 44, y + 26);
        drawSlotBox(gg, x + 112, y + 26);
        drawSlotBox(gg, x + 136, y + 26);

        // 进度条
        int pX = x + 68;
        int pY = y + 30;
        int pW = 36;
        int pH = 8;
        gg.fill(pX, pY, pX + pW, pY + pH, 0xFF0D1117);
        gg.renderOutline(pX, pY, pW, pH, 0xFF395066);
        int progW = (int) ((long) menu.getProgress() * (pW - 2) / menu.getMaxProgress());
        if (progW > 0) {
            int barColor = menu.getMode() == GeneSplicerBlockEntity.MODE_PURGE ? 0xFFFF9F43 : 0xFFA29BFE;
            gg.fill(pX + 1, pY + 1, pX + 1 + progW, pY + pH - 1, barColor);
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlotBox(gg, x + 8 + col * 18, y + 84 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlotBox(gg, x + 8 + col * 18, y + 142);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 5, 0xFFE6F4FF, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, 0xFF9EB3C2, false);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        renderTooltip(gg, mouseX, mouseY);

        int eX = this.leftPos + 12;
        int eY = this.topPos + 20;
        if (mouseX >= eX && mouseX <= eX + 12 && mouseY >= eY && mouseY <= eY + 48) {
            gg.renderTooltip(this.font,
                    Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"),
                    mouseX, mouseY);
        }
    }

    private static void drawSlotBox(GuiGraphics gg, int sx, int sy) {
        gg.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF0E131A);
        gg.renderOutline(sx - 1, sy - 1, 18, 18, 0xFF33475B);
    }
}
