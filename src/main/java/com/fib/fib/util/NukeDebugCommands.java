package com.fib.fib.util;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.NukeEntity;
import com.fib.fib.miscellaneous.nuke.CallerLockManager;
import com.fib.fib.miscellaneous.nuke.CallerLog;
import com.fib.fib.miscellaneous.nuke.FalloutSavedData;
import com.fib.fib.miscellaneous.nuke.NukeExplosion;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 开发者调试命令。
 *
 * <p>全部挂在 {@code /fibnuke} 下，需要 OP（权限等级 2）。</p>
 *
 * <pre>
 *   /fibnuke boom [pos] [force]      立刻在指定坐标（默认脚下）引爆，force 跳过保险
 *   /fibnuke drop [pos] [height]     在坐标上方生成一颗核弹实体（可控高度）
 *   /fibnuke countdown [seconds]     直接把「倒计时」设为指定秒数后起爆
 *   /fibnuke lock                    立即完成锁定（跳过 5 秒长按）
 *   /fibnuke fallout list            列出当前维度的辐射尘区域
 *   /fibnuke fallout add [pos]       手动添加一个辐射尘区域（方便看视觉）
 *   /fibnuke fallout clear           清空当前维度的辐射尘区域
 *   /fibnuke fallout time <ticks>    把所有区域的起始时间往前推，模拟时间流逝
 *   /fibnuke queue                   查看方块队列还剩多少个待处理
 *   /fibnuke settime <ticks>         把当前区域已流失时间设为 ticks（测试 6 天衰减 / 10 天过期）
 * </pre>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class NukeDebugCommands {

    /** 防止误触：默认命令需要额外确认参数才能真的炸。 */
    private static final int OP_LEVEL = 2;

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("fibnuke")
                .requires(src -> src.hasPermission(OP_LEVEL))

                // ---------------- 立刻引爆 ----------------
                .then(Commands.literal("boom")
                        .executes(ctx -> boom(ctx.getSource(), null, 0))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> boom(ctx.getSource(),
                                        BlockPosArgument.getBlockPos(ctx, "pos"), 0))
                                .then(Commands.argument("countdown", IntegerArgumentType.integer(0, 600))
                                        .executes(ctx -> boom(ctx.getSource(),
                                                BlockPosArgument.getBlockPos(ctx, "pos"),
                                                IntegerArgumentType.getInteger(ctx, "countdown"))))))

                // ---------------- 生成核弹实体 ----------------
                .then(Commands.literal("drop")
                        .executes(ctx -> drop(ctx.getSource(), null, 60))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> drop(ctx.getSource(),
                                        BlockPosArgument.getBlockPos(ctx, "pos"), 60))
                                .then(Commands.argument("height", IntegerArgumentType.integer(10, 400))
                                        .executes(ctx -> drop(ctx.getSource(),
                                                BlockPosArgument.getBlockPos(ctx, "pos"),
                                                IntegerArgumentType.getInteger(ctx, "height"))))))

                // ---------------- 倒计时 ----------------
                .then(Commands.literal("countdown")
                        .executes(ctx -> countdown(ctx.getSource(), 10))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                .executes(ctx -> countdown(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "seconds")))))

                // ---------------- 立即完成锁定 ----------------
                .then(Commands.literal("lock")
                        .executes(ctx -> forceLock(ctx.getSource())))

                // ---------------- 辐射尘 ----------------
                .then(Commands.literal("fallout")
                        .then(Commands.literal("list").executes(ctx -> falloutList(ctx.getSource())))
                        .then(Commands.literal("add")
                                .executes(ctx -> falloutAdd(ctx.getSource(), null))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> falloutAdd(ctx.getSource(),
                                                BlockPosArgument.getBlockPos(ctx, "pos")))))
                        .then(Commands.literal("clear").executes(ctx -> falloutClear(ctx.getSource())))
                        .then(Commands.literal("time")
                                .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                        .executes(ctx -> falloutTime(ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "ticks"))))))

                // ---------------- 队列状态 ----------------
                .then(Commands.literal("queue").executes(ctx -> queueStatus(ctx.getSource())))

                // ---------------- 调试开关 ----------------
                .then(Commands.literal("debug")
                        .then(Commands.argument("on", BoolArgumentType.bool())
                                .executes(ctx -> debugToggle(ctx.getSource(),
                                        BoolArgumentType.getBool(ctx, "on")))))

                // ---------------- 核爆是否致盲 ----------------
                .then(Commands.literal("blindness")
                        .executes(ctx -> blindnessQuery(ctx.getSource()))
                        .then(Commands.argument("on", BoolArgumentType.bool())
                                .executes(ctx -> blindnessToggle(ctx.getSource(),
                                        BoolArgumentType.getBool(ctx, "on")))))

                // ---------------- 辐射区迷雾开关 ----------------
                .then(Commands.literal("fog")
                        .executes(ctx -> fogQuery(ctx.getSource()))
                        .then(Commands.argument("on", BoolArgumentType.bool())
                                .executes(ctx -> fogToggle(ctx.getSource(),
                                        BoolArgumentType.getBool(ctx, "on")))))

                // ---------------- 呼叫器诊断 ----------------
                .then(Commands.literal("caller")
                        .executes(ctx -> callerSnapshot(ctx.getSource())))

                // ---------------- 惰性核弹：只展示模型，不爆炸 ----------------
                .then(Commands.literal("inert")
                        .executes(ctx -> inertSpawn(ctx.getSource(), 4))
                        .then(Commands.argument("distance", IntegerArgumentType.integer(2, 32))
                                .executes(ctx -> inertSpawn(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "distance"))))
                        .then(Commands.literal("off").executes(ctx -> inertClear(ctx.getSource()))))

                // ---------------- 单独测试视觉特效 ----------------
                .then(Commands.literal("fx")
                        .then(Commands.literal("mushroom")
                                .executes(ctx -> fxOnly(ctx.getSource(), FX_MUSHROOM, null))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> fxOnly(ctx.getSource(), FX_MUSHROOM,
                                                BlockPosArgument.getBlockPos(ctx, "pos")))))
                        .then(Commands.literal("shockwave")
                                .executes(ctx -> fxOnly(ctx.getSource(), FX_SHOCKWAVE, null))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> fxOnly(ctx.getSource(), FX_SHOCKWAVE,
                                                BlockPosArgument.getBlockPos(ctx, "pos")))))
                        .then(Commands.literal("both")
                                .executes(ctx -> fxOnly(ctx.getSource(), FX_BOTH, null))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> fxOnly(ctx.getSource(), FX_BOTH,
                                                BlockPosArgument.getBlockPos(ctx, "pos"))))))
        );
    }

    // ==================================================================
    // 特效测试
    // ==================================================================

    private static final int FX_MUSHROOM = 1;
    private static final int FX_SHOCKWAVE = 2;
    private static final int FX_BOTH = 3;

    /**
     * 只生成视觉特效，不做任何爆炸结算。
     *
     * <p>实现方式是伪造一个「闪光包」发给附近玩家——客户端收到后
     * 就会照常播放白屏、蘑菇云、冲击波。这样调试特效时不会毁地形，
     * 也不会触发伤害与辐射。</p>
     *
     * <p>{@code what} 决定发哪个（其实客户端两者都播），这里通过 intensity
     * 与自定义标记来区分调用意图，便于以后扩展。</p>
     */
    private static int fxOnly(CommandSourceStack src, int what, BlockPos pos) {
        ServerLevel level = src.getLevel();
        Vec3 center = pos != null
                ? new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D)
                : src.getPosition();

        boolean spawnMushroom = (what & FX_MUSHROOM) != 0;
        boolean spawnShockwave = (what & FX_SHOCKWAVE) != 0;
        int sent = 0;
        for (ServerPlayer player : level.players()) {
            double dist = player.position().distanceTo(center);
            if (dist > com.fib.fib.miscellaneous.nuke.NukeExplosion.FLASH_BROADCAST_RANGE) {
                continue;
            }
            boolean visible = true;
            com.fib.fib.network.ModMessages.sendToPlayer(
                    new com.fib.fib.network.packet.NukeFlashPacket(
                            center, 1.0F, visible, dist, spawnMushroom, spawnShockwave),
                    player);
            sent++;
        }

        String name = switch (what) {
            case FX_MUSHROOM -> "蘑菇云";
            case FX_SHOCKWAVE -> "冲击波";
            default -> "蘑菇云 + 冲击波";
        };
        reply(src, "已在 %s 生成%s，通知了 %d 名玩家（不做任何实际破坏）", fmt(center), name, sent);
        return 1;
    }

    // ==================================================================
    // 实现
    // ==================================================================

    private static int boom(CommandSourceStack src, BlockPos pos, int countdownSeconds) {
        ServerLevel level = src.getLevel();
        Vec3 center;
        if (pos != null) {
            center = new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        } else {
            center = src.getPosition();
        }

        if (countdownSeconds > 0) {
            NukeExplosion.detonateLater(level, center, countdownSeconds * 20);
            reply(src, "核爆将在 %d 秒后引爆：%s", countdownSeconds, fmt(center));
        } else {
            NukeExplosion.detonate(level, center, src.getPlayer());
            reply(src, "已引爆：%s", fmt(center));
        }
        return 1;
    }

    private static int drop(CommandSourceStack src, BlockPos pos, int height) {
        ServerLevel level = src.getLevel();
        BlockPos target = pos != null ? pos : BlockPos.containing(src.getPosition());
        Vec3 spawn = new Vec3(target.getX() + 0.5D,
                target.getY() + 1.0D + height, target.getZ() + 0.5D);

        NukeEntity nuke = new NukeEntity(level, target, src.getPlayer());
        nuke.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
        level.addFreshEntity(nuke);

        reply(src, "核弹已生成于 %s（目标 %s，高度 +%d）", fmt(spawn), fmt(target), height);
        return 1;
    }

    private static int countdown(CommandSourceStack src, int seconds) {
        ServerLevel level = src.getLevel();
        Vec3 center = src.getPosition();
        NukeExplosion.detonateLater(level, center, seconds * 20);
        reply(src, "倒计时 %d 秒，爆心 %s", seconds, fmt(center));
        return 1;
    }

    private static int forceLock(CommandSourceStack src) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            replyErr(src, "该命令只能由玩家执行");
            return 0;
        }
        CallerLockManager.debugForceLock(player);
        reply(src, "已跳过长按，直接完成锁定");
        return 1;
    }

    private static int falloutList(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        FalloutSavedData data = FalloutSavedData.get(level);
        long now = level.getGameTime();

        if (data.zones().isEmpty()) {
            reply(src, "当前维度没有辐射尘区域");
            return 1;
        }
        reply(src, "共 %d 个辐射尘区域（当前时间 %d）：", data.zones().size(), now);
        int i = 0;
        for (FalloutSavedData.Zone z : data.zones()) {
            final int idx = i;
            long age = now - z.startTick;
            double days = age / (double) FalloutSavedData.TICKS_PER_DAY;
            src.sendSuccess(() -> Component.literal(String.format(
                    "  #%d %s 年龄 %.2f 天 剩余强度 %.2f %s",
                    idx, fmt(z.center()), days, z.remaining(now),
                    z.isExpired(now) ? ChatFormatting.RED + "(已过期)" : "")), false);
            i++;
        }
        return i;
    }

    private static int falloutAdd(CommandSourceStack src, BlockPos pos) {
        ServerLevel level = src.getLevel();
        Vec3 center = pos != null
                ? new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D)
                : src.getPosition();
        FalloutSavedData.get(level).addZone(level, center, level.getGameTime());
        reply(src, "已添加辐射尘区域：%s", fmt(center));
        return 1;
    }

    private static int falloutClear(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        FalloutSavedData data = FalloutSavedData.get(level);
        int n = data.zones().size();
        data.zones().clear();
        data.setDirty();
        reply(src, "已清空 %d 个辐射尘区域", n);
        return 1;
    }

    private static int falloutTime(CommandSourceStack src, int ticks) {
        ServerLevel level = src.getLevel();
        FalloutSavedData data = FalloutSavedData.get(level);
        for (FalloutSavedData.Zone z : data.zones()) {
            z.startTick -= ticks;
        }
        data.setDirty();
        reply(src, "已把所有区域的时间往前推 %d tick（%.2f 天）",
                ticks, ticks / (double) FalloutSavedData.TICKS_PER_DAY);
        return 1;
    }

    private static int queueStatus(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        boolean empty = NukeExplosion.isBlockQueueEmpty(level);
        reply(src, empty ? "方块队列已清空" : "方块队列仍有待处理项");
        return 1;
    }

    private static int debugToggle(CommandSourceStack src, boolean on) {
        FIBMod.DEBUG = on;
        reply(src, "调试模式：%s", on ? "开启" : "关闭");
        return 1;
    }

    private static int blindnessQuery(CommandSourceStack src) {
        reply(src, "核爆致盲当前：%s", NukeExplosion.isBlindnessEnabled() ? "开启" : "关闭");
        return 1;
    }

    private static int blindnessToggle(CommandSourceStack src, boolean on) {
        NukeExplosion.setBlindnessEnabled(on);
        // 持久化到世界存档，重启后仍然有效
        com.fib.fib.miscellaneous.nuke.NukeSettings.get(src.getLevel()).setBlindness(on);
        reply(src, "核爆致盲已%s（已保存）", on ? "开启" : "关闭");
        return 1;
    }

    /**
     * 生成一颗「惰性核弹」：悬停在玩家前方、缓慢自转、永不爆炸。
     * 纯粹用来观察模型。
     *
     * @param distance 生成在玩家视线前方多少格
     */
    private static int inertSpawn(CommandSourceStack src, int distance) {
        ServerLevel level = src.getLevel();
        Vec3 eye = src.getPosition();
        // 用执行者朝向算前方：CommandSourceStack#getRotation 返回 Vec2(yaw, pitch)
        Vec2 rot = src.getRotation();
        Vec3 look = Vec3.directionFromRotation(rot.x, rot.y);

        Vec3 spawn = eye.add(look.scale(distance));
        NukeEntity nuke = new NukeEntity(level, BlockPos.containing(spawn), src.getPlayer());
        nuke.setInert(true);
        nuke.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
        level.addFreshEntity(nuke);

        reply(src, "已生成惰性核弹（不爆炸，缓慢自转）于 %s，距离 %d 格", fmt(spawn), distance);
        reply(src, "清除：/fibnuke inert off");
        return 1;
    }

    /** 清掉当前维度所有惰性核弹。 */
    private static int inertClear(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        int removed = 0;
        for (NukeEntity nuke : level.getEntitiesOfClass(NukeEntity.class,
                new net.minecraft.world.phys.AABB(
                        level.getWorldBorder().getMinX(), level.getMinBuildHeight(),
                        level.getWorldBorder().getMinZ(),
                        level.getWorldBorder().getMaxX(), level.getMaxBuildHeight(),
                        level.getWorldBorder().getMaxZ()),
                NukeEntity::isInert)) {
            nuke.discard();
            removed++;
        }
        reply(src, "已清除 %d 颗惰性核弹", removed);
        return 1;
    }

    // ==================================================================
    // 输出辅助
    // ==================================================================

    private static void reply(CommandSourceStack src, String format, Object... args) {
        src.sendSuccess(() -> Component.literal("[FIB] " + String.format(format, args)), true);
    }

    private static void replyErr(CommandSourceStack src, String format, Object... args) {
        src.sendFailure(Component.literal("[FIB] " + String.format(format, args)));
    }

    private static String fmt(Vec3 v) {
        return String.format("(%.1f, %.1f, %.1f)", v.x, v.y, v.z);
    }

    private static String fmt(BlockPos p) {
        return String.format("(%d, %d, %d)", p.getX(), p.getY(), p.getZ());
    }
    // ==================================================================
    // 辐射区迷雾开关
    // ==================================================================

    private static int fogQuery(CommandSourceStack src) {
        boolean on = com.fib.fib.miscellaneous.nuke.NukeSettings.get(src.getLevel()).isFog();
        reply(src, "辐射区迷雾：%s", on ? "开启" : "关闭");
        return 1;
    }

    private static int fogToggle(CommandSourceStack src, boolean on) {
        ServerLevel level = src.getLevel();
        // 持久化到世界存档
        com.fib.fib.miscellaneous.nuke.NukeSettings.get(level).setFog(on);
        // 广播给全服所有在线玩家，使客户端立即生效
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            ServerLevel playerLevel = player.serverLevel();
            float ash = FalloutSavedData.get(playerLevel).intensityAt(
                    player.getX(), player.getZ(), playerLevel.getGameTime());
            com.fib.fib.network.ModMessages.sendToPlayer(
                    new com.fib.fib.network.packet.FalloutSyncPacket(ash, on), player);
        }
        reply(src, "辐射区迷雾已%s（已保存）", on ? "开启" : "关闭");
        return 1;
    }

    // ==================================================================
    // 呼叫器诊断
    // ==================================================================

    private static int callerSnapshot(CommandSourceStack src) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            reply(src, "该指令需要玩家执行");
            return 0;
        }
        String snap = CallerLog.snapshot(player);
        FIBMod.LOGGER.info("[Caller] 诊断快照 {}", snap);
        reply(src, "%s", snap);
        return 1;
    }
}
