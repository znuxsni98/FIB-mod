package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/**
 * 炮塔 Create 工程师护目镜提示构建组件。
 */
public final class TurretGoggleFormatter {

    private TurretGoggleFormatter() {
    }

    public static boolean addToGoggleTooltip(AbstractTurretEntity turret,
                                             List<Component> tooltip,
                                             boolean isPlayerSneaking) {
        TurretWeaponId w = turret.getWeaponId();
        boolean hasWeapon = turret.hasWeaponInSlot();

        // ---------- 标题 ----------
        tooltip.add(Component.literal(turret.turretDisplayNamePublic()).withStyle(ChatFormatting.GOLD));

        // ---------- 状态 ----------
        TurretState st = turret.getState();
        String stateName;
        ChatFormatting stateColor;
        switch (st) {
            case OFFLINE -> { stateName = "离线"; stateColor = ChatFormatting.DARK_GRAY; }
            case IDLE -> { stateName = "待机扫视"; stateColor = ChatFormatting.GRAY; }
            case TRACK -> { stateName = "跟踪"; stateColor = ChatFormatting.AQUA; }
            case AIM -> { stateName = "瞄准"; stateColor = ChatFormatting.YELLOW; }
            case ENGAGE -> { stateName = "开火"; stateColor = ChatFormatting.RED; }
            default -> { stateName = "冷却"; stateColor = ChatFormatting.GOLD; }
        }
        tooltip.add(line("状态：", stateName, stateColor));

        // ---------- 武器 ----------
        tooltip.add(line("武器：", turret.weaponSummaryPublic(w, hasWeapon),
                hasWeapon ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY));

        // ---------- 电量 ----------
        int capacity = turret.energyCapacityPublic();
        int percent = (int) (turret.getEnergyRatio() * 100.0F);
        int stored = (int) (turret.getEnergyRatio() * capacity);
        ChatFormatting eColor = percent > 50
                ? ChatFormatting.GREEN
                : (percent > 20 ? ChatFormatting.YELLOW : ChatFormatting.RED);
        tooltip.add(line("电量：", percent + "% （" + stored + " / " + capacity + " FE）", eColor));

        // ---------- 弹药 ----------
        int ammo = turret.syncedAmmoCount();
        MutableComponent ammoLine = Component.literal("  弹药：")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(ammo + " 发")
                        .withStyle(ammo > 0 ? ChatFormatting.WHITE : ChatFormatting.RED));
        String hint = w.getAmmoHint();
        if (hint != null && !"—".equals(hint)) {
            ammoLine.append(Component.literal("  [" + hint + "]").withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(ammoLine);

        // ---------- 过热 ----------
        float heat = turret.getHeat();
        if (heat > 0.5F) {
            float pct = heat / Math.max(1.0F, turret.maxHeat()) * 100.0F;
            tooltip.add(line("过热：", String.format("%.0f%%", pct),
                    pct > 80 ? ChatFormatting.RED : ChatFormatting.YELLOW));
        }

        // ---------- 潜行时显示更多 ----------
        if (isPlayerSneaking) {
            tooltip.add(Component.literal("  瞄准 yaw="
                            + String.format("%.1f", turret.getAimYaw())
                            + "°  pitch=" + String.format("%.1f", turret.getAimPitch()) + "°")
                    .withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.literal("  视锥 "
                            + (int) w.sectorRadius + " 格 / ±" + (int) w.sectorHalfAngleDeg + "°"
                            + "   射程 " + (int) w.minRange + "~" + (int) w.damageRange)
                    .withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.literal("  俯仰 "
                            + String.format("%.1f", w.pitchMin) + "° ~ "
                            + String.format("%.1f", w.effectivePitchMax()) + "°")
                    .withStyle(ChatFormatting.DARK_GRAY));
            LivingEntity target = turret.getTargetEntity();
            if (target != null) {
                tooltip.add(Component.literal("  目标："
                                + target.getName().getString()
                                + "  " + String.format("%.1f", turret.distanceTo(target)) + " 格")
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }

        return true;
    }

    private static MutableComponent line(String label, String value, ChatFormatting color) {
        return Component.literal("  " + label)
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(value).withStyle(color));
    }
}
