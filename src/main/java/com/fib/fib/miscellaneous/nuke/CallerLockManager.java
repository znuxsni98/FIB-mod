package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.NukeEntity;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.CallerLockSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 呼叫器的「长按锁定 → 倒计时 → 核弹下落」状态机（服务端权威）。
 *
 * <p>时间轴：</p>
 * <pre>
 *   按住右键 ──5 秒──▶ 锁定坐标 ──180 秒──▶ 爆心上方 400 格生成核弹
 *                                              │
 *                                        自由下落，距目标 10 格时爆炸
 * </pre>
 *
 * <p>锁定坐标由客户端算出后通过 {@link com.fib.fib.network.packet.CallerTargetPacket} 上报，
 * 服务端只做「距离校验 + 方块存在校验」。</p>
 */
public final class CallerLockManager {

    /** 长按满多少 tick 完成锁定（5 秒）。 */
    public static final int LOCK_TICKS = 100;
    /** 锁定完成后到核弹生成的等待时间（3 分钟）。 */
    public static final int COUNTDOWN_TICKS = 3 * 60 * 20;
    /** 核弹生成高度：目标上方 400 格。 */
    public static final int SPAWN_HEIGHT_ABOVE = 400;
    /** 爆炸高度上限：地表以上 320 格。 */
    public static final int MAX_BLAST_HEIGHT = 320;
    /** 允许锁定的最大距离。 */
    public static final double MAX_LOCK_DISTANCE = 384.0D;

    /**
     * 每个玩家一份「正在进行的锁定」状态。
     *
     * <p><b>只描述锁定过程，不描述倒计时</b>。</p>
     *
     * <p>早期版本在这里也存 {@code lockCompleteTick}，导致「倒计时」和「再次锁定」
     * 共用同一份状态、互相阻断：一旦进入倒计时，{@code onPress} 就直接 return，
     * 玩家再也发不起第二发；而倒计时分支每 10 tick 又把 HUD 进度清零，
     * 表现变成「第二次锁定只能涨到 10 左右」。</p>
     *
     * <p>现在倒计时完全从 {@link #PENDING} 表派生（见 {@link #remainingFor}），
     * 锁定状态与倒计时彻底解耦，可以边等倒计时边锁下一个目标。</p>
     */
    public static final class State {
        public int holdTicks;
        public boolean locking;
        public BlockPos target;
        /** 爆炸高度：相对地表多少格（0~320）。 */
        public int blastHeight = 0;

        public void reset() {
            holdTicks = 0;
            locking = false;
            target = null;
            blastHeight = 0;
        }
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    private CallerLockManager() {
    }

    /** 供诊断用：读取玩家状态（可能为 null）。 */
    public static State stateOf(net.minecraft.server.level.ServerPlayer player) {
        return STATES.get(player.getUUID());
    }

    /** 供诊断用：该玩家还有几个待投放核弹。 */
    public static int pendingCountFor(net.minecraft.server.level.ServerPlayer player) {
        int n = 0;
        for (PendingStrike strike : PENDING.values()) {
            if (strike.ownerName != null && strike.ownerName.equals(player.getGameProfile().getName())) {
                n++;
            }
        }
        return n;
    }

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), k -> new State());
    }

    /** 玩家手里是否拿着呼叫器。 */
    public static boolean holdingCaller(ServerPlayer player) {
        return player.getMainHandItem().is(ModItems.NUKE_CALLER.get())
                || player.getOffhandItem().is(ModItems.NUKE_CALLER.get());
    }

    // ==================================================================
    // 输入
    // ==================================================================

    /**
     * 开始长按右键。
     *
     * <p><b>必须是幂等的</b>。原版 {@code Item.use()} 返回 PASS 后，客户端会
     * 每一 tick 重发一次 {@code ServerboundUseItemPacket}，服务端就每 tick 调一次
     * {@code use()} → 这里。如果每次都把 {@code holdTicks} 清零，
     * 进度就永远停在 0～1，表现为「按住右键完全没反应」——
     * 这正是之前日志里每秒出现 6 次 {@code onPress OK} 的原因。</p>
     *
     * <p>因此：只有在「尚未锁定」时才真正开始；已经在锁定中的重复按下直接忽略。</p>
     */
    public static void onPress(ServerPlayer player) {
        if (!holdingCaller(player)) {
            return;
        }
        State st = state(player);

        // 已在锁定中：这是一次重复的 use()，保持现状（不清零！）
        if (st.locking) {
            return;
        }

        st.holdTicks = 0;
        st.locking = true;
        st.target = null;
        CallerLog.log("onPress：{} 开始锁定", player.getGameProfile().getName());
    }

    /**
     * 松开右键：进度不足 5 秒则整个取消。
     *
     * <p>同样必须幂等——客户端也可能重复发包。</p>
     */
    public static void onRelease(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st == null || !st.locking) {
            return;
        }
        if (st.holdTicks < LOCK_TICKS) {
            CallerLog.log("onRelease 取消：{} 只按了 {} / {} tick",
                    player.getGameProfile().getName(), st.holdTicks, LOCK_TICKS);
            st.reset();
            sync(player, 0, false, -1);
        } else {
            CallerLog.log("onRelease：{} 已满 {} tick，保留锁定", player.getGameProfile().getName(), st.holdTicks);
        }
    }

    /** 完全取消（切换物品、退出自由视角、死亡等）。 */
    public static void onCancel(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st == null) {
            return;
        }
        st.reset();
        sync(player, 0, false, -1);
    }

    /** 客户端上报了鼠标指向的方块。 */
    public static void onTargetSubmitted(ServerPlayer player, BlockPos pos, int blastHeight) {
        if (!holdingCaller(player)) {
            return;
        }
        State st = state(player);
        if (!st.locking) {
            return;
        }
        // 在任何提前返回之前同步爆炸高度，避免空气格回退等分支漏更新
        st.blastHeight = Math.max(0, Math.min(MAX_BLAST_HEIGHT, blastHeight));
        // 距离校验：按玩家到目标方块的水平距离算，放宽到 MAX_LOCK_DISTANCE
        double dx = pos.getX() + 0.5D - player.getX();
        double dz = pos.getZ() + 0.5D - player.getZ();
        if (Math.sqrt(dx * dx + dz * dz) > MAX_LOCK_DISTANCE) {
            player.displayClientMessage(Component.translatable("fib_mod.caller.too_far"), true);
            return;
        }
        // 方块存在校验：「指针指向的地方没有东西则不触发进度条和后续事件」，禁止触发未加载区块同步加载
        ServerLevel level = (ServerLevel) player.level();
        if (!level.isLoaded(pos)) {
            player.displayClientMessage(Component.translatable("fib_mod.caller.no_target"), true);
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            // 客户端偶尔会给出空气格（例如打到液体表面）：向下补一格再试
            BlockPos below = pos.below();
            if (level.isLoaded(below) && !level.getBlockState(below).isAir()) {
                st.target = below.immutable();
                return;
            }
            player.displayClientMessage(Component.translatable("fib_mod.caller.no_target"), true);
            return;
        }
        st.target = pos.immutable();
    }

    // ==================================================================
    // 每 tick 推进
    // ==================================================================

    /** 由服务端 tick 驱动（每 tick 调用一次）。 */
    public static void tick(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st == null) {
            return;
        }
        long now = player.level().getGameTime();

        // ---------- 1. 倒计时（从 PENDING 派生，与锁定互不干扰） ----------
        // 只取「最早的那一颗」作为 HUD 显示对象；玩家可以继续锁下一个目标。
        long remain = remainingFor(player, now);
        if (remain > 0) {
            if (remain % 10 == 0) {
                // 关键：progress 传 0 且 locking=false，但**不清空当前正在进行的锁定**
                sync(player, 0, st.locking, (int) remain);
            }
            if (remain % 600 == 0) {
                player.displayClientMessage(Component.translatable("fib_mod.caller.countdown",
                        remain / 20), true);
            }
        } else if (st.locking) {
            // 没有倒计时但正在锁定：只推进锁定进度
            sync(player, Math.min(100, st.holdTicks * 100 / LOCK_TICKS), true, -1);
        }

        // ---------- 2. 锁定中：累计长按时长 ----------
        if (st.locking) {
            if (st.target != null) {
                st.holdTicks++;
            }
            int progress = Math.min(100, st.holdTicks * 100 / LOCK_TICKS);

            // 有倒计时时不要把 progress 覆盖成 0（否则玩家看到进度条倒退）
            if (remain > 0) {
                sync(player, progress, true, (int) remain);
            }

            if (st.holdTicks >= LOCK_TICKS && st.target != null) {
                BlockPos target = st.target;
                long launchAt = now + COUNTDOWN_TICKS;
                registerPending(player, target, launchAt, st.blastHeight);
                player.displayClientMessage(Component.translatable("fib_mod.caller.locked",
                        target.getX(), target.getY(), target.getZ()), false);
                FIBMod.LOGGER.info("[FIBMod] {} 锁定核爆坐标 {} ({})", player.getGameProfile().getName(),
                        target, player.level().dimension().location());

                // 锁定完成后复位，允许立刻锁下一个
                st.reset();
                sync(player, 0, false, COUNTDOWN_TICKS);
            }
            return;
        }

        // ---------- 3. 没在锁定：手没拿呼叫器就什么都不做 ----------
        // （倒计时已经在上面处理过，不受手持状态影响）
        if (!holdingCaller(player) && !st.locking) {
            return;
        }
    }

    /**
     * 该玩家最早那一颗待发核弹的剩余 tick。
     *
     * @return 剩余 tick；没有待发核弹则返回 0
     */
    public static long remainingFor(ServerPlayer player, long now) {
        String name = player.getGameProfile().getName();
        long best = Long.MAX_VALUE;
        for (PendingStrike strike : PENDING.values()) {
            if (!name.equals(strike.ownerName)) {
                continue;
            }
            long remain = strike.launchAt - now;
            if (remain > 0 && remain < best) {
                best = remain;
            }
        }
        return best == Long.MAX_VALUE ? 0L : best;
    }

    // ==================================================================
    // 待发核弹
    // ==================================================================

    private static final Map<Long, PendingStrike> PENDING = new ConcurrentHashMap<>();
    /** 自增序列号，避免 {@code launchAt * 31 + target} 发生键冲突。 */
    private static final AtomicLong NEXT_STRIKE_ID = new AtomicLong(1L);

    /** 一颗已锁定、正在倒计时的核弹（即使玩家下线也照样落）。 */
    public static final class PendingStrike {
        public final ResourceKey<Level> dimension;
        public final BlockPos target;
        public final long launchAt;
        /** 爆炸高度：相对地表多少格。 */
        public final int blastHeight;
        /** 发起者名字（仅用于诊断与 HUD 归属）。 */
        public final String ownerName;

        public PendingStrike(ResourceKey<Level> dimension, BlockPos target, long launchAt,
                             int blastHeight, String ownerName) {
            this.dimension = dimension;
            this.target = target;
            this.launchAt = launchAt;
            this.blastHeight = blastHeight;
            this.ownerName = ownerName;
        }
    }

    /**
     * 倒计时结束时的公共入口：在目标上方 400 格生成核弹。
     *
     * @param blastHeight 爆炸高度（相对地表）；0 表示正好在地表起爆
     */
    public static void launch(ServerLevel level, BlockPos target, ServerPlayer owner, int blastHeight) {
        Vec3 spawn = new Vec3(target.getX() + 0.5D,
                target.getY() + 1.0D + SPAWN_HEIGHT_ABOVE,
                target.getZ() + 0.5D);

        NukeEntity nuke = new NukeEntity(level, target, owner);
        nuke.setBlastHeight(blastHeight);
        nuke.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
        level.addFreshEntity(nuke);

        FIBMod.LOGGER.info("[FIBMod] 核弹已生成 @ {} → 目标 {}，爆炸高度 +{} ({})", spawn, target,
                blastHeight, level.dimension().location());
    }

    /**
     * 驱动所有待发核弹（由服务端 tick 调用，与具体玩家无关）。
     * 这样即使锁定者在倒计时期间下线，核弹仍会按时落下。
     */
    public static void tickPending(net.minecraft.server.MinecraftServer server) {
        if (PENDING.isEmpty()) {
            return;
        }
        var it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            PendingStrike strike = entry.getValue();
            ServerLevel level = server.getLevel(strike.dimension);
            if (level == null) {
                it.remove();
                continue;
            }
            if (level.getGameTime() < strike.launchAt) {
                continue;
            }
            launch(level, strike.target, null, strike.blastHeight);
            it.remove();
        }
    }

    /** 登记一颗待发核弹。 */
    private static void registerPending(ServerPlayer player, BlockPos target, long launchAt, int blastHeight) {
        PENDING.put(NEXT_STRIKE_ID.getAndIncrement(),
                new PendingStrike(player.level().dimension(), target.immutable(), launchAt, blastHeight,
                        player.getGameProfile().getName()));
    }

    // ==================================================================
    // 工具
    // ==================================================================

    private static void sync(ServerPlayer player, int progress, boolean locking, int countdownTicks) {
        ModMessages.sendToPlayer(new CallerLockSyncPacket(progress, locking, countdownTicks), player);
    }

    /** 玩家下线时清理状态（待发核弹保留）。 */
    public static void onPlayerLogout(ServerPlayer player) {
        STATES.remove(player.getUUID());
    }

    /** 玩家死亡时清理状态。 */
    public static void onPlayerDeath(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st != null) {
            st.reset();
        }
    }

    /** 服务器停止时清空所有锁定状态与待发核弹队列。 */
    public static void clearAll() {
        STATES.clear();
        PENDING.clear();
    }

    /** 供客户端 HUD 查询（仅服务端使用）。 */
    public static State peek(ServerPlayer player) {
        return STATES.get(player.getUUID());
    }

    /** 是否是呼叫器物品。 */
    public static boolean isCaller(ItemStack stack) {
        return stack.is(ModItems.NUKE_CALLER.get());
    }

    // ==================================================================
    // 调试
    // ==================================================================

    /**
     * 调试用：跳过长按，直接完成一次锁定。
     * 目标优先用客户端上报的指向，其次用玩家视线射线，最后退化为脚下方块。
     */
    public static void debugForceLock(ServerPlayer player) {
        State st = state(player);
        ServerLevel level = (ServerLevel) player.level();

        BlockPos target = st.target;
        if (target == null) {
            var hit = player.pick(64.0D, 0.0F, false);
            if (hit instanceof net.minecraft.world.phys.BlockHitResult blockHit
                    && blockHit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                target = blockHit.getBlockPos();
            } else {
                target = player.blockPosition().below();
            }
        }

        st.reset();
        st.target = target.immutable();
        st.locking = false;
        registerPending(player, st.target.immutable(),
                level.getGameTime() + COUNTDOWN_TICKS, st.blastHeight);

        player.displayClientMessage(Component.translatable("fib_mod.caller.locked",
                target.getX(), target.getY(), target.getZ()), false);
        sync(player, 100, false, COUNTDOWN_TICKS);
        FIBMod.LOGGER.info("[FIBMod][DEBUG] {} 强制锁定 {}", player.getGameProfile().getName(), target);
    }
}
