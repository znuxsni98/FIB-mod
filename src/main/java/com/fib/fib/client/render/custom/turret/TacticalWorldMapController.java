package com.fib.fib.client.render.custom.turret;

import com.fib.fib.FIBMod;
import com.fib.fib.gui.container.screen.RadioScreen;
import com.fib.fib.gui.container.screen.widget.RadarCanvasWidget;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretPlayerPrefs;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket;
import com.fib.fib.network.packet.RadioCommandPacket;
import com.fib.fib.network.packet.RadioRadarDataPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 魔改版 Xaero's World Map「炮塔战术指挥大地图」控制器（零编译期硬依赖 + 实例级完全隔离）。
 *
 * <h2>与普通大地图的隔离机制</h2>
 * <p>仅通过 {@link #openFromRadio} 创建的特定 {@code GuiMap} 实例会被登记在
 * {@link #tacticalMapRef} 中；所有渲染覆盖层与鼠标拦截均严格校验
 * {@code screen == tacticalMapRef.get()}。玩家平时按 M 键打开的正常大地图不受任何影响。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TacticalWorldMapController {

    private static WeakReference<Screen> tacticalMapRef = new WeakReference<>(null);
    @Nullable private static RadioScreen returnRadioScreen = null;
    @Nullable private static BlockPos activeRadioPos = null;
    @Nullable private static RadioRadarDataPacket latestRadar = null;

    private static final Set<UUID> selectedTurrets = new LinkedHashSet<>();
    private static final Set<UUID> selectedEnemies = new LinkedHashSet<>();

    private static boolean showRanges = true;
    private static boolean showEntities = true;

    // 命中检测缓存
    private record MapHit(int sx, int sy, int hitR, boolean isTurret, int entityId,
                          UUID uuid, String label, double wx, double wy, double wz) {}
    private static final List<MapHit> renderedHits = new ArrayList<>();

    // 右键战术指挥菜单状态
    private static boolean ctxOpen = false;
    private static boolean ctxBarrageOpen = false;
    private static int ctxX, ctxY;
    private static double ctxWorldX, ctxWorldY, ctxWorldZ;
    @Nullable private static UUID ctxTargetUuid = null;
    @Nullable private static MapHit ctxTurretHit = null;

    // 顶部按钮点击区域
    private record TopBtn(int x, int y, int w, int h, Runnable action) {
        boolean inside(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }
    private static final List<TopBtn> topButtons = new ArrayList<>();

    // Xaero 反射缓存（仅初始化一次）
    private static boolean xaeroReflectInit = false;
    private static boolean xaeroGuiAvailable = false;
    private static Method mGetCurrentSession;
    private static Method mGetMapProcessor;
    private static Constructor<?> ctorGuiMap;
    private static Field fCameraX;
    private static Field fCameraZ;
    private static Field fScale;

    private TacticalWorldMapController() {
    }

    private static void ensureXaeroGuiReflection() {
        if (xaeroReflectInit) return;
        xaeroReflectInit = true;
        if (!ModList.get().isLoaded("xaeroworldmap")) {
            xaeroGuiAvailable = false;
            return;
        }
        try {
            Class<?> sessionCls = Class.forName("xaero.map.WorldMapSession");
            mGetCurrentSession = sessionCls.getMethod("getCurrentSession");
            mGetMapProcessor = sessionCls.getMethod("getMapProcessor");

            Class<?> procCls = Class.forName("xaero.map.MapProcessor");
            Class<?> guiMapCls = Class.forName("xaero.map.gui.GuiMap");
            ctorGuiMap = guiMapCls.getConstructor(Screen.class, Screen.class, procCls, Entity.class);

            fCameraX = guiMapCls.getDeclaredField("cameraX");
            fCameraX.setAccessible(true);
            fCameraZ = guiMapCls.getDeclaredField("cameraZ");
            fCameraZ.setAccessible(true);
            fScale = guiMapCls.getDeclaredField("scale");
            fScale.setAccessible(true);

            xaeroGuiAvailable = true;
        } catch (Throwable t) {
            xaeroGuiAvailable = false;
            FIBMod.LOGGER.warn("[FIBMod] 初始化 Xaero 大地图战术指挥桥失败: {}", t.getMessage());
        }
    }

    /** 当前是否支持跳转到 Xaero 战术指挥大地图。 */
    public static boolean isExternalWorldMapAvailable() {
        ensureXaeroGuiReflection();
        if (!xaeroGuiAvailable) return false;
        try {
            Object session = mGetCurrentSession.invoke(null);
            return session != null && mGetMapProcessor.invoke(session) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 从战术电台打开隔离的魔改 Xaero 战术指挥大地图。 */
    public static boolean openFromRadio(RadioScreen radioScreen,
                                        @Nullable BlockPos radioPos,
                                        @Nullable RadioRadarDataPacket radarData,
                                        Set<UUID> initTurrets,
                                        Set<UUID> initEnemies) {
        ensureXaeroGuiReflection();
        Minecraft mc = Minecraft.getInstance();
        if (!xaeroGuiAvailable || mc.player == null) return false;
        try {
            Object session = mGetCurrentSession.invoke(null);
            if (session == null) return false;
            Object processor = mGetMapProcessor.invoke(session);
            if (processor == null) return false;

            // parent 传入 radioScreen，按 ESC 或返回按钮时无缝回到电台界面
            Screen guiMap = (Screen) ctorGuiMap.newInstance(radioScreen, null, processor, mc.player);
            tacticalMapRef = new WeakReference<>(guiMap);
            returnRadioScreen = radioScreen;
            activeRadioPos = radioPos;
            latestRadar = radarData;
            selectedTurrets.clear();
            selectedTurrets.addAll(initTurrets);
            selectedEnemies.clear();
            selectedEnemies.addAll(initEnemies);
            closeContextMenu();

            radioScreen.markSwitchingToTacticalMap(true);
            mc.setScreen(guiMap);
            return true;
        } catch (Throwable t) {
            FIBMod.LOGGER.warn("[FIBMod] 打开 Xaero 战术大地图失败: {}", t.getMessage());
            clearSession(false);
            return false;
        }
    }

    public static void onRadarData(RadioRadarDataPacket pkt) {
        if (tacticalMapRef.get() != null) {
            latestRadar = pkt;
        }
    }

    public static boolean isTacticalMapScreen(@Nullable Screen screen) {
        if (screen == null) return false;
        Screen active = tacticalMapRef.get();
        return active != null && active == screen;
    }

    private static void closeContextMenu() {
        ctxOpen = false;
        ctxBarrageOpen = false;
        ctxTargetUuid = null;
        ctxTurretHit = null;
    }

    private static void clearSession(boolean closeContainerIfNeeded) {
        tacticalMapRef = new WeakReference<>(null);
        closeContextMenu();
        renderedHits.clear();
        topButtons.clear();
        RadioScreen prev = returnRadioScreen;
        returnRadioScreen = null;
        if (prev != null) {
            prev.markSwitchingToTacticalMap(false);
            // 同步回电台的多选集合
            prev.syncSelectionFromTacticalMap(selectedTurrets, selectedEnemies);
        }
        if (closeContainerIfNeeded) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen != prev) {
                mc.player.closeContainer();
            }
        }
    }

    // ==================== Forge 客户端事件（严格隔离） ====================

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearSession(false);
        latestRadar = null;
        activeRadioPos = null;
        selectedTurrets.clear();
        selectedEnemies.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Screen active = tacticalMapRef.get();
        if (active == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != active) {
            boolean returningToRadio = (returnRadioScreen != null && mc.screen == returnRadioScreen);
            clearSession(!returningToRadio);
        }
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (isTacticalMapScreen(event.getScreen())) {
            // 实际关闭目标界面由下一 tick 或按钮控制，此处仅收起右键菜单
            closeContextMenu();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!isTacticalMapScreen(screen)) return;

        Minecraft mc = Minecraft.getInstance();
        double mx = event.getMouseX();
        double my = event.getMouseY();
        int button = event.getButton();

        // 1. 优先拦截顶部战术条按钮
        if (button == 0) {
            for (TopBtn btn : topButtons) {
                if (btn.inside(mx, my)) {
                    btn.action().run();
                    event.setCanceled(true);
                    return;
                }
            }
        }

        // 2. 右键战术菜单交互
        if (ctxOpen) {
            if (handleContextMenuClick(mc, mx, my, button)) {
                event.setCanceled(true);
                return;
            }
            if (button == 0) {
                closeContextMenu();
                event.setCanceled(true);
                return;
            }
        }

        boolean ctrl = Screen.hasControlDown();
        MapHit hit = findHitAt(mx, my);

        // 3. 右键：拦截 Xaero 原生菜单，弹出炮塔指挥战术菜单（Ctrl+右键多选）
        if (button == 1) {
            event.setCanceled(true);
            if (ctrl && hit != null) {
                toggleSelection(hit);
                return;
            }
            double[] worldXZ = screenToWorld(screen, mc, mx, my);
            if (worldXZ == null) return;
            ctxOpen = true;
            ctxBarrageOpen = false;
            ctxX = (int) mx;
            ctxY = (int) my;
            if (hit != null && hit.isTurret()) {
                ctxTurretHit = hit;
                ctxTargetUuid = null;
                ctxWorldX = hit.wx();
                ctxWorldY = hit.wy();
                ctxWorldZ = hit.wz();
            } else if (hit != null) {
                ctxTurretHit = null;
                ctxTargetUuid = hit.uuid();
                ctxWorldX = hit.wx();
                ctxWorldY = hit.wy();
                ctxWorldZ = hit.wz();
            } else {
                ctxTurretHit = null;
                ctxTargetUuid = null;
                ctxWorldX = worldXZ[0];
                ctxWorldZ = worldXZ[1];
                ctxWorldY = resolveGroundY(mc, worldXZ[0], worldXZ[1]);
            }
            return;
        }

        // 4. 左键点击炮塔或敌人：选中（不拦空白处，保留 Xaero 自由拖拽平移）
        if (button == 0 && hit != null) {
            if (ctrl) {
                toggleSelection(hit);
            } else if (hit.isTurret()) {
                if (selectedTurrets.size() == 1 && selectedTurrets.contains(hit.uuid())) {
                    selectedTurrets.clear();
                } else {
                    selectedTurrets.clear();
                    selectedTurrets.add(hit.uuid());
                }
            } else {
                if (selectedEnemies.size() == 1 && selectedEnemies.contains(hit.uuid())) {
                    selectedEnemies.clear();
                } else {
                    selectedEnemies.clear();
                    selectedEnemies.add(hit.uuid());
                }
            }
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!isTacticalMapScreen(screen)) return;

        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = event.getGuiGraphics();
        int mx = event.getMouseX();
        int my = event.getMouseY();
        Font font = mc.font;

        renderedHits.clear();
        topButtons.clear();

        double[] cam = readCamera(screen);
        double guiScale = mc.getWindow().getGuiScale();
        double pxPerBlock = (cam != null && guiScale > 0.0D) ? (cam[2] / guiScale) : 1.0D;

        List<Component> hoverTip = null;
        var prefs = TurretPlayerPrefs.get();

        // 1. 在 Xaero 大地图上像素级叠加绘制炮塔、射界、锁敌线与雷达实体
        if (cam != null && latestRadar != null) {
            double camX = cam[0];
            double camZ = cam[1];
            double halfW = screen.width * 0.5D;
            double halfH = screen.height * 0.5D;
            double originY = mc.player != null ? mc.player.getY() : 64.0D;

            // 1a. 炮塔射程圈与锁敌连线
            int gridRgb = prefs.radarGridRgb & 0x00FFFFFF;
            int rangeCol = prefs.withAlpha(gridRgb, Math.max(40, Math.min(180, (int) (prefs.radarRangeAlpha * 255.0F))));
            int selRangeCol = prefs.withAlpha(prefs.radarTurretRgb, 0xDD);
            for (var t : latestRadar.turrets) {
                int tx = (int) Math.round(halfW + (t.x() - camX) * pxPerBlock);
                int ty = (int) Math.round(halfH + (t.z() - camZ) * pxPerBlock);
                boolean isSel = selectedTurrets.contains(t.uuid());
                if ((showRanges || isSel) && t.status() != TurretNetworkSavedData.StatusCode.OFFLINE) {
                    int rPx = (int) Math.round(t.range() * pxPerBlock);
                    if (rPx >= 4 && rPx <= 2000) {
                        drawCircleOutline(g, tx, ty, rPx, isSel ? selRangeCol : rangeCol);
                    }
                }
                if (t.targetUuid() != null) {
                    for (var e : latestRadar.entities) {
                        if (e.uuid().equals(t.targetUuid())) {
                            int ex = (int) Math.round(halfW + (e.x() - camX) * pxPerBlock);
                            int ey = (int) Math.round(halfH + (e.z() - camZ) * pxPerBlock);
                            drawLine(g, tx, ty, ex, ey, 0xCCFACC15);
                            break;
                        }
                    }
                }
            }

            // 1b. 雷达探测生物图标
            if (showEntities) {
                for (var e : latestRadar.entities) {
                    int ex = (int) Math.round(halfW + (e.x() - camX) * pxPerBlock);
                    int ey = (int) Math.round(halfH + (e.z() - camZ) * pxPerBlock);
                    if (ex < -16 || ex > screen.width + 16 || ey < 22 || ey > screen.height + 16) continue;

                    int u = switch (e.kind()) {
                        case PLAYER -> 80;
                        case GROUND_HOSTILE, PASSIVE -> 16;
                        case FLYING_HOSTILE -> 32;
                        case MISSILE -> 48;
                        case BOSS -> 64;
                    };
                    int baseRgb = switch (e.kind()) {
                        case PLAYER -> 0x22C55E;
                        case BOSS -> 0xD946EF;
                        case FLYING_HOSTILE -> 0xF59E0B;
                        case MISSILE -> 0xFFFFFF;
                        case PASSIVE -> 0x94A3B8;
                        default -> prefs.radarHostileRgb & 0x00FFFFFF;
                    };
                    float eScale = Mth.clamp((float) (0.75D + pxPerBlock * 0.12D), 0.70F, 1.35F);
                    int hitR = Math.max(6, Math.round(8 * eScale));
                    scaledTintBlit(g, ex, ey, eScale, u, 80, baseRgb);

                    boolean isSel = selectedEnemies.contains(e.uuid());
                    if (isSel || e.uuid().equals(latestRadar.markedTargetUuid)) {
                        int hr = hitR + 2;
                        int col = isSel ? 0xFFEF4444 : 0xFFF97316;
                        g.renderOutline(ex - hr, ey - hr, hr * 2, hr * 2, col);
                        if (e.uuid().equals(latestRadar.markedTargetUuid)) {
                            g.drawString(font, "✦", ex - 3, ey - hr - 9, 0xFFF97316, true);
                        }
                    }
                    double dy = e.y() - originY;
                    if (Math.abs(dy) >= 6.0D) {
                        g.drawString(font, dy > 0 ? "▲" : "▼", ex + hitR, ey - hitR,
                                dy > 0 ? 0xFFFACC15 : 0xFF94A3B8, true);
                    }
                    renderedHits.add(new MapHit(ex, ey, hitR, false, e.entityId(), e.uuid(), e.name(), e.x(), e.y(), e.z()));
                    if (!ctxOpen && Math.abs(mx - ex) <= hitR && Math.abs(my - ey) <= hitR) {
                        hoverTip = List.of(
                                Component.literal(e.name() + String.format(" (%.0f/%.0f HP)", e.hp(), e.maxHp())),
                                Component.literal(String.format("高度差 %+.1fm · 左键选中 / 右键下达集火", dy)));
                    }
                }
            }

            // 1c. 炮塔图标与标签
            for (var t : latestRadar.turrets) {
                int tx = (int) Math.round(halfW + (t.x() - camX) * pxPerBlock);
                int ty = (int) Math.round(halfH + (t.z() - camZ) * pxPerBlock);
                if (tx < -16 || tx > screen.width + 16 || ty < 22 || ty > screen.height + 16) continue;

                int stCol = switch (t.status()) {
                    case ONLINE -> prefs.radarTurretRgb & 0x00FFFFFF;
                    case ISSUE -> 0xEAB308;
                    case FAULT -> 0xEF4444;
                    case OFFLINE -> 0x64748B;
                };
                float tScale = Mth.clamp((float) (0.85D + pxPerBlock * 0.14D), 0.80F, 1.45F);
                int hitR = Math.max(7, Math.round(9 * tScale));
                g.fill(tx - 5, ty - 5, tx + 6, ty + 6, 0xEE0F172A);
                g.fill(tx - 3, ty - 3, tx + 4, ty + 4, 0xFF000000 | stCol);
                scaledTintBlit(g, tx, ty, tScale, 0, 80, stCol);
                if (selectedTurrets.contains(t.uuid())) {
                    int hr = hitR + 2;
                    g.renderOutline(tx - hr, ty - hr, hr * 2, hr * 2, 0xFF22C55E);
                }
                if (pxPerBlock >= 0.45D) {
                    int lw = font.width(t.name());
                    g.fill(tx - lw / 2 - 2, ty + hitR + 1, tx + lw / 2 + 2, ty + hitR + 11, 0xAA0F172A);
                    g.drawString(font, t.name(), tx - lw / 2, ty + hitR + 2, 0xFFE2E8F0, false);
                }
                renderedHits.add(new MapHit(tx, ty, hitR, true, t.entityId(), t.uuid(), t.name(), t.x(), t.y(), t.z()));
                if (!ctxOpen && Math.abs(mx - tx) <= hitR && Math.abs(my - ty) <= hitR) {
                    hoverTip = List.of(
                            Component.literal(t.name() + " · " + t.statusReason()),
                            Component.literal("左键选中 · 右键接管/远程设置/战术指挥"));
                }
            }
        }

        // 2. 顶部战术指挥横幅（不遮挡大地图主体）
        renderTopCommandBar(g, font, screen.width, mx, my);

        // 3. 右键战术指挥菜单
        if (ctxOpen) {
            renderContextMenu(g, font, screen.width, screen.height, mx, my);
        }

        // 4. 悬停提示
        if (hoverTip != null && my > 24) {
            g.renderComponentTooltip(font, hoverTip, mx, my);
        }
    }

    private static void renderTopCommandBar(GuiGraphics g, Font font, int screenW, int mx, int my) {
        g.fill(0, 0, screenW, 22, 0xD80B1220);
        g.fill(0, 21, screenW, 22, 0xFF22D3EE);

        String netName = (latestRadar != null && !latestRadar.networkDisplayName.isBlank())
                ? latestRadar.networkDisplayName : "未接入网络";
        String title = "战术指挥大地图 · " + netName
                + String.format("  [炮塔:%d 敌标:%d]", selectedTurrets.size(), selectedEnemies.size());
        g.drawString(font, title, 8, 7, 0xFF38BDF8, true);

        int rx = screenW - 6;
        rx = addTopButton(g, font, rx, "返回电台", 0xFF0E4A62, 0xFF22D3EE, mx, my, () -> {
            RadioScreen prev = returnRadioScreen;
            clearSession(false);
            if (prev != null) {
                Minecraft.getInstance().setScreen(prev);
            } else {
                Minecraft.getInstance().setScreen(null);
            }
        });
        rx = addTopButton(g, font, rx, "清空选择", 0xFF27303F, 0xFF94A3B8, mx, my, () -> {
            selectedTurrets.clear();
            selectedEnemies.clear();
        });
        rx = addTopButton(g, font, rx, showEntities ? "单位:开" : "单位:关",
                showEntities ? 0xFF14532D : 0xFF27303F, showEntities ? 0xFF4ADE80 : 0xFF94A3B8, mx, my,
                () -> showEntities = !showEntities);
        addTopButton(g, font, rx, showRanges ? "射界:开" : "射界:关",
                showRanges ? 0xFF14532D : 0xFF27303F, showRanges ? 0xFF4ADE80 : 0xFF94A3B8, mx, my,
                () -> showRanges = !showRanges);
    }

    private static int addTopButton(GuiGraphics g, Font font, int rightEdge, String label,
                                    int bg, int border, int mx, int my, Runnable action) {
        int bw = font.width(label) + 12;
        int bx = rightEdge - bw;
        int by = 3;
        int bh = 15;
        boolean hover = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        g.fill(bx, by, bx + bw, by + bh, hover ? 0xFF1E3A5F : bg);
        g.renderOutline(bx, by, bw, bh, hover ? 0xFF38BDF8 : border);
        g.drawString(font, label, bx + 6, by + 4, 0xFFE2E8F0, false);
        topButtons.add(new TopBtn(bx, by, bw, bh, action));
        return bx - 4;
    }

    private static List<String> buildMenuItems() {
        List<String> items = new ArrayList<>();
        if (ctxTurretHit != null) {
            items.add("第一人称接管");
            items.add("远程设置");
            items.add(selectedTurrets.contains(ctxTurretHit.uuid()) ? "取消选中炮塔" : "选中此炮塔");
        } else {
            items.add("集火攻击目标");
            items.add("发射照明弹");
            items.add("火力覆盖 ▸");
        }
        return items;
    }

    private static void renderContextMenu(GuiGraphics g, Font font, int screenW, int screenH, int mx, int my) {
        List<String> items = buildMenuItems();
        int mw = 96;
        int rowH = 15;
        int mh = items.size() * rowH + 4;
        int x = Math.min(ctxX, screenW - mw - 6);
        int y = Math.min(ctxY, screenH - mh - 6);

        g.fill(x, y, x + mw, y + mh, 0xF00F172A);
        g.renderOutline(x, y, mw, mh, 0xFF22D3EE);

        for (int i = 0; i < items.size(); i++) {
            int ry = y + 2 + i * rowH;
            boolean hover = mx >= x + 1 && mx < x + mw - 1 && my >= ry && my < ry + rowH;
            if (hover) {
                g.fill(x + 1, ry, x + mw - 1, ry + rowH, 0xFF1E3A5F);
                if (ctxTurretHit == null && i == 2) {
                    ctxBarrageOpen = true;
                }
            }
            g.drawString(font, items.get(i), x + 6, ry + 4, hover ? 0xFF38BDF8 : 0xFFE2E8F0, false);
        }

        if (ctxTurretHit == null && ctxBarrageOpen) {
            int sw = 88;
            int sh = 3 * rowH + 4;
            int sx = (x + mw + sw + 4 <= screenW) ? (x + mw + 2) : (x - sw - 2);
            int sy = Math.min(y + 2 * rowH, screenH - sh - 6);
            g.fill(sx, sy, sx + sw, sy + sh, 0xF00F172A);
            g.renderOutline(sx, sy, sw, sh, 0xFFF59E0B);
            String[] rockets = {"标准高爆弹", "地狱火火箭", "寒冰火箭弹"};
            for (int i = 0; i < rockets.length; i++) {
                int ry = sy + 2 + i * rowH;
                boolean hover = mx >= sx + 1 && mx < sx + sw - 1 && my >= ry && my < ry + rowH;
                if (hover) g.fill(sx + 1, ry, sx + sw - 1, ry + rowH, 0xFF422006);
                g.drawString(font, rockets[i], sx + 6, ry + 4, hover ? 0xFFFACC15 : 0xFFE2E8F0, false);
            }
        }
    }

    private static boolean handleContextMenuClick(Minecraft mc, double mx, double my, int button) {
        if (button != 0) return false;
        Screen screen = tacticalMapRef.get();
        if (screen == null) return false;
        List<String> items = buildMenuItems();
        int mw = 96;
        int rowH = 15;
        int mh = items.size() * rowH + 4;
        int x = Math.min(ctxX, screen.width - mw - 6);
        int y = Math.min(ctxY, screen.height - mh - 6);

        // 子菜单命中（火力覆盖）
        if (ctxTurretHit == null && ctxBarrageOpen) {
            int sw = 88;
            int sh = 3 * rowH + 4;
            int sx = (x + mw + sw + 4 <= screen.width) ? (x + mw + 2) : (x - sw - 2);
            int sy = Math.min(y + 2 * rowH, screen.height - sh - 6);
            if (mx >= sx && mx < sx + sw && my >= sy && my < sy + sh) {
                int idx = (int) ((my - sy - 2) / rowH);
                TurretRocketKind kind = switch (idx) {
                    case 0 -> TurretRocketKind.STANDARD_HE;
                    case 1 -> TurretRocketKind.HELLFIRE;
                    case 2 -> TurretRocketKind.CRYO;
                    default -> null;
                };
                if (kind != null) {
                    sendRocketStrike(kind);
                    closeContextMenu();
                    return true;
                }
            }
        }

        if (mx >= x && mx < x + mw && my >= y && my < y + mh) {
            int idx = (int) ((my - y - 2) / rowH);
            if (ctxTurretHit != null) {
                MapHit th = ctxTurretHit;
                closeContextMenu();
                if (idx == 0) {
                    clearSession(true);
                    mc.setScreen(null);
                    TurretManualClientHandler.enterManual(th.entityId(), true);
                } else if (idx == 1) {
                    BlockPos rpos = activeRadioPos;
                    clearSession(true);
                    ModMessages.sendToServer(new OpenRemoteTurretSettingsPacket(th.entityId(), rpos));
                } else if (idx == 2) {
                    toggleSelection(th);
                }
                return true;
            } else {
                if (idx == 0) {
                    sendAttackOrder();
                    closeContextMenu();
                    return true;
                } else if (idx == 1) {
                    sendRocketStrike(TurretRocketKind.FLARE);
                    closeContextMenu();
                    return true;
                } else if (idx == 2) {
                    ctxBarrageOpen = !ctxBarrageOpen;
                    return true;
                }
            }
        }
        return false;
    }

    private static void sendAttackOrder() {
        String netId = latestRadar != null ? latestRadar.networkId : "";
        if (netId.isBlank()) return;
        List<UUID> targets = new ArrayList<>();
        if (ctxTargetUuid != null) {
            targets.add(ctxTargetUuid);
        }
        for (UUID u : selectedEnemies) {
            if (!targets.contains(u)) targets.add(u);
        }
        if (targets.isEmpty()) return;

        CompoundTag tag = new CompoundTag();
        tag.put("TurretUuids", toUuidList(new ArrayList<>(selectedTurrets)));
        tag.put("TargetUuids", toUuidList(targets));
        ModMessages.sendToServer(new RadioCommandPacket(
                RadioCommandPacket.Command.TACTICAL_ATTACK,
                netId, null, targets.get(0),
                0, "", activeRadioPos, tag));
    }

    private static void sendRocketStrike(TurretRocketKind kind) {
        String netId = latestRadar != null ? latestRadar.networkId : "";
        if (netId.isBlank()) return;
        CompoundTag tag = new CompoundTag();
        tag.put("TurretUuids", toUuidList(new ArrayList<>(selectedTurrets)));
        tag.putDouble("TargetX", ctxWorldX);
        tag.putDouble("TargetY", ctxWorldY);
        tag.putDouble("TargetZ", ctxWorldZ);
        ModMessages.sendToServer(new RadioCommandPacket(
                RadioCommandPacket.Command.TACTICAL_ROCKET_STRIKE,
                netId, null, ctxTargetUuid,
                kind.ordinal(), "", activeRadioPos, tag));
    }

    private static ListTag toUuidList(List<UUID> uuids) {
        ListTag list = new ListTag();
        for (UUID u : uuids) {
            list.add(NbtUtils.createUUID(u));
        }
        return list;
    }

    private static void toggleSelection(MapHit hit) {
        if (hit.isTurret()) {
            if (!selectedTurrets.remove(hit.uuid())) selectedTurrets.add(hit.uuid());
        } else {
            if (!selectedEnemies.remove(hit.uuid())) selectedEnemies.add(hit.uuid());
        }
    }

    @Nullable
    private static MapHit findHitAt(double mx, double my) {
        // 炮塔优先（后渲染在最上层）
        for (int i = renderedHits.size() - 1; i >= 0; i--) {
            MapHit h = renderedHits.get(i);
            if (Math.abs(mx - h.sx()) <= h.hitR() && Math.abs(my - h.sy()) <= h.hitR()) {
                return h;
            }
        }
        return null;
    }

    @Nullable
    private static double[] readCamera(Screen guiMap) {
        try {
            double cx = fCameraX.getDouble(guiMap);
            double cz = fCameraZ.getDouble(guiMap);
            double sc = fScale.getDouble(guiMap);
            if (!Double.isFinite(cx) || !Double.isFinite(cz) || !Double.isFinite(sc) || sc <= 1.0E-5D) {
                return null;
            }
            return new double[]{cx, cz, sc};
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static double[] screenToWorld(Screen guiMap, Minecraft mc, double mx, double my) {
        double[] cam = readCamera(guiMap);
        if (cam == null) return null;
        double guiScale = mc.getWindow().getGuiScale();
        double blocksPerPx = guiScale / cam[2];
        double wx = cam[0] + (mx - guiMap.width * 0.5D) * blocksPerPx;
        double wz = cam[1] + (my - guiMap.height * 0.5D) * blocksPerPx;
        return new double[]{wx, wz};
    }

    private static double resolveGroundY(Minecraft mc, double wx, double wz) {
        if (mc.level != null) {
            int bx = Mth.floor(wx);
            int bz = Mth.floor(wz);
            if (mc.level.hasChunk(bx >> 4, bz >> 4)) {
                return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            }
        }
        return mc.player != null ? mc.player.getY() : 64.0D;
    }

    private static void scaledTintBlit(GuiGraphics g, int cx, int cy, float scale, int u, int v, int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float gr = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(r, gr, b, 1.0F);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.blit(RadarCanvasWidget.TEX_RADIO, -8, -8, u, v, 16, 16, 128, 128);
        g.pose().popPose();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void drawCircleOutline(GuiGraphics g, int cx, int cy, int r, int argb) {
        int steps = Math.max(24, Math.min(180, r * 2));
        for (int i = 0; i < steps; i++) {
            double ang = (Math.PI * 2.0D * i) / steps;
            int px = cx + (int) Math.round(Math.cos(ang) * r);
            int py = cy + (int) Math.round(Math.sin(ang) * r);
            g.fill(px, py, px + 1, py + 1, argb);
        }
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int steps = Math.max(1, Math.min(400, Math.max(dx, dy)));
        for (int i = 0; i <= steps; i += 2) {
            float t = (float) i / steps;
            int px = Math.round(x0 + (x1 - x0) * t);
            int py = Math.round(y0 + (y1 - y0) * t);
            g.fill(px, py, px + 1, py + 1, argb);
        }
    }
}
