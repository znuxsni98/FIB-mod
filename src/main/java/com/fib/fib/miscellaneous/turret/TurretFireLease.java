package com.fib.fib.miscellaneous.turret;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火力分配（设计稿 §4.1 起，2026-12-06 按作者要求重写）。
 *
 * <h2>作者指定的三条规则</h2>
 * <ol>
 *   <li><b>炮塔打不了就要交还租约</b> —— 没弹药、或被挡住超过 2 秒，
 *       该塔应立即 <b>放弃</b>对这个目标的租约，别占着茅坑；</li>
 *   <li><b>只能租「自己正在攻击」的目标</b> —— 租约是「我已经在打它」的登记，
 *       不是「我打算打它」的预约；</li>
 *   <li><b>被别人租了 ≠ 不能打，而是低优先级</b> —— 被租走的目标，
 *       其他炮塔仍然可以打，只是在选目标时排在被租目标之后。</li>
 * </ol>
 *
 * <h2>与旧实现的区别（旧实现的问题）</h2>
 * <table border="1">
 *   <tr><th>旧行为</th><th>问题</th><th>现在</th></tr>
 *   <tr>
 *     <td>{@code tryAcquire()} 满员即返回 false，调用方 {@code return} 掉</td>
 *     <td><b>被租的实体在别的塔那里直接不能攻击</b>；
 *         而且这只塔会一直锁着它、反复申请失败（你观察到的那条）</td>
 *     <td>满员也放行，只是把该目标标记为「低优先级」</td>
 *   </tr>
 *   <tr>
 *     <td>租约在 {@code tickCombat} 里<b>开火前</b>申请</td>
 *     <td>申请成功但后面 {@code tryFire} 因没弹/没电没打出去，
 *         租约仍然占着，直到过期</td>
 *     <td>租约改为<b>开火成功后</b>才登记（{@code claimFired}）</td>
 *   </tr>
 *   <tr>
 *     <td>被打断（遮挡/没弹）时租约继续挂到过期</td>
 *     <td>别的塔在这段时间里被降级，实际上没人打这个目标</td>
 *     <td>连续 2 秒（{@link #RELEASE_AFTER_UNFIREABLE_TICKS}）打不了就主动
 *         {@code release()}</td>
 *   </tr>
 * </table>
 *
 * <h2>数据结构</h2>
 * <p>仍然是「目标 UUID → 持有者列表」，但语义从「准入许可」变成
 * 「<b>正在被谁打</b>」的声明。{@link #allowedShooters} 只用于判断
 * 「这个目标是不是已经被足够多人围殴了」→ 决定要不要降级，而不是拒绝。
 * </p>
 */
public final class TurretFireLease {

    /**
     * 连续多少 tick 打不了就交还租约。
     *
     * <p>作者指定 <b>2 秒</b>。40 tick。</p>
     *
     * <p>为什么不是「一打不了就立刻释放」：转向、目标轻微移动都会造成
     * 一两 tick 的遮挡/未对准，立刻释放会让租约疯狂抖动，
     * 反而导致其他塔反复抢-放。给 2 秒宽限既能扛住抖动，
     * 又能及时把「真的打不到」的目标让出去。</p>
     */
    public static final int RELEASE_AFTER_UNFIREABLE_TICKS = 40;

    /** 目标 UUID → 正在打它的炮塔列表。 */
    private static final Map<UUID, List<Lease>> LEASES = new ConcurrentHashMap<>();

    /** 一条租约（= 某台炮塔正在打某个目标）。 */
    private static final class Lease {
        final UUID holder;
        final long expireAt;
        final int dimension;

        Lease(UUID holder, long expireAt, int dimension) {
            this.holder = holder;
            this.expireAt = expireAt;
            this.dimension = dimension;
        }
    }

    private TurretFireLease() {
    }

    /**
     * 该目标「够几个人一起打」的参考人数。
     *
     * <p><b>注意：这不是准入上限。</b>超过这个人数只会把目标标记成
     * 低优先级（见 {@link #shouldDeprioritize}），不会禁止开火。</p>
     */
    public static int allowedShooters(LivingEntity target) {
        int threat = TurretSmartChip.threatLevel(target);
        if (threat >= 4) {
            return 4;
        }
        if (threat >= 2) {
            return 2;
        }
        return 1;
    }

    /**
     * 登记「我正在打这个目标」（<b>必须在真正开火成功后调用</b>）。
     *
     * <p>与旧 {@code tryAcquire} 的根本区别：<b>永远成功</b>，
     * 因为没有「拒绝」这个语义了。它只负责把「我在打」这件事记下来，
     * 供其他炮塔判断该不该把这个目标降级。</p>
     */
    public static void claimFired(ServerLevel level, UUID turretId,
                                  LivingEntity target, int leaseTicks) {
        if (target == null) {
            return;
        }
        long now = level.getGameTime();
        int dim = level.dimension().location().hashCode();
        UUID key = target.getUUID();

        List<Lease> list = LEASES.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt || l.dimension != dim);
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).holder.equals(turretId)) {
                    list.set(i, new Lease(turretId, now + leaseTicks, dim));
                    return;
                }
            }
            list.add(new Lease(turretId, now + leaseTicks, dim));
        }
    }

    /**
     * 这个目标对「我」来说是否应该<b>降级</b>（而不是禁止）。
     *
     * <p>判定：已经有别的炮塔在打它，且数量达到
     * {@link #allowedShooters} 的参考人数。</p>
     *
     * <p>调用方拿到 {@code true} 后应该做的是
     * <b>「换个目标优先，实在没有就打它」</b>，
     * 而不是「放弃并继续锁定它」—— 后者正是旧的 bug。</p>
     */
    public static boolean shouldDeprioritize(ServerLevel level, UUID turretId,
                                             LivingEntity target) {
        if (target == null) {
            return false;
        }
        List<Lease> list = LEASES.get(target.getUUID());
        if (list == null) {
            return false;
        }
        long now = level.getGameTime();
        int others;
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt);
            // 自己也算「正在打」，所以排除掉自己再数
            others = (int) list.stream()
                    .filter(l -> !l.holder.equals(turretId))
                    .count();
        }
        if (others <= 0) {
            return false;
        }
        return others >= allowedShooters(target);
    }

    /**
     * 主动释放（打不了了 / 换目标了 / 目标死了）。
     *
     * <p>作者要求：<b>没弹药、或被挡住超过 2 秒，必须废弃租约</b>。</p>
     */
    public static void release(UUID turretId, LivingEntity target) {
        if (target == null) {
            return;
        }
        releaseByTarget(turretId, target.getUUID());
    }

    /** 按目标 UUID 释放。 */
    public static void releaseByTarget(UUID turretId, UUID targetId) {
        List<Lease> list = LEASES.get(targetId);
        if (list == null) {
            return;
        }
        synchronized (list) {
            list.removeIf(l -> l.holder.equals(turretId));
            if (list.isEmpty()) {
                LEASES.remove(targetId);
            }
        }
    }

    /** 是否已经有别的炮塔在打这个目标（只读查询，调试/HUD 用）。 */
    public static int shooterCount(ServerLevel level, LivingEntity target) {
        List<Lease> list = LEASES.get(target.getUUID());
        if (list == null) {
            return 0;
        }
        long now = level.getGameTime();
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt);
            return list.size();
        }
    }

    /**
     * 旧的「是否被别人占满」查询。
     *
     * @deprecated 语义已废弃：被占满不再意味着「不能打」。
     *             请改用 {@link #shouldDeprioritize}。
     */
    @Deprecated
    public static boolean isLeasedByOther(ServerLevel level, UUID turretId,
                                          LivingEntity target) {
        return shouldDeprioritize(level, turretId, target);
    }

    /** 周期性清理过期租约。 */
    public static void prune(ServerLevel level) {
        long now = level.getGameTime();
        LEASES.entrySet().removeIf(e -> {
            List<Lease> list = e.getValue();
            synchronized (list) {
                list.removeIf(l -> now >= l.expireAt);
                return list.isEmpty();
            }
        });
    }

    /** 当前登记的目标数（调试用）。 */
    public static int leaseCount() {
        return LEASES.size();
    }
}
