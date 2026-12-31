package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.ThermalIncubatorMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * 恒温培养箱 PNG 纹理界面（左侧三色温标水银柱 + 中央恒温玻璃培养舱，零冗余 DNA 装饰）。
 */
public class ThermalIncubatorScreen extends AbstractContainerScreen<ThermalIncubatorMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/thermal_incubator_gui.png");

    public ThermalIncubatorScreen(ThermalIncubatorMenu menu, Inventory inv, Component title) {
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

        // 三色温度计水银柱（0=低温冰蓝，1=常温琥珀，2=高温红橙）
        int tempMode = menu.getTempMode();
        int fillH = tempMode == 0 ? 15 : (tempMode == 1 ? 30 : 44);
        int tempCol = tempMode == 0 ? 0xFF56D8FF : (tempMode == 1 ? 0xFFFFB84D : 0xFFFF5959);
        int tx = x + 26;
        int ty = y + 70 - fillH;
        gg.fill(tx, ty, tx + 6, y + 70, tempCol);
        gg.fill(tx + 1, ty, tx + 2, y + 70, 0x88FFFFFF);

        // 中央恒温玻璃舱微光 + 温度状态文字
        boolean running = menu.getProgress() > 0;
        int glowAlpha = running ? 0x33 : 0x16;
        gg.fill(x + 67, y + 23, x + 117, y + 63, (glowAlpha << 24) | (tempCol & 0x00FFFFFF));
        String tempStr = tempMode == 0 ? "4°C" : (tempMode == 1 ? "37°C" : "85°C");
        gg.drawCenteredString(this.font, tempStr, x + 92, y + 39, tempCol);

        // 培养进度条
        GeneGuiRenderer.drawProgressBar(gg, x + 67, y + 67, 50, 4, menu.getProgress(), menu.getMaxProgress(), tempCol);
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
