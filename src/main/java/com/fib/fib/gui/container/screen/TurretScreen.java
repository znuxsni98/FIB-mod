package com.fib.fib.gui.container.screen;

import com.fib.fib.gui.container.menu.TurretMenu;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretSettings;
import com.fib.fib.miscellaneous.turret.TurretSettingsSnapshot;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.TurretToggleSettingPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * 炮塔双页签独立界面（默认打开「弹药与功能槽」）。
 *
 * <h2>界面切换逻辑</h2>
 * <ul>
 *   <li><b>Tab 0（上）— 弹药与功能槽</b>：宽 176 × 高 242，截取 {@code turret_gui.png} 左侧 {@code u=0..175}，
 *       激活全部功能槽、弹药槽与玩家背包。</li>
 *   <li><b>Tab 1（下）— 设置</b>：宽 152 × 高 242，截取 {@code turret_gui.png} 右侧 {@code u=176..327}，
 *       隐藏并禁用全部容器槽位，展示 4 张可折叠设置卡片与功能开关。</li>
 *   <li><b>右上角外侧上下双 Tab</b>：停靠在当前面板右外缘 {@code x = leftPos + imageWidth - 1}，
 *       与面板 1px 外框无缝咬合；切换时动态重算居中位置并做边界夹取，在 320×240 小窗口下零溢出。</li>
 * </ul>
 *
 * <h2>贴图规格（所有 {@code blit} 均显式传入真实纹理尺寸，避免原版默认 256×256 拉伸错位）</h2>
 * <ul>
 *   <li>{@code turret_gui.png}：328 × 242</li>
 *   <li>{@code turret_gui_tabs.png}：44 × 80（2 列 × 4 行，单格 22 × 20）</li>
 *   <li>{@code turret_gui_icons.png}：36 × 9（4 枚 9 × 9 分类图标）</li>
 * </ul>
 */
public class TurretScreen extends AbstractContainerScreen<TurretMenu> {

    // ---------- 页签常量 ----------
    private static final int TAB_INVENTORY = 0;
    private static final int TAB_SETTINGS = 1;

    // ---------- 纹理尺寸与面板尺寸 ----------
    private static final int TEX_W = 328;
    private static final int TEX_H = 242;
    private static final int INV_W = 176;
    private static final int SET_W = 152;
    private static final int PANEL_H = 242;

    private static final int TABS_TEX_W = 44;
    private static final int TABS_TEX_H = 80;
    private static final int TAB_W = 22;
    private static final int TAB_H = 20;
    private static final int TAB_TOP_OFFSET = 18;
    private static final int TAB_GAP = 2;

    private static final int ICONS_TEX_W = 36;
    private static final int ICONS_TEX_H = 9;
    private static final int ICON_SIZE = 9;

    // ---------- 纹理路径 ----------
    private static final ResourceLocation TEXTURE =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui.png");
    private static final ResourceLocation TEXTURE_TABS =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_tabs.png");
    private static final ResourceLocation TEXTURE_ICONS =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_icons.png");

    // ---------- Tab 图集 UV（单格 22×20）----------
    private static final int TAB_U_INV = 0;
    private static final int TAB_U_SET = 22;
    private static final int TAB_V_NORMAL = 0;
    private static final int TAB_V_HOVER = 20;
    private static final int TAB_V_ACTIVE = 40;
    private static final int TAB_V_DISABLED = 60;

    // ---------- 分类图标 UV（单格 9×9）----------
    private static final int ICON_TOWER = 0;
    private static final int ICON_NETWORK = 9;
    private static final int ICON_LISTS = 18;
    private static final int ICON_TOGGLES = 27;

    // ---------- 设置面板局部坐标（原图 328px 坐标减去左半 176px 偏移）----------
    // 原图卡片水平范围 x=181..321 (宽 141) → 独立面板局部 x=5..145
    private static final int CARD_X = 5;
    private static final int CARD_W = 141;
    private static final int CARD_HEADER_H = 14;
    // 原图分类图标 x=188 → 局部 x=12；标题文字 x=200 → 局部 x=24
    private static final int CARD_ICON_X = 12;
    private static final int CARD_TITLE_X = 24;

    // 4 张卡片在面板内的 Y 坐标与内容高度（对应《说明.txt》像素规范）
    private static final int CARD1_Y = 16, CARD1_BODY_Y = 32, CARD1_BODY_H = 44;  // 炮塔信息
    private static final int CARD2_Y = 80, CARD2_BODY_Y = 96, CARD2_BODY_H = 24;  // 防御塔网络
    private static final int CARD3_Y = 124, CARD3_BODY_Y = 140, CARD3_BODY_H = 24; // 黑白名单
    /**
     * 功能开关卡片的位置与高度。
     *
     * <h3>为什么这几个数字要一起调</h3>
     * <p>面板总高 {@link #PANEL_H} = 242，卡片从 y=16 开始往下排。
     * 前三个卡片（信息 / 网络 / 名单）分别占 16~76、80~120、124~164，
     * 所以第四个卡片原本落在 168。</p>
     *
     * <p>但「功能开关」的<b>行数会随 {@code Toggle} 增长</b>：
     * 每行 {@link #TOGGLE_ROW_H} px。原来写死 52 高 + 每行 12，
     * 只够 4 行；加「煤球洒水模式」变成 5 个后，最后一行会溢出面板底边。</p>
     */
    private static final int CARD4_Y = 164;
    private static final int CARD4_BODY_Y = 179;
    /**
     * 每行开关的高度。从 12 压到 10 —— 5 行只需 50px，
     * 加 4px 内边距共 54px，正好落在 179+54=233 < 242 之内。
     */
    private static final int TOGGLE_ROW_H = 10;
    private static final int CARD4_BODY_H =
            TurretSettings.Toggle.values().length * TOGGLE_ROW_H + 4;   // 功能开关

    // 工业深灰配色（采样自 turret_gui.png）
    private static final int COLOR_OUTER_BORDER = 0xFF0D0F13;
    private static final int COLOR_TEXT_TITLE = 0xFFE8EAED;
    private static final int COLOR_TEXT_LABEL = 0xFF8A94A6;
    private static final int COLOR_TEXT_VALUE = 0xFFD5DAE2;
    private static final int COLOR_TEXT_MUTED = 0xFF6E7A8A;
    private static final int COLOR_CHEVRON = 0xFF9AA5B4;
    private static final int COLOR_CHEVRON_HOVER = 0xFFE8EAED;

    /** 当前激活页签：默认 0 = 弹药与功能槽界面。 */
    private int activeTab = TAB_INVENTORY;

    /** 4 张设置卡片的折叠状态（默认全部展开，点击标题栏可独立折叠/展开）。 */
    private final boolean[] expanded = {true, true, true, true};

    /** 当帧动态收集的设置面板可点击区域。 */
    private final List<Hit> hits = new ArrayList<>();

    /** 当帧需要渲染在最顶层的悬停提示（Tab 提示 / 开关说明 / 禁用槽提示）。 */
    private List<Component> pendingTooltip;

    private Boolean textureAvailable;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean inside(double mx, double my) {
            return mx >= this.x && mx < this.x + this.w
                    && my >= this.y && my < this.y + this.h;
        }
    }

    public TurretScreen(TurretMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = INV_W;
        this.imageHeight = PANEL_H;
        this.titleLabelX = 7;
        this.titleLabelY = 4;
        // 同步默认页签的槽位可见性
        this.menu.setSlotsVisible(true);
    }

    @Override
    protected void init() {
        // 如果炮塔实体未同步，强制停留在物品栏页签
        if (this.activeTab == TAB_SETTINGS && !isTabEnabled(TAB_SETTINGS)) {
            this.activeTab = TAB_INVENTORY;
        }
        this.menu.setSlotsVisible(this.activeTab == TAB_INVENTORY);
        this.imageWidth = getActivePanelWidth();
        this.imageHeight = PANEL_H;
        super.init();
        clampGuiPosition();
    }

    /** 当前页签的主面板宽度。 */
    private int getActivePanelWidth() {
        return this.activeTab == TAB_INVENTORY ? INV_W : SET_W;
    }

    /**
     * 切换页签并立即重算面板居中位置与槽位显隐（不重置折叠状态）。
     */
    private void switchTab(int targetTab) {
        if (targetTab == this.activeTab || !isTabEnabled(targetTab)) {
            return;
        }
        this.activeTab = targetTab;
        this.menu.setSlotsVisible(this.activeTab == TAB_INVENTORY);
        this.imageWidth = getActivePanelWidth();
        this.hits.clear();
        clampGuiPosition();
        playClickSound();
    }

    /**
     * 重新居中并将 GUI + 右侧外挂 Tab 一并夹在可视窗口内。
     * Tab 0 总视宽 176+21=197，Tab 1 总视宽 152+21=173，均远小于 MC 最小逻辑宽 320。
     */
    private void clampGuiPosition() {
        int visualWidth = this.imageWidth + TAB_W - 1;
        int maxX = Math.max(0, this.width - visualWidth);
        int maxY = Math.max(0, this.height - this.imageHeight);
        this.leftPos = Mth.clamp((this.width - this.imageWidth) / 2, 0, maxX);
        this.topPos = Mth.clamp((this.height - this.imageHeight) / 2, 0, maxY);
    }

    private boolean isTabEnabled(int tabIndex) {
        if (tabIndex == TAB_SETTINGS) {
            return this.menu.getTurret() != null;
        }
        return tabIndex == TAB_INVENTORY;
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private boolean hasTexture() {
        if (this.textureAvailable == null) {
            this.textureAvailable = Minecraft.getInstance()
                    .getResourceManager().getResource(TEXTURE).isPresent();
        }
        return this.textureAvailable;
    }

    // ==================================================================
    // 背景与标题渲染
    // ==================================================================

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        if (hasTexture()) {
            if (this.activeTab == TAB_INVENTORY) {
                // 仅截取左侧 176×242（显式指定整图 328×242，杜绝 256×256 默认拉伸）
                graphics.blit(TEXTURE, x, y, 0, 0, INV_W, PANEL_H, TEX_W, TEX_H);
                renderDisabledModuleOverlays(graphics, x, y);
            } else {
                // 仅截取右侧 152×242（u=176 起，显式指定整图 328×242）
                graphics.blit(TEXTURE, x, y, INV_W, 0, SET_W, PANEL_H, TEX_W, TEX_H);
                // 补齐 1px 左侧外暗边，与 176×242 面板的 1px 切角暗边完全对称
                graphics.fill(x - 1, y + 1, x, y + PANEL_H - 1, COLOR_OUTER_BORDER);
            }
            return;
        }

        // 贴图缺失时的程序兜底绘制
        graphics.fill(x, y, x + this.imageWidth, y + PANEL_H, 0xFF2B3038);
        graphics.renderOutline(x, y, this.imageWidth, PANEL_H, COLOR_OUTER_BORDER);
        if (this.activeTab == TAB_INVENTORY) {
            for (var slot : this.menu.slots) {
                if (!slot.isActive()) {
                    continue;
                }
                int sx = x + slot.x - 1;
                int sy = y + slot.y - 1;
                graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF14171C);
                graphics.renderOutline(sx, sy, 18, 18, 0xFF46505E);
            }
        }
    }

    /**
     * 对当前型号禁用的模块槽（模块A / 模块B / 装甲）覆盖暗化遮罩，
     * 让玩家一眼看出该型号（如地狱火）不接收模块升级。
     */
    private void renderDisabledModuleOverlays(GuiGraphics graphics, int x0, int y0) {
        if (this.menu.isModuleSlotsEnabled()) {
            return;
        }
        int[] disabledYs = {57, 77, 97};
        for (int sy : disabledYs) {
            int sx = x0 + 26;
            int ry = y0 + sy;
            graphics.fill(sx, ry, sx + 16, ry + 16, 0x99101318);
            // 居中柔和斜杠提示不可用
            graphics.fill(sx + 4, ry + 7, sx + 12, ry + 9, 0xFF5A6577);
        }
    }

    /**
     * 覆写原版标签绘制：
     * <ul>
     *   <li>在顶栏深灰标题区用浅钢白色绘制清晰标题（无投影，贴合工业像素风）；</li>
     *   <li>完全屏蔽原版深灰 {@code playerInventoryTitle}（避免与背包第一行或设置卡片重叠）。</li>
     * </ul>
     */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (this.activeTab == TAB_INVENTORY) {
            ModularTurretEntity turret = this.menu.getTurret();
            String label = turret != null
                    ? turret.turretDisplayNamePublic()
                    : this.title.getString();
            String clipped = clipText(label, INV_W - 26);
            graphics.drawString(this.font, clipped, this.titleLabelX, this.titleLabelY,
                    COLOR_TEXT_TITLE, false);
        } else {
            graphics.drawString(this.font, "炮塔设置", this.titleLabelX, this.titleLabelY,
                    COLOR_TEXT_TITLE, false);
        }
    }

    // ==================================================================
    // 主渲染管线
    // ==================================================================

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.pendingTooltip = null;
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        renderTabs(graphics, mouseX, mouseY);
        if (this.activeTab == TAB_SETTINGS) {
            renderSettingsPanel(graphics, mouseX, mouseY);
        } else {
            checkDisabledModuleTooltip(mouseX, mouseY);
        }

        // 优先渲染自定义悬停提示（Tab / 开关说明 / 禁用槽），否则走原版物品槽 Tooltip
        if (this.pendingTooltip != null && !this.pendingTooltip.isEmpty()) {
            graphics.renderComponentTooltip(this.font, this.pendingTooltip, mouseX, mouseY);
        } else if (this.activeTab == TAB_INVENTORY) {
            this.renderTooltip(graphics, mouseX, mouseY);
        }
    }

    private void checkDisabledModuleTooltip(int mouseX, int mouseY) {
        if (this.menu.isModuleSlotsEnabled() || !this.menu.getCarried().isEmpty()) {
            return;
        }
        int sx = this.leftPos + 26;
        int[] disabledYs = {57, 77, 97};
        for (int sy : disabledYs) {
            int ry = this.topPos + sy;
            if (mouseX >= sx && mouseX < sx + 16 && mouseY >= ry && mouseY < ry + 16) {
                this.pendingTooltip = List.of(
                        Component.literal("该炮塔型号不支持模块/装甲升级")
                );
                return;
            }
        }
    }

    // ==================================================================
    // 右上角外侧上下双 Tab（上：弹药与功能槽 / 下：设置）
    // ==================================================================

    /** Tab 停靠 X：向内咬合 1px，与面板右侧 #0D0F13 暗边无缝融合。 */
    private int tabBaseX() {
        return this.leftPos + this.imageWidth - 1;
    }

    private int tabY(int index) {
        return this.topPos + TAB_TOP_OFFSET + index * (TAB_H + TAB_GAP);
    }

    private boolean isPointInTab(int index, double mx, double my) {
        int bx = tabBaseX();
        int ty = tabY(index);
        return mx >= bx && mx < bx + TAB_W && my >= ty && my < ty + TAB_H;
    }

    private boolean isPointInAnyTab(double mx, double my) {
        return isPointInTab(TAB_INVENTORY, mx, my) || isPointInTab(TAB_SETTINGS, mx, my);
    }

    private void renderTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        int bx = tabBaseX();
        for (int i = 0; i < 2; i++) {
            int ty = tabY(i);
            boolean enabled = isTabEnabled(i);
            boolean active = this.activeTab == i;
            boolean hover = enabled && isPointInTab(i, mouseX, mouseY);

            int v;
            if (!enabled) {
                v = TAB_V_DISABLED;
            } else if (active) {
                v = TAB_V_ACTIVE;
            } else if (hover) {
                v = TAB_V_HOVER;
            } else {
                v = TAB_V_NORMAL;
            }

            int u = (i == TAB_INVENTORY) ? TAB_U_INV : TAB_U_SET;
            graphics.blit(TEXTURE_TABS, bx, ty, u, v, TAB_W, TAB_H, TABS_TEX_W, TABS_TEX_H);

            // 记录 Tab 悬停提示（即使禁用态也解释原因）
            if (isPointInTab(i, mouseX, mouseY)) {
                if (i == TAB_INVENTORY) {
                    this.pendingTooltip = List.of(Component.literal("弹药与功能槽"));
                } else if (enabled) {
                    this.pendingTooltip = List.of(Component.literal("炮塔设置"));
                } else {
                    this.pendingTooltip = List.of(Component.literal("炮塔设置（实体未同步）"));
                }
            }
        }
    }

    // ==================================================================
    // 鼠标输入与防误丢物品保护
    // ==================================================================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // 1. 优先处理右上角上下 Tab 切换
            for (int i = 0; i < 2; i++) {
                if (isPointInTab(i, mouseX, mouseY)) {
                    switchTab(i);
                    return true;
                }
            }

            // 2. 设置页签：处理卡片折叠与开关点击
            if (this.activeTab == TAB_SETTINGS) {
                for (Hit hit : this.hits) {
                    if (hit.inside(mouseX, mouseY)) {
                        hit.action().run();
                        return true;
                    }
                }
                // 点击落在设置面板内部时直接消费，不传给容器基类
                if (isPointInPanel(mouseX, mouseY)) {
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * 把右外侧两个 Tab 视作界面内部区域，避免光标拿着物品点击 Tab 时被判定为「点在窗口外丢弃」。
     */
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY,
                                        int guiLeft, int guiTop, int mouseButton) {
        if (isPointInAnyTab(mouseX, mouseY)) {
            return false;
        }
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
    }

    private boolean isPointInPanel(double mx, double my) {
        return mx >= this.leftPos && mx < this.leftPos + this.imageWidth
                && my >= this.topPos && my < this.topPos + this.imageHeight;
    }

    // ==================================================================
    // 设置面板渲染（Tab 1，152×242 独立面板）
    // ==================================================================

    private void renderSettingsPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        this.hits.clear();
        ModularTurretEntity turret = this.menu.getTurret();
        if (turret == null) {
            return;
        }
        TurretSettingsSnapshot snapshot = turret.getSettingsSnapshot();

        int x0 = this.leftPos;
        int y0 = this.topPos;

        // ---------- 1. 炮塔信息（y=16..76，内容高 44px）----------
        drawCardHeader(graphics, x0, y0 + CARD1_Y, "炮塔信息", ICON_TOWER, 0, true, mouseX, mouseY);
        if (this.expanded[0]) {
            int iy = y0 + CARD1_BODY_Y + 2;
            float maxHp = turret.maxHealth();
            float hpRatio = Mth.clamp(turret.getHealthRatio(), 0.0F, 1.0F);
            float curHp = hpRatio * maxHp;
            int energyPct = Math.round(Mth.clamp(turret.getEnergyRatio(), 0.0F, 1.0F) * 100.0F);
            TurretState state = turret.getState();

            drawKeyValue(graphics, x0, iy, "型号", turret.turretDisplayNamePublic(), COLOR_TEXT_VALUE);
            drawKeyValue(graphics, x0, iy + 10, "血量",
                    String.format("%.0f / %.0f", curHp, maxHp),
                    hpRatio <= 0.30F ? 0xFFEF4444 : COLOR_TEXT_VALUE);
            drawKeyValue(graphics, x0, iy + 20, "电量",
                    energyPct + "%",
                    energyPct <= 10 ? 0xFFF59E0B : 0xFF22D3EE);
            drawKeyValue(graphics, x0, iy + 30, "状态",
                    formatStateLabel(state) + " #" + turret.getId(),
                    formatStateColor(state));
        } else {
            drawCollapsedBody(graphics, x0, y0 + CARD1_BODY_Y, CARD1_BODY_H);
        }

        // ---------- 2. 防御塔网络（y=80..120，内容高 24px）----------
        drawCardHeader(graphics, x0, y0 + CARD2_Y, "防御塔网络", ICON_NETWORK, 1, false, mouseX, mouseY);
        if (this.expanded[1]) {
            int iy = y0 + CARD2_BODY_Y + 2;
            boolean inNet = snapshot.networkShare();
            drawKeyValue(graphics, x0, iy, "联防",
                    inNet ? "已加入" : "未加入",
                    inNet ? 0xFF22C55E : COLOR_TEXT_MUTED);
            String targetName = turret.getTargetEntity() != null
                    ? turret.getTargetEntity().getName().getString()
                    : "无";
            drawKeyValue(graphics, x0, iy + 10, "目标", targetName, COLOR_TEXT_VALUE);
        } else {
            drawCollapsedBody(graphics, x0, y0 + CARD2_BODY_Y, CARD2_BODY_H);
        }

        // ---------- 3. 黑白名单（y=124..164，内容高 24px）----------
        drawCardHeader(graphics, x0, y0 + CARD3_Y, "黑白名单", ICON_LISTS, 2, false, mouseX, mouseY);
        if (this.expanded[2]) {
            int iy = y0 + CARD3_BODY_Y + 2;
            drawKeyValue(graphics, x0, iy, "黑名单",
                    turret.getPlayerBlacklist().size() + " 人", COLOR_TEXT_VALUE);
            drawKeyValue(graphics, x0, iy + 10, "权限", "放置者 / 创造", COLOR_TEXT_MUTED);
        } else {
            drawCollapsedBody(graphics, x0, y0 + CARD3_BODY_Y, CARD3_BODY_H);
        }

        // ---------- 4. 功能开关（y=168..236，内容高 52px）----------
        drawCardHeader(graphics, x0, y0 + CARD4_Y, "功能开关", ICON_TOGGLES, 3, false, mouseX, mouseY);
        if (this.expanded[3]) {
            int iy = y0 + CARD4_BODY_Y + 2;
            TurretSettings.Toggle[] toggles = TurretSettings.Toggle.values();
            for (int i = 0; i < toggles.length; i++) {
                TurretSettings.Toggle toggle = toggles[i];
                boolean on = snapshot.get(i);
                int rowX = x0 + CARD_X + 2;
                int rowY = iy + i * TOGGLE_ROW_H;
                int rowW = CARD_W - 4;
                int rowH = TOGGLE_ROW_H - 1;
                boolean hover = mouseX >= rowX && mouseX < rowX + rowW
                        && mouseY >= rowY && mouseY < rowY + rowH;

                if (hover) {
                    graphics.fill(rowX, rowY, rowX + rowW, rowY + rowH, 0x1AFFFFFF);
                    this.pendingTooltip = List.of(
                            Component.literal(toggle.label + (on ? "：已开启" : "：已关闭")),
                            Component.literal("§7" + toggle.hint)
                    );
                }

                // 开关名称
                graphics.drawString(this.font, toggle.label, rowX + 4, rowY + 2,
                        on ? COLOR_TEXT_TITLE : COLOR_TEXT_LABEL, false);

                // 右侧像素拨动开关（18×9）
                drawToggleSwitch(graphics, rowX + rowW - 20, rowY + 1, on, hover);

                final int toggleIndex = i;
                final boolean nextValue = !on;
                this.hits.add(new Hit(rowX, rowY, rowW, rowH, () -> {
                    ModMessages.sendToServer(
                            new TurretToggleSettingPacket(turret.getId(), toggleIndex, nextValue));
                    playClickSound();
                }));
            }
        } else {
            drawCollapsedBody(graphics, x0, y0 + CARD4_BODY_Y, CARD4_BODY_H);
        }
    }

    /**
     * 绘制单张卡片的标题栏（9×9 分类图标 + 标题文字 + 右侧像素折叠箭头）。
     */
    private void drawCardHeader(GuiGraphics graphics, int x0, int y,
                                String title, int iconU, int cardIndex,
                                boolean hasHazardBadge, int mouseX, int mouseY) {
        int hx = x0 + CARD_X + 1;
        int hw = CARD_W - 2;
        boolean hover = mouseX >= hx && mouseX < hx + hw
                && mouseY >= y + 1 && mouseY < y + CARD_HEADER_H;

        if (hover) {
            graphics.fill(hx, y + 1, hx + hw, y + CARD_HEADER_H, 0x18FFFFFF);
        }

        // 分类图标 9×9（显式传入图集尺寸 36×9）
        graphics.blit(TEXTURE_ICONS, x0 + CARD_ICON_X, y + 3,
                iconU, 0, ICON_SIZE, ICON_SIZE, ICONS_TEX_W, ICONS_TEX_H);

        // 分类标题
        graphics.drawString(this.font, title, x0 + CARD_TITLE_X, y + 4,
                COLOR_TEXT_TITLE, false);

        // 折叠像素箭头（卡片 1 避开右上角警示条 x=127..141，放在 x=117；其余卡片放在 x=135）
        int arrowX = x0 + (hasHazardBadge ? 117 : 135);
        int arrowY = y + 6;
        int arrowColor = hover ? COLOR_CHEVRON_HOVER : COLOR_CHEVRON;
        drawChevron(graphics, arrowX, arrowY, this.expanded[cardIndex], arrowColor);

        final int idx = cardIndex;
        this.hits.add(new Hit(hx, y + 1, hw, CARD_HEADER_H - 1, () -> {
            this.expanded[idx] = !this.expanded[idx];
            playClickSound();
        }));
    }

    /** 纯像素绘制 5×3 向下/向右折叠箭头，不受字体缺字影响。 */
    private void drawChevron(GuiGraphics graphics, int x, int y, boolean isExpanded, int color) {
        if (isExpanded) {
            graphics.fill(x, y, x + 5, y + 1, color);
            graphics.fill(x + 1, y + 1, x + 4, y + 2, color);
            graphics.fill(x + 2, y + 2, x + 3, y + 3, color);
        } else {
            graphics.fill(x + 1, y - 1, x + 2, y + 4, color);
            graphics.fill(x + 2, y, x + 3, y + 3, color);
            graphics.fill(x + 3, y + 1, x + 4, y + 2, color);
        }
    }

    /** 卡片折叠态：对固定凹槽内容区做柔和暗化并显示居中提示。 */
    private void drawCollapsedBody(GuiGraphics graphics, int x0, int bodyY, int bodyH) {
        graphics.fill(x0 + CARD_X + 1, bodyY, x0 + CARD_X + CARD_W - 1, bodyY + bodyH, 0x660D0F13);
        String hint = "已折叠";
        int tx = x0 + CARD_X + (CARD_W - this.font.width(hint)) / 2;
        int ty = bodyY + (bodyH - this.font.lineHeight) / 2;
        graphics.drawString(this.font, hint, tx, ty, 0xFF5A6577, false);
    }

    /** 绘制「标签：值」信息行（自动按剩余像素截断超长文本）。 */
    private void drawKeyValue(GuiGraphics graphics, int x0, int y,
                              String label, String value, int valueColor) {
        String key = label + "：";
        int kx = x0 + CARD_X + 4;
        graphics.drawString(this.font, key, kx, y, COLOR_TEXT_LABEL, false);

        int vx = kx + this.font.width(key);
        int maxValueWidth = (x0 + CARD_X + CARD_W - 4) - vx;
        String text = clipText(value == null ? "?" : value, Math.max(20, maxValueWidth));
        graphics.drawString(this.font, text, vx, y, valueColor, false);
    }

    /** 绘制工业风像素拨动开关（宽 18 × 高 9）。 */
    private void drawToggleSwitch(GuiGraphics graphics, int x, int y, boolean on, boolean hover) {
        int border = on ? 0xFF166534 : (hover ? 0xFF6B778A : 0xFF46505E);
        int track = on ? 0xFF15803D : 0xFF1A1E24;
        graphics.fill(x, y, x + 18, y + 9, border);
        graphics.fill(x + 1, y + 1, x + 17, y + 8, track);

        int knobX = on ? (x + 10) : (x + 2);
        int knobColor = on ? 0xFF4ADE80 : (hover ? 0xFFA5B1C2 : 0xFF7A8797);
        graphics.fill(knobX, y + 2, knobX + 6, y + 7, knobColor);
    }

    private String clipText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsisW = this.font.width("…");
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellipsisW)) + "…";
    }

    private static String formatStateLabel(TurretState state) {
        if (state == null) {
            return "未知";
        }
        return switch (state.name()) {
            case "OFFLINE" -> "离线";
            case "IDLE" -> "待机";
            case "TRACK" -> "追踪";
            case "AIM" -> "瞄准";
            case "ENGAGE" -> "开火";
            case "COOLDOWN" -> "冷却";
            default -> state.name();
        };
    }

    private static int formatStateColor(TurretState state) {
        if (state == null) {
            return COLOR_TEXT_MUTED;
        }
        return switch (state.name()) {
            case "ENGAGE" -> 0xFFEF4444;
            case "AIM", "TRACK" -> 0xFF22D3EE;
            case "COOLDOWN" -> 0xFFF59E0B;
            case "IDLE" -> 0xFF22C55E;
            default -> COLOR_TEXT_MUTED;
        };
    }
}