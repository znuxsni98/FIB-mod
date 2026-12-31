package com.fib.fib.gui.container.screen;

import com.fib.fib.gui.container.menu.CryoBombMenu;
import com.fib.fib.init.entity.custom.CryoBombEntity;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.CryoBombActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/**
 * 冰冻炸弹「冰冻工业铁」风格控制界面（全自定义绘制，零原版按钮，贴合预览图）。
 * <ul>
 *   <li>未启动（取消二次确认密码）：第 1 步 输入 4 位起爆密码（输入满 4 位立即进入定时）→ 第 2 步 工业棘轮滑块定时 + 冰铁 ARM 启动；</li>
 *   <li>已启动：顶部冷蓝数码管实时倒计时 + 4 位密码解除键盘。</li>
 * </ul>
 */
public class CryoBombScreen extends AbstractContainerScreen<CryoBombMenu> {

    // ==================== 冰冻工业铁配色板（贴合预览图） ====================
    private static final int COL_OUTER_BORDER = 0xFF101820;
    private static final int COL_IRON_DARK    = 0xFF1E2934;
    private static final int COL_IRON_BODY    = 0xFF2F3D4B;
    private static final int COL_IRON_PANEL   = 0xFF3A4B5C;
    private static final int COL_BEVEL_LIGHT  = 0xFF6B859B;
    private static final int COL_BEVEL_DARK   = 0xFF18222C;
    private static final int COL_FROST_HI     = 0xFFC8F1FF;
    private static final int COL_FROST_MID    = 0xFF88D4F2;
    private static final int COL_RIVET_HI     = 0xFF8EA7BC;
    private static final int COL_RIVET_LO     = 0xFF16202A;

    private static final int COL_LCD_BG       = 0xFF0A141D;
    private static final int COL_LCD_BORDER_L = 0xFF162534;
    private static final int COL_LCD_BORDER_R = 0xFF5D7A91;
    private static final int COL_ICE_CYAN     = 0xFF64E8FF;
    private static final int COL_ICE_GLOW     = 0xFFA8F6FF;
    private static final int COL_ICE_DIM      = 0xFF225B70;
    private static final int COL_RED_LED      = 0xFFE64545;
    private static final int COL_RED_LED_HI   = 0xFFFF9696;
    private static final int COL_RED_LED_DIM  = 0xFF471B1E;

    private static final int COL_KEY_BG       = 0xFF25323F;
    private static final int COL_KEY_HOVER    = 0xFF364A5E;
    private static final int COL_KEY_BORDER_T = 0xFF5D778F;
    private static final int COL_KEY_BORDER_B = 0xFF151E27;

    private static final int COL_ARM_BG       = 0xFF2C5068;
    private static final int COL_ARM_HOVER    = 0xFF3B6E8E;
    private static final int COL_ARM_STRIPE   = 0xFF223E52;
    private static final int COL_ARM_BORDER_T = 0xFF88D8F5;
    private static final int COL_ARM_BORDER_B = 0xFF162A38;

    private static final int COL_TEXT_LIGHT   = 0xFFD9EEF7;
    private static final int COL_TEXT_MUTED   = 0xFF8CA6BA;
    private static final int COL_TEXT_ERR     = 0xFFFF6666;

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/cryo_bomb_gui.png");

    // 界面尺寸
    private static final int PANEL_W = 252;
    private static final int PANEL_H = 164;
    private static final int HEADER_H = 21;

    private static final int CLOSE_X = PANEL_W - 17;
    private static final int CLOSE_Y = 4;
    private static final int CLOSE_SIZE = 12;

    // 滑块区域（第 2 步）
    private static final int SLIDER_X = 20;
    private static final int SLIDER_Y = 84;
    private static final int SLIDER_W = PANEL_W - 40;
    private static final int SLIDER_H = 10;

    // 启动按钮区域（第 2 步）
    private static final int ARM_BTN_X = 134;
    private static final int ARM_BTN_Y = 106;
    private static final int ARM_BTN_W = 98;
    private static final int ARM_BTN_H = 22;

    // 键盘按钮尺寸（2×5）
    private static final int KEY_W = 38;
    private static final int KEY_H = 19;
    private static final int KEY_GAP_X = 5;
    private static final int KEY_GAP_Y = 5;
    private static final int KEY_START_X = (PANEL_W - (KEY_W * 5 + KEY_GAP_X * 4)) / 2;

    // 底部状态条
    private static final int STATUS_X = 16;
    private static final int STATUS_Y = PANEL_H - 24;
    private static final int STATUS_W = PANEL_W - 32;
    private static final int STATUS_H = 16;

    // 未启动流程（取消二次确认）：1 = 设置密码，2 = 定时滑块与启动
    private int step = 1;
    private final StringBuilder pinInput = new StringBuilder(4);
    private String enteredPin = "";
    private int selectedSeconds = 15;
    private boolean draggingSlider = false;

    private String errorMessage = null;
    private int errorFlashTicks = 0;
    private int lastPinErrorSeq = 0;
    private boolean lastArmedState = false;
    private int clientTick = 0;

    public CryoBombScreen(CryoBombMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
    }

    @Override
    protected void init() {
        super.init();
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
        int syncedSec = menu.getCountdownSeconds();
        if (syncedSec >= CryoBombEntity.MIN_COUNTDOWN_SECONDS) {
            this.selectedSeconds = syncedSec;
        }
        this.lastPinErrorSeq = menu.getPinErrorSeq();
        this.lastArmedState = menu.isArmed();
        this.step = 1;
        this.pinInput.setLength(0);
        this.enteredPin = "";
        this.errorMessage = null;
        this.errorFlashTicks = 0;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        clientTick++;
        if (errorFlashTicks > 0) {
            errorFlashTicks--;
            if (errorFlashTicks == 0) {
                errorMessage = null;
            }
        }

        int curErrSeq = menu.getPinErrorSeq();
        if (curErrSeq != lastPinErrorSeq) {
            lastPinErrorSeq = curErrSeq;
            pinInput.setLength(0);
            showError(Component.translatable("gui.fib_mod.cryo_bomb.pin_wrong").getString());
        }

        boolean armedNow = menu.isArmed();
        if (armedNow != lastArmedState) {
            lastArmedState = armedNow;
            pinInput.setLength(0);
            if (!armedNow) {
                step = 1;
                enteredPin = "";
                errorMessage = null;
                errorFlashTicks = 0;
            }
        }
    }

    private void showError(String msg) {
        this.errorMessage = msg;
        this.errorFlashTicks = 50;
    }

    private void playClickSound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.7F));
    }

    private void handleDigitPress(int digit) {
        if (digit < 0 || digit > 9) return;
        if (pinInput.length() >= 4) return;
        pinInput.append(digit);
        playClickSound(1.15F + digit * 0.025F);

        if (pinInput.length() == 4) {
            String entered = pinInput.toString();
            if (menu.isArmed()) {
                int pinVal = Integer.parseInt(entered);
                sendAction(CryoBombActionPacket.ACTION_DISARM_WITH_PIN, 0, pinVal);
            } else if (step == 1) {
                // 取消二次确认：输入 4 位密码后直接进入定时与启动
                enteredPin = entered;
                pinInput.setLength(0);
                step = 2;
                errorMessage = null;
                errorFlashTicks = 0;
            }
        }
    }

    private void handleBackspace() {
        if (!pinInput.isEmpty()) {
            pinInput.deleteCharAt(pinInput.length() - 1);
            playClickSound(0.85F);
        } else if (!menu.isArmed() && step == 2) {
            step = 1;
            enteredPin = "";
            playClickSound(0.8F);
        }
    }

    private void updateSliderFromMouse(double mouseX) {
        int absTrackX = leftPos + SLIDER_X;
        double ratio = Mth.clamp((mouseX - absTrackX) / (double) SLIDER_W, 0.0D, 1.0D);
        int range = CryoBombEntity.MAX_COUNTDOWN_SECONDS - CryoBombEntity.MIN_COUNTDOWN_SECONDS;
        int sec = CryoBombEntity.MIN_COUNTDOWN_SECONDS + (int) Math.round(ratio * range);
        if (sec != selectedSeconds) {
            selectedSeconds = sec;
        }
    }

    private void sendAction(int action, int value, int pin) {
        if (menu.entityId >= 0) {
            ModMessages.sendToServer(new CryoBombActionPacket(menu.entityId, action, value, pin));
        } else {
            ModMessages.sendToServer(new CryoBombActionPacket(menu.blockPos, action, value));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int rx = (int) mouseX - leftPos;
        int ry = (int) mouseY - topPos;

        if (inRect(rx, ry, CLOSE_X, CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE)) {
            playClickSound(0.9F);
            this.onClose();
            return true;
        }

        boolean armed = menu.isArmed();

        if (!armed && step == 2) {
            if (inRect(rx, ry, SLIDER_X - 4, SLIDER_Y - 5, SLIDER_W + 8, SLIDER_H + 10)) {
                draggingSlider = true;
                updateSliderFromMouse(mouseX);
                playClickSound(1.25F);
                return true;
            }
            if (inRect(rx, ry, ARM_BTN_X, ARM_BTN_Y, ARM_BTN_W, ARM_BTN_H)) {
                int pinVal = enteredPin.length() == 4 ? Integer.parseInt(enteredPin) : 0;
                sendAction(CryoBombActionPacket.ACTION_ARM_WITH_PIN, selectedSeconds, pinVal);
                playClickSound(1.35F);
                this.onClose();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int keypadTop = armed ? 80 : 68;
        for (int i = 0; i < 10; i++) {
            int row = i / 5;
            int col = i % 5;
            int kx = KEY_START_X + col * (KEY_W + KEY_GAP_X);
            int ky = keypadTop + row * (KEY_H + KEY_GAP_Y);
            if (inRect(rx, ry, kx, ky, KEY_W, KEY_H)) {
                handleDigitPress(i);
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingSlider && button == 0 && !menu.isArmed() && step == 2) {
            updateSliderFromMouse(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingSlider && button == 0) {
            draggingSlider = false;
            sendAction(CryoBombActionPacket.ACTION_SET_TIME, selectedSeconds, -1);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            handleBackspace();
            return true;
        }
        boolean keypadActive = menu.isArmed() || step == 1;
        if (keypadActive) {
            if (keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9) {
                handleDigitPress(keyCode - GLFW.GLFW_KEY_0);
                return true;
            }
            if (keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9) {
                handleDigitPress(keyCode - GLFW.GLFW_KEY_KP_0);
                return true;
            }
        } else if (!menu.isArmed() && step == 2) {
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                selectedSeconds = Math.max(CryoBombEntity.MIN_COUNTDOWN_SECONDS, selectedSeconds - 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                selectedSeconds = Math.min(CryoBombEntity.MAX_COUNTDOWN_SECONDS, selectedSeconds + 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                int pinVal = enteredPin.length() == 4 ? Integer.parseInt(enteredPin) : 0;
                sendAction(CryoBombActionPacket.ACTION_ARM_WITH_PIN, selectedSeconds, pinVal);
                this.onClose();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ==================== 冰冻工业铁自定义绘制 ====================

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        boolean armed = menu.isArmed();

        // 1. 冰冻工业铁 PNG 纹理底图（含壳体、铆钉、冷霜、导管槽与底部状态凹槽）
        g.blit(GUI_TEX, x, y, 0, 0, PANEL_W, PANEL_H, PANEL_W, PANEL_H);

        // 2. 左右两侧冷却液脉动冷光覆盖层
        drawCoolantPipe(g, x + 6, y + 35, 4, 96);
        drawCoolantPipe(g, x + PANEL_W - 10, y + 35, 4, 96);

        // 标题文字
        String headerTitle;
        if (armed) {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_disarm").getString();
        } else if (step == 1) {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_set_pin").getString();
        } else {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_timer").getString();
        }
        g.drawCenteredString(this.font, headerTitle, x + PANEL_W / 2, y + 7, COL_FROST_HI);

        // 右上角冷蓝关闭按钮
        int rx = mouseX - x;
        int ry = mouseY - y;
        boolean closeHover = inRect(rx, ry, CLOSE_X, CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE);
        g.fill(x + CLOSE_X, y + CLOSE_Y, x + CLOSE_X + CLOSE_SIZE, y + CLOSE_Y + CLOSE_SIZE, COL_OUTER_BORDER);
        g.fill(x + CLOSE_X + 2, y + CLOSE_Y + 2, x + CLOSE_X + CLOSE_SIZE - 2, y + CLOSE_Y + CLOSE_SIZE - 2,
                closeHover ? COL_ICE_GLOW : COL_ICE_CYAN);

        // 5. 主内容区域
        if (armed) {
            renderArmedDisarmView(g, x, y, rx, ry);
        } else if (step == 2) {
            renderTimerSetupView(g, x, y, rx, ry);
        } else {
            renderPinSetupView(g, x, y, rx, ry);
        }

        // 6. 底部暗色状态栏
        renderBottomStatusBar(g, x, y, armed);
    }

    private void drawCoolantPipe(GuiGraphics g, int px, int py, int w, int h) {
        g.fill(px, py, px + w, py + h, COL_OUTER_BORDER);
        g.fill(px + 1, py + 1, px + w - 1, py + h - 1, COL_ICE_DIM);
        int pulseY = py + 2 + (int) (((clientTick * 2) % Math.max(1, h - 10)));
        g.fill(px + 1, pulseY, px + w - 1, Math.min(py + h - 2, pulseY + 8), COL_ICE_CYAN);
        g.fill(px + 1, py + 1, px + 2, py + h - 1, COL_FROST_MID & 0x77FFFFFF);
    }

    private void drawCornerFrost(GuiGraphics g, int x, int y) {
        // 顶部与四角细微冰霜晶体边角
        g.fill(x + 2, y + 2, x + 14, y + 3, COL_FROST_HI);
        g.fill(x + 2, y + 2, x + 3, y + 10, COL_FROST_MID);
        g.fill(x + PANEL_W - 14, y + 2, x + PANEL_W - 2, y + 3, COL_FROST_HI);
        g.fill(x + 10, y + HEADER_H + 2, x + 28, y + HEADER_H + 3, COL_FROST_MID);
        g.fill(x + PANEL_W - 28, y + HEADER_H + 2, x + PANEL_W - 10, y + HEADER_H + 3, COL_FROST_MID);
        g.fill(x + 3, y + PANEL_H - 3, x + 16, y + PANEL_H - 2, COL_FROST_MID);
        g.fill(x + PANEL_W - 16, y + PANEL_H - 3, x + PANEL_W - 3, y + PANEL_H - 2, COL_FROST_MID);
    }

    /** 未启动第 1 步：4 位密码框 + 2×5 冰铁数字键盘（一步设定，免二次确认）。 */
    private void renderPinSetupView(GuiGraphics g, int x, int y, int rx, int ry) {
        drawPinBoxes(g, x, y + 31, 30, 28, false);
        drawKeypad(g, x, y + 68, rx, ry);

        String stepText = Component.translatable("gui.fib_mod.cryo_bomb.step_of", 1, 2).getString();
        g.drawString(this.font, stepText, x + 18, y + 118, COL_TEXT_MUTED, true);
    }

    /** 未启动第 2 步：深冷数码管 LCD + 工业棘轮滑块 + 冰铁 ARM 启动按钮。 */
    private void renderTimerSetupView(GuiGraphics g, int x, int y, int rx, int ry) {
        int lcdW = 136;
        int lcdH = 34;
        int lcdX = x + (PANEL_W - lcdW) / 2;
        int lcdY = y + 28;
        drawRecessedBox(g, lcdX, lcdY, lcdW, lcdH, COL_LCD_BG);

        // 左右两侧极寒温度微标 -196°C
        g.drawString(this.font, "-196°C", x + 16, lcdY + 13, COL_ICE_DIM, false);
        g.drawString(this.font, "-196°C", x + PANEL_W - 16 - this.font.width("-196°C"), lcdY + 13, COL_ICE_DIM, false);

        // 左上角冰蓝状态灯
        drawIceLed(g, lcdX + 8, lcdY + 8, true);

        // 2 倍放大冰蓝数码管 MM:SS
        String timeStr = formatMMSS(selectedSeconds);
        drawScaledCenteredText(g, timeStr, lcdX + lcdW / 2 + 6, lcdY + 10, 2.0F, COL_ICE_CYAN);

        // 引信标签与秒数
        g.drawString(this.font, Component.translatable("gui.fib_mod.cryo_bomb.fuse_label"),
                x + SLIDER_X, y + 70, COL_TEXT_LIGHT, true);
        String secText = Component.translatable("gui.fib_mod.cryo_bomb.seconds_unit", selectedSeconds).getString();
        g.drawString(this.font, secText, x + SLIDER_X + SLIDER_W - this.font.width(secText), y + 70, COL_ICE_CYAN, true);

        // 重型工业棘轮滑块
        int sx = x + SLIDER_X;
        int sy = y + SLIDER_Y;
        drawRecessedBox(g, sx, sy + 2, SLIDER_W, 6, COL_LCD_BG);

        int range = CryoBombEntity.MAX_COUNTDOWN_SECONDS - CryoBombEntity.MIN_COUNTDOWN_SECONDS;
        float ratio = range > 0 ? (float) (selectedSeconds - CryoBombEntity.MIN_COUNTDOWN_SECONDS) / (float) range : 0.0F;
        int fillW = Math.max(0, (int) ((SLIDER_W - 2) * ratio));
        if (fillW > 0) {
            g.fill(sx + 1, sy + 3, sx + 1 + fillW, sy + 7, COL_ICE_CYAN);
            g.fill(sx + 1, sy + 3, sx + 1 + fillW, sy + 4, COL_FROST_HI);
        }

        for (int i = 0; i <= 8; i++) {
            int tx = sx + 2 + (int) ((SLIDER_W - 4) * (i / 8.0F));
            g.fill(tx, sy + 10, tx + 1, sy + 12, COL_BEVEL_LIGHT);
        }

        // 重型钢制竖条拉杆
        int thumbW = 10;
        int thumbH = 14;
        int thumbX = sx + (int) ((SLIDER_W - thumbW) * ratio);
        int thumbY = sy - 2;
        g.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, COL_OUTER_BORDER);
        g.fill(thumbX + 1, thumbY + 1, thumbX + thumbW - 1, thumbY + thumbH - 1,
                draggingSlider ? COL_FROST_HI : COL_BEVEL_LIGHT);
        g.fill(thumbX + 3, thumbY + 3, thumbX + 4, thumbY + thumbH - 3, COL_IRON_DARK);
        g.fill(thumbX + 6, thumbY + 3, thumbX + 7, thumbY + thumbH - 3, COL_IRON_DARK);

        String stepText = Component.translatable("gui.fib_mod.cryo_bomb.step_of", 2, 2).getString();
        g.drawString(this.font, stepText, x + 18, y + 113, COL_TEXT_LIGHT, true);

        // 右侧霜铁斜纹 ARM 启动按钮
        boolean armHover = inRect(rx, ry, ARM_BTN_X, ARM_BTN_Y, ARM_BTN_W, ARM_BTN_H);
        int bx = x + ARM_BTN_X;
        int by = y + ARM_BTN_Y;
        g.fill(bx, by, bx + ARM_BTN_W, by + ARM_BTN_H, COL_OUTER_BORDER);
        g.fill(bx + 1, by + 1, bx + ARM_BTN_W - 1, by + ARM_BTN_H - 1, armHover ? COL_ARM_HOVER : COL_ARM_BG);
        // 工业警戒纹饰条
        for (int sxStripe = bx + 4; sxStripe < bx + ARM_BTN_W - 6; sxStripe += 10) {
            g.fill(sxStripe, by + 2, sxStripe + 4, by + 4, COL_ARM_STRIPE);
            g.fill(sxStripe, by + ARM_BTN_H - 4, sxStripe + 4, by + ARM_BTN_H - 2, COL_ARM_STRIPE);
        }
        g.fill(bx + 1, by + 1, bx + ARM_BTN_W - 1, by + 2, COL_ARM_BORDER_T);
        g.fill(bx + 1, by + ARM_BTN_H - 2, bx + ARM_BTN_W - 1, by + ARM_BTN_H - 1, COL_ARM_BORDER_B);

        String armLabel = Component.translatable("gui.fib_mod.cryo_bomb.start").getString();
        g.drawCenteredString(this.font, armLabel, bx + ARM_BTN_W / 2, by + 7, COL_FROST_HI);
    }

    /** 已启动状态：顶部实时倒计时冰蓝 LCD + 4 位密码框 + 2×5 解除键盘。 */
    private void renderArmedDisarmView(GuiGraphics g, int x, int y, int rx, int ry) {
        int lcdW = 120;
        int lcdH = 20;
        int lcdX = x + (PANEL_W - lcdW) / 2;
        int lcdY = y + 26;
        drawRecessedBox(g, lcdX, lcdY, lcdW, lcdH, COL_LCD_BG);

        int remTicks = menu.getRemainingTicks();
        int blinkPeriod = remTicks <= 40 ? 6 : 16;
        boolean ledOn = (clientTick % blinkPeriod) < (blinkPeriod / 2);
        drawAlertLed(g, lcdX + 6, lcdY + 6, ledOn);

        int remSec = (int) Math.ceil(remTicks / 20.0D);
        String timeStr = formatMMSS(remSec);
        int timeCol = remTicks <= 60 ? COL_TEXT_ERR : COL_ICE_CYAN;
        g.drawCenteredString(this.font, timeStr, lcdX + lcdW / 2 + 6, lcdY + 6, timeCol);

        drawPinBoxes(g, x, y + 50, 28, 24, true);
        drawKeypad(g, x, y + 80, rx, ry);
    }

    private void drawPinBoxes(GuiGraphics g, int x, int boxY, int boxW, int boxH, boolean compact) {
        int gap = 8;
        int totalW = boxW * 4 + gap * 3;
        int startX = x + (PANEL_W - totalW) / 2;
        boolean flashErr = errorFlashTicks > 0 && (errorFlashTicks / 4) % 2 == 0;

        for (int i = 0; i < 4; i++) {
            int bx = startX + i * (boxW + gap);
            drawRecessedBox(g, bx, boxY, boxW, boxH, COL_LCD_BG);

            boolean filled = i < pinInput.length();
            boolean active = i == pinInput.length();
            int underlineCol = flashErr ? COL_TEXT_ERR
                    : (filled || active ? COL_ICE_CYAN : COL_ICE_DIM);
            g.fill(bx + 4, boxY + boxH - 4, bx + boxW - 4, boxY + boxH - 3, underlineCol);

            if (filled) {
                String ch = String.valueOf(pinInput.charAt(i));
                if (compact) {
                    g.drawCenteredString(this.font, ch, bx + boxW / 2, boxY + (boxH - 11) / 2, COL_ICE_CYAN);
                } else {
                    drawScaledCenteredText(g, ch, bx + boxW / 2, boxY + 6, 1.5F, COL_ICE_CYAN);
                }
            }
        }
    }

    private void drawKeypad(GuiGraphics g, int x, int topY, int rx, int ry) {
        for (int i = 0; i < 10; i++) {
            int row = i / 5;
            int col = i % 5;
            int kx = KEY_START_X + col * (KEY_W + KEY_GAP_X);
            int ky = (topY - topPos) + row * (KEY_H + KEY_GAP_Y);
            boolean hover = inRect(rx, ry, kx, ky, KEY_W, KEY_H);

            int ax = x + kx;
            int ay = topPos + ky;
            g.fill(ax, ay, ax + KEY_W, ay + KEY_H, COL_OUTER_BORDER);
            g.fill(ax + 1, ay + 1, ax + KEY_W - 1, ay + KEY_H - 1, hover ? COL_KEY_HOVER : COL_KEY_BG);
            g.fill(ax + 1, ay + 1, ax + KEY_W - 1, ay + 2, COL_KEY_BORDER_T);
            g.fill(ax + 1, ay + KEY_H - 2, ax + KEY_W - 1, ay + KEY_H - 1, COL_KEY_BORDER_B);

            g.drawCenteredString(this.font, String.valueOf(i), ax + KEY_W / 2, ay + 6,
                    hover ? COL_ICE_GLOW : COL_TEXT_LIGHT);
        }
    }

    private void renderBottomStatusBar(GuiGraphics g, int x, int y, boolean armed) {
        int sx = x + STATUS_X;
        int sy = y + STATUS_Y;
        drawRecessedBox(g, sx, sy, STATUS_W, STATUS_H, COL_LCD_BG);

        boolean hasErr = errorMessage != null;
        int dotCol = hasErr ? COL_RED_LED : (armed ? COL_RED_LED : COL_ICE_CYAN);
        g.fill(sx + 5, sy + 5, sx + 11, sy + 11, COL_OUTER_BORDER);
        g.fill(sx + 6, sy + 6, sx + 10, sy + 10, dotCol);

        String hint;
        if (hasErr) {
            hint = errorMessage;
        } else if (armed) {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_disarm").getString();
        } else if (step == 1) {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_pin1").getString();
        } else {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_arm").getString();
        }

        g.drawString(this.font, hint, sx + 16, sy + 4, hasErr ? COL_TEXT_ERR : COL_TEXT_MUTED, false);
    }

    private void drawRecessedBox(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w, y + 1, COL_LCD_BORDER_L);
        g.fill(x, y, x + 1, y + h, COL_LCD_BORDER_L);
        g.fill(x, y + h - 1, x + w, y + h, COL_LCD_BORDER_R);
        g.fill(x + w - 1, y, x + w, y + h, COL_LCD_BORDER_R);
    }

    private void drawIceLed(GuiGraphics g, int x, int y, boolean on) {
        g.fill(x, y, x + 8, y + 8, COL_IRON_DARK);
        g.fill(x + 1, y + 1, x + 7, y + 7, on ? COL_ICE_CYAN : COL_ICE_DIM);
        if (on) {
            g.fill(x + 2, y + 2, x + 4, y + 4, COL_FROST_HI);
        }
    }

    private void drawAlertLed(GuiGraphics g, int x, int y, boolean on) {
        g.fill(x, y, x + 8, y + 8, COL_IRON_DARK);
        g.fill(x + 1, y + 1, x + 7, y + 7, on ? COL_RED_LED : COL_RED_LED_DIM);
        if (on) {
            g.fill(x + 2, y + 2, x + 4, y + 4, COL_RED_LED_HI);
        }
    }

    private void drawRivet(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 3, y + 3, COL_RIVET_LO);
        g.fill(x, y, x + 2, y + 2, COL_RIVET_HI);
    }

    private void drawScaledCenteredText(GuiGraphics g, String text, int centerX, int topY, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(centerX, topY, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        int w = this.font.width(text);
        g.drawString(this.font, text, -w / 2, 0, color, false);
        g.pose().popPose();
    }

    private static String formatMMSS(int totalSeconds) {
        int sec = Math.max(0, totalSeconds);
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }

    private static boolean inRect(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }
}
