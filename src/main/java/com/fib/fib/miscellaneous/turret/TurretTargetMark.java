package com.fib.fib.miscellaneous.turret;

import net.minecraft.world.entity.LivingEntity;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * 目标预标记（提前锁定下一个目标）。
 *
 * <h2>解决的问题</h2>
 * <p>原实现里，打完一个目标后 {@code this.target = null}，
 * 下一 tick 才重新做一次 AABB 扫描 + 全量评分。
 * 这在观感上就是「打完一个会愣一下，然后才开始找下一个」，
 * 高频交火时尤其明显。</p>
 *
 * <h2>做法：维护一个「已标记待打」的目标队列</h2>
 * <ul>
 *   <li>每次扫描时<b>不只选一个</b>，而是按评分排好序存进预标记表；</li>
 *   <li>当前目标死亡/失效时，<b>直接从预标记表里取下一个</b>，零延迟；</li>
 *   <li>预标记有有效期（{@link #MARK_TTL_TICKS}），过期自动失效，
 *       避免拿着几秒前的旧数据打空。</li>
 * </ul>
 *
 * <h2>为什么不用实例字段</h2>
 * <p>预标记需要跨 tick 存活，且要能被 {@code ModularTurretEntity} 的
 * 服务端 tick 与渲染层同时读到。用静态表按炮塔 UUID 分桶最简单，
 * 且天然支持「同一 tick 内多次查询」。</p>
 */
public final class TurretTargetMark {

    /** 预标记的存活时间（tick）。2 秒。 */
    public static final int MARK_TTL_TICKS = 40;

    /** 一条预标记。 */
    public static final class Mark {
        /** 目标实体 UUID。 */
        public final UUID targetId;
        /** 评分（越小越优先）。 */
        public final double score;
        /** 记录时刻。 */
        public final long markTick;

        public Mark(UUID targetId, double score, long markTick) {
            this.targetId = targetId;
            this.score = score;
            this.markTick = markTick;
        }

        /** 是否已过期。 */
        public boolean isExpired(long now) {
            return now - this.markTick > MARK_TTL_TICKS;
        }
    }

    /** 炮塔 UUID → 预标记列表（按评分升序）。 */
    private static final Map<UUID, List<Mark>> MARKS = new ConcurrentHashMap<>();

    private TurretTargetMark() {
    }

    /**
     * 写入预标记（覆盖该炮塔的旧记录）。
     *
     * <p>由 {@code findTargetInSector} 在扫描后调用，
     * 传入「按评分排好序」的候选列表。</p>
     */
    public static void mark(UUID turretId, List<Mark> marks) {
        MARKS.put(turretId, marks);
    }

    /**
     * 取出下一个可用目标。
     *
     * <p>会跳过：已过期、实体已不存在、实体已死亡、被其它炮塔占满的。</p>
     *
     * @param resolve 把 UUID 解析成实体的函数（由调用方提供，避免依赖 level）
     * @return 可用的目标，没有则 {@code null}
     */
    public static LivingEntity next(UUID turretId, long now,
                                    java.util.function.Function<UUID, LivingEntity> resolve,
                                    java.util.function.Predicate<LivingEntity> stillValid) {
        List<Mark> list = MARKS.get(turretId);
        if (list == null || list.isEmpty()) {
            return null;
        }
        // 按评分排好（写入时已排序，这里防御性再排一次）
        list.sort(Comparator.comparingDouble(m -> m.score));

        for (Mark m : list) {
            if (m.isExpired(now)) {
                continue;
            }
            LivingEntity e = resolve.apply(m.targetId);
            if (e == null || !e.isAlive()) {
                continue;
            }
            if (stillValid != null && !stillValid.test(e)) {
                continue;
            }
            return e;
        }
        return null;
    }

    /** 清空某塔的预标记（目标全部失效时调用）。 */
    public static void clear(UUID turretId) {
        MARKS.remove(turretId);
    }

    /** 清理过期记录（低频调用，避免静态表膨胀）。 */
    public static void prune(long now) {
        MARKS.entrySet().removeIf(e -> {
            List<Mark> list = e.getValue();
            list.removeIf(m -> m.isExpired(now));
            return list.isEmpty();
        });
    }

    /** 当前已标记的炮塔数（调试用）。 */
    public static int size() {
        return MARKS.size();
    }

    public static void clearAll() {
        MARKS.clear();
    }
}
