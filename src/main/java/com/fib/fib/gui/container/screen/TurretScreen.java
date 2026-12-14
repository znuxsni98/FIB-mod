package com.fib.fib.gui.container.screen;

import com.fib.fib.gui.container.menu.TurretMenu;
import com.fib.fib.gui.container.screen.widget.TreeListWidget;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import com.fib.fib.miscellaneous.turret.TurretSettings;
import com.fib.fib.miscellaneous.turret.TurretSettingsSnapshot;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.SyncTurretDetailPacket;
import com.fib.fib.network.packet.TurretToggleSettingPacket;
import com.fib.fib.network.packet.UpdateTurretRuleTreePacket;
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
 * 炮塔双页签独立界面（v4 升级）：
 * <ul>
 *   <li>全部文本与按钮严格几何居中；</li>
 *   <li>黑白名单采用<b>紧贴式档案标签页</b>切换（无缝融入树形底板），支持 5 层分组与即时保存状态指示；</li>
 *   <li>关窗 {@link #removed()} 时自动提交未完成输入，彻底解决黑白名单保存丢失问题。</li>
 * </ul>
 */
public class TurretScreen extends AbstractContainerScreen<TurretMenu> {

    private static final int TAB_INVENTORY = 0;
    private static final int TAB_SETTINGS = 1;

    private static final int TEX_W = 328;
    private static final int TEX_H = 242;
    private static final int INV_W = 176;
    private static final int SET_W = 286;
    private static final int PANEL_H = 242;

    private static final int TABS_TEX_W = 44;
    private static final int TABS_TEX_H = 80;
    private static final int TAB_W = 22;
    private static final int TAB_H = 20;

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui.png");
    private static final ResourceLocation TEXTURE_TABS =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_tabs.png");
    private static final ResourceLocation TEXTURE_ICONS =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_icons.png");

    private int activeTab;
    private final boolean[] expanded = {true, true, true, true};
    private TurretRuleTree.ListKind activeListKind = TurretRuleTree.ListKind.WHITELIST;
    private final TurretRuleTree ruleTree = new TurretRuleTree();
    private final TreeListWidget treeWidget = new TreeListWidget();

    private String turretName = "盖特地狱火防空机炮";
    private String networkId = "";
    private String networkDisplayName = "未接入网络";
    private int listPolicyOrdinal = 2;
    private net.minecraft.nbt.CompoundTag availableNetworksTag = new net.minecraft.nbt.CompoundTag();
    private boolean deleteConfirmEnabled = true;
    private boolean savingPending = false;
    private boolean editingTurretName = false;
    private String turretNameBuffer = "";

    private int scrollY = 0;
    private int maxScrollY = 0;
    private boolean networkDropdownOpen = false;
    private int networkDropdownScroll = 0;
    private int networkDropdownAnchorX = 0;
    private int networkDropdownAnchorY = 0;
    private Runnable pendingDeleteAction = null;

    private final List<Hit> hits = new ArrayList<>();
    private List<Component> pendingTooltip;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean inside(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public TurretScreen(TurretMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.activeTab = menu.isRemoteReadOnly() ? TAB_SETTINGS : TAB_INVENTORY;
        this.imageWidth = getActivePanelWidth();
        this.imageHeight = PANEL_H;
        this.titleLabelX = 7;
        this.titleLabelY = 4;
        this.inventoryLabelY = 99999;
        this.inventoryLabelX = 99999;
        this.menu.setSlotsVisible(this.activeTab == TAB_INVENTORY);

        SyncTurretDetailPacket.ClientPacketBridge.handler = pkt -> {
            AbstractTurretEntity t = this.menu.getTurret();
            if (t != null && t.getId() == pkt.turretEntityId) {
                this.turretName = pkt.turretName;
                this.networkId = pkt.networkId == null ? "" : pkt.networkId;
                this.networkDisplayName = (pkt.networkDisplayName == null || pkt.networkDisplayName.isBlank())
                        ? (this.networkId.isBlank() ? "未接入网络" : this.networkId)
                        : pkt.networkDisplayName;
                this.listPolicyOrdinal = pkt.listPolicyOrdinal;
                this.availableNetworksTag = pkt.networkSnapshotTag == null
                        ? new net.minecraft.nbt.CompoundTag() : pkt.networkSnapshotTag;
                this.ruleTree.load(pkt.ruleTreeTag);
                this.ruleTree.validateAll(false);
                this.savingPending = false;
            }
        };
    }

    @Override
    protected void init() {
        if (this.menu.isRemoteReadOnly()) {
            this.activeTab = TAB_SETTINGS;
        }
        this.menu.setSlotsVisible(this.activeTab == TAB_INVENTORY);
        this.imageWidth = getActivePanelWidth();
        this.imageHeight = PANEL_H;
        super.init();
        clampGuiPosition();
    }

    private int getActivePanelWidth() {
        return this.activeTab == TAB_INVENTORY ? INV_W : SET_W;
    }

    private void switchTab(int targetTab) {
        if (targetTab == this.activeTab) return;
        if (targetTab == TAB_INVENTORY && this.menu.isRemoteReadOnly()) return;
        commitTurretNameEdit();
        this.treeWidget.commitPendingEdit(this.ruleTree, this.activeListKind, this::commitRuleTreeToServer);
        this.activeTab = targetTab;
        this.menu.setSlotsVisible(this.activeTab == TAB_INVENTORY);
        this.imageWidth = getActivePanelWidth();
        this.hits.clear();
        clampGuiPosition();
        playClickSound();
    }

    private void clampGuiPosition() {
        int totalW = this.imageWidth + TAB_W - 1;
        this.leftPos = Math.max(2, Math.min((this.width - totalW) / 2, this.width - totalW - 2));
        this.topPos = Math.max(2, Math.min((this.height - PANEL_H) / 2, this.height - PANEL_H - 2));
    }

    private void commitRuleTreeToServer() {
        this.ruleTree.validateAll(false);
        AbstractTurretEntity t = this.menu.getTurret();
        if (t != null) {
            this.savingPending = true;
            ModMessages.sendToServer(new UpdateTurretRuleTreePacket(t.getId(), this.ruleTree.save()));
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        this.hits.clear();
        this.pendingTooltip = null;
        int x = this.leftPos;
        int y = this.topPos;

        if (this.activeTab == TAB_INVENTORY) {
            g.blit(TEXTURE, x, y, 0, 0, INV_W, PANEL_H, TEX_W, TEX_H);
            renderSideTabs(g, x + INV_W - 1, y + 18, mx, my);
            return;
        }

        g.fill(x, y, x + SET_W, y + PANEL_H, 0xFF262B34);
        g.renderOutline(x, y, SET_W, PANEL_H, 0xFF0D0F13);
        g.fill(x + 1, y + 1, x + SET_W - 1, y + 16, 0xFF1E232C);

        if (this.menu.isRemoteReadOnly()) {
            g.fill(x + 5, y + 3, x + 60, y + 14, 0xFF0E4A62);
            TreeListWidget.drawCentered(g, this.font, "<- 返回电台", x + 5, y + 3, 55, 11, 0xFF22D3EE);
            this.hits.add(new Hit(x + 5, y + 3, 55, 11, this::onClose));

            g.fill(x + SET_W - 114, y + 3, x + SET_W - 5, y + 14, 0xFF423208);
            g.renderOutline(x + SET_W - 114, y + 3, 109, 11, 0xFFEAB308);
            TreeListWidget.drawCentered(g, this.font, "远程连接·禁切物品栏", x + SET_W - 114, y + 3, 109, 11, 0xFFFACC15);
        } else {
            g.drawString(this.font, "炮塔设置 · " + this.turretName, x + 7, y + 5, 0xFFE8EAED, false);
            String saveStr = this.savingPending ? "同步中..." : "● 已保存";
            int saveCol = this.savingPending ? 0xFFFACC15 : 0xFF22C55E;
            g.drawString(this.font, saveStr, x + SET_W - this.font.width(saveStr) - 7, y + 5, saveCol, false);
        }

        int viewX = x + 6;
        int viewY = y + 19;
        int viewW = SET_W - 14;
        int viewH = PANEL_H - 25;

        g.enableScissor(viewX, viewY, viewX + viewW, viewY + viewH);
        int cy = viewY - this.scrollY;

        cy = renderCardInfo(g, viewX, cy, viewW, mx, my);
        cy = renderCardNetwork(g, viewX, cy, viewW, mx, my);
        cy = renderCardRules(g, viewX, cy, viewW, mx, my);
        cy = renderCardToggles(g, viewX, cy, viewW, mx, my);

        g.disableScissor();

        int totalContentH = (cy + this.scrollY) - viewY;
        this.maxScrollY = Math.max(0, totalContentH - viewH);
        this.scrollY = Mth.clamp(this.scrollY, 0, this.maxScrollY);

        if (this.maxScrollY > 0) {
            int sbX = x + SET_W - 6;
            g.fill(sbX, viewY, sbX + 3, viewY + viewH, 0xFF151920);
            int thumbH = Math.max(18, (int) ((viewH / (float) totalContentH) * viewH));
            int thumbY = viewY + (int) ((this.scrollY / (float) this.maxScrollY) * (viewH - thumbH));
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFF22D3EE);
        }

        renderSideTabs(g, x + SET_W - 1, y + 18, mx, my);

        if (this.networkDropdownOpen && this.activeTab == TAB_SETTINGS) {
            renderNetworkDropdown(g, mx, my);
        } else {
            this.networkDropdownOpen = false;
        }
        if (this.activeTab == TAB_SETTINGS && this.pendingDeleteAction == null && !this.networkDropdownOpen) {
            this.treeWidget.renderSuggestionsOverlay(g, mx, my, this.height);
        }
        if (this.pendingDeleteAction != null) {
            renderDeleteModal(g, x + 43, y + 80, 200, 74);
        }
    }

    private int renderCardHeader(GuiGraphics g, int idx, int x, int y, int w, int iconU,
                                 String title, String collapsedSummary, int mx, int my) {
        g.fill(x, y, x + w, y + 15, 0xFF1F242D);
        g.renderOutline(x, y, w, 15, 0xFF334155);
        String chev = this.expanded[idx] ? "v" : ">";
        g.drawString(this.font, chev, x + 4, y + 4, 0xFF9AA5B4, false);
        g.blit(TEXTURE_ICONS, x + 13, y + 3, iconU, 0, 9, 9, 36, 9);
        g.drawString(this.font, title, x + 26, y + 4, 0xFFE8EAED, false);
        if (!this.expanded[idx] && collapsedSummary != null) {
            int sw = this.font.width(collapsedSummary);
            g.drawString(this.font, collapsedSummary, x + w - sw - 6, y + 4, 0xFF94A3B8, false);
        }
        this.hits.add(new Hit(x, y, w, 15, () -> {
            this.expanded[idx] = !this.expanded[idx];
            playClickSound();
        }));
        return y + 16;
    }

    private void commitTurretNameEdit() {
        if (!this.editingTurretName) return;
        this.editingTurretName = false;
        String trimmed = this.turretNameBuffer.trim();
        if (!trimmed.isEmpty() && !trimmed.equals(this.turretName)) {
            this.turretName = trimmed;
            AbstractTurretEntity t = this.menu.getTurret();
            if (t != null) {
                ModMessages.sendToServer(new com.fib.fib.network.packet.UpdateTurretIdentityPacket(
                        t.getId(), this.turretName, this.networkId));
            }
        }
    }

    private int renderCardInfo(GuiGraphics g, int x, int y, int w, int mx, int my) {
        AbstractTurretEntity t = this.menu.getTurret();
        String hpTxt = t != null ? String.format("%.0f/%.0f HP", t.getHealth(), t.maxHealth()) : "300/300 HP";
        int cy = renderCardHeader(g, 0, x, y, w, 0, "炮塔信息", hpTxt, mx, my);
        if (!this.expanded[0]) return cy + 4;

        int bodyH = 48;
        g.fill(x, cy, x + w, cy + bodyH, 0xFF191E26);
        g.renderOutline(x, cy, w, bodyH, 0xFF2D3544);

        g.drawString(this.font, "名称:", x + 6, cy + 6, 0xFF94A3B8, false);
        int boxX = x + 36, boxY = cy + 4, boxW = w - 42, boxH = 12;
        g.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF11151C);
        g.renderOutline(boxX, boxY, boxW, boxH, this.editingTurretName ? 0xFF22D3EE : 0xFF334155);
        String nameDisp = this.editingTurretName ? (this.turretNameBuffer + "_") : this.turretName;
        g.drawString(this.font, this.font.plainSubstrByWidth(nameDisp, boxW - 16), boxX + 3, boxY + 2, 0xFFE8EAED, false);
        boolean wrenchHover = mx >= boxX + boxW - 12 && mx < boxX + boxW && my >= boxY && my < boxY + boxH;
        TreeListWidget.drawWrenchIcon(g, boxX + boxW - 11, boxY + 1, this.editingTurretName || wrenchHover);
        this.hits.add(new Hit(boxX, boxY, boxW, boxH, () -> {
            if (this.editingTurretName) {
                commitTurretNameEdit();
            } else {
                this.editingTurretName = true;
                this.turretNameBuffer = this.turretName;
            }
        }));

        g.drawString(this.font, "血量: " + hpTxt, x + 6, cy + 20, 0xFF22C55E, false);
        String ammoHint = this.menu.isRemoteReadOnly() ? "弹药: 只读（需亲临炮塔补弹）" : "状态: 在线";
        g.drawString(this.font, ammoHint, x + 6, cy + 33, this.menu.isRemoteReadOnly() ? 0xFFFACC15 : 0xFF22D3EE, false);
        return cy + bodyH + 5;
    }

    private int renderCardNetwork(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int cy = renderCardHeader(g, 1, x, y, w, 9, "防御塔网络", this.networkDisplayName, mx, my);
        if (!this.expanded[1]) return cy + 4;

        int bodyH = 58;
        g.fill(x, cy, x + w, cy + bodyH, 0xFF191E26);
        g.renderOutline(x, cy, w, bodyH, 0xFF2D3544);

        g.drawString(this.font, "所属: " + this.networkDisplayName, x + 6, cy + 6, 0xFF22D3EE, false);
        var turret = this.menu.getTurret();
        java.util.UUID turretUuid = turret != null ? turret.getUUID() : null;

        // 加入/切换网络按钮（点击弹出滚轮网络列表）
        int btnX = x + w - 122;
        this.networkDropdownAnchorX = Math.max(this.leftPos + 8, btnX - 40);
        this.networkDropdownAnchorY = Mth.clamp(cy + 18, this.topPos + 22, this.topPos + PANEL_H - 90);
        g.fill(btnX, cy + 4, btnX + 58, cy + 16, this.networkDropdownOpen ? 0xFF155E75 : 0xFF0E4A62);
        TreeListWidget.drawCentered(g, this.font, this.networkDropdownOpen ? "切换 ▲" : "加入/切换", btnX, cy + 4, 58, 12, 0xFFE2E8F0);
        this.hits.add(new Hit(btnX, cy + 4, 58, 12, () -> {
            this.networkDropdownOpen = !this.networkDropdownOpen;
            this.networkDropdownScroll = 0;
            playClickSound();
        }));

        // 退出网络按钮
        g.fill(btnX + 62, cy + 4, x + w - 6, cy + 16, 0xFF3B1D1D);
        TreeListWidget.drawCentered(g, this.font, "退出网络", btnX + 62, cy + 4, 54, 12, 0xFFFCA5A5);
        this.hits.add(new Hit(btnX + 62, cy + 4, 54, 12, () -> {
            if (turretUuid != null && !this.networkId.isBlank()) {
                ModMessages.sendToServer(new com.fib.fib.network.packet.RadioCommandPacket(
                        com.fib.fib.network.packet.RadioCommandPacket.Command.LEAVE_TURRET_NETWORK,
                        this.networkId, turretUuid, null, 0));
            }
        }));

        // 5 档名单策略切换
        var policies = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy.values();
        var curPol = policies[Math.max(0, Math.min(policies.length - 1, this.listPolicyOrdinal))];
        g.drawString(this.font, "名单策略:", x + 6, cy + 24, 0xFF94A3B8, false);
        g.fill(x + 62, cy + 21, x + w - 6, cy + 34, 0xFF252B36);
        g.renderOutline(x + 62, cy + 21, w - 68, 13, 0xFFFACC15);
        TreeListWidget.drawCentered(g, this.font, curPol.label, x + 62, cy + 21, w - 68, 13, 0xFFFACC15);
        this.hits.add(new Hit(x + 62, cy + 21, w - 68, 13, () -> {
            if (turretUuid == null) return;
            int nextOrd = (curPol.ordinal() + 1) % policies.length;
            this.listPolicyOrdinal = nextOrd;
            ModMessages.sendToServer(new com.fib.fib.network.packet.RadioCommandPacket(
                    com.fib.fib.network.packet.RadioCommandPacket.Command.SET_TURRET_POLICY,
                    this.networkId, turretUuid, null, nextOrd));
        }));

        // 手动接管炮塔按钮
        g.fill(x + 6, cy + 39, x + w - 6, cy + 53, 0xFF3F2316);
        g.renderOutline(x + 6, cy + 39, w - 12, 14, 0xFFF97316);
        TreeListWidget.drawCentered(g, this.font, "进入第一人称手动接管 (HUD)", x + 6, cy + 39, w - 12, 14, 0xFFFDBA74);
        this.hits.add(new Hit(x + 6, cy + 39, w - 12, 14, () -> {
            if (turret != null) {
                ModMessages.sendToServer(new com.fib.fib.network.packet.RadioCommandPacket(
                        com.fib.fib.network.packet.RadioCommandPacket.Command.SET_TURRET_MANUAL_MODE,
                        this.networkId, turret.getUUID(), null, 1));
                com.fib.fib.client.render.custom.turret.TurretManualClientHandler.enterManual(turret.getId(), this.menu.isRemoteReadOnly());
                this.onClose();
            }
        }));

        return cy + bodyH + 5;
    }

    private void renderNetworkDropdown(GuiGraphics g, int mx, int my) {
        var turret = this.menu.getTurret();
        java.util.UUID turretUuid = turret != null ? turret.getUUID() : null;
        var list = this.availableNetworksTag.getList("Networks", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int maxVisible = 5;
        int rowH = 15;
        int total = list.size();
        int visibleRows = Math.max(1, Math.min(maxVisible, total));
        int dw = 136;
        int dh = visibleRows * rowH + 4;
        int dx = this.networkDropdownAnchorX;
        int dy = this.networkDropdownAnchorY;
        int maxScroll = Math.max(0, total - maxVisible);
        this.networkDropdownScroll = Mth.clamp(this.networkDropdownScroll, 0, maxScroll);

        g.fill(dx, dy, dx + dw, dy + dh, 0xF412161F);
        g.renderOutline(dx, dy, dw, dh, 0xFF22D3EE);
        if (total == 0) {
            TreeListWidget.drawCentered(g, this.font, "暂无可用网络", dx, dy + 2, dw, rowH, 0xFF94A3B8);
            return;
        }
        int contentW = maxScroll > 0 ? dw - 7 : dw - 2;
        for (int i = 0; i < visibleRows; i++) {
            int idx = this.networkDropdownScroll + i;
            if (idx >= total) break;
            var nt = list.getCompound(idx);
            String id = nt.getString("Id");
            String name = nt.getString("Name");
            int cnt = nt.getInt("Count");
            boolean isCur = id.equals(this.networkId);
            int ry = dy + 2 + i * rowH;
            boolean hov = mx >= dx + 1 && mx < dx + contentW && my >= ry && my < ry + rowH;
            if (hov) {
                g.fill(dx + 1, ry, dx + contentW, ry + rowH, 0xFF0E4A62);
            } else if (isCur) {
                g.fill(dx + 1, ry, dx + contentW, ry + rowH, 0xFF1C2938);
            }
            String label = (isCur ? "● " : "") + (name.isBlank() ? id : name) + " (" + cnt + ")";
            g.drawString(this.font, this.font.plainSubstrByWidth(label, contentW - 8),
                    dx + 5, ry + 3, isCur ? 0xFF22D3EE : 0xFFE2E8F0, false);
            final String targetId = id;
            this.hits.add(new Hit(dx + 1, ry, contentW - 1, rowH, () -> {
                this.networkDropdownOpen = false;
                if (turretUuid != null) {
                    ModMessages.sendToServer(new com.fib.fib.network.packet.RadioCommandPacket(
                            com.fib.fib.network.packet.RadioCommandPacket.Command.JOIN_TURRET_TO_NETWORK,
                            targetId, turretUuid, null, 0));
                }
                playClickSound();
            }));
        }
        if (maxScroll > 0) {
            int sbX = dx + dw - 5;
            int sbH = dh - 4;
            g.fill(sbX, dy + 2, sbX + 3, dy + 2 + sbH, 0xFF1E293B);
            int thumbH = Math.max(12, (int) ((visibleRows / (float) total) * sbH));
            int thumbY = dy + 2 + (int) ((this.networkDropdownScroll / (float) maxScroll) * (sbH - thumbH));
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFF22D3EE);
        }
    }

    private int renderCardRules(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int cy = renderCardHeader(g, 2, x, y, w, 18, "黑白名单", "紧贴档案标签页", mx, my);
        if (!this.expanded[2]) return cy + 4;

        // 紧贴式档案标签页（Archive Tabs）直接贴合树形底板顶部
        int tabH = 15;
        int blW = 94;
        int wlW = 96;
        boolean blActive = this.activeListKind == TurretRuleTree.ListKind.BLACKLIST;

        int panelTop = cy + tabH;
        // 黑名单档案页
        g.fill(x, blActive ? cy : cy + 2, x + blW, panelTop + 1, blActive ? 0xFF191E26 : 0xFF13171E);
        g.renderOutline(x, blActive ? cy : cy + 2, blW, (blActive ? tabH + 1 : tabH - 1), blActive ? 0xFF22D3EE : 0xFF334155);
        if (blActive) g.fill(x + 1, panelTop - 1, x + blW - 1, panelTop + 2, 0xFF191E26);
        TreeListWidget.drawCentered(g, this.font, "黑名单 (P1~P5)", x, blActive ? cy : cy + 2, blW, tabH, blActive ? 0xFF22D3EE : 0xFF94A3B8);
        this.hits.add(new Hit(x, cy, blW, tabH, () -> {
            this.treeWidget.commitPendingEdit(this.ruleTree, this.activeListKind, this::commitRuleTreeToServer);
            this.activeListKind = TurretRuleTree.ListKind.BLACKLIST;
        }));

        // 白名单档案页
        int wx = x + blW + 1;
        g.fill(wx, !blActive ? cy : cy + 2, wx + wlW, panelTop + 1, !blActive ? 0xFF191E26 : 0xFF13171E);
        g.renderOutline(wx, !blActive ? cy : cy + 2, wlW, (!blActive ? tabH + 1 : tabH - 1), !blActive ? 0xFF22D3EE : 0xFF334155);
        if (!blActive) g.fill(wx + 1, panelTop - 1, wx + wlW - 1, panelTop + 2, 0xFF191E26);
        TreeListWidget.drawCentered(g, this.font, "白名单 (P1~P3)", wx, !blActive ? cy : cy + 2, wlW, tabH, !blActive ? 0xFF22D3EE : 0xFF94A3B8);
        this.hits.add(new Hit(wx, cy, wlW, tabH, () -> {
            this.treeWidget.commitPendingEdit(this.ruleTree, this.activeListKind, this::commitRuleTreeToServer);
            this.activeListKind = TurretRuleTree.ListKind.WHITELIST;
        }));

        // 统计角标
        var stats = this.ruleTree.countStats(this.activeListKind);
        String statTxt = String.format("生效%d 冲突%d 缺%d", stats.okCount(), stats.conflictCount(), stats.notFoundCount());
        g.drawString(this.font, statTxt, x + w - this.font.width(statTxt) - 2, cy + 4, 0xFF8A94A6, false);

        int treeH = this.treeWidget.measureHeight(this.ruleTree, this.activeListKind);
        g.fill(x, panelTop, x + w, panelTop + treeH + 4, 0xFF191E26);
        g.renderOutline(x, panelTop, w, treeH + 4, 0xFF334155);
        // 再次抹除激活档案页接缝
        if (blActive) g.fill(x + 1, panelTop, x + blW - 1, panelTop + 1, 0xFF191E26);
        else g.fill(wx + 1, panelTop, wx + wlW - 1, panelTop + 1, 0xFF191E26);

        this.treeWidget.render(g, this.ruleTree, this.activeListKind, x + 2, panelTop + 2, w - 4, mx, my,
                this::commitRuleTreeToServer,
                deleteAction -> {
                    if (this.deleteConfirmEnabled) {
                        this.pendingDeleteAction = deleteAction;
                    } else {
                        deleteAction.run();
                    }
                });
        if (this.treeWidget.pendingTooltip != null) {
            this.pendingTooltip = this.treeWidget.pendingTooltip;
        }
        return panelTop + treeH + 9;
    }

    private int renderCardToggles(GuiGraphics g, int x, int y, int w, int mx, int my) {
        TurretSettings.Toggle[] toggles = TurretSettings.Toggle.values();
        int cy = renderCardHeader(g, 3, x, y, w, 27, "功能开关与偏好", toggles.length + " 项", mx, my);
        if (!this.expanded[3]) return cy + 4;

        AbstractTurretEntity t = this.menu.getTurret();
        TurretSettingsSnapshot snap = t != null ? t.getSettingsSnapshot() : null;
        int rows = (toggles.length + 1) / 2;
        int bodyH = rows * 16 + 8;
        g.fill(x, cy, x + w, cy + bodyH, 0xFF191E26);
        g.renderOutline(x, cy, w, bodyH, 0xFF2D3544);

        int colW = (w - 12) / 2;
        for (int i = 0; i < toggles.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int tx = x + 6 + col * (colW + 4);
            int ty = cy + 5 + row * 16;
            boolean on = snap != null && snap.get(i);
            g.drawString(this.font, toggles[i].label, tx, ty + 2, 0xFFD5DAE2, false);
            int swX = tx + colW - 14;
            g.blit(TreeListWidget.TEX_ACTIONS, swX, ty,
                    (on ? TreeListWidget.ACT_TOGGLE_ON : TreeListWidget.ACT_TOGGLE_OFF) * 12,
                    0, 12, 12, 108, 36);
            final int idx = i;
            this.hits.add(new Hit(tx, ty, colW, 14, () -> {
                if (t != null) {
                    ModMessages.sendToServer(new TurretToggleSettingPacket(t.getId(), idx, !on));
                    playClickSound();
                }
            }));
        }
        return cy + bodyH + 6;
    }

    private void renderSideTabs(GuiGraphics g, int tabX, int tabY, int mx, int my) {
        boolean remoteLocked = this.menu.isRemoteReadOnly();
        boolean invHover = !remoteLocked && mx >= tabX && mx < tabX + TAB_W && my >= tabY && my < tabY + TAB_H;
        int invRow = remoteLocked ? 3 : (this.activeTab == TAB_INVENTORY ? 2 : (invHover ? 1 : 0));
        g.blit(TEXTURE_TABS, tabX, tabY, 0, invRow * TAB_H, TAB_W, TAB_H, TABS_TEX_W, TABS_TEX_H);
        if (remoteLocked) {
            g.blit(TreeListWidget.TEX_BADGES, tabX + 6, tabY + 5, 30, 0, 15, 14, 60, 15);
            if (mx >= tabX && mx < tabX + TAB_W && my >= tabY && my < tabY + TAB_H) {
                this.pendingTooltip = List.of(Component.literal("远程连接模式禁止访问炮塔物品栏"));
            }
        } else {
            this.hits.add(new Hit(tabX, tabY, TAB_W, TAB_H, () -> switchTab(TAB_INVENTORY)));
        }

        int setY = tabY + TAB_H + 2;
        boolean setHover = mx >= tabX && mx < tabX + TAB_W && my >= setY && my < setY + TAB_H;
        int setRow = this.activeTab == TAB_SETTINGS ? 2 : (setHover ? 1 : 0);
        g.blit(TEXTURE_TABS, tabX, setY, 22, setRow * TAB_H, TAB_W, TAB_H, TABS_TEX_W, TABS_TEX_H);
        this.hits.add(new Hit(tabX, setY, TAB_W, TAB_H, () -> switchTab(TAB_SETTINGS)));
    }

    private void renderDeleteModal(GuiGraphics g, int mx0, int my0, int mw, int mh) {
        g.fill(mx0, my0, mx0 + mw, my0 + mh, 0xF0151922);
        g.renderOutline(mx0, my0, mw, mh, 0xFFEF4444);
        TreeListWidget.drawCentered(g, this.font, "确认删除该条目或分组？", mx0, my0 + 10, mw, 12, 0xFFF8FAFC);
        TreeListWidget.drawCentered(g, this.font, "若只想解散组，请点「仅解散组」图标", mx0, my0 + 24, mw, 12, 0xFF94A3B8);

        g.fill(mx0 + 20, my0 + 46, mx0 + 88, my0 + 62, 0xFF7F1D1D);
        TreeListWidget.drawCentered(g, this.font, "确认删除", mx0 + 20, my0 + 46, 68, 16, 0xFFFFFFFF);
        this.hits.add(new Hit(mx0 + 20, my0 + 46, 68, 16, () -> {
            if (this.pendingDeleteAction != null) this.pendingDeleteAction.run();
            this.pendingDeleteAction = null;
        }));

        g.fill(mx0 + 112, my0 + 46, mx0 + 180, my0 + 62, 0xFF334155);
        TreeListWidget.drawCentered(g, this.font, "取消", mx0 + 112, my0 + 46, 68, 16, 0xFFE2E8F0);
        this.hits.add(new Hit(mx0 + 112, my0 + 46, 68, 16, () -> this.pendingDeleteAction = null));
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        if (this.activeTab == TAB_INVENTORY) {
            super.renderLabels(g, mx, my);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        this.renderBackground(g);
        super.render(g, mx, my, partialTick);
        if (this.activeTab == TAB_INVENTORY) {
            this.renderTooltip(g, mx, my);
        } else if (this.pendingTooltip != null) {
            g.renderComponentTooltip(this.font, this.pendingTooltip, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // 【hits 必须无条件检查】—— 这个 bug 已经复发 4 次，别再改回去！
        //
        // 外包每次交付都把整个 hits 循环包在 `activeTab == TAB_SETTINGS` 里，
        // 于是物品栏页时右侧的 Tab 切换按钮永远点不到 ——
        // 表现就是「能打开炮塔 GUI，但打不开设置 GUI」。
        if (button == 0) {
            // 1. 设置页先给名单树（它有自己的控件 / 行点击 / 扳手编辑）
            if (this.activeTab == TAB_SETTINGS
                    && this.pendingDeleteAction == null
                    && !this.networkDropdownOpen
                    && this.treeWidget.mouseClicked(mx, my, button, this.ruleTree,
                            this.activeListKind, this::commitRuleTreeToServer)) {
                return true;
            }
            // 2. 所有 Tab：通用 hits（逆序遍历确保后绘制的确认删除弹窗优先响应）
            for (int i = this.hits.size() - 1; i >= 0; i--) {
                Hit h = this.hits.get(i);
                if (h.inside(mx, my)) {
                    h.action().run();
                    return true;
                }
            }
            if (this.networkDropdownOpen) {
                this.networkDropdownOpen = false;
                return true;
            }
            if (this.pendingDeleteAction != null) {
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (this.activeTab == TAB_SETTINGS && this.treeWidget.mouseScrolledSuggestions(mx, my, delta)) {
            return true;
        }
        if (this.activeTab == TAB_SETTINGS && this.networkDropdownOpen) {
            int total = this.availableNetworksTag.getList("Networks", net.minecraft.nbt.Tag.TAG_COMPOUND).size();
            int maxScroll = Math.max(0, total - 5);
            this.networkDropdownScroll = Mth.clamp(this.networkDropdownScroll + (delta > 0 ? -1 : 1), 0, maxScroll);
            return true;
        }
        if (this.activeTab == TAB_SETTINGS && this.maxScrollY > 0) {
            this.scrollY = Mth.clamp(this.scrollY - (int) (delta * 18), 0, this.maxScrollY);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.editingTurretName) {
            if (keyCode == 257 || keyCode == 335) {
                commitTurretNameEdit();
                return true;
            }
            if (keyCode == 256) {
                this.editingTurretName = false;
                return true;
            }
            if (keyCode == 259 && !this.turretNameBuffer.isEmpty()) {
                this.turretNameBuffer = this.turretNameBuffer.substring(0, this.turretNameBuffer.length() - 1);
                return true;
            }
            return true;
        }
        if (this.activeTab == TAB_SETTINGS
                && this.treeWidget.keyPressed(keyCode, this.ruleTree, this.activeListKind, this::commitRuleTreeToServer)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.editingTurretName) {
            if (codePoint >= 32 && this.turretNameBuffer.length() < 32) {
                this.turretNameBuffer += codePoint;
            }
            return true;
        }
        if (this.activeTab == TAB_SETTINGS && this.treeWidget.charTyped(codePoint)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void removed() {
        // 关窗前强制提交任何未按回车的输入，防止黑白名单丢失
        this.treeWidget.commitPendingEdit(this.ruleTree, this.activeListKind, this::commitRuleTreeToServer);
        super.removed();
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }
}
