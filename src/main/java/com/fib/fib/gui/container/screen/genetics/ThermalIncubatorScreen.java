package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.gui.container.menu.genetics.ThermalIncubatorMenu;
import com.fib.fib.init.blockentity.genetics.ThermalIncubatorBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 温控培养箱淡蓝生物科技 GUI，实时响应下方冷/热源色彩并展示旋转 DNA。
 */
public class ThermalIncubatorScreen extends AbstractContainerScreen<ThermalIncubatorMenu> {

    public ThermalIncubatorScreen(ThermalIncubatorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        int temp = menu.getTempMode();
        int accent = temp == ThermalIncubatorBlockEntity.TEMP_HOT ? 0xFFFF7F50
                : (temp == ThermalIncubatorBlockEntity.TEMP_COLD ? 0xFF6CE5FF : 0xFF43F2B0);

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, accent);
        GeneGuiRenderer.drawEnergyBar(gg, x + 10, y + 22, 10, 46, menu.getEnergy(), menu.getMaxEnergy());

        // 六边形培养槽
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 22, accent);
        GeneGuiRenderer.drawHexSlot(gg, x + 44, y + 48, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 124, y + 35, accent);

        // 旋转 DNA 温控指示 + 培养进度条
        GeneGuiRenderer.drawRotatingDna(gg, x + 154, y + 22, 8, 44, 2.4F, accent, 0xFF56E1FF);
        GeneGuiRenderer.drawProgressBar(gg, x + 70, y + 41, 44, 8, menu.getProgress(), menu.getMaxProgress(), accent);

        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 8, y + 84, y + 142);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);

        int temp = menu.getTempMode();
        Component badge = switch (temp) {
            case ThermalIncubatorBlockEntity.TEMP_HOT -> Component.translatable("gui.fib_mod.thermal_incubator.temp_hot");
            case ThermalIncubatorBlockEntity.TEMP_COLD -> Component.translatable("gui.fib_mod.thermal_incubator.temp_cold");
            default -> Component.translatable("gui.fib_mod.thermal_incubator.temp_normal");
        };
        int col = temp == ThermalIncubatorBlockEntity.TEMP_HOT ? 0xFFFF8C66
                : (temp == ThermalIncubatorBlockEntity.TEMP_COLD ? 0xFF7CE8FF : 0xFF69F0AE);
        gg.drawString(this.font, badge, 70, 25, col, false);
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
