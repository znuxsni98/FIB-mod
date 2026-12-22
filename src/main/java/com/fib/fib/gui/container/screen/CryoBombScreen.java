package com.fib.fib.gui.container.screen;

import com.fib.fib.gui.container.menu.CryoBombMenu;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.CryoBombActionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 冰冻炸弹战术控制终端界面。
 * <p>纯代码绘制暗色极寒战术终端风格 UI，提供倒计时调节、预设档位、红石联动开关、
 * 启动/中止引信以及双步确认的紧急立即引爆按钮，并实时展示冰封/降雪半径与 LSO 梯度温度。</p>
 */
public class CryoBombScreen extends AbstractContainerScreen<CryoBombMenu> {

    private Button btnMinus10;
    private Button btnMinus5;
    private Button btnMinus1;
    private Button btnPlus1;
    private Button btnPlus5;
    private Button btnPlus10;
    private Button btnPreset5;
    private Button btnPreset10;
    private Button btnPreset30;
    private Button btnArmToggle;
    private Button btnRedstone;
    private Button btnDetonateNow;

    private boolean confirmInstantDetonate = false;

    public CryoBombScreen(CryoBombMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 236;
        this.imageHeight = 196;
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        // 倒计时微调按钮行
        int row1Y = y + 72;
        btnMinus10 = addRenderableWidget(Button.builder(Component.literal("-10s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, -10))
                .bounds(x + 12, row1Y, 34, 18).build());
        btnMinus5 = addRenderableWidget(Button.builder(Component.literal("-5s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, -5))
                .bounds(x + 48, row1Y, 30, 18).build());
        btnMinus1 = addRenderableWidget(Button.builder(Component.literal("-1s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, -1))
                .bounds(x + 80, row1Y, 28, 18).build());

        btnPlus1 = addRenderableWidget(Button.builder(Component.literal("+1s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, 1))
                .bounds(x + 128, row1Y, 28, 18).build());
        btnPlus5 = addRenderableWidget(Button.builder(Component.literal("+5s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, 5))
                .bounds(x + 158, row1Y, 30, 18).build());
        btnPlus10 = addRenderableWidget(Button.builder(Component.literal("+10s"),
                b -> sendAction(CryoBombActionPacket.ACTION_ADJUST_TIME, 10))
                .bounds(x + 190, row1Y, 34, 18).build());

        // 快速预设 + 红石开关行
        int row2Y = y + 95;
        btnPreset5 = addRenderableWidget(Button.builder(Component.literal("5s"),
                b -> sendAction(CryoBombActionPacket.ACTION_SET_TIME, 5))
                .bounds(x + 12, row2Y, 32, 18).build());
        btnPreset10 = addRenderableWidget(Button.builder(Component.literal("10s"),
                b -> sendAction(CryoBombActionPacket.ACTION_SET_TIME, 10))
                .bounds(x + 46, row2Y, 34, 18).build());
        btnPreset30 = addRenderableWidget(Button.builder(Component.literal("30s"),
                b -> sendAction(CryoBombActionPacket.ACTION_SET_TIME, 30))
                .bounds(x + 82, row2Y, 34, 18).build());

        btnRedstone = addRenderableWidget(Button.builder(Component.empty(),
                b -> sendAction(CryoBombActionPacket.ACTION_TOGGLE_REDSTONE, 0))
                .bounds(x + 122, row2Y, 102, 18).build());

        // 主控操作行：启动/中止引信 + 立即引爆（二次点击确认防误触）
        int row3Y = y + 118;
        btnArmToggle = addRenderableWidget(Button.builder(Component.empty(), b -> {
            confirmInstantDetonate = false;
            if (menu.isArmed()) {
                sendAction(CryoBombActionPacket.ACTION_DISARM, 0);
            } else {
                sendAction(CryoBombActionPacket.ACTION_ARM, 0);
            }
        }).bounds(x + 12, row3Y, 106, 20).build());

        btnDetonateNow = addRenderableWidget(Button.builder(Component.empty(), b -> {
            if (!confirmInstantDetonate) {
                confirmInstantDetonate = true;
            } else {
                confirmInstantDetonate = false;
                sendAction(CryoBombActionPacket.ACTION_DETONATE_NOW, 0);
                onClose();
            }
        }).bounds(x + 122, row3Y, 102, 20).build());

        updateButtonStates();
    }

    private void sendAction(int action, int value) {
        ModMessages.sendToServer(new CryoBombActionPacket(menu.blockPos, action, value));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtonStates();
    }

    private void updateButtonStates() {
        boolean armed = menu.isArmed();
        btnMinus10.active = !armed;
        btnMinus5.active = !armed;
        btnMinus1.active = !armed;
        btnPlus1.active = !armed;
        btnPlus5.active = !armed;
        btnPlus10.active = !armed;
        btnPreset5.active = !armed;
        btnPreset10.active = !armed;
        btnPreset30.active = !armed;

        btnArmToggle.setMessage(Component.translatable(
                armed ? "gui.fib_mod.cryo_bomb.abort" : "gui.fib_mod.cryo_bomb.arm"));

        btnRedstone.setMessage(Component.translatable(
                menu.isRedstoneEnabled()
                        ? "gui.fib_mod.cryo_bomb.redstone_on"
                        : "gui.fib_mod.cryo_bomb.redstone_off"));

        btnDetonateNow.setMessage(Component.translatable(
                confirmInstantDetonate
                        ? "gui.fib_mod.cryo_bomb.detonate_confirm"
                        : "gui.fib_mod.cryo_bomb.detonate_now"));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        this.renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int w = this.imageWidth;
        int h = this.imageHeight;
        boolean armed = menu.isArmed();

        int accent = armed ? 0xFFE84038 : 0xFF38D4FF;
        int accentDim = armed ? 0xFF6B1E1B : 0xFF1A5A74;

        // 外框与暗色机壳背景
        g.fill(x, y, x + w, y + h, 0xFF101820);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF16212C);
        // 顶部状态灯条
        g.fill(x + 1, y + 1, x + w - 1, y + 4, accent);
        // 边框线
        g.renderOutline(x, y, w, h, accentDim);

        // 标题栏分割线
        g.fill(x + 10, y + 20, x + w - 10, y + 21, accentDim);

        // LCD 倒计时显示区
        int lcdX = x + 12;
        int lcdY = y + 26;
        int lcdW = w - 24;
        int lcdH = 40;
        g.fill(lcdX, lcdY, lcdX + lcdW, lcdY + lcdH, 0xFF0A1118);
        g.renderOutline(lcdX, lcdY, lcdW, lcdH, accentDim);

        // 进度条底槽
        int barX = lcdX + 8;
        int barY = lcdY + 28;
        int barW = lcdW - 16;
        int barH = 6;
        g.fill(barX, barY, barX + barW, barY + barH, 0xFF1A2836);

        int totalTicks = Math.max(1, menu.getCountdownSeconds() * 20);
        float progress = armed ? (float) menu.getRemainingTicks() / (float) totalTicks : 1.0F;
        int fillW = Math.max(0, Math.min(barW, Math.round(barW * progress)));
        g.fill(barX, barY, barX + fillW, barY + barH, accent);

        // 底部参数信息面板
        int infoX = x + 12;
        int infoY = y + 144;
        int infoW = w - 24;
        int infoH = 42;
        g.fill(infoX, infoY, infoX + infoW, infoY + infoH, 0xFF0C151D);
        g.renderOutline(infoX, infoY, infoW, infoH, 0xFF1D3B4D);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        boolean armed = menu.isArmed();
        int accent = armed ? 0xFFFF5C52 : 0xFF5CE1FF;

        // 标题
        g.drawString(this.font, this.title, 12, 8, 0xFFE6F4FA, false);

        // 状态角标
        Component statusText = Component.translatable(
                armed ? "gui.fib_mod.cryo_bomb.status_armed" : "gui.fib_mod.cryo_bomb.status_standby");
        int statusW = this.font.width(statusText);
        g.drawString(this.font, statusText, this.imageWidth - 12 - statusW, 8, accent, false);

        // LCD 主读数
        String timerStr;
        if (armed) {
            float sec = menu.getRemainingTicks() / 20.0F;
            timerStr = String.format("T - %05.1fs", sec);
        } else {
            timerStr = String.format("FUSE: %02ds", menu.getCountdownSeconds());
        }
        int tw = this.font.width(timerStr);
        g.drawString(this.font, timerStr, (this.imageWidth - tw) / 2, 36, accent, true);

        // 底部参数摘要
        g.drawString(this.font,
                Component.translatable("gui.fib_mod.cryo_bomb.spec_blast"),
                18, 150, 0xFF9DD8F0, false);
        g.drawString(this.font,
                Component.translatable("gui.fib_mod.cryo_bomb.spec_temp1"),
                18, 162, 0xFF72C4E8, false);
        g.drawString(this.font,
                Component.translatable("gui.fib_mod.cryo_bomb.spec_temp2"),
                18, 173, 0xFF5CA8CC, false);
    }
}
