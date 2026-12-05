package com.fib.fib.util;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * 炮塔调试指令族 {@code /fibturret}。
 *
 * <p>规格 §8 的验收要求「进游戏实测」，没有这些指令就只能靠肉眼盯，
 * 尤其「转到位那一刻才检测」这种时序行为。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretDebugCommands {

    private static final int OP_LEVEL = 2;

    private TurretDebugCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("fibturret")
                .requires(src -> src.hasPermission(OP_LEVEL))

                // 打印最近一座炮塔的完整状态
                .then(Commands.literal("info")
                        .executes(ctx -> info(ctx.getSource())))

                // 给指定炮塔（或最近一座）装武器
                .then(Commands.literal("give")
                        .then(Commands.argument("weapon", StringArgumentType.word())
                                .executes(ctx -> give(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "weapon")))))

                // 满电
                .then(Commands.literal("power")
                        .executes(ctx -> power(ctx.getSource())))

                // 塞 64 发弹药到弹药槽
                .then(Commands.literal("ammo")
                        .executes(ctx -> ammo(ctx.getSource(), 64))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 9999))
                                .executes(ctx -> ammo(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "count")))))

                // 清空过热
                .then(Commands.literal("cool")
                        .executes(ctx -> cool(ctx.getSource())))

                // 强制把所有炮塔切到某个状态，用于观察渲染分支
                .then(Commands.literal("state")
                        .then(Commands.argument("state", StringArgumentType.word())
                                .executes(ctx -> forceState(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "state")))))

                // 统计 16 格内实体，验证探测参数
                .then(Commands.literal("scan")
                        .executes(ctx -> scan(ctx.getSource())))
        );
    }

    // ==================================================================
    // 工具
    // ==================================================================

    /** 找离命令执行者最近的炮塔。 */
    private static ModularTurretEntity nearest(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        var pos = src.getPosition();
        List<ModularTurretEntity> list = level.getEntitiesOfClass(ModularTurretEntity.class,
                new AABB(pos, pos).inflate(64.0D));
        ModularTurretEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (ModularTurretEntity t : list) {
            double d = t.position().distanceToSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = t;
            }
        }
        return best;
    }

    private static void reply(CommandSourceStack src, String fmt, Object... args) {
        src.sendSuccess(() -> Component.literal("[FIB] " + String.format(fmt, args)), false);
    }

    private static void err(CommandSourceStack src, String fmt, Object... args) {
        src.sendFailure(Component.literal("[FIB] " + String.format(fmt, args)));
    }

    // ==================================================================
    // 子命令
    // ==================================================================

    private static int info(CommandSourceStack src) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        TurretWeaponId w = t.getWeaponId();
        reply(src, "炮塔 @ %d %d %d", t.getBlockX(), t.getBlockY(), t.getBlockZ());
        reply(src, "  状态=%s  武器=%s  已装=%s",
                t.getState(), w, t.hasWeaponInSlot());
        reply(src, "  瞄准 yaw=%.1f pitch=%.1f", t.getAimYaw(), t.getAimPitch());
        reply(src, "  俯仰限位 pitch ∈ [%.1f, %.1f]（含防插地）",
                w.pitchMin, w.effectivePitchMax());
        reply(src, "  过热=%.1f  自旋=%.1f", t.getHeat(), t.getSpinAngle());
        reply(src, "  电量=%d / %d", t.getEnergyStorage().getEnergyStored(),
                ModularTurretEntity.ENERGY_CAPACITY);
        reply(src, "  视锥: 半径 %.0f 半角 %.0f°  射程 %.0f..%.0f",
                w.sectorRadius, w.sectorHalfAngleDeg, w.minRange, w.damageRange);
        return 1;
    }

    private static int give(CommandSourceStack src, String weaponName) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        TurretWeaponId w = TurretWeaponId.byId(weaponName);
        ItemStack stack = new ItemStack(TurretItems.weaponItem(w).get());
        t.getInventory().setStackInSlot(ModularTurretEntity.SLOT_WEAPON, stack);
        reply(src, "已装备 %s", w);
        return 1;
    }

    private static int power(CommandSourceStack src) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        t.getEnergyStorage().receiveEnergy(ModularTurretEntity.ENERGY_CAPACITY, false);
        reply(src, "已充满电");
        return 1;
    }

    private static int ammo(CommandSourceStack src, int count) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            err(src, "需要玩家执行（用玩家主手物品作为弹药模板）");
            return 0;
        }
        ItemStack template = player.getMainHandItem().copy();
        if (template.isEmpty()) {
            err(src, "主手需要拿着一叠弹药作为模板");
            return 0;
        }
        template.setCount(Math.min(count, template.getMaxStackSize()));
        for (int i = ModularTurretEntity.SLOT_AMMO_START;
             i < ModularTurretEntity.SLOT_AMMO_START + ModularTurretEntity.SLOT_AMMO_COUNT; i++) {
            t.getInventory().setStackInSlot(i, template.copy());
        }
        reply(src, "已填充弹药槽：%s x%d", template.getHoverName().getString(), template.getCount());
        return 1;
    }

    private static int cool(CommandSourceStack src) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        t.clearHeatForDebug();
        reply(src, "过热已清零");
        return 1;
    }

    /**
     * 强制状态。
     *
     * <p>注意这只是给渲染/调试看分支用的，下一 tick 会被状态机覆盖。</p>
     */
    private static int forceState(CommandSourceStack src, String name) {
        ModularTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        TurretState state;
        try {
            state = TurretState.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            err(src, "未知状态 %s（可选 %s）", name, java.util.Arrays.toString(TurretState.values()));
            return 0;
        }
        reply(src, "状态机每 tick 自行推进，本指令仅用于确认名称：%s", state);
        return 1;
    }

    private static int scan(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        var pos = src.getPosition();
        List<ModularTurretEntity> turrets = level.getEntitiesOfClass(ModularTurretEntity.class,
                new AABB(pos, pos).inflate(64.0D));
        if (turrets.isEmpty()) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        for (ModularTurretEntity t : turrets) {
            TurretWeaponId w = t.getWeaponId();
            int hostiles = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    new AABB(t.position(), t.position()).inflate(w.sectorRadius),
                    e -> e instanceof net.minecraft.world.entity.monster.Enemy).size();
            reply(src, "%d %d %d: 视锥内敌对实体 %d 个，状态 %s",
                    t.getBlockX(), t.getBlockY(), t.getBlockZ(), hostiles, t.getState());
        }
        return 1;
    }
}
