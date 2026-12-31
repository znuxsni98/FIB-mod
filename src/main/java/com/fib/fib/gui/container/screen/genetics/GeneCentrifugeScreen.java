package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.GeneCentrifugeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * 基因离心机 PNG 纹理界面（圆形离心转子表盘 + 零冗余 DNA 装饰）。
 */
public class GeneCentrifugeScreen extends AbstractContainerScreen<GeneCentrifugeMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/gene_centrifuge_gui.png");

    public GeneCentrifugeScreen(GeneCentrifugeMenu menu, Inventory inv, Component title) {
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

        // 左侧 FE 能量条
        GeneGuiRenderer.drawEnergyBar(gg, x + 11, y + 22, 8, 48, menu.getEnergy(), menu.getMaxEnergy());

        // 中央圆形离心转子实时旋转指针（无 DNA 装饰）
        int cx = x + 88;
        int cy = y + 43;
        boolean running = menu.getProgress() > 0;
        double speed = running ? 0.012D : 0.0015D;
        double baseAngle = System.currentTimeMillis() * speed;
        for (int arm = 0; arm < 4; arm++) {
            double ang = baseAngle + arm * (Math.PI / 2.0D);
            int tx = cx + (int) Math.round(Math.cos(ang) * 12.0D);
            int ty = cy + (int) Math.round(Math.sin(ang) * 12.0D);
            int mx = cx + (int) Math.round(Math.cos(ang) * 6.0D);
            int my = cy + (int) Math.round(Math.sin(ang) * 6.0D);
            int armCol = running ? 0xFF56E4FF : 0xFF2B607A;
            gg.fill(mx - 1, my - 1, mx + 1, my + 1, armCol);
            gg.fill(tx - 2, ty - 2, tx + 2, ty + 2, running ? 0xFF7AF2FF : 0xFF397694);
            gg.fill(tx - 1, ty - 1, tx + 1, ty + 1, running ? 0xFFFFFFFF : 0xFF5296B8);
        }
        // 中心轴心
        gg.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFF52D8F5);
        gg.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFE6FAFF);

        // 底部离心进度条
        GeneGuiRenderer.drawProgressBar(gg, x + 65, y + 66, 46, 5, menu.getProgress(), menu.getMaxProgress(), 0xFF52E0FF);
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
