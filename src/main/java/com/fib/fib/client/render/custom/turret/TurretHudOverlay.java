package com.fib.fib.client.render.custom.turret;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretPlayerPrefs;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import javax.annotation.Nullable;

/**
 * 炮塔状态 HUD 与第一人称手动炮手战斗 HUD（v5.2）：
 * <ul>
 *   <li>目标框（H 开关）：始终投影在目标中心；橙色生物 / 绿色友军，菱形空中单位 / 正方形地面单位；指针落入框内时显示左上角 3D 预览及框顶「实体名 [距离]」；</li>
 *   <li>锁定框（F 键）：实体锁定跟随 + 无生物时方块临时目标框，锁定中四周 4 个三角形箭头向内收缩；</li>
 *   <li>准星命中反馈（个性化可开关）：空心十字内显小空心 X / 空心 X 内显小空心十字，正常白色、爆头红色（仿 TACZ 爆头红框）；</li>
 *   <li>右下角武器框：192×32 高像素 6 格斜切弹种精灵图（HE / THM / FLR / CRYO / AP / COAL）。</li>
 * </ul>
 */
public final class TurretHudOverlay {

    public static final IGuiOverlay HUD = TurretHudOverlay::render;
    private static final EntityPreviewViewport HUD_PREVIEW = new EntityPreviewViewport();

    private static final int OFFSET_X = 28;
    private static final int OFFSET_Y = 8;
    private static final int BAR_W = 92;
    private static final int BAR_H = 5;
    private static final ResourceLocation TEX_ROCKET_ICONS =
            new ResourceLocation("fib_mod", "textures/gui/turret_rocket_icons.png");

    // 渲染线程节流缓存：避免每帧对每个实体重复做 1~2 次 level.clip 射线检测
    private static final java.util.Map<Integer, Long> THERMAL_CACHE_TICK = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<Integer, Boolean> THERMAL_CACHE_VAL = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<Integer, Long> AIR_CACHE_TICK = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<Integer, Boolean> AIR_CACHE_VAL = new java.util.concurrent.ConcurrentHashMap<>();
    private static long lastCachePruneTick = 0L;

    public static void clearRenderCaches() {
        THERMAL_CACHE_TICK.clear();
        THERMAL_CACHE_VAL.clear();
        AIR_CACHE_TICK.clear();
        AIR_CACHE_VAL.clear();
        cachedNearbyEntities = java.util.Collections.emptyList();
        cachedNearbyTick = Long.MIN_VALUE;
        cachedNearbyTurretId = -1;
    }

    private static final int[] PROJ_OUT = new int[3];
    private static java.util.List<LivingEntity> cachedNearbyEntities = java.util.Collections.emptyList();
    private static long cachedNearbyTick = Long.MIN_VALUE;
    private static int cachedNearbyTurretId = -1;

    private static java.util.List<LivingEntity> getCachedNearbyEntities(Minecraft mc, AbstractTurretEntity turret) {
        if (mc.level == null) return java.util.Collections.emptyList();
        long now = mc.level.getGameTime();
        int tid = turret.getId();
        if (tid != cachedNearbyTurretId || now < cachedNearbyTick || now - cachedNearbyTick >= 2L) {
            cachedNearbyTurretId = tid;
            cachedNearbyTick = now;
            AABB search = turret.getBoundingBox().inflate(96.0D);
            cachedNearbyEntities = mc.level.getEntitiesOfClass(LivingEntity.class, search,
                    ent -> ent.isAlive() && ent != mc.player);
        }
        return cachedNearbyEntities;
    }

    private TurretHudOverlay() {
    }

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick,
                               int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }

        if (TurretManualClientHandler.isActive()) {
            AbstractTurretEntity manualTurret = TurretManualClientHandler.getActiveTurret();
            if (manualTurret != null) {
                renderManualGunnerHud(mc, graphics, manualTurret, partialTick, screenWidth, screenHeight);
                return;
            }
        }

        AbstractTurretEntity turret = pickTurret(mc);
        if (turret == null) return;
        renderLookAtStatusCard(mc, graphics, turret, screenWidth, screenHeight);
    }

    private static void renderManualGunnerHud(Minecraft mc, GuiGraphics g, AbstractTurretEntity turret,
                                              float partialTick, int sw, int sh) {
        var prefs = TurretPlayerPrefs.get();
        int cx = sw / 2;
        int cy = sh / 2;

        // 0. 单色高可见度夜视（Y 键）
        if (TurretManualClientHandler.isNightVisionActive()) {
            g.fill(0, 0, sw, sh, 0x3AD8DFE6);
            for (int y = 0; y < sh; y += 4) {
                g.fill(0, y, sw, y + 1, 0x100F172A);
            }
            g.drawString(mc.font, Component.translatable("fib_mod.turret.hud.night_vision_on"),
                    10, sh - 18, 0xFFE2E8F0, true);
        }

        // 1. 热成像：仅对被单层墙体遮挡的生物绘制红框
        if (prefs.showThermalWallHighlight) {
            renderThermalWallTargets(mc, g, turret, sw, sh);
        }

        // 2. 目标框（H 开关）与锁定框（4 个向内收缩的三角形箭头）
        LivingEntity hoveredBoxEntity = renderTargetAndLockBoxes(mc, g, turret, sw, sh, cx, cy);
        TurretManualClientHandler.setPointerInBoxEntity(hoveredBoxEntity);

        float maxHeat = Math.max(1.0F, turret.maxHeat());
        float heatRatio = Mth.clamp(turret.getHeat() / maxHeat, 0.0F, 1.0F);

        // 3. 中央动态散布准星 + 攻击命中/爆头反馈
        int crossColor = (prefs.showOverheatCrosshairTint && heatRatio > 0.45F)
                ? (heatRatio > 0.80F ? 0xFFEF4444 : 0xFFF59E0B)
                : 0xFFE2E8F0;
        float spread = TurretManualClientHandler.getCurrentSpread(turret);
        int gap = Math.max(3, Math.round(4.0F + spread * 8.0F));
        int arm = 7;

        switch (prefs.crosshairStyle) {
            case CROSS_HOLLOW -> {
                g.fill(cx - gap - arm, cy, cx - gap, cy + 1, crossColor);
                g.fill(cx + gap + 1, cy, cx + gap + 1 + arm, cy + 1, crossColor);
                g.fill(cx, cy - gap - arm, cx + 1, cy - gap, crossColor);
                g.fill(cx, cy + gap + 1, cx + 1, cy + gap + 1 + arm, crossColor);
            }
            case X_HOLLOW -> {
                for (int i = 0; i < arm; i++) {
                    int d = gap + i;
                    g.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, crossColor);
                    g.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, crossColor);
                    g.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, crossColor);
                    g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, crossColor);
                }
            }
            case NONE -> {
            }
        }

        // 命中 / 爆头反馈（个性化可开关）
        if (prefs.showHitFeedback && TurretManualClientHandler.getHitFeedbackTicks() > 0) {
            boolean hs = TurretManualClientHandler.isHitFeedbackHeadshot();
            int fbCol = hs ? 0xFFEF4444 : 0xFFFFFFFF;
            if (prefs.crosshairStyle == TurretPlayerPrefs.CrosshairStyle.X_HOLLOW) {
                // 空心 X 里显示小空心十字
                g.fill(cx - 5, cy, cx - 2, cy + 1, fbCol);
                g.fill(cx + 3, cy, cx + 6, cy + 1, fbCol);
                g.fill(cx, cy - 5, cx + 1, cy - 2, fbCol);
                g.fill(cx, cy + 3, cx + 1, cy + 6, fbCol);
            } else {
                // 空心十字（或无）里显示小空心 X
                for (int d = 2; d <= 5; d++) {
                    g.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, fbCol);
                    g.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, fbCol);
                    g.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, fbCol);
                    g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, fbCol);
                }
            }
            if (hs) {
                // TACZ 风格爆头红框（四角高对比度红角标）
                int r = 9;
                g.fill(cx - r, cy - r, cx - r + 4, cy - r + 1, 0xFFEF4444);
                g.fill(cx - r, cy - r, cx - r + 1, cy - r + 4, 0xFFEF4444);
                g.fill(cx + r - 3, cy - r, cx + r + 1, cy - r + 1, 0xFFEF4444);
                g.fill(cx + r, cy - r, cx + r + 1, cy - r + 4, 0xFFEF4444);
                g.fill(cx - r, cy + r, cx - r + 4, cy + r + 1, 0xFFEF4444);
                g.fill(cx - r, cy + r - 3, cx - r + 1, cy + r + 1, 0xFFEF4444);
                g.fill(cx + r - 3, cy + r, cx + r + 1, cy + r + 1, 0xFFEF4444);
                g.fill(cx + r, cy + r - 3, cx + r + 1, cy + r + 1, 0xFFEF4444);
            }
        }

        // 中键 2s 标记圆圈进度条
        float markProg = TurretManualClientHandler.getMiddleHoldProgress();
        if (markProg > 0.01F) {
            drawArcRing(g, cx, cy, 15, markProg, 0xFFF97316);
        }

        // 4. 左上角：当指针落入目标框内时显示 3D 生物模型预览
        if (prefs.showTopLeftEntityPreview && hoveredBoxEntity != null) {
            g.fill(8, 8, 156, 66, 0xAA0F141C);
            g.renderOutline(8, 8, 148, 58, 0xFF334155);
            HUD_PREVIEW.render(g, hoveredBoxEntity, 10, 10, 48, 54, partialTick);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(hoveredBoxEntity.getName().getString(), 88),
                    62, 12, 0xFFE8EAED, false);
            g.drawString(mc.font, String.format("HP %.0f/%.0f", hoveredBoxEntity.getHealth(), hoveredBoxEntity.getMaxHealth()),
                    62, 26, 0xFFEF4444, false);
            g.drawString(mc.font, Component.translatable("fib_mod.turret.hud.distance",
                    String.format("%.0f", turret.distanceTo(hoveredBoxEntity))), 62, 38, 0xFF22D3EE, false);
        }

        // 5. 右上角：战术小雷达
        if (prefs.showTopRightMiniRadar) {
            int rx = sw - 74, ry = 8, rs = 66;
            g.fill(rx, ry, rx + rs, ry + rs, 0xAA0A1614);
            g.renderOutline(rx, ry, rs, rs, 0xFF22D3EE);
            int rcx = rx + rs / 2, rcy = ry + rs / 2;
            g.fill(rcx - 1, rcy - 1, rcx + 2, rcy + 2, 0xFF22D3EE);
            if (hoveredBoxEntity != null) {
                int dx = Mth.clamp((int) ((hoveredBoxEntity.getX() - turret.getX()) * 0.45D), -28, 28);
                int dz = Mth.clamp((int) ((hoveredBoxEntity.getZ() - turret.getZ()) * 0.45D), -28, 28);
                g.fill(rcx + dx - 2, rcy + dz - 2, rcx + dx + 2, rcy + dz + 2, 0xFFEF4444);
            }
        }

        // 6. 右侧竖直过热条
        int hx = sw - 18, hy = sh / 2 - 44, hw = 8, hh = 88;
        g.fill(hx, hy, hx + hw, hy + hh, 0xAA141820);
        g.renderOutline(hx, hy, hw, hh, 0xFF334155);
        int fillH = (int) (hh * heatRatio);
        int hCol = heatRatio >= 0.80F ? 0xFFEF4444 : (heatRatio >= 0.50F ? 0xFFF59E0B : 0xFF22C55E);
        if (fillH > 0) {
            g.fill(hx + 1, hy + hh - fillH, hx + hw - 1, hy + hh - 1, hCol);
        }

        // 7. 右下角：滚轮式上下堆叠武器框（192×32 高像素 6 格精灵图）
        int activeIdx = TurretManualClientHandler.getActiveWeapon();
        int bx = sw - 174;
        int topBoxY = sh - 66;
        int botBoxY = sh - 34;

        boolean gunAct = activeIdx == 0;
        boolean coalMode = TurretManualClientHandler.isUseCoalBall();
        String gunName = coalMode
                ? Component.translatable("item.fib_mod.coal_ball").getString()
                : turret.hudWeaponLabel();
        int gunIconIdx = coalMode ? 5 : 4;
        int gunAccent = coalMode ? 0xFFF59E0B : 0xFF22D3EE;
        drawWeaponBox(mc, g, bx + (gunAct ? 0 : 14), topBoxY, gunAct ? 166 : 152, gunAct ? 28 : 25,
                gunAct, gunName, String.valueOf(turret.syncedAmmoCount()),
                gunAccent, false, 0f, gunIconIdx);

        boolean rktAct = activeIdx == 1;
        TurretRocketKind rKind = TurretManualClientHandler.getActiveRocketKind();
        int rktAccent = switch (rKind) {
            case STANDARD_HE -> 0xFFEF4444;
            case HELLFIRE -> 0xFFF97316;
            case FLARE -> 0xFFFACC15;
            case CRYO -> 0xFF38BDF8;
        };
        String modeTag = Component.translatable(TurretManualClientHandler.isRocketTopAttack()
                ? "fib_mod.turret.hud.mode_top_attack"
                : "fib_mod.turret.hud.mode_direct").getString();
        int bagCnt = turret.syncedRocketBagCount(rKind);
        if (bagCnt == 0 && rKind != TurretRocketKind.STANDARD_HE) {
            bagCnt = turret.syncedRocketBagCount(TurretRocketKind.STANDARD_HE);
        }
        String countPrefix = String.valueOf(bagCnt);
        String rktSub = countPrefix + " · " + modeTag;
        float reloadProg = turret.getManualRocketReloadTicks() > 0
                ? (1.0f - turret.getManualRocketReloadTicks() / 10.0f) : 0f;
        drawWeaponBox(mc, g, bx + (rktAct ? 0 : 14), botBoxY, rktAct ? 166 : 152, rktAct ? 28 : 25,
                rktAct, Component.translatable(rKind.getLangKey()).getString(), rktSub,
                rktAccent, true, reloadProg, rKind.ordinal());
    }

    /**
     * 渲染目标框（H 开关）与锁定框（4 个向内收缩的三角形箭头），返回指针落入其中的最近目标实体。
     */
    @Nullable
    private static LivingEntity renderTargetAndLockBoxes(Minecraft mc, GuiGraphics g, AbstractTurretEntity turret,
                                                         int sw, int sh, int cx, int cy) {
        if (mc.level == null) return null;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vec3 forward = new Vec3(cam.getLookVector());
        Vec3 up = new Vec3(cam.getUpVector());
        Vec3 left = new Vec3(cam.getLeftVector());
        double fovRad = Math.toRadians(mc.options.fov().get() * (1.0 - 0.58 * TurretManualClientHandler.getZoomBlend()));
        double tanHalf = Math.tan(fovRad * 0.5);
        double aspect = (double) sw / Math.max(1, sh);

        boolean showBoxes = TurretManualClientHandler.isTargetBoxEnabled();
        int lockedId = TurretManualClientHandler.getLockedTargetId();
        float lockProg = TurretManualClientHandler.getRocketLockProgress();

        LivingEntity bestHovered = null;
        double bestHoverDist = Double.MAX_VALUE;
        int bestHoverSx = 0, bestHoverSy = 0, bestHoverHalf = 12;

        for (LivingEntity e : getCachedNearbyEntities(mc, turret)) {
            if (!e.isAlive()) continue;
            Vec3 center = e.getBoundingBox().getCenter();
            if (!projectToScreen(center, camPos, forward, up, left, tanHalf, aspect, sw, sh, PROJ_OUT)) continue;
            int sx = PROJ_OUT[0], sy = PROJ_OUT[1];
            double z = PROJ_OUT[2] / 100.0D;
            int half = Mth.clamp((int) Math.round(88.0D / Math.max(1.0D, z)), 4, 11);

            boolean isLocked = (e.getId() == lockedId);
            boolean isAlly = isFriendly(mc, e);
            boolean isAir = isAirUnit(e);
            int boxCol = isAlly ? 0xFF22C55E : 0xFFF97316;

            if (showBoxes || isLocked) {
                if (isAir) {
                    drawDiamondOutline(g, sx, sy, half, boxCol);
                } else {
                    g.renderOutline(sx - half, sy - half, half * 2, half * 2, boxCol);
                }
            }

            if (isLocked) {
                drawLockInwardArrows(g, sx, sy, half, lockProg);
            }

            if (Math.abs(cx - sx) <= half && Math.abs(cy - sy) <= half) {
                double sd = Math.hypot(cx - sx, cy - sy);
                if (sd < bestHoverDist) {
                    bestHoverDist = sd;
                    bestHovered = e;
                    bestHoverSx = sx;
                    bestHoverSy = sy;
                    bestHoverHalf = half;
                }
            }
        }

        // 指针在目标框内：在目标框正上方显示「实体名字 [距离]」
        if (bestHovered != null && (showBoxes || bestHovered.getId() == lockedId)) {
            String tag = bestHovered.getName().getString()
                    + " [" + Math.round(turret.distanceTo(bestHovered)) + "m]";
            int col = isFriendly(mc, bestHovered) ? 0xFF4ADE80 : 0xFFFDBA74;
            g.drawCenteredString(mc.font, tag, bestHoverSx, bestHoverSy - bestHoverHalf - 11, col);
        }

        // 临时方块锁定目标框
        Vec3 blockPos = TurretManualClientHandler.getTempBlockTargetPos();
        if (blockPos != null && lockedId == -1) {
            if (projectToScreen(blockPos, camPos, forward, up, left, tanHalf, aspect, sw, sh, PROJ_OUT)) {
                int sx = PROJ_OUT[0], sy = PROJ_OUT[1];
                int half = 5;
                g.renderOutline(sx - half, sy - half, half * 2, half * 2, 0xFF22D3EE);
                drawLockInwardArrows(g, sx, sy, half, lockProg);
                int distM = (int) Math.round(turret.position().distanceTo(blockPos));
                g.drawCenteredString(mc.font, "[" + distM + "m]", sx, sy - half - 11, 0xFF67E8F9);
            }
        }

        return bestHovered;
    }

    /** 锁定中：在目标框四周绘制 4 个由外向里收缩的三角形箭头。 */
    private static void drawLockInwardArrows(GuiGraphics g, int sx, int sy, int half, float progress) {
        int col = progress >= 0.99F ? 0xFF4ADE80 : 0xFFFACC15;
        int offset = half + 2 + Math.round((1.0F - Mth.clamp(progress, 0.0F, 1.0F)) * 18.0F);
        // 上箭头（尖朝下）
        for (int i = 0; i < 4; i++) {
            g.fill(sx - i, sy - offset - i, sx + i + 1, sy - offset - i + 1, col);
        }
        // 下箭头（尖朝上）
        for (int i = 0; i < 4; i++) {
            g.fill(sx - i, sy + offset + i, sx + i + 1, sy + offset + i + 1, col);
        }
        // 左箭头（尖朝右）
        for (int i = 0; i < 4; i++) {
            g.fill(sx - offset - i, sy - i, sx - offset - i + 1, sy + i + 1, col);
        }
        // 右箭头（尖朝左）
        for (int i = 0; i < 4; i++) {
            g.fill(sx + offset + i, sy - i, sx + offset + i + 1, sy + i + 1, col);
        }
    }

    private static void drawDiamondOutline(GuiGraphics g, int cx, int cy, int r, int col) {
        for (int i = 0; i <= r; i++) {
            g.fill(cx + i, cy - (r - i), cx + i + 1, cy - (r - i) + 1, col);
            g.fill(cx - i, cy - (r - i), cx - i + 1, cy - (r - i) + 1, col);
            g.fill(cx + i, cy + (r - i), cx + i + 1, cy + (r - i) + 1, col);
            g.fill(cx - i, cy + (r - i), cx - i + 1, cy + (r - i) + 1, col);
        }
    }

    private static boolean isFriendly(Minecraft mc, LivingEntity e) {
        if (e instanceof Player) return true;
        if (mc.player != null && e.isAlliedTo(mc.player)) return true;
        if (e instanceof OwnableEntity own && mc.player != null && mc.player.getUUID().equals(own.getOwnerUUID())) {
            return true;
        }
        return false;
    }

    private static boolean isAirUnit(LivingEntity e) {
        if (e instanceof FlyingMob || e instanceof FlyingAnimal || e instanceof Bat) return true;
        if (e.isNoGravity()) return true;
        if (!e.onGround() && !e.isInWater()) {
            long now = e.level().getGameTime();
            int id = e.getId();
            Long prev = AIR_CACHE_TICK.get(id);
            if (prev != null && now >= prev && now - prev < 5L) {
                return Boolean.TRUE.equals(AIR_CACHE_VAL.get(id));
            }
            var below = e.level().clip(new ClipContext(
                    e.position(), e.position().add(0, -2.6D, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
            boolean air = below.getType() == HitResult.Type.MISS;
            AIR_CACHE_TICK.put(id, now);
            AIR_CACHE_VAL.put(id, air);
            return air;
        }
        return false;
    }

    private static boolean projectToScreen(Vec3 worldPos, Vec3 camPos, Vec3 forward, Vec3 up, Vec3 left,
                                           double tanHalfFov, double aspect, int sw, int sh, int[] out) {
        Vec3 rel = worldPos.subtract(camPos);
        double z = rel.dot(forward);
        if (z <= 0.5D) return false;
        double ndcX = (-rel.dot(left)) / (z * tanHalfFov * aspect);
        double ndcY = (rel.dot(up)) / (z * tanHalfFov);
        if (Math.abs(ndcX) > 1.05D || Math.abs(ndcY) > 1.05D) return false;
        out[0] = (int) ((ndcX * 0.5D + 0.5D) * sw);
        out[1] = (int) ((0.5D - ndcY * 0.5D) * sh);
        out[2] = (int) (z * 100.0D);
        return true;
    }

    private static void renderThermalWallTargets(Minecraft mc, GuiGraphics g, AbstractTurretEntity turret,
                                                 int sw, int sh) {
        if (mc.level == null) return;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vec3 forward = new Vec3(cam.getLookVector());
        Vec3 up = new Vec3(cam.getUpVector());
        Vec3 left = new Vec3(cam.getLeftVector());
        double fovRad = Math.toRadians(mc.options.fov().get() * (1.0 - 0.58 * TurretManualClientHandler.getZoomBlend()));
        double tanHalfFov = Math.tan(fovRad * 0.5);
        double aspect = (double) sw / Math.max(1, sh);

        long nowTick = mc.level.getGameTime();
        if (nowTick - lastCachePruneTick > 100L || nowTick < lastCachePruneTick) {
            lastCachePruneTick = nowTick;
            THERMAL_CACHE_TICK.clear();
            THERMAL_CACHE_VAL.clear();
            AIR_CACHE_TICK.clear();
            AIR_CACHE_VAL.clear();
        }
        double maxDistSqr = 72.0D * 72.0D;
        for (LivingEntity e : getCachedNearbyEntities(mc, turret)) {
            if (!e.isAlive() || e.distanceToSqr(turret) > maxDistSqr) continue;
            Vec3 tgtCenter = e.getBoundingBox().getCenter();
            // 先做视锥投影裁剪，屏幕外/身后的实体直接跳过，避免无意义的 2 次方块射线检测
            if (!projectToScreen(tgtCenter, camPos, forward, up, left, tanHalfFov, aspect, sw, sh, PROJ_OUT)) continue;
            int eid = e.getId();
            Long prev = THERMAL_CACHE_TICK.get(eid);
            boolean occluded;
            if (prev != null && nowTick >= prev && nowTick - prev < 4L) {
                occluded = Boolean.TRUE.equals(THERMAL_CACHE_VAL.get(eid));
            } else {
                occluded = isOccludedBySingleWall(mc, camPos, tgtCenter);
                THERMAL_CACHE_TICK.put(eid, nowTick);
                THERMAL_CACHE_VAL.put(eid, occluded);
            }
            if (!occluded) continue;
            int boxHalf = Mth.clamp((int) Math.round(104.0D / Math.max(1.0D, PROJ_OUT[2] / 100.0D)), 4, 12);
            g.renderOutline(PROJ_OUT[0] - boxHalf, PROJ_OUT[1] - boxHalf, boxHalf * 2, boxHalf * 2, 0xFFEF4444);
        }
    }

    private static boolean isOccludedBySingleWall(Minecraft mc, Vec3 from, Vec3 to) {
        if (mc.level == null) return false;
        var hit1 = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        if (hit1.getType() == HitResult.Type.MISS) return false;
        Vec3 dir = to.subtract(from).normalize();
        Vec3 afterWall = hit1.getLocation().add(dir.scale(1.35D));
        if (afterWall.distanceToSqr(from) >= to.distanceToSqr(from)) return true;
        var hit2 = mc.level.clip(new ClipContext(afterWall, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        return hit2.getType() == HitResult.Type.MISS;
    }

    private static void drawWeaponBox(Minecraft mc, GuiGraphics g, int x, int y, int w, int h,
                                      boolean active, String name, String countText,
                                      int accent, boolean hasReloadRing, float reloadProg,
                                      int iconIndex) {
        g.fill(x, y, x + w, y + h, active ? 0xDD1A222D : 0x9912161E);
        g.renderOutline(x, y, w, h, active ? accent : 0xFF334155);

        int slotSize = h - 4;
        g.fill(x + 2, y + 2, x + 2 + slotSize, y + 2 + slotSize, 0x880F172A);
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        g.pose().pushPose();
        g.pose().translate(x + 3, y + 3, 0);
        float sc = (slotSize - 2) / 32.0F;
        g.pose().scale(sc, sc, 1.0F);
        int u = Mth.clamp(iconIndex, 0, 5) * 32;
        g.blit(TEX_ROCKET_ICONS, 0, 0, u, 0, 32, 32, 192, 32);
        g.pose().popPose();
        RenderSystem.disableBlend();

        int textX = x + slotSize + 6;
        g.drawString(mc.font, (active ? "▶ " : "") + name, textX, y + 3, active ? 0xFFE8EAED : 0xFF94A3B8, false);
        g.drawString(mc.font, countText, textX, y + h - 11, accent, false);
        if (hasReloadRing && reloadProg > 0.01f) {
            drawArcRing(g, x + w - 11, y + h / 2, 5, reloadProg, 0xFF4ADE80);
        }
    }

    private static void drawArcRing(GuiGraphics g, int cx, int cy, int r, float progress, int col) {
        int steps = Math.max(8, Math.round(28 * progress));
        for (int i = 0; i < steps; i++) {
            double a = -Math.PI / 2.0 + (i / 28.0) * Math.PI * 2.0;
            int px = cx + (int) Math.round(Math.cos(a) * r);
            int py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 2, py + 2, col);
        }
    }

    private static void renderLookAtStatusCard(Minecraft mc, GuiGraphics graphics, AbstractTurretEntity turret,
                                               int screenWidth, int screenHeight) {
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        int x = cx + OFFSET_X;
        int y = cy + OFFSET_Y;

        graphics.fill(x - 4, y - 4, x + BAR_W + 6, y + 70, 0x99000000);
        graphics.renderOutline(x - 4, y - 4, BAR_W + 10, 74, 0xFF55606E);

        float hp = Mth.clamp(turret.getHealthRatio(), 0.0F, 1.0F);
        int hpColor = hp > 0.5F ? 0xFF66BB6A : (hp > 0.25F ? 0xFFFFB300 : 0xFFFF5252);
        drawBar(graphics, x, y, hp, hpColor, 0xFF402028);
        graphics.drawString(mc.font, Component.translatable("fib_mod.turret.hud.hp", (int) (hp * 100)),
                x, y + BAR_H + 2, hpColor, true);

        float e = Mth.clamp(turret.getEnergyRatio(), 0.0F, 1.0F);
        int energyColor = e > 0.5F ? 0xFF4FC3F7 : (e > 0.2F ? 0xFFFFB300 : 0xFFFF5252);
        int ey = y + BAR_H + 13;
        drawBar(graphics, x, ey, e, energyColor, 0xFF203040);
        graphics.drawString(mc.font, Component.translatable("fib_mod.turret.hud.energy", (int) (e * 100)),
                x, ey + BAR_H + 2, energyColor, true);

        float maxHeat = Math.max(1.0F, turret.maxHeat());
        float h = Mth.clamp(turret.getHeat() / maxHeat, 0.0F, 1.0F);
        int heatColor = turret.isOverheatedLocked() ? 0xFFFF1744 : (h > 0.8F ? 0xFFFF5252 : (h > 0.5F ? 0xFFFFB300 : 0xFF66BB6A));
        int hy = ey + BAR_H + 13;
        drawBar(graphics, x, hy, h, heatColor, 0xFF203040);
        String heatText = Component.translatable("fib_mod.turret.hud.heat",
                (int) (h * 100), String.format("%.0f", turret.getHeat()), String.format("%.0f", maxHeat)).getString();
        if (turret.isOverheatedLocked()) {
            heatText += " " + Component.translatable("fib_mod.turret.hud.overheat_locked").getString();
        }
        graphics.drawString(mc.font, heatText, x, hy + BAR_H + 2, heatColor, true);

        TurretState state = turret.getState();
        TurretWeaponId weapon = turret.getWeaponId();
        String stateName = Component.translatable("fib_mod.turret.state." + state.name().toLowerCase()).getString();
        int stateColor = switch (state) {
            case OFFLINE -> 0xFF888888;
            case IDLE -> 0xFF9E9E9E;
            case TRACK -> 0xFF64B5F6;
            case AIM -> 0xFFFFD54F;
            case ENGAGE -> 0xFFFF5252;
            case COOLDOWN -> 0xFFFF8A65;
        };
        int sy = hy + BAR_H + 22;
        graphics.drawString(mc.font, stateName + " · " + turret.hudWeaponLabel(), x, sy, stateColor, true);

        int ammo = turret.syncedAmmoCount();
        int ay = sy + 10;
        int ammoColor = ammo > 0 ? 0xFFB0BEC5 : 0xFFFF5252;
        String ammoText = ammo >= Integer.MAX_VALUE / 2
                ? Component.translatable("fib_mod.turret.hud.ammo_inf").getString()
                : Component.translatable("fib_mod.turret.hud.ammo", ammo).getString();
        String hint = turret.syncedAmmoLabel();
        if (hint == null || hint.isEmpty()) hint = weapon.getAmmoHint();
        if (hint != null && !"—".equals(hint)) ammoText += "  [" + hint + "]";
        graphics.drawString(mc.font, ammoText, x, ay, ammoColor, true);
    }

    private static void drawBar(GuiGraphics graphics, int x, int y, float ratio, int fillColor, int backColor) {
        graphics.fill(x, y, x + BAR_W, y + BAR_H, backColor);
        int w = (int) (BAR_W * Mth.clamp(ratio, 0.0F, 1.0F));
        if (w > 0) graphics.fill(x, y, x + w, y + BAR_H, fillColor);
        graphics.renderOutline(x, y, BAR_W, BAR_H, 0x66000000);
    }

    private static AbstractTurretEntity pickTurret(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult ehr && ehr.getEntity() instanceof AbstractTurretEntity t) {
            return t;
        }
        Entity view = mc.getCameraEntity();
        if (view == null) return null;
        var eye = view.getEyePosition(1.0F);
        var look = view.getViewVector(1.0F).normalize().scale(20.0D);
        var box = view.getBoundingBox().expandTowards(look).inflate(1.0D);
        AbstractTurretEntity best = null;
        double bestDot = 0.995D;
        for (AbstractTurretEntity t : mc.level.getEntitiesOfClass(AbstractTurretEntity.class, box)) {
            var to = t.position().add(0, 0.8, 0).subtract(eye);
            if (to.lengthSqr() < 1e-6) continue;
            double dot = to.normalize().dot(view.getViewVector(1.0F).normalize());
            if (dot > bestDot) {
                bestDot = dot;
                best = t;
            }
        }
        return best;
    }
}
