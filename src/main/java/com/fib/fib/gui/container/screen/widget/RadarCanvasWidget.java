package com.fib.fib.gui.container.screen.widget;

import com.fib.fib.client.render.custom.turret.RadarExternalMapBridge;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretPlayerPrefs;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.RadioMapSyncC2SPacket;
import com.fib.fib.network.packet.RadioRadarDataPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 高像素战术雷达画布组件（v5）：
 * <ul>
 *   <li>实时区块地形高度/方块色底图渲染；</li>
 *   <li>选中炮塔自动绘制射程圈；</li>
 *   <li>Ctrl + 右键多选敌方目标与多选炮塔；</li>
 *   <li>右键空地或实体弹出战术上下文菜单（攻击 / 照明弹 / 火力覆盖[折叠火箭弹]）。</li>
 * </ul>
 */
public final class RadarCanvasWidget {

    public static final ResourceLocation TEX_RADIO =
            new ResourceLocation("fib_mod", "textures/gui/radio_gui_v3.png");

    public interface TacticalMenuHandler {
        void onAttack(List<UUID> selectedTurrets, List<UUID> selectedTargets);
        void onRocketStrike(List<UUID> selectedTurrets, TurretRocketKind kind,
                            double wx, double wy, double wz, @Nullable UUID targetUuid);
    }

    private float rangeMeters = 128.0f;
    private double panX = 0.0;
    private double panZ = 0.0;
    private boolean panning = false;
    private boolean rightCtrlPanning = false;
    private boolean rightCtrlDragged = false;
    @Nullable private TargetHit pendingCtrlRightHit = null;

    public boolean useIconReplacement = true;
    public boolean showTurrets = true;
    public boolean showFiringRanges = true;
    public boolean showPlayers = true;
    public boolean showHostiles = true;
    public boolean showFlying = true;
    public boolean showMissiles = true;
    public boolean showPassive = false;

    @Nullable public UUID highlightEntityUuid = null;

    // v5 多选状态
    public final Set<UUID> selectedTurretUuids = new LinkedHashSet<>();
    public final Set<UUID> selectedEnemyUuids = new LinkedHashSet<>();

    private record TargetHit(int sx, int sy, int hitRadius, boolean isTurret, int entityId,
                             UUID uuid, String label, double wx, double wy, double wz) {}
    private final List<TargetHit> renderedHits = new ArrayList<>();
    private final List<TargetHit> overlapMenu = new ArrayList<>();
    private int overlapMenuX, overlapMenuY;

    // v5 右键战术上下文菜单状态
    private boolean ctxMenuOpen = false;
    private int ctxMenuX, ctxMenuY;
    private boolean ctxBarrageSubmenuOpen = false;
    private double ctxWorldX, ctxWorldY, ctxWorldZ;
    @Nullable private UUID ctxTargetUuid = null;

    // v5.3 地形缓存 + 外置地图（Xaero/JourneyMap）+ 网络成员地图并集同步
    private static final int TERRAIN_TILE_PX = 4;
    private int[] terrainBuf = null;
    private int terrainCols = 0;
    private double cachedOriginX = Double.NaN, cachedOriginZ = Double.NaN;
    private float cachedRange = -1f;
    private long terrainLastBuildMs = 0L;
    private long lastMapSyncMs = 0L;
    private final Set<Long> uploadedMapChunks = new LinkedHashSet<>();

    public List<Component> pendingTooltip = null;
    public final MultiSelection<Integer> selection = new MultiSelection<>();

    public float getRangeMeters() {
        return this.rangeMeters;
    }

    public void setRangeMeters(float range) {
        this.rangeMeters = Mth.clamp(range, 32.0f, 256.0f);
    }

    public void recenter() {
        this.panX = 0.0;
        this.panZ = 0.0;
    }

    public float getIconScale() {
        return Mth.clamp(128.0f / this.rangeMeters, 0.55f, 1.40f);
    }

    public void closeContextMenu() {
        this.ctxMenuOpen = false;
        this.ctxBarrageSubmenuOpen = false;
    }

    public void render(GuiGraphics g, int x, int y, int size, int mx, int my,
                       double originX, double originY, double originZ,
                       @Nullable RadioRadarDataPacket data,
                       Set<String> mutedModIds, Set<String> mutedTypeIds) {
        this.renderedHits.clear();
        this.pendingTooltip = null;

        var prefs = TurretPlayerPrefs.get();
        int gridRgb = prefs.radarGridRgb & 0x00FFFFFF;

        // 移除原本纯色雷达图、十字准线、同心距环与扫描线，直接以实时地形底图作为雷达画布
        g.fill(x, y, x + size, y + size, 0xFF11161D);
        g.renderOutline(x, y, size, size, prefs.withAlpha(gridRgb, 0x66));
        g.enableScissor(x + 1, y + 1, x + size - 1, y + size - 1);

        int cx = x + size / 2;
        int cy = y + size / 2;
        int maxR = size / 2 - 12;
        float pxPerMeter = maxR / this.rangeMeters;
        float iconScale = getIconScale();
        int hitR = Math.max(5, Math.round(8 * iconScale));

        String netIdForMap = data != null ? data.networkId : "";
        renderTerrainLayer(g, x, y, size, originX, originY, originZ, pxPerMeter, netIdForMap);

        if (data != null) {
            // 1. 炮塔射界与锁敌连线（选中炮塔强制高亮绘制射程圈）
            if (this.showTurrets) {
                int rangeAlpha = Math.max(12, Math.min(180, (int) (prefs.radarRangeAlpha * 255.0f)));
                int rangeCol = prefs.withAlpha(gridRgb, rangeAlpha);
                int selRangeCol = prefs.withAlpha(prefs.radarTurretRgb, 0xCC);
                for (var t : data.turrets) {
                    int tx = worldToScreenX(t.x(), originX, cx, pxPerMeter);
                    int ty = worldToScreenZ(t.z(), originZ, cy, pxPerMeter);
                    boolean isSel = this.selectedTurretUuids.contains(t.uuid()) || this.selection.contains(t.entityId());
                    if ((this.showFiringRanges || isSel) && t.status() != TurretNetworkSavedData.StatusCode.OFFLINE) {
                        int rPx = (int) (t.range() * pxPerMeter);
                        drawCircleOutline(g, tx, ty, rPx, isSel ? selRangeCol : rangeCol);
                    }
                    if (t.targetUuid() != null) {
                        for (var e : data.entities) {
                            if (e.uuid().equals(t.targetUuid())) {
                                int ex = worldToScreenX(e.x(), originX, cx, pxPerMeter);
                                int ey = worldToScreenZ(e.z(), originZ, cy, pxPerMeter);
                                drawLine(g, tx, ty, ex, ey, 0xAAFACC15);
                                break;
                            }
                        }
                    }
                }
            }

            // 2. 生物图标
            var font = Minecraft.getInstance().font;
            for (var e : data.entities) {
                if (!passesFilter(e, mutedModIds, mutedTypeIds)) continue;
                int ex = worldToScreenX(e.x(), originX, cx, pxPerMeter);
                int ey = worldToScreenZ(e.z(), originZ, cy, pxPerMeter);
                if (ex < x || ex >= x + size || ey < y || ey >= y + size) continue;

                int u = switch (e.kind()) {
                    case PLAYER -> 80;
                    case GROUND_HOSTILE, PASSIVE -> 16;
                    case FLYING_HOSTILE -> 32;
                    case MISSILE -> 48;
                    case BOSS -> 64;
                };
                double dy = e.y() - originY;
                float bright = dy > 6.0 ? 1.15f : (dy < -6.0 ? 0.58f : 0.90f);
                int baseRgb = switch (e.kind()) {
                    case PLAYER -> 0x22C55E;
                    case BOSS -> 0xD946EF;
                    case FLYING_HOSTILE -> 0xF59E0B;
                    case MISSILE -> 0xFFFFFF;
                    case PASSIVE -> 0x94A3B8;
                    default -> prefs.radarHostileRgb & 0x00FFFFFF;
                };
                float catMul = (e.kind() == RadioRadarDataPacket.RadarKind.PLAYER)
                        ? prefs.radarPlayerIconScale
                        : prefs.radarHostileIconScale;
                float eScale = iconScale * TurretPlayerPrefs.clampIconScale(catMul);
                int eHitR = Math.max(4, Math.round(8 * eScale));
                scaledTintBlit(g, TEX_RADIO, ex, ey, eScale, u, 80, 16, 16, 128, 128, baseRgb, bright);

                boolean isMultiSel = this.selectedEnemyUuids.contains(e.uuid());
                if (isMultiSel || e.uuid().equals(this.highlightEntityUuid) || e.uuid().equals(data.markedTargetUuid)) {
                    int hr = Math.max(5, Math.round(10 * eScale));
                    int col = isMultiSel ? 0xFFEF4444
                            : (e.uuid().equals(data.markedTargetUuid) ? 0xFFF97316 : 0xFFFACC15);
                    g.renderOutline(ex - hr, ey - hr, hr * 2, hr * 2, col);
                    if (e.uuid().equals(data.markedTargetUuid)) {
                        g.drawString(font, "✦", ex - 3, ey - hr - 8, 0xFFF97316, false);
                    }
                }
                if (Math.abs(dy) >= 6.0) {
                    String arrow = dy > 0 ? "▲" : "▼";
                    g.drawString(font, arrow, ex + eHitR, ey - eHitR, dy > 0 ? 0xFFFACC15 : 0xFF94A3B8, false);
                }
                this.renderedHits.add(new TargetHit(ex, ey, eHitR, false, e.entityId(), e.uuid(), e.name(), e.x(), e.y(), e.z()));

                if (!this.ctxMenuOpen && Math.abs(mx - ex) <= eHitR && Math.abs(my - ey) <= eHitR) {
                    this.pendingTooltip = List.of(
                            Component.literal(e.name() + String.format(" (%.0f/%.0f HP)", e.hp(), e.maxHp())),
                            Component.translatable("fib_mod.radio.radar.entity_tip", String.format("%+.1f", dy)));
                }
            }

            // 3. 炮塔高像素图标
            if (this.showTurrets) {
                for (var t : data.turrets) {
                    int tx = worldToScreenX(t.x(), originX, cx, pxPerMeter);
                    int ty = worldToScreenZ(t.z(), originZ, cy, pxPerMeter);
                    if (tx < x || tx >= x + size || ty < y || ty >= y + size) continue;
                    int stCol = switch (t.status()) {
                        case ONLINE -> prefs.radarTurretRgb & 0x00FFFFFF;
                        case ISSUE -> 0xEAB308;
                        case FAULT -> 0xEF4444;
                        case OFFLINE -> 0x64748B;
                    };
                    float tScale = iconScale * TurretPlayerPrefs.clampIconScale(prefs.radarTurretIconScale);
                    int tHitR = Math.max(4, Math.round(8 * tScale));
                    int fullCol = 0xFF000000 | stCol;
                    int bgR = Math.max(2, Math.round(4 * tScale));
                    int inR = Math.max(1, Math.round(3 * tScale));
                    g.fill(tx - bgR, ty - bgR, tx + bgR + 1, ty + bgR + 1, 0xEE0F172A);
                    g.fill(tx - inR, ty - inR, tx + inR + 1, ty + inR + 1, fullCol);
                    g.fill(tx - 1, ty - bgR - 2, tx + 2, ty - inR, 0xFFE2E8F0);
                    scaledTintBlit(g, TEX_RADIO, tx, ty, tScale, 0, 80, 16, 16, 128, 128, stCol, 1.0f);
                    if (this.selectedTurretUuids.contains(t.uuid())) {
                        int hr = Math.max(5, Math.round(10 * tScale));
                        g.renderOutline(tx - hr, ty - hr, hr * 2, hr * 2, 0xFF22C55E);
                    }
                    this.renderedHits.add(new TargetHit(tx, ty, tHitR, true, t.entityId(), t.uuid(), t.name(), t.x(), t.y(), t.z()));

                    if (!this.ctxMenuOpen && Math.abs(mx - tx) <= tHitR && Math.abs(my - ty) <= tHitR) {
                        this.pendingTooltip = List.of(
                                Component.literal(t.name() + " · " + t.statusReason()),
                                Component.translatable("fib_mod.radio.radar.turret_tip"));
                    }
                }
            }
        }

        // 中心锚点
        int anchorX = worldToScreenX(originX, originX, cx, pxPerMeter);
        int anchorY = worldToScreenZ(originZ, originZ, cy, pxPerMeter);
        g.fill(anchorX - 2, anchorY - 2, anchorX + 3, anchorY + 3, prefs.withAlpha(gridRgb, 0xFF));
        g.disableScissor();

        if (this.selection.isBoxSelecting()) {
            double[] b = this.selection.box();
            int bx1 = (int) b[0], by1 = (int) b[1];
            int bx2 = (int) b[2], by2 = (int) b[3];
            g.fill(bx1, by1, bx2, by2, 0x3022D3EE);
            int edge = 0xFF22D3EE;
            g.fill(bx1, by1, bx2, by1 + 1, edge);
            g.fill(bx1, by2 - 1, bx2, by2, edge);
            g.fill(bx1, by1, bx1 + 1, by2, edge);
            g.fill(bx2 - 1, by1, bx2, by2, edge);
        }
    }

    private void renderTerrainLayer(GuiGraphics g, int x, int y, int size,
                                    double originX, double originY, double originZ, float pxPerMeter,
                                    String networkId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        long now = System.currentTimeMillis();
        // 周期性上报本地已探索区块并拉取网络成员地图并集
        if (networkId != null && !networkId.isEmpty() && (now - this.lastMapSyncMs > 2500L)) {
            this.lastMapSyncMs = now;
            int centerCx = ((int) Math.floor(originX + this.panX)) >> 4;
            int centerCz = ((int) Math.floor(originZ + this.panZ)) >> 4;
            int radiusChunks = Mth.clamp((int) Math.ceil(this.rangeMeters / 16.0f) + 2, 4, 18);
            var localTiles = RadarExternalMapBridge.collectLocalTilesForUpload(
                    mc, originY, centerCx, centerCz, Math.min(radiusChunks, 10), this.uploadedMapChunks, 40);
            ModMessages.sendToServer(new RadioMapSyncC2SPacket(networkId, centerCx, centerCz, radiusChunks, localTiles));
        }

        int cols = Math.max(1, size / TERRAIN_TILE_PX);
        boolean needRebuild = this.terrainBuf == null
                || this.terrainCols != cols
                || Math.abs(this.cachedOriginX - (originX + this.panX)) > 2.0D
                || Math.abs(this.cachedOriginZ - (originZ + this.panZ)) > 2.0D
                || Math.abs(this.cachedRange - this.rangeMeters) > 0.5F
                || (now - this.terrainLastBuildMs > 1200L);

        if (needRebuild) {
            this.terrainCols = cols;
            this.terrainBuf = new int[cols * cols];
            this.cachedOriginX = originX + this.panX;
            this.cachedOriginZ = originZ + this.panZ;
            this.cachedRange = this.rangeMeters;
            this.terrainLastBuildMs = now;

            int half = size / 2;
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            for (int row = 0; row < cols; row++) {
                int sy = row * TERRAIN_TILE_PX + TERRAIN_TILE_PX / 2 - half;
                int wz = (int) Math.floor(this.cachedOriginZ + sy / pxPerMeter);
                for (int col = 0; col < cols; col++) {
                    int sx = col * TERRAIN_TILE_PX + TERRAIN_TILE_PX / 2 - half;
                    int wx = (int) Math.floor(this.cachedOriginX + sx / pxPerMeter);
                    this.terrainBuf[row * cols + col] =
                            RadarExternalMapBridge.sampleRadarPixelArgb(mc, originY, wx, wz, mpos);
                }
            }
        }

        for (int row = 0; row < this.terrainCols; row++) {
            int py = y + row * TERRAIN_TILE_PX;
            for (int col = 0; col < this.terrainCols; col++) {
                int c = this.terrainBuf[row * this.terrainCols + col];
                if (c != 0) {
                    int px = x + col * TERRAIN_TILE_PX;
                    g.fill(px, py, px + TERRAIN_TILE_PX, py + TERRAIN_TILE_PX, c);
                }
            }
        }

        // 左下角轻量显示当前地图源标识（XAERO / JM / LIVE）
        var prov = RadarExternalMapBridge.activeProvider();
        String badge = switch (prov) {
            case XAERO -> "XAERO";
            case JOURNEYMAP -> "JM";
            case VANILLA -> "LIVE";
        };
        g.drawString(mc.font, badge, x + 4, y + size - 11, 0xAA94A3B8, false);
    }

    /**
     * 在整个电台界面所有面板与侧边标签之后调用，避免右键战术菜单与武器子菜单被右侧控制栏遮挡。
     */
    public void renderOverlayMenus(GuiGraphics g, int mx, int my) {
        if (!this.overlapMenu.isEmpty()) {
            int mh = Math.min(5, this.overlapMenu.size()) * 14 + 4;
            g.fill(this.overlapMenuX, this.overlapMenuY, this.overlapMenuX + 116, this.overlapMenuY + mh, 0xEE181C24);
            g.renderOutline(this.overlapMenuX, this.overlapMenuY, 116, mh, 0xFF22D3EE);
            var font = Minecraft.getInstance().font;
            for (int i = 0; i < Math.min(5, this.overlapMenu.size()); i++) {
                TargetHit th = this.overlapMenu.get(i);
                int ry = this.overlapMenuY + 2 + i * 14;
                if (mx >= this.overlapMenuX && mx < this.overlapMenuX + 116 && my >= ry && my < ry + 14) {
                    g.fill(this.overlapMenuX + 1, ry, this.overlapMenuX + 115, ry + 14, 0xFF0E4A62);
                }
                g.drawString(font, font.plainSubstrByWidth(th.label(), 108), this.overlapMenuX + 4, ry + 3, 0xFFE2E8F0, false);
            }
        }
        if (this.ctxMenuOpen) {
            renderContextMenu(g, mx, my);
        }
    }

    private int barrageSubmenuX(int mw, int sw) {
        int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int rightX = this.ctxMenuX + mw + 2;
        if (rightX + sw > screenW - 4) {
            return Math.max(4, this.ctxMenuX - sw - 2);
        }
        return rightX;
    }

    private void renderContextMenu(GuiGraphics g, int mx, int my) {
        var font = Minecraft.getInstance().font;
        int mw = 96;
        int mh = 3 * 16 + 4;
        g.fill(this.ctxMenuX, this.ctxMenuY, this.ctxMenuX + mw, this.ctxMenuY + mh, 0xF2151922);
        g.renderOutline(this.ctxMenuX, this.ctxMenuY, mw, mh, 0xFF22D3EE);

        String[] labels = {
                Component.translatable("fib_mod.radio.menu.attack").getString(),
                Component.translatable("fib_mod.radio.menu.flare").getString(),
                Component.translatable("fib_mod.radio.menu.barrage").getString() + " ▶"
        };
        for (int i = 0; i < labels.length; i++) {
            int iy = this.ctxMenuY + 2 + i * 16;
            boolean hov = mx >= this.ctxMenuX && mx < this.ctxMenuX + mw && my >= iy && my < iy + 16;
            if (hov) {
                g.fill(this.ctxMenuX + 1, iy, this.ctxMenuX + mw - 1, iy + 16, 0xFF0E4A62);
                if (i == 2) this.ctxBarrageSubmenuOpen = true;
                else this.ctxBarrageSubmenuOpen = false;
            }
            g.drawString(font, labels[i], this.ctxMenuX + 6, iy + 4, 0xFFE8EAED, false);
        }

        if (this.ctxBarrageSubmenuOpen) {
            List<TurretRocketKind> offensive = new ArrayList<>();
            for (TurretRocketKind k : TurretRocketKind.values()) {
                if (k.isOffensive()) offensive.add(k);
            }
            int sw = 98;
            int sx = barrageSubmenuX(mw, sw);
            int sy = this.ctxMenuY + 2 + 2 * 16;
            int sh = offensive.size() * 16 + 4;
            g.fill(sx, sy, sx + sw, sy + sh, 0xF2151922);
            g.renderOutline(sx, sy, sw, sh, 0xFFF97316);
            for (int i = 0; i < offensive.size(); i++) {
                int iy = sy + 2 + i * 16;
                boolean hov = mx >= sx && mx < sx + sw && my >= iy && my < iy + 16;
                if (hov) {
                    g.fill(sx + 1, iy, sx + sw - 1, iy + 16, 0xFF4A2510);
                }
                g.drawString(font, Component.translatable(offensive.get(i).getLangKey()).getString(),
                        sx + 6, iy + 4, 0xFFE8EAED, false);
            }
        }
    }

    public boolean mouseClicked(double mx, double my, int button, int x, int y, int size,
                                boolean ctrl, boolean shift,
                                double originX, double originY, double originZ,
                                Consumer<Integer> onEntityClick, Consumer<Integer> onTurretClick,
                                @Nullable TacticalMenuHandler tacticalHandler) {
        // 1. 优先响应已打开的右键战术菜单
        if (this.ctxMenuOpen) {
            if (button == 0 && tacticalHandler != null) {
                int mw = 96;
                if (this.ctxBarrageSubmenuOpen) {
                    List<TurretRocketKind> offensive = new ArrayList<>();
                    for (TurretRocketKind k : TurretRocketKind.values()) {
                        if (k.isOffensive()) offensive.add(k);
                    }
                    int sw = 98;
                    int sx = barrageSubmenuX(mw, sw);
                    int sy = this.ctxMenuY + 2 + 2 * 16;
                    int sh = offensive.size() * 16 + 4;
                    if (mx >= sx && mx < sx + sw && my >= sy && my < sy + sh) {
                        int idx = (int) ((my - sy - 2) / 16);
                        if (idx >= 0 && idx < offensive.size()) {
                            tacticalHandler.onRocketStrike(
                                    new ArrayList<>(this.selectedTurretUuids),
                                    offensive.get(idx),
                                    this.ctxWorldX, this.ctxWorldY, this.ctxWorldZ, this.ctxTargetUuid);
                            closeContextMenu();
                            return true;
                        }
                    }
                }
                int mh = 3 * 16 + 4;
                if (mx >= this.ctxMenuX && mx < this.ctxMenuX + mw && my >= this.ctxMenuY && my < this.ctxMenuY + mh) {
                    int idx = (int) ((my - this.ctxMenuY - 2) / 16);
                    if (idx == 0) {
                        List<UUID> targets = new ArrayList<>(this.selectedEnemyUuids);
                        if (targets.isEmpty() && this.ctxTargetUuid != null) targets.add(this.ctxTargetUuid);
                        tacticalHandler.onAttack(new ArrayList<>(this.selectedTurretUuids), targets);
                        closeContextMenu();
                        return true;
                    } else if (idx == 1) {
                        tacticalHandler.onRocketStrike(
                                new ArrayList<>(this.selectedTurretUuids),
                                TurretRocketKind.FLARE,
                                this.ctxWorldX, this.ctxWorldY, this.ctxWorldZ, this.ctxTargetUuid);
                        closeContextMenu();
                        return true;
                    } else if (idx == 2) {
                        this.ctxBarrageSubmenuOpen = !this.ctxBarrageSubmenuOpen;
                        return true;
                    }
                }
            }
            closeContextMenu();
            if (button == 0) return true;
        }

        if (mx < x || mx >= x + size || my < y || my >= y + size) return false;

        List<TargetHit> matched = new ArrayList<>();
        for (TargetHit h : this.renderedHits) {
            if (Math.abs(mx - h.sx()) <= h.hitRadius() && Math.abs(my - h.sy()) <= h.hitRadius()) {
                matched.add(h);
            }
        }

        // 2. 右键逻辑（v5.3 反转）：
        //    - 普通右键：拖拽平移雷达；短按点中炮塔则选中/取消选中该炮塔（点中生物则切换多选）；
        //    - Ctrl + 右键：打开战术上下文菜单（攻击 / 照明弹 / 火力覆盖）。
        if (button == 1) {
            if (!ctrl) {
                this.rightCtrlPanning = true;
                this.rightCtrlDragged = false;
                TargetHit bestHit = null;
                for (TargetHit h : matched) {
                    if (h.isTurret()) {
                        bestHit = h;
                        break;
                    }
                }
                if (bestHit == null && !matched.isEmpty()) {
                    bestHit = matched.get(0);
                }
                this.pendingCtrlRightHit = bestHit;
                return true;
            }
            int cx = x + size / 2;
            int cy = y + size / 2;
            float pxPerMeter = (size / 2.0f - 12) / this.rangeMeters;
            this.ctxWorldX = originX + this.panX + (mx - cx) / pxPerMeter;
            this.ctxWorldZ = originZ + this.panZ + (my - cy) / pxPerMeter;
            this.ctxWorldY = originY;
            this.ctxTargetUuid = null;
            if (!matched.isEmpty() && !matched.get(0).isTurret()) {
                TargetHit th = matched.get(0);
                this.ctxWorldX = th.wx();
                this.ctxWorldY = th.wy();
                this.ctxWorldZ = th.wz();
                this.ctxTargetUuid = th.uuid();
            }
            this.ctxMenuX = (int) Math.min(mx, x + size - 102);
            this.ctxMenuY = (int) Math.min(my, y + size - 56);
            this.ctxMenuOpen = true;
            this.ctxBarrageSubmenuOpen = false;
            return true;
        }

        if (button != 0) return false;

        if (!this.overlapMenu.isEmpty()) {
            int mh = Math.min(5, this.overlapMenu.size()) * 14 + 4;
            if (mx >= this.overlapMenuX && mx < this.overlapMenuX + 116
                    && my >= this.overlapMenuY && my < this.overlapMenuY + mh) {
                int idx = (int) ((my - this.overlapMenuY - 2) / 14);
                if (idx >= 0 && idx < this.overlapMenu.size()) {
                    TargetHit hit = this.overlapMenu.get(idx);
                    this.overlapMenu.clear();
                    this.selection.click(hit.entityId(), ctrl, shift, this.orderedVisibleIds());
                    if (ctrl) toggleMultiSelect(hit);
                    if (hit.isTurret()) onTurretClick.accept(hit.entityId());
                    else onEntityClick.accept(hit.entityId());
                    return true;
                }
            }
            this.overlapMenu.clear();
        }

        if (matched.size() == 1) {
            TargetHit hit = matched.get(0);
            this.selection.click(hit.entityId(), ctrl, shift, this.orderedVisibleIds());
            if (ctrl) {
                toggleMultiSelect(hit);
            } else {
                if (hit.isTurret()) {
                    this.selectedTurretUuids.clear();
                    this.selectedTurretUuids.add(hit.uuid());
                } else {
                    this.selectedEnemyUuids.clear();
                    this.selectedEnemyUuids.add(hit.uuid());
                }
            }
            if (hit.isTurret()) onTurretClick.accept(hit.entityId());
            else onEntityClick.accept(hit.entityId());
            return true;
        } else if (matched.size() > 1) {
            // 进入这里前，若 overlapMenu 非空，已在上面 530/538 行清空，
            // 因此无需再次 clear()。
            this.overlapMenu.addAll(matched);
            this.overlapMenuX = (int) Math.min(mx, x + size - 120);
            this.overlapMenuY = (int) Math.min(my, y + size - 78);
            return true;
        }

        if (shift) {
            this.selection.beginBox(mx, my);
            return true;
        }
        if (!ctrl) {
            this.selection.clear();
            this.selectedTurretUuids.clear();
            this.selectedEnemyUuids.clear();
        }
        this.panning = true;
        return true;
    }

    private void toggleMultiSelect(TargetHit hit) {
        Set<UUID> set = hit.isTurret() ? this.selectedTurretUuids : this.selectedEnemyUuids;
        if (!set.remove(hit.uuid())) {
            set.add(hit.uuid());
        }
    }

    public boolean mouseClicked(double mx, double my, int button, int x, int y, int size,
                                boolean ctrl, boolean shift,
                                Consumer<Integer> onEntityClick, Consumer<Integer> onTurretClick) {
        return mouseClicked(mx, my, button, x, y, size, ctrl, shift, 0, 0, 0, onEntityClick, onTurretClick, null);
    }

    private List<Integer> orderedVisibleIds() {
        List<Integer> ids = new ArrayList<>(this.renderedHits.size());
        for (TargetHit h : this.renderedHits) ids.add(h.entityId());
        return ids;
    }

    public void finishBoxSelect(boolean add) {
        if (!this.selection.isBoxSelecting()) return;
        List<MultiSelection.BoxItem<Integer>> items = new ArrayList<>();
        for (TargetHit h : this.renderedHits) {
            int r = h.hitRadius();
            items.add(new MultiSelection.BoxItem<>(h.entityId(), h.sx() - r, h.sy() - r, r * 2, r * 2));
        }
        this.selection.endBox(items, add);
    }

    public boolean mouseClicked(double mx, double my, int button, int x, int y, int size,
                                Consumer<Integer> onEntityClick, Consumer<Integer> onTurretClick) {
        return mouseClicked(mx, my, button, x, y, size, false, false, onEntityClick, onTurretClick);
    }

    public boolean mouseDragged(double dragX, double dragY, int button, int size) {
        if (this.selection.isBoxSelecting()) {
            this.selection.updateBox(dragX, dragY);
            return true;
        }
        if ((button == 0 && this.panning) || (button == 1 && this.rightCtrlPanning)) {
            if (button == 1 && (Math.abs(dragX) > 0.5 || Math.abs(dragY) > 0.5)) {
                this.rightCtrlDragged = true;
            }
            float pxPerMeter = (size / 2.0f - 12) / this.rangeMeters;
            this.panX -= dragX / pxPerMeter;
            this.panZ -= dragY / pxPerMeter;
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        this.panning = false;
        if (this.rightCtrlPanning) {
            if (!this.rightCtrlDragged && this.pendingCtrlRightHit != null) {
                toggleMultiSelect(this.pendingCtrlRightHit);
            }
            this.rightCtrlPanning = false;
            this.rightCtrlDragged = false;
            this.pendingCtrlRightHit = null;
        }
    }

    public boolean mouseScrolled(double mx, double my, double delta, int x, int y, int size) {
        if (mx >= x && mx < x + size && my >= y && my < y + size) {
            float factor = delta > 0 ? 0.8f : 1.25f;
            setRangeMeters(this.rangeMeters * factor);
            return true;
        }
        return false;
    }

    private int worldToScreenX(double wx, double originX, int cx, float pxPerMeter) {
        return cx + (int) ((wx - originX - this.panX) * pxPerMeter);
    }

    private int worldToScreenZ(double wz, double originZ, int cy, float pxPerMeter) {
        return cy + (int) ((wz - originZ - this.panZ) * pxPerMeter);
    }

    private boolean passesFilter(RadioRadarDataPacket.RadarEntityEntry e,
                                 Set<String> mutedMods, Set<String> mutedTypes) {
        if (mutedMods.contains(e.modId()) || mutedTypes.contains(e.typeId())) return false;
        return switch (e.kind()) {
            case PLAYER -> this.showPlayers;
            case GROUND_HOSTILE, BOSS -> this.showHostiles;
            case FLYING_HOSTILE -> this.showFlying;
            case MISSILE -> this.showMissiles;
            case PASSIVE -> this.showPassive;
        };
    }

    private static void scaledTintBlit(GuiGraphics g, ResourceLocation tex, int cx, int cy, float scale,
                                       int u, int v, int w, int h, int tw, int th,
                                       int rgb, float bright) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float r = Math.min(1f, ((rgb >> 16) & 0xFF) / 255f * bright);
        float gr = Math.min(1f, ((rgb >> 8) & 0xFF) / 255f * bright);
        float b = Math.min(1f, (rgb & 0xFF) / 255f * bright);
        RenderSystem.setShaderColor(r, gr, b, 1.0f);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.blit(tex, -w / 2, -h / 2, u, v, w, h, tw, th);
        g.pose().popPose();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static void drawCircleOutline(GuiGraphics g, int cx, int cy, int r, int col) {
        if (r <= 1) return;
        int steps = Math.max(24, r * 2);
        for (int i = 0; i < steps; i++) {
            double a = (i * Math.PI * 2.0) / steps;
            int px = cx + (int) Math.round(Math.cos(a) * r);
            int py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, col);
        }
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            g.fill(x0, y0, x0 + 1, y0 + 1, col);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }
}
