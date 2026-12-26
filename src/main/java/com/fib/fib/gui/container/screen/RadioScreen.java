package com.fib.fib.gui.container.screen;

import com.fib.fib.client.render.custom.turret.EntityPreviewViewport;
import com.fib.fib.client.render.custom.turret.TacticalWorldMapController;
import com.fib.fib.client.render.custom.turret.TurretLocatorRenderer;
import com.fib.fib.gui.container.menu.RadioMenu;
import com.fib.fib.gui.container.screen.widget.RadarCanvasWidget;
import com.fib.fib.gui.container.screen.widget.TreeListWidget;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretPlayerPrefs;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket;
import com.fib.fib.network.packet.RadioCommandPacket;
import com.fib.fib.network.packet.RadioRadarDataPacket;
import com.fib.fib.network.packet.RequestEntityDetailPacket;
import com.fib.fib.network.packet.SyncEntityDetailPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 战术电台主界面（v4 扳手编辑 & 雷达个性化增强版）：
 * <ul>
 *   <li>右侧「设置」页签直接使用炮塔同款设置图标（{@code turret_gui_tabs.png}）；</li>
 *   <li>所有可编辑输入框右侧均带有像素扳手图标，点击即可激活编辑；</li>
 *   <li>「个性化」面板新增雷达底图色、网格/扫描线色、敌对目标色、在线炮塔色、距环与扫描线开关。</li>
 * </ul>
 */
public class RadioScreen extends AbstractContainerScreen<RadioMenu> {

    private static final int PANEL_W = 294;
    private static final int PANEL_H = 242;
    private static final int TAB_W = 22;
    private static final int TAB_H = 20;

    private static final ResourceLocation TURRET_TABS_TEX =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_tabs.png");

    private enum ViewMode {
        RADAR,
        NETWORK,
        SETTINGS,
        ENTITY_DETAIL,
        MASTER_LIST
    }

    private ViewMode viewMode = ViewMode.RADAR;
    private final RadarCanvasWidget radar = new RadarCanvasWidget();

    // v5 顶部指令回执横幅
    private static int bannerAccepted = 0;
    private static int bannerTotal = 0;
    private static long bannerExpireMs = 0L;

    public static void showCommandBanner(int accepted, int total) {
        bannerAccepted = accepted;
        bannerTotal = total;
        bannerExpireMs = System.currentTimeMillis() + 3500L;
    }
    private final EntityPreviewViewport preview = new EntityPreviewViewport();
    private final TurretRuleTree masterTree = new TurretRuleTree();
    private final TreeListWidget masterTreeWidget = new TreeListWidget();
    private TurretRuleTree.ListKind masterListKind = TurretRuleTree.ListKind.BLACKLIST;

    @Nullable private RadioRadarDataPacket latestRadar;
    @Nullable private SyncEntityDetailPacket currentDetail;
    @Nullable private UUID selectedTurretUuid;
    private EditBox inputBox;
    private EditBox scaleInputBox;
    private int activeScaleField = -1; // 0=敌人, 1=玩家, 2=炮塔
    private int draggingScaleField = -1;
    private int scaleSliderX = 0;
    private int scaleSliderW = 64;
    private boolean confirmDeleteNet = false;
    private boolean networkDropdownOpen = false;
    private int networkDropdownScroll = 0;
    private boolean creatingNetwork = false;
    private boolean invitingPlayer = false;
    private long hoverStartMs = 0L;
    private String lastHoverKey = "";
    @Nullable private Component pendingDelayedTooltip;

    private final Set<String> mutedMods = new HashSet<>();
    private final Set<String> mutedTypes = new HashSet<>();
    private final List<Hit> hits = new ArrayList<>();
    private boolean switchingToTacticalMap = false;

    private static net.minecraft.nbt.ListTag toUuidList(java.util.List<java.util.UUID> uuids) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (java.util.UUID u : uuids) {
            list.add(net.minecraft.nbt.NbtUtils.createUUID(u));
        }
        return list;
    }

    private record Hit(int x, int y, int w, int h, Runnable action, @Nullable String tipKey, @Nullable Component tip) {
        boolean inside(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public RadioScreen(RadioMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
        this.inventoryLabelY = 9999;

        RadioRadarDataPacket.ClientBridge.handler = pkt -> {
            this.latestRadar = pkt;
            TacticalWorldMapController.onRadarData(pkt);
            if (this.viewMode != ViewMode.MASTER_LIST) {
                this.masterTree.load(pkt.masterRuleTreeTag);
                this.masterTree.validateAll(true);
            }
        };
        SyncEntityDetailPacket.ClientBridge.handler = pkt -> {
            this.currentDetail = pkt;
            this.viewMode = ViewMode.ENTITY_DETAIL;
        };
    }

    @Override
    protected void init() {
        super.init();
        int totalW = PANEL_W + TAB_W - 1;
        this.leftPos = Math.max(2, Math.min((this.width - totalW) / 2, this.width - totalW - 2));
        this.topPos = Math.max(2, Math.min((this.height - PANEL_H) / 2, this.height - PANEL_H - 2));

        this.inputBox = new EditBox(this.font, this.leftPos + 10, this.topPos + 24, 146, 14, Component.literal("输入名称"));
        this.inputBox.setMaxLength(32);
        this.scaleInputBox = new EditBox(this.font, this.leftPos + 240, this.topPos + 180, 32, 12, Component.literal("1.0"));
        this.scaleInputBox.setMaxLength(5);
        this.scaleInputBox.setVisible(false);
        this.addRenderableWidget(this.scaleInputBox);
        this.inputBox.setVisible(false);
        addRenderableWidget(this.inputBox);
    }

    public void markSwitchingToTacticalMap(boolean switching) {
        this.switchingToTacticalMap = switching;
    }

    public void syncSelectionFromTacticalMap(Set<UUID> turrets, Set<UUID> enemies) {
        this.radar.selectedTurretUuids.clear();
        if (turrets != null) {
            this.radar.selectedTurretUuids.addAll(turrets);
        }
        this.radar.selectedEnemyUuids.clear();
        if (enemies != null) {
            this.radar.selectedEnemyUuids.addAll(enemies);
        }
    }

    @Override
    public void removed() {
        // 跳转到隔离的魔改 Xaero 战术指挥大地图时保持服务端容器存活，以便持续同步雷达数据与下达指挥包
        if (this.switchingToTacticalMap) {
            return;
        }
        super.removed();
    }

    private void commitMasterTree() {
        this.masterTree.validateAll(true);
        if (this.latestRadar != null && !this.latestRadar.networkId.isBlank()) {
            ModMessages.sendToServer(new RadioCommandPacket(
                    RadioCommandPacket.Command.UPDATE_MASTER_RULE_TREE,
                    this.latestRadar.networkId, null, null, 0, "",
                    this.menu.getRadioPos(), this.masterTree.save()));
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        this.hits.clear();
        this.pendingDelayedTooltip = null;
        int x = this.leftPos;
        int y = this.topPos;

        g.fill(x, y, x + PANEL_W, y + PANEL_H, 0xFF262B34);
        g.renderOutline(x, y, PANEL_W, PANEL_H, 0xFF0D0F13);
        g.fill(x + 1, y + 1, x + PANEL_W - 1, y + 16, 0xFF1E232C);

        if (this.viewMode != ViewMode.SETTINGS && this.scaleInputBox != null && this.scaleInputBox.visible) {
            this.scaleInputBox.setVisible(false);
            this.activeScaleField = -1;
            this.draggingScaleField = -1;
        }
        switch (this.viewMode) {
            case RADAR -> renderRadarPage(g, x, y, mx, my);
            case NETWORK -> renderNetworkPage(g, x, y, mx, my);
            case SETTINGS -> renderSettingsPage(g, x, y, mx, my);
            case ENTITY_DETAIL -> renderEntityDetailPage(g, x, y, mx, my, partialTick);
            case MASTER_LIST -> renderMasterListPage(g, x, y, mx, my);
        }

        renderSideTabs(g, x + PANEL_W - 1, y + 18, mx, my);
        if (this.viewMode == ViewMode.RADAR) {
            this.radar.renderOverlayMenus(g, mx, my);
        }
        if (this.viewMode == ViewMode.NETWORK && this.networkDropdownOpen) {
            renderNetworkDropdown(g, x + 6, y + 36, 132, mx, my);
        } else if (this.viewMode != ViewMode.NETWORK) {
            this.networkDropdownOpen = false;
        }
        if (System.currentTimeMillis() < bannerExpireMs) {
            String msg = Component.translatable("fib_mod.radio.toast.command_result", bannerAccepted, bannerTotal).getString();
            int bw = Math.max(130, this.font.width(msg) + 18);
            int bx = this.leftPos + (this.imageWidth - bw) / 2;
            int by = this.topPos - 20;
            g.fill(bx, by, bx + bw, by + 16, 0xEE0F172A);
            g.renderOutline(bx, by, bw, 16, 0xFF22D3EE);
            drawCentered(g, msg, bx, by, bw, 16, 0xFF4ADE80);
        }
        updateDelayedTooltip(mx, my);
    }

    private void renderRadarPage(GuiGraphics g, int x, int y, int mx, int my) {
        String netLabel = (this.latestRadar != null && !this.latestRadar.networkDisplayName.isBlank())
                ? this.latestRadar.networkDisplayName : "未接入网络";
        g.drawString(this.font, "战术电台 · " + netLabel, x + 7, y + 5, 0xFFE8EAED, false);
        String zoomLabel = String.format("缩放 %.0fm", this.radar.getRangeMeters());
        g.drawString(this.font, zoomLabel, x + PANEL_W - 64, y + 5, 0xFF22D3EE, false);

        int radarX = x + 6, radarY = y + 20, radarSize = 186;
        var player = Minecraft.getInstance().player;
        boolean fixed = TurretPlayerPrefs.get().radarFixedOrigin;
        double ox = (fixed && this.menu.getRadioPos() != null)
                ? this.menu.getRadioPos().getX() + 0.5 : (player != null ? player.getX() : 0);
        double oy = (fixed && this.menu.getRadioPos() != null)
                ? this.menu.getRadioPos().getY() + 0.5 : (player != null ? player.getY() : 64);
        double oz = (fixed && this.menu.getRadioPos() != null)
                ? this.menu.getRadioPos().getZ() + 0.5 : (player != null ? player.getZ() : 0);

        this.radar.render(g, radarX, radarY, radarSize, mx, my, ox, oy, oz,
                this.latestRadar, this.mutedMods, this.mutedTypes);

        int sx = x + 196, sw = 92;
        g.fill(sx, y + 20, sx + sw, y + PANEL_H - 6, 0xFF1A1F28);
        g.renderOutline(sx, y + 20, sw, PANEL_H - 26, 0xFF334155);

        g.drawString(this.font, "雷达缩放", sx + 5, y + 25, 0xFF94A3B8, false);
        float[] presets = {32f, 64f, 128f, 256f};
        for (int i = 0; i < 4; i++) {
            int bx = sx + 4 + (i % 2) * 43;
            int by = y + 37 + (i / 2) * 14;
            boolean act = Math.abs(this.radar.getRangeMeters() - presets[i]) < 4f;
            g.fill(bx, by, bx + 40, by + 12, act ? 0xFF0E4A62 : 0xFF252B36);
            g.renderOutline(bx, by, 40, 12, act ? 0xFF22D3EE : 0xFF3E4756);
            drawCentered(g, (int) presets[i] + "m", bx, by, 40, 12, 0xFFE2E8F0);
            final float r = presets[i];
            addHit(bx, by, 40, 12, () -> this.radar.setRangeMeters(r), "zoom_" + i,
                    Component.literal("切换扫描半径至 " + (int) r + "m（图标同步缩放）"));
        }

        g.fill(sx + 4, y + 67, sx + sw - 4, y + 79, 0xFF252B36);
        drawCentered(g, "回中复位", sx + 4, y + 67, sw - 8, 12, 0xFF22D3EE);
        addHit(sx + 4, y + 67, sw - 8, 12, this.radar::recenter, "recenter",
                Component.literal("重置平移偏移，回到基准原点"));

        renderSideSwitch(g, sx + 4, y + 86, sw - 8, "显示炮塔", this.radar.showTurrets,
                () -> this.radar.showTurrets = !this.radar.showTurrets);
        renderSideSwitch(g, sx + 4, y + 101, sw - 8, "炮塔射界", this.radar.showFiringRanges,
                () -> this.radar.showFiringRanges = !this.radar.showFiringRanges);
        renderSideSwitch(g, sx + 4, y + 116, sw - 8, "图案代替", this.radar.useIconReplacement,
                () -> this.radar.useIconReplacement = !this.radar.useIconReplacement);

        g.drawString(this.font, "类型过滤", sx + 5, y + 136, 0xFF94A3B8, false);
        renderSideSwitch(g, sx + 4, y + 148, sw - 8, "玩家", this.radar.showPlayers,
                () -> this.radar.showPlayers = !this.radar.showPlayers);
        renderSideSwitch(g, sx + 4, y + 163, sw - 8, "敌对生物", this.radar.showHostiles,
                () -> this.radar.showHostiles = !this.radar.showHostiles);
        renderSideSwitch(g, sx + 4, y + 178, sw - 8, "飞行单位", this.radar.showFlying,
                () -> this.radar.showFlying = !this.radar.showFlying);
        renderSideSwitch(g, sx + 4, y + 193, sw - 8, "来袭弹道", this.radar.showMissiles,
                () -> this.radar.showMissiles = !this.radar.showMissiles);

        // 跳转到独立隔离的魔改版 Xaero 战术指挥大地图
        boolean mapReady = TacticalWorldMapController.isExternalWorldMapAvailable();
        int mbx = sx + 4, mby = y + 211, mbw = sw - 8, mbh = 19;
        boolean mHov = mx >= mbx && mx < mbx + mbw && my >= mby && my < mby + mbh;
        int mBg = mapReady ? (mHov ? 0xFF155E75 : 0xFF0E4A62) : 0xFF1E232C;
        int mBorder = mapReady ? 0xFF22D3EE : 0xFF334155;
        int mText = mapReady ? 0xFFE2E8F0 : 0xFF64748B;
        g.fill(mbx, mby, mbx + mbw, mby + mbh, mBg);
        g.renderOutline(mbx, mby, mbw, mbh, mBorder);
        drawCentered(g, "战术大地图", mbx, mby, mbw, mbh, mText);
        addHit(mbx, mby, mbw, mbh, () -> {
            if (mapReady) {
                TacticalWorldMapController.openFromRadio(
                        this,
                        this.menu.getRadioPos(),
                        this.latestRadar,
                        this.radar.selectedTurretUuids,
                        this.radar.selectedEnemyUuids);
            }
        }, "tactical_world_map", Component.literal(mapReady
                ? "打开魔改版 Xaero 战术指挥大地图（与普通大地图隔离，支持框选/右键下达炮塔指令）"
                : "未检测到 Xaero's World Map 模组，无法打开战术大地图"));
    }

    private void renderNetworkPage(GuiGraphics g, int x, int y, int mx, int my) {
        String netId = this.latestRadar != null ? this.latestRadar.networkId : "";
        String netName = (this.latestRadar != null && !this.latestRadar.networkDisplayName.isBlank())
                ? this.latestRadar.networkDisplayName : "未接入网络";
        int devCount = this.latestRadar != null ? this.latestRadar.deviceCount : 0;
        int maxDev = this.latestRadar != null ? this.latestRadar.maxDevices : 128;

        g.drawString(this.font, "网络 · " + netName, x + 7, y + 5, 0xFFE8EAED, false);
        g.drawString(this.font, "设备 " + devCount + "/" + maxDev, x + PANEL_W - 76, y + 5, 0xFF22D3EE, false);

        int topY = y + 20;
        g.fill(x + 6, topY, x + 76, topY + 14, this.networkDropdownOpen ? 0xFF155E75 : 0xFF0E4A62);
        drawCentered(g, this.networkDropdownOpen ? "切换网络 ▲" : "切换网络 ▼", x + 6, topY, 70, 14, 0xFFE2E8F0);
        addHit(x + 6, topY, 70, 14, () -> {
            this.networkDropdownOpen = !this.networkDropdownOpen;
            this.networkDropdownScroll = 0;
        }, "switch_net", Component.literal("展开/收起网络滚轮列表"));

        // 可编辑新建网络框（右侧带扳手图标）
        g.fill(x + 80, topY, x + 158, topY + 14, 0xFF1A2A22);
        g.renderOutline(x + 80, topY, 78, 14, 0xFF22C55E);
        g.drawString(this.font, "+新建网络", x + 84, topY + 3, 0xFF4ADE80, false);
        boolean wHover = mx >= x + 144 && mx < x + 157 && my >= topY + 2 && my < topY + 12;
        TreeListWidget.drawWrenchIcon(g, x + 146, topY + 2, wHover);
        addHit(x + 80, topY, 78, 14, () -> openInputFor(true), "new_net",
                Component.translatable("fib_mod.radio.edit_text_hint"));

        boolean canMaster = this.latestRadar != null && this.latestRadar.playerRoleOrdinal <= 1 && this.latestRadar.playerRoleOrdinal >= 0;
        g.fill(x + 162, topY, x + 236, topY + 14, canMaster ? 0xFF3A2E14 : 0xFF1E232C);
        drawCentered(g, "总黑白名单", x + 162, topY, 74, 14, canMaster ? 0xFFFACC15 : 0xFF64748B);
        if (canMaster) {
            addHit(x + 162, topY, 74, 14, () -> this.viewMode = ViewMode.MASTER_LIST, "master_list",
                    Component.literal("编辑全网共享总黑白名单（管理员及以上可改）"));
        }

        boolean isOwner = this.latestRadar != null && this.latestRadar.playerRoleOrdinal == 0;
        if (isOwner && !netId.isBlank()) {
            g.fill(x + 240, topY, x + 288, topY + 14, this.confirmDeleteNet ? 0xFF7F1D1D : 0xFF3B1D1D);
            drawCentered(g, this.confirmDeleteNet ? "确认删?" : "删除网络", x + 240, topY, 48, 14, 0xFFFCA5A5);
            addHit(x + 240, topY, 48, 14, () -> {
                if (!this.confirmDeleteNet) this.confirmDeleteNet = true;
                else {
                    this.confirmDeleteNet = false;
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.DELETE_NETWORK, netId, null, null, 0));
                }
            }, "del_net", Component.literal("创建者专属：二次点击确认删除整个网络"));
        }

        if (this.inputBox.visible) {
            boolean ibWrench = mx >= x + 158 && mx < x + 170 && my >= y + 25 && my < y + 37;
            TreeListWidget.drawWrenchIcon(g, x + 159, y + 26, ibWrench);
            g.fill(x + 174, y + 24, x + 220, y + 38, 0xFF0E4A62);
            drawCentered(g, "确认", x + 174, y + 24, 46, 14, 0xFF22D3EE);
            addHit(x + 174, y + 24, 46, 14, this::submitInputBox, "confirm_input", null);
            return;
        }

        int lx = x + 6, ly = y + 38, lw = 166, lh = PANEL_H - 44;
        g.fill(lx, ly, lx + lw, ly + lh, 0xFF191E26);
        g.renderOutline(lx, ly, lw, lh, 0xFF334155);

        boolean sentryModLoaded = com.fib.fib.compat.sentryarm.SentryArmRadioCompat.isModLoaded();
        int listBottom = (sentryModLoaded && !netId.isBlank()) ? (ly + lh - 20) : (ly + lh);
        RadioRadarDataPacket.RadarTurretEntry selected = null;
        if (this.latestRadar != null) {
            int cy = ly + 4;
            for (var t : this.latestRadar.turrets) {
                if (this.selectedTurretUuid == null) this.selectedTurretUuid = t.uuid();
                boolean isSel = t.uuid().equals(this.selectedTurretUuid);
                if (isSel) selected = t;
                int col = switch (t.status()) {
                    case ONLINE -> 0xFF22C55E;
                    case ISSUE -> 0xFFEAB308;
                    case FAULT -> 0xFFEF4444;
                    case OFFLINE -> 0xFF64748B;
                };
                g.fill(lx + 4, cy, lx + lw - 4, cy + 24, isSel ? 0xFF1F2B38 : 0xFF222832);
                g.renderOutline(lx + 4, cy, lw - 8, 24, isSel ? 0xFF22D3EE : col);
                g.drawString(this.font, this.font.plainSubstrByWidth(t.name(), lw - 34), lx + 8, cy + 4, 0xFFE2E8F0, false);
                var pol = TurretNetworkSavedData.ListPolicy.values()[Math.max(0, Math.min(4, t.listPolicyOrdinal()))];
                g.drawString(this.font, pol.label, lx + 8, cy + 14, 0xFF94A3B8, false);

                final var turretRef = t;
                addHit(lx + 4, cy, lw - 24, 24, () -> this.selectedTurretUuid = turretRef.uuid(), null, null);
                g.blit(TreeListWidget.TEX_ACTIONS, lx + lw - 20, cy + 6, 0, 0, 12, 12, 108, 36);
                addHit(lx + lw - 20, cy + 6, 12, 12, () ->
                        TurretLocatorRenderer.toggleTurret(turretRef.uuid(),
                                net.minecraft.core.BlockPos.containing(turretRef.x(), turretRef.y(), turretRef.z()),
                                turretRef.entityId()), "loc_" + t.uuid(), Component.literal("高亮定位炮塔位置"));
                cy += 27;
                if (cy + 24 > listBottom) break;
            }
        }
        if (sentryModLoaded && !netId.isBlank()) {
            int sby = ly + lh - 17;
            g.fill(lx + 4, sby, lx + lw - 4, sby + 14, 0xFF16322A);
            g.renderOutline(lx + 4, sby, lw - 8, 14, 0xFF22C55E);
            drawCentered(g, "+ 扫描周边哨戒动力臂", lx + 4, sby, lw - 8, 14, 0xFF4ADE80);
            addHit(lx + 4, sby, lw - 8, 14, () ->
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.SCAN_SENTRY_ARMS, netId, null, null, 0,
                            "", this.menu.getRadioPos(), null)),
                    "scan_sentry", Component.literal("扫描周边 256 格已加载的哨戒动力臂并接入当前网络（也可手持战术电台右键单个绑定）"));
        }

        int rx = x + 176, rw = 112;
        g.fill(rx, ly, rx + rw, ly + 104, 0xFF191E26);
        g.renderOutline(rx, ly, rw, 104, 0xFF334155);
        if (selected != null) {
            g.drawString(this.font, this.font.plainSubstrByWidth(selected.name(), rw - 10), rx + 5, ly + 5, 0xFFE8EAED, false);
            final int tid = selected.entityId();
            if (tid >= 0) {
                g.drawString(this.font, String.format("HP %.0f/%.0f · 电%d%%", selected.hp(), selected.maxHp(), selected.energyPct()), rx + 5, ly + 18, 0xFF22C55E, false);
            } else {
                g.drawString(this.font, this.font.plainSubstrByWidth(
                        "动力" + selected.energyPct() + "% · 弹" + selected.ammoSummary(), rw - 10), rx + 5, ly + 18, 0xFF22D3EE, false);
            }

            var pols = TurretNetworkSavedData.ListPolicy.values();
            var curPol = pols[Math.max(0, Math.min(4, selected.listPolicyOrdinal()))];
            g.fill(rx + 5, ly + 32, rx + rw - 5, ly + 48, 0xFF252B36);
            g.renderOutline(rx + 5, ly + 32, rw - 10, 16, 0xFFFACC15);
            drawCentered(g, curPol.label, rx + 5, ly + 32, rw - 10, 16, 0xFFFACC15);
            final UUID selUuid = selected.uuid();
            final int nextOrd = (curPol.ordinal() + 1) % pols.length;
            addHit(rx + 5, ly + 32, rw - 10, 16, () ->
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.SET_TURRET_POLICY, netId, selUuid, null, nextOrd)),
                    "pol", Component.literal("点击切换 5 档名单仲裁策略"));

            if (tid >= 0) {
                g.fill(rx + 5, ly + 52, rx + rw - 5, ly + 68, 0xFF3F2316);
                g.renderOutline(rx + 5, ly + 52, rw - 10, 16, 0xFFF97316);
                drawCentered(g, "接管炮塔 (HUD)", rx + 5, ly + 52, rw - 10, 16, 0xFFFDBA74);
                addHit(rx + 5, ly + 52, rw - 10, 16, () -> {
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.SET_TURRET_MANUAL_MODE, netId, selUuid, null, 1));
                    com.fib.fib.client.render.custom.turret.TurretManualClientHandler.enterManual(tid, true);
                    this.onClose();
                }, "takeover", Component.literal("进入第一人称手动炮手视角"));

                g.fill(rx + 5, ly + 74, rx + rw - 5, ly + 92, 0xFF0E4A62);
                g.renderOutline(rx + 5, ly + 74, rw - 10, 18, 0xFF22D3EE);
                drawCentered(g, "远程炮塔设置", rx + 5, ly + 74, rw - 10, 18, 0xFFE2E8F0);
                addHit(rx + 5, ly + 74, rw - 10, 18, () ->
                        ModMessages.sendToServer(new OpenRemoteTurretSettingsPacket(tid, this.menu.getRadioPos())),
                        "remote_cfg", Component.literal("打开远程设置（禁切物品栏）"));
            } else {
                g.drawString(this.font, this.font.plainSubstrByWidth(
                        "状态: " + selected.statusReason(), rw - 10), rx + 5, ly + 56, 0xFF94A3B8, false);
                g.fill(rx + 5, ly + 74, rx + rw - 5, ly + 92, 0xFF3B1D1D);
                g.renderOutline(rx + 5, ly + 74, rw - 10, 18, 0xFFEF4444);
                drawCentered(g, "移出网络", rx + 5, ly + 74, rw - 10, 18, 0xFFFCA5A5);
                addHit(rx + 5, ly + 74, rw - 10, 18, () -> {
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.LEAVE_TURRET_NETWORK, netId, selUuid, null, 0));
                    this.selectedTurretUuid = null;
                }, "leave_sentry", Component.literal("将该哨戒动力臂移出当前电台网络"));
            }
        } else if (canMaster) {
            g.fill(rx + 5, ly + 8, rx + rw - 5, ly + 24, 0xFF0E4A62);
            g.drawString(this.font, "+邀请玩家", rx + 10, ly + 12, 0xFF22D3EE, false);
            TreeListWidget.drawWrenchIcon(g, rx + rw - 18, ly + 11,
                    mx >= rx + rw - 19 && mx < rx + rw - 7 && my >= ly + 10 && my < ly + 22);
            addHit(rx + 5, ly + 8, rw - 10, 16, () -> openInputFor(false), "invite", null);
        }

        int dy = ly + 108;
        g.fill(rx, dy, rx + rw, y + PANEL_H - 6, 0xFF191E26);
        g.renderOutline(rx, dy, rw, y + PANEL_H - 6 - dy, 0xFF334155);
        g.drawString(this.font, "联防模式", rx + 5, dy + 4, 0xFF94A3B8, false);
        var docs = TurretNetworkSavedData.Doctrine.values();
        var curDoc = this.latestRadar != null ? this.latestRadar.doctrine : TurretNetworkSavedData.Doctrine.AUTO;
        for (int i = 0; i < docs.length; i++) {
            int by = dy + 16 + i * 15;
            boolean act = docs[i] == curDoc;
            g.fill(rx + 5, by, rx + rw - 5, by + 13, act ? 0xFF0E4A62 : 0xFF252B36);
            drawCentered(g, docs[i].label, rx + 5, by, rw - 10, 13, 0xFFE2E8F0);
            final int ord = i;
            addHit(rx + 5, by, rw - 10, 13, () ->
                    ModMessages.sendToServer(new RadioCommandPacket(
                            RadioCommandPacket.Command.SET_DOCTRINE, netId, null, null, ord)),
                    "doc_" + i, null);
        }
    }

    private void renderSettingsPage(GuiGraphics g, int x, int y, int mx, int my) {
        g.drawString(this.font, "电台设置 & 玩家个性化", x + 7, y + 5, 0xFFE8EAED, false);
        var prefs = TurretPlayerPrefs.get();

        // 左侧：电台设置 & 雷达图层开关
        int lx = x + 6, ly = y + 20, lw = 132, lh = PANEL_H - 26;
        g.fill(lx, ly, lx + lw, ly + lh, 0xFF191E26);
        g.renderOutline(lx, ly, lw, lh, 0xFF334155);
        g.drawString(this.font, "电台与雷达开关", lx + 6, ly + 5, 0xFF22D3EE, false);

        renderSideSwitch(g, lx + 6, ly + 18, lw - 12, "固定电台原点", prefs.radarFixedOrigin, () -> {
            prefs.radarFixedOrigin = !prefs.radarFixedOrigin;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 32, lw - 12, "同心距环", prefs.radarShowGridRings, () -> {
            prefs.radarShowGridRings = !prefs.radarShowGridRings;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 46, lw - 12, "雷达扫描线", prefs.radarShowScanSweep, () -> {
            prefs.radarShowScanSweep = !prefs.radarShowScanSweep;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 60, lw - 12, Component.translatable("fib_mod.radio.pref.terrain").getString(), prefs.radarShowTerrain, () -> {
            prefs.radarShowTerrain = !prefs.radarShowTerrain;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 74, lw - 12, "准星生物名", prefs.showCrosshairTargetName, () -> {
            prefs.showCrosshairTargetName = !prefs.showCrosshairTargetName;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 88, lw - 12, "左上生物框", prefs.showTopLeftEntityPreview, () -> {
            prefs.showTopLeftEntityPreview = !prefs.showTopLeftEntityPreview;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 102, lw - 12, "右上小雷达", prefs.showTopRightMiniRadar, () -> {
            prefs.showTopRightMiniRadar = !prefs.showTopRightMiniRadar;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 116, lw - 12, "过热变色准星", prefs.showOverheatCrosshairTint, () -> {
            prefs.showOverheatCrosshairTint = !prefs.showOverheatCrosshairTint;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 130, lw - 12, Component.translatable("fib_mod.radio.pref.thermal").getString(), prefs.showThermalWallHighlight, () -> {
            prefs.showThermalWallHighlight = !prefs.showThermalWallHighlight;
            prefs.save();
        });
        renderSideSwitch(g, lx + 6, ly + 144, lw - 12, Component.translatable("fib_mod.radio.pref.hit_feedback").getString(), prefs.showHitFeedback, () -> {
            prefs.showHitFeedback = !prefs.showHitFeedback;
            prefs.save();
        });

        // 准星样式 & 射界透明度预设
        String chLabel = Component.translatable("fib_mod.radio.pref.crosshair").getString() + ": "
                + Component.translatable(prefs.crosshairStyle.getLangKey()).getString();
        g.fill(lx + 6, ly + 162, lx + lw - 6, ly + 174, 0xFF252B36);
        drawCentered(g, chLabel, lx + 6, ly + 162, lw - 12, 12, 0xFF22D3EE);
        addHit(lx + 6, ly + 162, lw - 12, 12, () -> {
            prefs.crosshairStyle = prefs.crosshairStyle.next();
            prefs.save();
        }, "crosshair_cycle", null);
        g.drawString(this.font, Component.translatable("fib_mod.radio.pref.range_alpha").getString(), lx + 6, ly + 179, 0xFF94A3B8, false);
        float[] alphas = {0.10f, 0.20f, 0.35f, 0.55f};
        for (int i = 0; i < alphas.length; i++) {
            int bx = lx + 6 + i * 30;
            int by = ly + 190;
            boolean act = Math.abs(prefs.radarRangeAlpha - alphas[i]) < 0.04f;
            g.fill(bx, by, bx + 27, by + 12, act ? 0xFF0E4A62 : 0xFF252B36);
            drawCentered(g, (int) (alphas[i] * 100) + "%", bx, by, 27, 12, act ? 0xFF22D3EE : 0xFF94A3B8);
            final float a = alphas[i];
            addHit(bx, by, 27, 12, () -> {
                prefs.radarRangeAlpha = a;
                prefs.save();
            }, "ra_" + i, null);
        }

        // 右侧：玩家独立雷达配色 + 敌人/玩家/炮塔图标大小滑动与输入
        int rx = x + 144, rw = 144;
        g.fill(rx, ly, rx + rw, ly + lh, 0xFF191E26);
        g.renderOutline(rx, ly, rw, lh, 0xFF334155);
        g.drawString(this.font, "个性化配色 (玩家独立)", rx + 6, ly + 5, 0xFFFACC15, false);

        renderColorSwatchRow(g, rx + 6, ly + 18, "雷达底图色", prefs.radarBgRgb,
                new int[]{0x0A1614, 0x0B1120, 0x14101C, 0x1A140C},
                c -> { prefs.radarBgRgb = c; prefs.save(); });

        renderColorSwatchRow(g, rx + 6, ly + 41, "雷达网格/扫线", prefs.radarGridRgb,
                new int[]{0x22D3EE, 0x22C55E, 0xF59E0B, 0xEF4444},
                c -> { prefs.radarGridRgb = c; prefs.save(); });

        renderColorSwatchRow(g, rx + 6, ly + 64, "敌对目标色", prefs.radarHostileRgb,
                new int[]{0xEF4444, 0xF97316, 0xEC4899, 0xFACC15},
                c -> { prefs.radarHostileRgb = c; prefs.save(); });

        renderColorSwatchRow(g, rx + 6, ly + 87, "在线炮塔色", prefs.radarTurretRgb,
                new int[]{0x22C55E, 0x22D3EE, 0x38BDF8, 0xE2E8F0},
                c -> { prefs.radarTurretRgb = c; prefs.save(); });

        renderColorSwatchRow(g, rx + 6, ly + 110, "手动实体方框色", prefs.entityBoxRgb,
                new int[]{0xF97316, 0x22D3EE, 0x22C55E, 0xEF4444},
                c -> { prefs.entityBoxRgb = c; prefs.save(); });

        g.drawString(this.font, Component.translatable("fib_mod.radio.pref.icon_scale_title").getString(),
                rx + 6, ly + 136, 0xFF22D3EE, false);
        renderIconScaleRow(g, rx + 6, ly + 150, rw - 12,
                Component.translatable("fib_mod.radio.pref.icon_scale_hostile").getString(),
                prefs.radarHostileIconScale, 0);
        renderIconScaleRow(g, rx + 6, ly + 170, rw - 12,
                Component.translatable("fib_mod.radio.pref.icon_scale_player").getString(),
                prefs.radarPlayerIconScale, 1);
        renderIconScaleRow(g, rx + 6, ly + 190, rw - 12,
                Component.translatable("fib_mod.radio.pref.icon_scale_turret").getString(),
                prefs.radarTurretIconScale, 2);
    }

    private void renderIconScaleRow(GuiGraphics g, int x, int y, int w, String label, float value, int fieldIdx) {
        g.drawString(this.font, label, x, y + 2, 0xFFD5DAE2, false);
        int slX = x + 28;
        int slW = w - 66;
        int slY = y + 4;
        this.scaleSliderX = slX;
        this.scaleSliderW = slW;

        float norm = (TurretPlayerPrefs.clampIconScale(value) - 0.4f) / (2.5f - 0.4f);
        g.fill(slX, slY, slX + slW, slY + 4, 0xFF252B36);
        int fillW = Math.max(1, Math.round(slW * norm));
        g.fill(slX, slY, slX + fillW, slY + 4, 0xFF22D3EE);
        int knobX = slX + Math.round(slW * norm);
        g.fill(knobX - 2, slY - 2, knobX + 2, slY + 6, 0xFFF8FAFC);

        addHit(slX - 2, y, slW + 4, 12, () -> {
            this.draggingScaleField = fieldIdx;
            if (this.scaleInputBox != null) this.scaleInputBox.setVisible(false);
            this.activeScaleField = -1;
        }, "scale_slider_" + fieldIdx, Component.literal("拖动调整「" + label + "」图标大小"));

        int boxX = slX + slW + 4;
        int boxW = 34;
        if (this.activeScaleField == fieldIdx && this.scaleInputBox != null && this.scaleInputBox.visible) {
            this.scaleInputBox.setX(boxX);
            this.scaleInputBox.setY(y);
            this.scaleInputBox.setWidth(boxW);
        } else {
            g.fill(boxX, y, boxX + boxW, y + 12, 0xFF11161D);
            g.renderOutline(boxX, y, boxW, 12, 0xFF334155);
            drawCentered(g, String.format("%.2f", TurretPlayerPrefs.clampIconScale(value)),
                    boxX, y, boxW, 12, 0xFFE8EAED);
            addHit(boxX, y, boxW, 12, () -> openScaleInput(fieldIdx, boxX, y, boxW, value),
                    "scale_input_" + fieldIdx, Component.literal("点击输入「" + label + "」图标倍率 (0.4~2.5)"));
        }
    }

    private void openScaleInput(int fieldIdx, int bx, int by, int bw, float currentVal) {
        if (this.scaleInputBox == null) return;
        this.activeScaleField = fieldIdx;
        this.scaleInputBox.setX(bx);
        this.scaleInputBox.setY(by);
        this.scaleInputBox.setWidth(bw);
        this.scaleInputBox.setValue(String.format("%.2f", TurretPlayerPrefs.clampIconScale(currentVal)));
        this.scaleInputBox.setVisible(true);
        this.scaleInputBox.setFocused(true);
        this.setFocused(this.scaleInputBox);
    }

    private void applyScaleFieldValue(int fieldIdx, float val) {
        applyScaleFieldValue(fieldIdx, val, true);
    }

    private void applyScaleFieldValue(int fieldIdx, float val, boolean saveNow) {
        var prefs = TurretPlayerPrefs.get();
        float clamped = TurretPlayerPrefs.clampIconScale(val);
        if (fieldIdx == 0) prefs.radarHostileIconScale = clamped;
        else if (fieldIdx == 1) prefs.radarPlayerIconScale = clamped;
        else if (fieldIdx == 2) prefs.radarTurretIconScale = clamped;
        if (saveNow) {
            prefs.save();
        }
    }

    private void commitScaleInputBox() {
        if (this.scaleInputBox == null || this.activeScaleField < 0) return;
        try {
            float parsed = Float.parseFloat(this.scaleInputBox.getValue().trim());
            applyScaleFieldValue(this.activeScaleField, parsed);
        } catch (NumberFormatException ignored) {
        }
        this.scaleInputBox.setVisible(false);
        this.scaleInputBox.setFocused(false);
        this.activeScaleField = -1;
        this.setFocused(null);
    }

    private void renderColorSwatchRow(GuiGraphics g, int x, int y, String label, int currentRgb,
                                      int[] palette, java.util.function.IntConsumer onPick) {
        g.drawString(this.font, label, x, y, 0xFF94A3B8, false);
        for (int i = 0; i < palette.length; i++) {
            int cx = x + i * 32;
            int cy = y + 10;
            g.fill(cx, cy, cx + 26, cy + 10, 0xFF000000 | palette[i]);
            if ((currentRgb & 0x00FFFFFF) == (palette[i] & 0x00FFFFFF)) {
                g.renderOutline(cx - 1, cy - 1, 28, 12, 0xFFFFFFFF);
            } else {
                g.renderOutline(cx, cy, 26, 10, 0xFF334155);
            }
            final int picked = palette[i];
            addHit(cx, cy, 26, 10, () -> onPick.accept(picked), label + "_" + i,
                    Component.literal("点击切换「" + label + "」"));
        }
    }

    private void renderMasterListPage(GuiGraphics g, int x, int y, int mx, int my) {
        g.fill(x + 5, y + 3, x + 64, y + 14, 0xFF0E4A62);
        drawCentered(g, "<- 返回网络", x + 5, y + 3, 59, 11, 0xFF22D3EE);
        addHit(x + 5, y + 3, 59, 11, () -> this.viewMode = ViewMode.NETWORK, null, null);
        g.drawString(this.font, "电台总黑白名单（5 层）", x + 70, y + 5, 0xFFFACC15, false);

        boolean bl = this.masterListKind == TurretRuleTree.ListKind.BLACKLIST;
        g.fill(x + 196, y + 2, x + 240, y + 15, bl ? 0xFF0E4A62 : 0xFF1F242D);
        drawCentered(g, "黑名单 P1~5", x + 196, y + 2, 44, 13, bl ? 0xFF22D3EE : 0xFF94A3B8);
        addHit(x + 196, y + 2, 44, 13, () -> this.masterListKind = TurretRuleTree.ListKind.BLACKLIST, null, null);

        g.fill(x + 242, y + 2, x + 286, y + 15, !bl ? 0xFF0E4A62 : 0xFF1F242D);
        drawCentered(g, "白名单 P1~3", x + 242, y + 2, 44, 13, !bl ? 0xFF22D3EE : 0xFF94A3B8);
        addHit(x + 242, y + 2, 44, 13, () -> this.masterListKind = TurretRuleTree.ListKind.WHITELIST, null, null);

        this.masterTreeWidget.render(g, this.masterTree, this.masterListKind,
                x + 8, y + 20, PANEL_W - 16, mx, my, this::commitMasterTree, Runnable::run);
    }

    private void renderEntityDetailPage(GuiGraphics g, int x, int y, int mx, int my, float partialTick) {
        g.fill(x + 5, y + 3, x + 56, y + 14, 0xFF0E4A62);
        drawCentered(g, "<- 返回雷达", x + 5, y + 3, 51, 11, 0xFF22D3EE);
        addHit(x + 5, y + 3, 51, 11, () -> this.viewMode = ViewMode.RADAR, null, null);

        SyncEntityDetailPacket det = this.currentDetail;
        if (det == null) return;
        g.drawString(this.font, "目标详情 · " + det.displayName, x + 64, y + 5, 0xFFE8EAED, false);

        Entity ent = Minecraft.getInstance().level != null
                ? Minecraft.getInstance().level.getEntity(det.entityId) : null;
        if (ent != null) {
            this.preview.render(g, ent, x + 6, y + 20, 102, 112, partialTick);
        }

        String netId = this.latestRadar != null ? this.latestRadar.networkId : "";
        g.fill(x + 6, y + 136, x + 108, y + 152, 0xFF0E4A62);
        drawCentered(g, "全网集火此目标", x + 6, y + 136, 102, 16, 0xFFE2E8F0);
        addHit(x + 6, y + 136, 102, 16, () ->
                ModMessages.sendToServer(new RadioCommandPacket(
                        RadioCommandPacket.Command.ASSIGN_NETWORK_ALL, netId, null, det.entityUuid, 0)),
                null, null);

        g.fill(x + 6, y + 156, x + 108, y + 172, 0xFF252B36);
        drawCentered(g, "在雷达高亮追踪", x + 6, y + 156, 102, 16, 0xFFFACC15);
        addHit(x + 6, y + 156, 102, 16, () ->
                this.radar.highlightEntityUuid = det.entityUuid.equals(this.radar.highlightEntityUuid)
                        ? null : det.entityUuid, null, null);

        int rx = x + 114, rw = PANEL_W - 120;
        g.fill(rx, y + 20, rx + rw, y + 60, 0xFF191E26);
        g.renderOutline(rx, y + 20, rw, 40, 0xFF334155);
        g.drawString(this.font, String.format("生命: %.1f / %.1f", det.hp, det.maxHp), rx + 6, y + 25, 0xFFEF4444, false);
        g.drawString(this.font, String.format("护甲 %.0f  韧性 %.0f  护盾 +%.0f", det.armor, det.toughness, det.absorption),
                rx + 6, y + 38, 0xFF94A3B8, false);

        g.fill(rx, y + 64, rx + rw, y + 118, 0xFF191E26);
        g.renderOutline(rx, y + 64, rw, 54, 0xFF334155);
        g.drawString(this.font, "当前状态效果 (" + det.buffs.size() + ")", rx + 6, y + 68, 0xFFE2E8F0, false);
        for (int i = 0; i < Math.min(4, det.buffs.size()); i++) {
            var b = det.buffs.get(i);
            int bx = rx + 6 + (i % 2) * 86;
            int by = y + 81 + (i / 2) * 16;
            g.drawString(this.font, b.displayName() + " " + (b.amplifier() + 1), bx, by,
                    b.beneficial() ? 0xFFFACC15 : 0xFF38BDF8, false);
        }

        int ay = y + 122;
        g.fill(rx, ay, rx + rw, y + PANEL_H - 6, 0xFF191E26);
        g.renderOutline(rx, ay, rw, y + PANEL_H - 6 - ay, 0xFF334155);
        g.drawString(this.font, "炮塔火力分配 (" + det.turretAssigns.size() + ")", rx + 6, ay + 5, 0xFF22D3EE, false);
        int cy = ay + 18;
        for (var a : det.turretAssigns) {
            if (cy + 18 > y + PANEL_H - 8) break;
            int col = a.status() == TurretNetworkSavedData.StatusCode.FAULT ? 0xFFEF4444
                    : (a.assigned() ? 0xFF22C55E : 0xFF475569);
            g.renderOutline(rx + 4, cy, rw - 8, 17, col);
            g.drawString(this.font, a.name() + String.format(" %.0fm", a.distance()), rx + 8, cy + 4, 0xFFE2E8F0, false);
            g.fill(rx + rw - 42, cy + 2, rx + rw - 6, cy + 15, a.assigned() ? 0xFF0E4A62 : 0xFF252B36);
            drawCentered(g, a.assigned() ? "已指派" : "+指派", rx + rw - 42, cy + 2, 36, 13, 0xFFE2E8F0);
            final var assignRef = a;
            addHit(rx + rw - 42, cy + 2, 36, 13, () ->
                    ModMessages.sendToServer(new RadioCommandPacket(
                            assignRef.assigned() ? RadioCommandPacket.Command.UNASSIGN_TURRET
                                    : RadioCommandPacket.Command.ASSIGN_TURRET,
                            netId, assignRef.turretUuid(), det.entityUuid, 0)), null, null);
            cy += 20;
        }
    }

    private void renderSideTabs(GuiGraphics g, int tabX, int tabY, int mx, int my) {
        for (int i = 0; i < 3; i++) {
            int ty = tabY + i * (TAB_H + 2);
            boolean active = (i == 0 && (this.viewMode == ViewMode.RADAR || this.viewMode == ViewMode.ENTITY_DETAIL))
                    || (i == 1 && (this.viewMode == ViewMode.NETWORK || this.viewMode == ViewMode.MASTER_LIST))
                    || (i == 2 && this.viewMode == ViewMode.SETTINGS);
            boolean hover = mx >= tabX && mx < tabX + TAB_W && my >= ty && my < ty + TAB_H;
            int row = active ? 2 : (hover ? 1 : 0);
            if (i < 2) {
                g.blit(RadarCanvasWidget.TEX_RADIO, tabX, ty, i * TAB_W, row * TAB_H, TAB_W, TAB_H, 128, 128);
            } else {
                // 直接复用炮塔界面的设置页签图标（turret_gui_tabs.png u=22）
                g.blit(TURRET_TABS_TEX, tabX, ty, 22, row * TAB_H, TAB_W, TAB_H, 44, 80);
            }
            final int tabIdx = i;
            addHit(tabX, ty, TAB_W, TAB_H, () -> {
                this.inputBox.setVisible(false);
                this.viewMode = switch (tabIdx) {
                    case 0 -> ViewMode.RADAR;
                    case 1 -> ViewMode.NETWORK;
                    default -> ViewMode.SETTINGS;
                };
            }, "tab_" + i, Component.literal(switch (i) {
                case 0 -> "战术雷达";
                case 1 -> "防御网络与权限";
                default -> "电台设置与个人偏好";
            }));
        }
    }

    private void renderSideSwitch(GuiGraphics g, int x, int y, int w, String label, boolean val, Runnable toggle) {
        g.drawString(this.font, label, x + 2, y + 2, 0xFFD5DAE2, false);
        g.blit(TreeListWidget.TEX_ACTIONS, x + w - 13, y,
                (val ? TreeListWidget.ACT_TOGGLE_ON : TreeListWidget.ACT_TOGGLE_OFF) * 12,
                0, 12, 12, 108, 36);
        addHit(x, y, w, 12, toggle, null, null);
    }

    private void drawCentered(GuiGraphics g, String text, int bx, int by, int bw, int bh, int color) {
        int dx = bx + (bw - this.font.width(text)) / 2;
        int dy = by + (bh - this.font.lineHeight) / 2 + 1;
        g.drawString(this.font, text, dx, dy, color, false);
    }

    private void addHit(int x, int y, int w, int h, Runnable action, @Nullable String key, @Nullable Component tip) {
        this.hits.add(new Hit(x, y, w, h, action, key, tip));
    }

    private void updateDelayedTooltip(int mx, int my) {
        String key = "";
        Component tip = null;
        for (Hit h : this.hits) {
            if (h.tip() != null && h.inside(mx, my)) {
                key = h.tipKey() == null ? h.tip().getString() : h.tipKey();
                tip = h.tip();
                break;
            }
        }
        if (!key.equals(this.lastHoverKey)) {
            this.lastHoverKey = key;
            this.hoverStartMs = System.currentTimeMillis();
        }
        if (tip != null && System.currentTimeMillis() - this.hoverStartMs >= 400L) {
            this.pendingDelayedTooltip = tip;
        }
    }

    private void openInputFor(boolean forNewNet) {
        this.creatingNetwork = forNewNet;
        this.invitingPlayer = !forNewNet;
        this.inputBox.setValue("");
        this.inputBox.setVisible(true);
        this.inputBox.setFocused(true);
    }

    private void submitInputBox() {
        String val = this.inputBox.getValue().trim();
        this.inputBox.setVisible(false);
        if (val.isEmpty()) return;
        String netId = this.latestRadar != null ? this.latestRadar.networkId : "";
        if (this.creatingNetwork) {
            ModMessages.sendToServer(new RadioCommandPacket(
                    RadioCommandPacket.Command.CREATE_NETWORK, "", null, null, 0, val, this.menu.getRadioPos(), null));
        } else if (this.invitingPlayer && !netId.isBlank()) {
            ModMessages.sendToServer(new RadioCommandPacket(
                    RadioCommandPacket.Command.INVITE_PLAYER, netId, null, null, 0, val, this.menu.getRadioPos(), null));
        }
    }

    private void renderNetworkDropdown(GuiGraphics g, int dx, int dy, int dw, int mx, int my) {
        if (this.latestRadar == null) return;
        ListTag list = this.latestRadar.availableNetworksTag.getList("Networks", Tag.TAG_COMPOUND);
        String curNetId = this.latestRadar.networkId;
        int maxVisible = 5;
        int rowH = 16;
        int total = list.size();
        int visibleRows = Math.max(1, Math.min(maxVisible, total));
        int dh = visibleRows * rowH + 4;
        int maxScroll = Math.max(0, total - maxVisible);
        this.networkDropdownScroll = Math.max(0, Math.min(this.networkDropdownScroll, maxScroll));

        g.fill(dx, dy, dx + dw, dy + dh, 0xF412161F);
        g.renderOutline(dx, dy, dw, dh, 0xFF22D3EE);
        if (total == 0) {
            drawCentered(g, "暂无可切换网络", dx, dy + 2, dw, rowH, 0xFF94A3B8);
            return;
        }
        int contentW = maxScroll > 0 ? dw - 7 : dw - 2;
        for (int i = 0; i < visibleRows; i++) {
            int idx = this.networkDropdownScroll + i;
            if (idx >= total) break;
            net.minecraft.nbt.CompoundTag nt = list.getCompound(idx);
            String id = nt.getString("Id");
            String name = nt.getString("Name");
            int cnt = nt.getInt("Count");
            boolean isCur = id.equals(curNetId);
            int ry = dy + 2 + i * rowH;
            boolean hov = mx >= dx + 1 && mx < dx + contentW && my >= ry && my < ry + rowH;
            if (hov) {
                g.fill(dx + 1, ry, dx + contentW, ry + rowH, 0xFF0E4A62);
            } else if (isCur) {
                g.fill(dx + 1, ry, dx + contentW, ry + rowH, 0xFF1C2938);
            }
            String label = (isCur ? "● " : "") + (name.isBlank() ? id : name) + " (" + cnt + ")";
            g.drawString(this.font, this.font.plainSubstrByWidth(label, contentW - 8),
                    dx + 5, ry + 4, isCur ? 0xFF22D3EE : 0xFFE2E8F0, false);
            final String targetId = id;
            addHit(dx + 1, ry, contentW - 1, rowH, () -> {
                this.networkDropdownOpen = false;
                ModMessages.sendToServer(new RadioCommandPacket(
                        RadioCommandPacket.Command.SWITCH_NETWORK, targetId, null, null, 0, "", this.menu.getRadioPos(), null));
            }, "net_opt_" + idx, null);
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

    private void cyclePlayerNetwork(String curNetId) {
        if (this.latestRadar == null) return;
        ListTag list = this.latestRadar.availableNetworksTag.getList("Networks", Tag.TAG_COMPOUND);
        if (list.isEmpty()) return;
        int curIdx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.getCompound(i).getString("Id").equals(curNetId)) {
                curIdx = i;
                break;
            }
        }
        String nextId = list.getCompound((curIdx + 1) % list.size()).getString("Id");
        ModMessages.sendToServer(new RadioCommandPacket(
                RadioCommandPacket.Command.SWITCH_NETWORK, nextId, null, null, 0, "", this.menu.getRadioPos(), null));
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        this.renderBackground(g);
        super.render(g, mx, my, partialTick);
        if (this.viewMode == ViewMode.MASTER_LIST) {
            this.masterTreeWidget.renderSuggestionsOverlay(g, mx, my, this.height);
        }
        if (this.viewMode == ViewMode.RADAR && this.radar.pendingTooltip != null) {
            g.renderComponentTooltip(this.font, this.radar.pendingTooltip, mx, my);
        } else if (this.viewMode == ViewMode.MASTER_LIST && this.masterTreeWidget.pendingTooltip != null) {
            g.renderComponentTooltip(this.font, this.masterTreeWidget.pendingTooltip, mx, my);
        } else if (this.pendingDelayedTooltip != null) {
            g.renderTooltip(this.font, this.pendingDelayedTooltip, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        boolean ctrl = hasControlDown();
        boolean shift = hasShiftDown();

        // 【输入框必须最先处理】—— v5 又改回视图优先，导致点不到输入框
        if (this.scaleInputBox != null && this.scaleInputBox.visible) {
            if (this.scaleInputBox.mouseClicked(mx, my, button)) {
                this.setFocused(this.scaleInputBox);
                this.scaleInputBox.setFocused(true);
                return true;
            } else {
                commitScaleInputBox();
            }
        }
        if (this.inputBox != null && this.inputBox.visible
                && this.inputBox.mouseClicked(mx, my, button)) {
            this.setFocused(this.inputBox);
            this.inputBox.setFocused(true);
            return true;
        }
        // 点别处 → 输入框失焦（不清内容）
        if (this.inputBox != null && this.inputBox.visible && this.inputBox.isFocused()
                && !(mx >= this.inputBox.getX() && mx <= this.inputBox.getX() + this.inputBox.getWidth()
                        && my >= this.inputBox.getY() && my <= this.inputBox.getY() + this.inputBox.getHeight())) {
            this.inputBox.setFocused(false);
            this.setFocused(null);
        }

        if (this.viewMode == ViewMode.MASTER_LIST) {
            if (this.masterTreeWidget.mouseClicked(mx, my, button,
                    this.masterTree, this.masterListKind, this::commitMasterTree)) {
                return true;
            }
        } else if (this.viewMode == ViewMode.RADAR) {
            String netId = this.latestRadar != null ? this.latestRadar.networkId : "";
            var prefs = com.fib.fib.miscellaneous.turret.TurretPlayerPrefs.get();
            var rpos = this.menu.getRadioPos();
            var mc = net.minecraft.client.Minecraft.getInstance();
            double ox = (prefs.radarFixedOrigin || mc.player == null) ? rpos.getX() + 0.5 : mc.player.getX();
            double oy = (prefs.radarFixedOrigin || mc.player == null) ? rpos.getY() + 0.5 : mc.player.getY();
            double oz = (prefs.radarFixedOrigin || mc.player == null) ? rpos.getZ() + 0.5 : mc.player.getZ();
            if (this.radar.mouseClicked(mx, my, button, this.leftPos + 6, this.topPos + 20, 186,
                    ctrl, shift, ox, oy, oz,
                    entityId -> ModMessages.sendToServer(new RequestEntityDetailPacket(entityId, netId)),
                    turretId -> ModMessages.sendToServer(new OpenRemoteTurretSettingsPacket(turretId, this.menu.getRadioPos())),
                    new RadarCanvasWidget.TacticalMenuHandler() {
                        @Override
                        public void onAttack(java.util.List<java.util.UUID> selectedTurrets, java.util.List<java.util.UUID> selectedTargets) {
                            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
                            tag.put("TurretUuids", toUuidList(selectedTurrets));
                            tag.put("TargetUuids", toUuidList(selectedTargets));
                            ModMessages.sendToServer(new RadioCommandPacket(
                                    RadioCommandPacket.Command.TACTICAL_ATTACK,
                                    netId, null, selectedTargets.isEmpty() ? null : selectedTargets.get(0),
                                    0, "", rpos, tag));
                        }

                        @Override
                        public void onRocketStrike(java.util.List<java.util.UUID> selectedTurrets,
                                                   com.fib.fib.miscellaneous.turret.TurretRocketKind kind,
                                                   double wx, double wy, double wz,
                                                   @javax.annotation.Nullable java.util.UUID targetUuid) {
                            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
                            tag.put("TurretUuids", toUuidList(selectedTurrets));
                            tag.putDouble("TargetX", wx);
                            tag.putDouble("TargetY", wy);
                            tag.putDouble("TargetZ", wz);
                            ModMessages.sendToServer(new RadioCommandPacket(
                                    RadioCommandPacket.Command.TACTICAL_ROCKET_STRIKE,
                                    netId, null, targetUuid,
                                    kind.ordinal(), "", rpos, tag));
                        }
                    })) {
                return true;
            }
        } else if (this.viewMode == ViewMode.ENTITY_DETAIL) {
            if (this.preview.mouseClicked(mx, my, button, this.leftPos + 6, this.topPos + 20, 102, 112)) {
                return true;
            }
        }
        if (button == 0) {
            for (int i = this.hits.size() - 1; i >= 0; i--) {
                Hit h = this.hits.get(i);
                if (h.inside(mx, my)) {
                    boolean wasOpen = this.networkDropdownOpen;
                    h.action().run();
                    if (wasOpen && (h.tipKey() == null || (!h.tipKey().equals("switch_net") && !h.tipKey().startsWith("net_opt_")))) {
                        this.networkDropdownOpen = false;
                    }
                    if (this.draggingScaleField >= 0 && this.scaleSliderW > 0) {
                        float norm = (float) ((mx - this.scaleSliderX) / this.scaleSliderW);
                        norm = Math.max(0.0f, Math.min(1.0f, norm));
                        applyScaleFieldValue(this.draggingScaleField, 0.4f + norm * (2.5f - 0.4f));
                    }
                    return true;
                }
            }
            if (this.networkDropdownOpen) {
                this.networkDropdownOpen = false;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (button == 0 && this.viewMode == ViewMode.SETTINGS && this.draggingScaleField >= 0 && this.scaleSliderW > 0) {
            float norm = (float) ((mx - this.scaleSliderX) / this.scaleSliderW);
            norm = Math.max(0.0f, Math.min(1.0f, norm));
            applyScaleFieldValue(this.draggingScaleField, 0.4f + norm * (2.5f - 0.4f), false);
            return true;
        }
        if (this.viewMode == ViewMode.RADAR) {
            if (this.radar.selection.isBoxSelecting()) {
                this.radar.selection.updateBox(mx, my);
                return true;
            }
            if (this.radar.mouseDragged(dragX, dragY, button, 186)) return true;
        }
        if (this.viewMode == ViewMode.ENTITY_DETAIL && this.preview.mouseDragged(dragX, dragY, button)) return true;
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (this.radar.selection.isBoxSelecting()) {
            this.radar.finishBoxSelect(hasControlDown());
        }
        if (this.draggingScaleField >= 0) {
            TurretPlayerPrefs.get().save();
            this.draggingScaleField = -1;
        }
        this.radar.mouseReleased();
        this.preview.mouseReleased();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (this.viewMode == ViewMode.MASTER_LIST && this.masterTreeWidget.mouseScrolledSuggestions(mx, my, delta)) {
            return true;
        }
        if (this.viewMode == ViewMode.NETWORK && this.networkDropdownOpen && this.latestRadar != null) {
            int total = this.latestRadar.availableNetworksTag.getList("Networks", Tag.TAG_COMPOUND).size();
            int maxScroll = Math.max(0, total - 5);
            this.networkDropdownScroll = Math.max(0, Math.min(maxScroll, this.networkDropdownScroll + (delta > 0 ? -1 : 1)));
            return true;
        }
        if (this.viewMode == ViewMode.RADAR
                && this.radar.mouseScrolled(mx, my, delta, this.leftPos + 6, this.topPos + 20, 186)) {
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.viewMode == ViewMode.MASTER_LIST && this.masterTreeWidget.charTyped(codePoint)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.scaleInputBox != null && this.scaleInputBox.visible && this.scaleInputBox.isFocused()) {
            if (keyCode == 257 || keyCode == 335) {
                commitScaleInputBox();
                return true;
            }
            if (keyCode == 256) {
                this.scaleInputBox.setVisible(false);
                this.activeScaleField = -1;
                return true;
            }
            if (this.scaleInputBox.keyPressed(keyCode, scanCode, modifiers)) return true;
        }
        if (this.inputBox.visible && this.inputBox.isFocused()) {
            if (keyCode == 257 || keyCode == 335) {
                submitInputBox();
                return true;
            }
            if (this.inputBox.keyPressed(keyCode, scanCode, modifiers)) return true;
        }
        if (this.viewMode == ViewMode.MASTER_LIST
                && this.masterTreeWidget.keyPressed(keyCode, this.masterTree, this.masterListKind, this::commitMasterTree)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
