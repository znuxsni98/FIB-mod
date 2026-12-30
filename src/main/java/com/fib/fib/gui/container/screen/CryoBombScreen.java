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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/**
 * 冰冻炸弹军用战术 C4 风格控制界面（全自定义绘制，零原版石质按钮）。
 * <ul>
 *   <li>未启动：第 1 步 设置 4 位起爆密码 → 第 2 步 确认 4 位起爆密码 → 第 3 步 滑块定时 + 开启；</li>
 *   <li>已启动：显示实时倒计时 LCD + 4 位密码键盘，输入正确密码安全解除，输错闪烁红色提示。</li>
 * </ul>
 */
public class CryoBombScreen extends AbstractContainerScreen<CryoBombMenu> {

    // ==================== 军用橄榄绿配色板 ====================
    private static final int COL_OUTER_BORDER = 0xFF141812;
    private static final int COL_BEVEL_LIGHT  = 0xFF636E52;
    private static final int COL_BEVEL_DARK   = 0xFF2B3124;
    private static final int COL_BODY_OLIVE   = 0xFF47503B;
    private static final int COL_HEADER_BG    = 0xFF39412F;
    private static final int COL_RIVET_HI     = 0xFF727D61;
    private static final int COL_RIVET_LO     = 0xFF23281D;

    private static final int COL_LCD_BG       = 0xFF0D0F0C;
    private static final int COL_LCD_BORDER_L = 0xFF23281E;
    private static final int COL_LCD_BORDER_R = 0xFF657055;
    private static final int COL_AMBER        = 0xFFE89B1E;
    private static final int COL_AMBER_DIM    = 0xFF8A5C14;
    private static final int COL_AMBER_BRIGHT = 0xFFFFBA42;
    private static final int COL_RED_LED      = 0xFFD93B2B;
    private static final int COL_RED_LED_HI   = 0xFFFF7A66;
    private static final int COL_RED_LED_DIM  = 0xFF4D1A16;

    private static final int COL_KEY_BG       = 0xFF2E3427;
    private static final int COL_KEY_HOVER    = 0xFF404837;
    private static final int COL_KEY_BORDER_T = 0xFF525C45;
    private static final int COL_KEY_BORDER_B = 0xFF1A1E16;

    private static final int COL_ARM_BG       = 0xFF7E3422;
    private static final int COL_ARM_HOVER    = 0xFF9A402A;
    private static final int COL_ARM_BORDER_T = 0xFFA6523C;
    private static final int COL_ARM_BORDER_B = 0xFF4A1D12;

    private static final int COL_TEXT_LIGHT   = 0xFFD5DCCB;
    private static final int COL_TEXT_MUTED   = 0xFFA3AC97;
    private static final int COL_TEXT_ERR     = 0xFFFF5C4D;

    // 界面尺寸
    private static final int PANEL_W = 248;
    private static final int PANEL_H = 160;
    private static final int HEADER_H = 20;

    // 布局坐标（相对 leftPos / topPos）
    private static final int CLOSE_X = PANEL_W - 16;
    private static final int CLOSE_Y = 4;
    private static final int CLOSE_SIZE = 12;

    // 滑块区域（第 3 步）
    private static final int SLIDER_X = 14;
    private static final int SLIDER_Y = 82;
    private static final int SLIDER_W = PANEL_W - 28;
    private static final int SLIDER_H = 10;

    // 开启按钮区域（第 3 步）
    private static final int ARM_BTN_X = 132;
    private static final int ARM_BTN_Y = 104;
    private static final int ARM_BTN_W = 102;
    private static final int ARM_BTN_H = 22;

    // 键盘按钮尺寸（2×5）
    private static final int KEY_W = 40;
    private static final int KEY_H = 19;
    private static final int KEY_GAP_X = 5;
    private static final int KEY_GAP_Y = 5;
    private static final int KEY_START_X = (PANEL_W - (KEY_W * 5 + KEY_GAP_X * 4)) / 2;

    // 底部状态条
    private static final int STATUS_X = 12;
    private static final int STATUS_Y = PANEL_H - 24;
    private static final int STATUS_W = PANEL_W - 24;
    private static final int STATUS_H = 16;

    // 未启动流程步骤：1 = 设置密码，2 = 确认密码，3 = 定时滑块与开启
    private int step = 1;
    private final StringBuilder pinInput = new StringBuilder(4);
    private String firstPin = "";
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
        this.firstPin = "";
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

        // 检测服务端密码错误计数递增
        int curErrSeq = menu.getPinErrorSeq();
        if (curErrSeq != lastPinErrorSeq) {
            lastPinErrorSeq = curErrSeq;
            pinInput.setLength(0);
            showError(Component.translatable("gui.fib_mod.cryo_bomb.pin_wrong").getString());
        }

        // 检测武装状态切换（解除成功或刚启动）
        boolean armedNow = menu.isArmed();
        if (armedNow != lastArmedState) {
            lastArmedState = armedNow;
            pinInput.setLength(0);
            if (!armedNow) {
                // 成功解除后重置到第 1 步
                step = 1;
                firstPin = "";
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
                // 已启动状态：发送 4 位密码尝试解除
                int pinVal = Integer.parseInt(entered);
                sendAction(CryoBombActionPacket.ACTION_DISARM_WITH_PIN, 0, pinVal);
            } else if (step == 1) {
                firstPin = entered;
                pinInput.setLength(0);
                step = 2;
                errorMessage = null;
                errorFlashTicks = 0;
            } else if (step == 2) {
                if (entered.equals(firstPin)) {
                    pinInput.setLength(0);
                    step = 3;
                    errorMessage = null;
                    errorFlashTicks = 0;
                } else {
                    pinInput.setLength(0);
                    playClickSound(0.55F);
                    showError(Component.translatable("gui.fib_mod.cryo_bomb.pin_mismatch").getString());
                }
            }
        }
    }

    private void handleBackspace() {
        if (!pinInput.isEmpty()) {
            pinInput.deleteCharAt(pinInput.length() - 1);
            playClickSound(0.85F);
        } else if (!menu.isArmed() && step == 2) {
            step = 1;
            firstPin = "";
            playClickSound(0.8F);
        } else if (!menu.isArmed() && step == 3) {
            step = 2;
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

    // ==================== 鼠标与键盘交互 ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int rx = (int) mouseX - leftPos;
        int ry = (int) mouseY - topPos;

        // 1. 右上角琥珀色关闭按钮
        if (inRect(rx, ry, CLOSE_X, CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE)) {
            playClickSound(0.9F);
            this.onClose();
            return true;
        }

        boolean armed = menu.isArmed();

        // 2. 第 3 步（定时滑块 + 开启按钮）
        if (!armed && step == 3) {
            if (inRect(rx, ry, SLIDER_X - 4, SLIDER_Y - 5, SLIDER_W + 8, SLIDER_H + 10)) {
                draggingSlider = true;
                updateSliderFromMouse(mouseX);
                playClickSound(1.25F);
                return true;
            }
            if (inRect(rx, ry, ARM_BTN_X, ARM_BTN_Y, ARM_BTN_W, ARM_BTN_H)) {
                int pinVal = firstPin.length() == 4 ? Integer.parseInt(firstPin) : 0;
                sendAction(CryoBombActionPacket.ACTION_ARM_WITH_PIN, selectedSeconds, pinVal);
                playClickSound(1.35F);
                this.onClose();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // 3. 密码键盘（已启动解除模式 / 未启动第 1、2 步）
        int keypadTop = armed ? 78 : 66;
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
        if (draggingSlider && button == 0 && !menu.isArmed() && step == 3) {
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
        boolean keypadActive = menu.isArmed() || step == 1 || step == 2;
        if (keypadActive) {
            if (keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9) {
                handleDigitPress(keyCode - GLFW.GLFW_KEY_0);
                return true;
            }
            if (keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9) {
                handleDigitPress(keyCode - GLFW.GLFW_KEY_KP_0);
                return true;
            }
        } else if (!menu.isArmed() && step == 3) {
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                selectedSeconds = Math.max(CryoBombEntity.MIN_COUNTDOWN_SECONDS, selectedSeconds - 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                selectedSeconds = Math.min(CryoBombEntity.MAX_COUNTDOWN_SECONDS, selectedSeconds + 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                int pinVal = firstPin.length() == 4 ? Integer.parseInt(firstPin) : 0;
                sendAction(CryoBombActionPacket.ACTION_ARM_WITH_PIN, selectedSeconds, pinVal);
                this.onClose();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ==================== 自定义绘制 ====================

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        boolean armed = menu.isArmed();

        // 1. 外框与军用橄榄绿机壳
        g.fill(x, y, x + PANEL_W, y + PANEL_H, COL_OUTER_BORDER);
        g.fill(x + 1, y + 1, x + PANEL_W - 1, y + PANEL_H - 1, COL_BODY_OLIVE);

        // 内部斜角高光与阴影
        g.fill(x + 1, y + HEADER_H + 1, x + PANEL_W - 1, y + HEADER_H + 2, COL_BEVEL_LIGHT);
        g.fill(x + 1, y + HEADER_H + 1, x + 2, y + PANEL_H - 1, COL_BEVEL_LIGHT);
        g.fill(x + 1, y + PANEL_H - 2, x + PANEL_W - 1, y + PANEL_H - 1, COL_BEVEL_DARK);
        g.fill(x + PANEL_W - 2, y + HEADER_H + 1, x + PANEL_W - 1, y + PANEL_H - 1, COL_BEVEL_DARK);

        // 2. 顶部深橄榄绿标题栏
        g.fill(x + 1, y + 1, x + PANEL_W - 1, y + HEADER_H, COL_HEADER_BG);
        g.fill(x + 1, y + HEADER_H, x + PANEL_W - 1, y + HEADER_H + 1, COL_OUTER_BORDER);

        // 四个角落金属铆钉
        drawRivet(g, x + 5, y + HEADER_H + 5);
        drawRivet(g, x + PANEL_W - 8, y + HEADER_H + 5);
        drawRivet(g, x + 5, y + PANEL_H - 8);
        drawRivet(g, x + PANEL_W - 8, y + PANEL_H - 8);

        // 标题文字
        String headerTitle;
        if (armed) {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_disarm").getString();
        } else if (step == 1) {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_set_pin").getString();
        } else if (step == 2) {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_confirm_pin").getString();
        } else {
            headerTitle = Component.translatable("gui.fib_mod.cryo_bomb.title_timer").getString();
        }
        g.drawCenteredString(this.font, headerTitle, x + PANEL_W / 2, y + 6, COL_TEXT_LIGHT);

        // 右上角琥珀色关闭按钮
        int rx = mouseX - x;
        int ry = mouseY - y;
        boolean closeHover = inRect(rx, ry, CLOSE_X, CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE);
        g.fill(x + CLOSE_X, y + CLOSE_Y, x + CLOSE_X + CLOSE_SIZE, y + CLOSE_Y + CLOSE_SIZE, COL_OUTER_BORDER);
        g.fill(x + CLOSE_X + 2, y + CLOSE_Y + 2, x + CLOSE_X + CLOSE_SIZE - 2, y + CLOSE_Y + CLOSE_SIZE - 2,
                closeHover ? COL_AMBER_BRIGHT : COL_AMBER);

        // 3. 主内容区域
        if (armed) {
            renderArmedDisarmView(g, x, y, rx, ry);
        } else if (step == 3) {
            renderTimerSetupView(g, x, y, rx, ry);
        } else {
            renderPinSetupView(g, x, y, rx, ry);
        }

        // 4. 底部暗色状态栏
        renderBottomStatusBar(g, x, y, armed);
    }

    /** 未启动第 1、2 步：4 位密码框 + 2×5 军用数字键盘。 */
    private void renderPinSetupView(GuiGraphics g, int x, int y, int rx, int ry) {
        drawPinBoxes(g, x, y + 29, 30, 28, false);
        drawKeypad(g, x, y + 66, rx, ry);

        String stepText = Component.translatable("gui.fib_mod.cryo_bomb.step_of", step, 3).getString();
        g.drawString(this.font, stepText, x + 14, y + 116, COL_TEXT_MUTED, true);
    }

    /** 未启动第 3 步：黑色倒计时 LCD + 水平引信滑块 + 锈红“开启”按钮。 */
    private void renderTimerSetupView(GuiGraphics g, int x, int y, int rx, int ry) {
        // 黑色 LCD 面板
        int lcdW = 128;
        int lcdH = 34;
        int lcdX = x + (PANEL_W - lcdW) / 2;
        int lcdY = y + 26;
        drawRecessedBox(g, lcdX, lcdY, lcdW, lcdH, COL_LCD_BG);

        // 左上角红灯
        drawLed(g, lcdX + 8, lcdY + 8, true);

        // 2 倍放大琥珀色数字 MM:SS
        String timeStr = formatMMSS(selectedSeconds);
        drawScaledCenteredText(g, timeStr, lcdX + lcdW / 2 + 6, lcdY + 10, 2.0F, COL_AMBER);

        // 引信标签与秒数
        g.drawString(this.font, Component.translatable("gui.fib_mod.cryo_bomb.fuse_label"),
                x + SLIDER_X, y + 68, COL_TEXT_LIGHT, true);
        String secText = Component.translatable("gui.fib_mod.cryo_bomb.seconds_unit", selectedSeconds).getString();
        g.drawString(this.font, secText, x + SLIDER_X + SLIDER_W - this.font.width(secText), y + 68, COL_AMBER, true);

        // 自定义水平滑块（黑轨 + 琥珀填充 + 黄铜滑块 + 刻度线）
        int sx = x + SLIDER_X;
        int sy = y + SLIDER_Y;
        drawRecessedBox(g, sx, sy + 2, SLIDER_W, 6, COL_LCD_BG);

        int range = CryoBombEntity.MAX_COUNTDOWN_SECONDS - CryoBombEntity.MIN_COUNTDOWN_SECONDS;
        float ratio = range > 0 ? (float) (selectedSeconds - CryoBombEntity.MIN_COUNTDOWN_SECONDS) / (float) range : 0.0F;
        int fillW = Math.max(0, (int) ((SLIDER_W - 2) * ratio));
        if (fillW > 0) {
            g.fill(sx + 1, sy + 3, sx + 1 + fillW, sy + 7, COL_AMBER);
        }

        // 轨道下方 9 个刻度点
        for (int i = 0; i <= 8; i++) {
            int tx = sx + 2 + (int) ((SLIDER_W - 4) * (i / 8.0F));
            g.fill(tx, sy + 10, tx + 1, sy + 12, COL_BEVEL_DARK);
        }

        // 黄铜竖条滑块
        int thumbW = 8;
        int thumbH = 14;
        int thumbX = sx + (int) ((SLIDER_W - thumbW) * ratio);
        int thumbY = sy - 2;
        g.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, COL_OUTER_BORDER);
        g.fill(thumbX + 1, thumbY + 1, thumbX + thumbW - 1, thumbY + thumbH - 1,
                draggingSlider ? COL_AMBER_BRIGHT : COL_AMBER);
        g.fill(thumbX + 3, thumbY + 3, thumbX + 5, thumbY + thumbH - 3, COL_AMBER_DIM);

        // 左侧步骤文字
        String stepText = Component.translatable("gui.fib_mod.cryo_bomb.step_of", 3, 3).getString();
        g.drawString(this.font, stepText, x + 14, y + 111, COL_TEXT_LIGHT, true);

        // 右侧锈红色“开启”按钮（非原版）
        boolean armHover = inRect(rx, ry, ARM_BTN_X, ARM_BTN_Y, ARM_BTN_W, ARM_BTN_H);
        int bx = x + ARM_BTN_X;
        int by = y + ARM_BTN_Y;
        g.fill(bx, by, bx + ARM_BTN_W, by + ARM_BTN_H, COL_OUTER_BORDER);
        g.fill(bx + 1, by + 1, bx + ARM_BTN_W - 1, by + ARM_BTN_H - 1, armHover ? COL_ARM_HOVER : COL_ARM_BG);
        g.fill(bx + 1, by + 1, bx + ARM_BTN_W - 1, by + 2, COL_ARM_BORDER_T);
        g.fill(bx + 1, by + ARM_BTN_H - 2, bx + ARM_BTN_W - 1, by + ARM_BTN_H - 1, COL_ARM_BORDER_B);

        String armLabel = Component.translatable("gui.fib_mod.cryo_bomb.start").getString();
        g.drawCenteredString(this.font, armLabel, bx + ARM_BTN_W / 2, by + 7, COL_AMBER_BRIGHT);
    }

    /** 已启动状态：顶部实时倒计时 LCD + 4 位密码框 + 2×5 解除键盘。 */
    private void renderArmedDisarmView(GuiGraphics g, int x, int y, int rx, int ry) {
        // 顶部紧凑 LCD 显示实时剩余倒计时
        int lcdW = 116;
        int lcdH = 20;
        int lcdX = x + (PANEL_W - lcdW) / 2;
        int lcdY = y + 24;
        drawRecessedBox(g, lcdX, lcdY, lcdW, lcdH, COL_LCD_BG);

        int remTicks = menu.getRemainingTicks();
        int blinkPeriod = remTicks <= 40 ? 6 : 16;
        boolean ledOn = (clientTick % blinkPeriod) < (blinkPeriod / 2);
        drawLed(g, lcdX + 6, lcdY + 6, ledOn);

        int remSec = (int) Math.ceil(remTicks / 20.0D);
        String timeStr = formatMMSS(remSec);
        int timeCol = remTicks <= 60 ? COL_TEXT_ERR : COL_AMBER;
        g.drawCenteredString(this.font, timeStr, lcdX + lcdW / 2 + 6, lcdY + 6, timeCol);

        // 4 位密码框 + 2×5 键盘
        drawPinBoxes(g, x, y + 48, 28, 24, true);
        drawKeypad(g, x, y + 78, rx, ry);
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
                    : (filled || active ? COL_AMBER : 0xFF33392E);
            g.fill(bx + 4, boxY + boxH - 4, bx + boxW - 4, boxY + boxH - 3, underlineCol);

            if (filled) {
                String ch = String.valueOf(pinInput.charAt(i));
                if (compact) {
                    g.drawCenteredString(this.font, ch, bx + boxW / 2, boxY + (boxH - 11) / 2, COL_AMBER);
                } else {
                    drawScaledCenteredText(g, ch, bx + boxW / 2, boxY + 6, 1.5F, COL_AMBER);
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
                    hover ? COL_AMBER_BRIGHT : COL_TEXT_LIGHT);
        }
    }

    private void renderBottomStatusBar(GuiGraphics g, int x, int y, boolean armed) {
        int sx = x + STATUS_X;
        int sy = y + STATUS_Y;
        drawRecessedBox(g, sx, sy, STATUS_W, STATUS_H, COL_LCD_BG);

        boolean hasErr = errorMessage != null;
        int dotCol = hasErr ? COL_RED_LED : (armed || step == 3 ? COL_RED_LED : COL_AMBER);
        g.fill(sx + 5, sy + 5, sx + 11, sy + 11, COL_OUTER_BORDER);
        g.fill(sx + 6, sy + 6, sx + 10, sy + 10, dotCol);

        String hint;
        if (hasErr) {
            hint = errorMessage;
        } else if (armed) {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_disarm").getString();
        } else if (step == 1) {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_pin1").getString();
        } else if (step == 2) {
            hint = Component.translatable("gui.fib_mod.cryo_bomb.hint_pin2").getString();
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

    private void drawLed(GuiGraphics g, int x, int y, boolean on) {
        g.fill(x, y, x + 8, y + 8, 0xFF1F241C);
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
        // 所有文字均在 renderBg 内自定义绘制
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }
}
