package com.fib.fib.util;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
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


                // 无限弹药盒（两种 TACZ 原生类型）：
                //   /fibturret infinite        -> 万能无限盒（任何口径）
                //   /fibturret infinite all    -> 同上
                //   /fibturret infinite <id>   -> 指定口径，如 tacz:308
                .then(Commands.literal("infinite")
                        .executes(ctx -> giveInfiniteBox(ctx.getSource(), "all"))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .executes(ctx -> giveInfiniteBox(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "type")))))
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
    private static AbstractTurretEntity nearest(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        var pos = src.getPosition();
        List<AbstractTurretEntity> list = level.getEntitiesOfClass(AbstractTurretEntity.class,
                new AABB(pos, pos).inflate(64.0D));
        AbstractTurretEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (AbstractTurretEntity t : list) {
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
        AbstractTurretEntity t = nearest(src);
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
        // 过热：同时打印绝对值与按型号上限换算的百分比
        reply(src, "  过热=%.1f / %.1f (%.0f%%)  锁定=%s  自旋=%.1f",
                t.getHeat(), t.maxHeat(),
                t.getHeat() / Math.max(1.0F, t.maxHeat()) * 100.0F,
                t.isOverheatedLocked(), t.getSpinAngle());
        // 电量上限必须读实体自己的容量：地狱火是 1,000,000，
        // 旧实现写死 AbstractTurretEntity.ENERGY_CAPACITY（200,000）。
        reply(src, "  电量=%d / %d", t.getEnergyStorage().getEnergyStored(),
                t.getEnergyStorage().getMaxEnergyStored());
        reply(src, "  血量=%.1f / %.1f", t.getHealth(), t.maxHealth());
        reply(src, "  弹药槽=%d 格  可用弹药=%d 发",
                Math.max(0, t.getInventory().getSlots() - AbstractTurretEntity.SLOT_AMMO_START),
                t.ammoCount());
        reply(src, "  视锥: 半径 %.0f 半角 %.0f°  射程 %.0f..%.0f",
                w.sectorRadius, w.sectorHalfAngleDeg, w.minRange, w.damageRange);
        return 1;
    }

    private static int give(CommandSourceStack src, String weaponName) {
        AbstractTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        TurretWeaponId w = TurretWeaponId.byId(weaponName);
        ItemStack stack = new ItemStack(TurretItems.weaponItem(w).get());
        t.getInventory().setStackInSlot(AbstractTurretEntity.SLOT_WEAPON, stack);
        reply(src, "已装备 %s", w);
        return 1;
    }

    private static int power(CommandSourceStack src) {
        AbstractTurretEntity t = nearest(src);
        if (t == null) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        // 用 setEnergy 直写：receiveEnergy 会被 maxReceive=2000 截断，导致"提示已充满但只加 2000"
        // 上限读实体自己的容量 —— 地狱火是 1,000,000，写死 200,000 只能充到 20%。
        int cap = t.getEnergyStorage().getMaxEnergyStored();
        t.getEnergyStorage().setEnergy(cap);
        reply(src, "已充满电：%d / %d FE", t.getEnergyStorage().getEnergyStored(), cap);
        return 1;
    }

    /**
     * 给予无限弹药盒。
     *
     * <p>TACZ 有<b>两种</b>无限盒，用不同的 NBT 字段区分：</p>
     * <ul>
     *   <li>{@code AllTypeCreative} —— 万能盒，任何口径都能用</li>
     *   <li>{@code Creative} —— 单口径盒，只供 {@code AmmoId} 那种</li>
     * </ul>
     *
     * @param type {@code all} = 万能盒；其它字符串 = 指定弹药 id（如 {@code tacz:308}）
     */
    private static int giveInfiniteBox(CommandSourceStack src, String type) {
        var player = src.getPlayer();
        if (player == null) {
            err(src, "该指令只能由玩家执行");
            return 0;
        }

        boolean allType = "all".equalsIgnoreCase(type);
        var stack = allType
                ? com.fib.fib.miscellaneous.turret.TurretAmmoBox.makeAllTypeCreativeBox()
                : com.fib.fib.miscellaneous.turret.TurretAmmoBox.makeCreativeBox(type);

        if (stack.isEmpty()) {
            err(src, "弹药盒物品 tacz:ammo_box 不存在（TACZ 未加载？）");
            return 0;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        if (allType) {
            reply(src, "已给予万能无限弹药盒（任意口径通用）");
        } else {
            reply(src, "已给予无限弹药盒（%s）", type);
        }
        return 1;
    }

    private static int ammo(CommandSourceStack src, int count) {
        AbstractTurretEntity t = nearest(src);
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
        // 用 handler 实际槽数，不用常量：旧 18 槽存档会 Slot 18 not in valid range 崩服
        int slots = t.getInventory().getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            t.getInventory().setStackInSlot(i, template.copy());
        }
        reply(src, "已填充弹药槽 %d~%d：%s x%d",
                AbstractTurretEntity.SLOT_AMMO_START, slots - 1,
                template.getHoverName().getString(), template.getCount());
        return 1;
    }

    private static int cool(CommandSourceStack src) {
        AbstractTurretEntity t = nearest(src);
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
        AbstractTurretEntity t = nearest(src);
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
        List<AbstractTurretEntity> turrets = level.getEntitiesOfClass(AbstractTurretEntity.class,
                new AABB(pos, pos).inflate(64.0D));
        if (turrets.isEmpty()) {
            err(src, "附近 64 格内没有炮塔");
            return 0;
        }
        for (AbstractTurretEntity t : turrets) {
            TurretWeaponId w = t.getWeaponId();
            int hostiles = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    new AABB(t.position(), t.position()).inflate(w.sectorRadius),
                    e -> e instanceof net.minecraft.world.entity.monster.Enemy).size();
            reply(src, "%d %d %d: 视锥内敌对实体 %d 个，状态 %s",
                    t.getBlockX(), t.getBlockY(), t.getBlockZ(), hostiles, t.getState());
            // 地狱火额外打印转速链路，方便验证三阶段与过热
            if (t instanceof com.fib.fib.init.entity.custom.HellfireTurretEntity h) {
                reply(src, "    档位=%d  每 tick=%d 发  过热=%.2f/%.1f  导弹=%d",
                        h.getSpinStageValue(), h.getShotsPerTickCurrent(),
                        h.getHeat(), h.maxHeat(), h.getMissilePod().totalCount());
            }
        }
        return 1;
    }
}
