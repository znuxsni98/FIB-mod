package com.fib.fib.client.render.custom.turret;

import com.fib.fib.init.entity.custom.ModularTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * 炮塔状态 HUD：看向炮塔时显示电量 / 弹药 / 状态。
 *
 * <p>用准星射线找炮塔，不需要额外按键。信息放在准星右下方，
 * 和呼叫器的 HUD 错开（那个在右上）。</p>
 */
public final class TurretHudOverlay {

    public static final IGuiOverlay HUD = TurretHudOverlay::render;

    private static final int OFFSET_X = 28;
    private static final int OFFSET_Y = 8;
    private static final int BAR_W = 92;
    private static final int BAR_H = 5;

    private TurretHudOverlay() {
    }

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick,
                               int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }

        ModularTurretEntity turret = pickTurret(mc);
        if (turret == null) {
            return;
        }

        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        int x = cx + OFFSET_X;
        int y = cy + OFFSET_Y;

        // 底板
        graphics.fill(x - 4, y - 4, x + BAR_W + 6, y + 70, 0x99000000);
        graphics.renderOutline(x - 4, y - 4, BAR_W + 10, 74, 0xFF55606E);

        // ---------- 血量 ----------
        float hp = Mth.clamp(turret.getHealthRatio(), 0.0F, 1.0F);
        int hpColor = hp > 0.5F ? 0xFF66BB6A : (hp > 0.25F ? 0xFFFFB300 : 0xFFFF5252);
        drawBar(graphics, x, y, hp, hpColor, 0xFF402028);
        graphics.drawString(mc.font, String.format("血量 %d%%", (int) (hp * 100)),
                x, y + BAR_H + 2, hpColor, true);

        // ---------- 电量 ----------
        float e = Mth.clamp(turret.getEnergyRatio(), 0.0F, 1.0F);
        int energyColor = e > 0.5F ? 0xFF4FC3F7 : (e > 0.2F ? 0xFFFFB300 : 0xFFFF5252);
        int ey = y + BAR_H + 13;
        drawBar(graphics, x, ey, e, energyColor, 0xFF203040);
        graphics.drawString(mc.font, String.format("电量 %d%%", (int) (e * 100)),
                x, ey + BAR_H + 2, energyColor, true);

        // ---------- 过热 ----------
        float h = Mth.clamp(turret.getHeat() / 100.0F, 0.0F, 1.0F);
        int heatColor = h > 0.8F ? 0xFFFF5252 : (h > 0.5F ? 0xFFFFB300 : 0xFF66BB6A);
        int hy = ey + BAR_H + 13;
        drawBar(graphics, x, hy, h, heatColor, 0xFF203040);
        graphics.drawString(mc.font, String.format("过热 %d%%", (int) (h * 100)),
                x, hy + BAR_H + 2, heatColor, true);

        // ---------- 状态 + 武器 ----------
        TurretState state = turret.getState();
        TurretWeaponId weapon = turret.getWeaponId();
        String stateName = switch (state) {
            case OFFLINE -> "离线";
            case IDLE -> "待机扫视";
            case TRACK -> "跟踪";
            case AIM -> "瞄准";
            case ENGAGE -> "开火";
            case COOLDOWN -> "冷却";
        };
        int stateColor = switch (state) {
            case OFFLINE -> 0xFF888888;
            case IDLE -> 0xFF9E9E9E;
            case TRACK -> 0xFF64B5F6;
            case AIM -> 0xFFFFD54F;
            case ENGAGE -> 0xFFFF5252;
            case COOLDOWN -> 0xFFFF8A65;
        };
        int sy = hy + BAR_H + 22;
        graphics.drawString(mc.font, stateName + " · " + weapon.name(), x, sy, stateColor, true);

        // ---------- 弹药 ----------
        int ammo = turret.ammoCount();
        int ay = sy + 10;
        int ammoColor = ammo > 0 ? 0xFFB0BEC5 : 0xFFFF5252;
        String ammoText = "弹药 " + ammo;
        String hint = weapon.getAmmoHint();
        if (hint != null && !"—".equals(hint)) {
            ammoText += "  [" + hint + "]";
        }
        graphics.drawString(mc.font, ammoText, x, ay, ammoColor, true);
    }

    private static void drawBar(GuiGraphics graphics, int x, int y, float ratio,
                                int fillColor, int backColor) {
        graphics.fill(x, y, x + BAR_W, y + BAR_H, backColor);
        int w = (int) (BAR_W * Mth.clamp(ratio, 0.0F, 1.0F));
        if (w > 0) {
            graphics.fill(x, y, x + w, y + BAR_H, fillColor);
        }
        graphics.renderOutline(x, y, BAR_W, BAR_H, 0x66000000);
    }

    /** 准星射线找一个炮塔（20 格内）。 */
    private static ModularTurretEntity pickTurret(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult ehr && ehr.getEntity() instanceof ModularTurretEntity t) {
            return t;
        }
        // 兜底：找准星指向方向上最近的炮塔
        Entity view = mc.getCameraEntity();
        if (view == null) {
            return null;
        }
        var eye = view.getEyePosition(1.0F);
        var look = view.getViewVector(1.0F).normalize().scale(20.0D);
        var box = view.getBoundingBox().expandTowards(look).inflate(1.0D);
        ModularTurretEntity best = null;
        double bestDot = 0.995D;
        for (ModularTurretEntity t : mc.level.getEntitiesOfClass(ModularTurretEntity.class, box)) {
            var to = t.position().add(0, 0.8, 0).subtract(eye);
            if (to.lengthSqr() < 1e-6) {
                continue;
            }
            double dot = to.normalize().dot(view.getViewVector(1.0F).normalize());
            if (dot > bestDot) {
                bestDot = dot;
                best = t;
            }
        }
        return best;
    }
}
