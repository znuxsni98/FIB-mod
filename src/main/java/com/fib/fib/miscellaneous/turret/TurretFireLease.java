package com.fib.fib.miscellaneous.turret;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火力租约（设计稿 §4.1）。
 *
 * <p><b>核心目的：避免十台炮塔同时打同一只真菌</b>，
 * 子弹全砸在已死的尸体上，白白消耗弹药。</p>
 *
 * <h2>机制</h2>
 * <ol>
 *   <li>塔要开火前先向本管理器<b>申请目标租约</b>；</li>
 *   <li>租约有效期 {@code leaseTicks}（按该武器射速估算，够打几发）；</li>
 *   <li>租期内其它塔<b>不抢</b>这个目标，会自动去找别的；</li>
 *   <li>租约到期自动释放；塔断弹/过热/被毁 → 主动释放，目标立刻可被接手。</li>
 * </ol>
 *
 * <h2>为什么用全局静态表</h2>
 * <p>炮塔之间没有共享的持久对象。用「按维度分桶的静态 Map」最简单可靠，
 * 且天然不跨维度（设计稿明确要求"跨维度不连"）。</p>
 *
 * <p>服务器重启时静态表自然清空——这没问题，租约本来就是短时状态。</p>
 */
public final class TurretFireLease {

    /** 目标 UUID → 持有者信息。 */
    private static final Map<UUID, Lease> LEASES = new ConcurrentHashMap<>();

    /** 一条租约。 */
    private static final class Lease {
        final UUID holder;
        final long expireAt;
        final int dimension;
        /** 已连续命中次数（用于判断目标是否已被打死/无效）。 */
        int hits;

        Lease(UUID holder, long expireAt, int dimension) {
            this.holder = holder;
            this.expireAt = expireAt;
            this.dimension = dimension;
        }
    }

    private TurretFireLease() {
    }

    /**
     * 尝试申请目标。
     *
     * @param level    所在维度
     * @param turretId 申请者
     * @param target   目标
     * @param leaseTicks 租期（tick）
     * @return true = 获得租约（可以开火）；false = 别人正在打它（放弃这个目标）
     */
    public static boolean tryAcquire(ServerLevel level, UUID turretId,
                                     LivingEntity target, int leaseTicks) {
        long now = level.getGameTime();
        int dim = level.dimension().location().hashCode();
        UUID key = target.getUUID();

        Lease existing = LEASES.get(key);
        if (existing != null) {
            // 过期了就清掉
            if (now >= existing.expireAt) {
                LEASES.remove(key, existing);
            } else if (!existing.holder.equals(turretId)
                    && existing.dimension == dim) {
                // 别人还持有着
                return false;
            }
        }

        LEASES.put(key, new Lease(turretId, now + leaseTicks, dim));
        return true;
    }

    /**
     * 主动释放（断弹 / 过热 / 目标失效 / 塔被毁时调用）。
     *
     * <p>释放后其它塔可以立刻接手 —— 这就是设计稿要的"交接"。</p>
     */
    public static void release(UUID turretId, LivingEntity target) {
        if (target == null) {
            return;
        }
        Lease l = LEASES.get(target.getUUID());
        if (l != null && l.holder.equals(turretId)) {
            LEASES.remove(target.getUUID(), l);
        }
    }

    /** 按目标 UUID 释放（目标已死、拿不到实体时用）。 */
    public static void releaseByTarget(UUID turretId, UUID targetId) {
        Lease l = LEASES.get(targetId);
        if (l != null && l.holder.equals(turretId)) {
            LEASES.remove(targetId, l);
        }
    }

    /**
     * 判断某目标是否已被别人租用。
     *
     * <p>用于「目标共享」的预瞄：<b>被别人租用的目标，本塔不主动开火，
     * 但仍可以转向它（预瞄）</b>——设计稿 §4.1 第 1 条。</p>
     */
    public static boolean isLeasedByOther(ServerLevel level, UUID turretId,
                                          LivingEntity target) {
        Lease l = LEASES.get(target.getUUID());
        if (l == null) {
            return false;
        }
        if (level.getGameTime() >= l.expireAt) {
            LEASES.remove(target.getUUID(), l);
            return false;
        }
        return !l.holder.equals(turretId);
    }

    /** 周期性清理过期租约（由实体 tick 低频调用，避免长期累积）。 */
    public static void prune(ServerLevel level) {
        long now = level.getGameTime();
        LEASES.entrySet().removeIf(e -> now >= e.getValue().expireAt);
    }

    /** 当前租约总数（调试用）。 */
    public static int leaseCount() {
        return LEASES.size();
    }
}
