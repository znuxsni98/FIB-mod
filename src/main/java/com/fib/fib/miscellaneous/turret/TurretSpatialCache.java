package com.fib.fib.miscellaneous.turret;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 炮塔群共享的同 tick 空间实体查询缓存（第二批架构级优化）。
 *
 * <p>防线密集部署 20~50 座炮塔时，相邻炮塔在同一 tick 内重复执行 96~144 格大范围
 * {@code level.getEntitiesOfClass(LivingEntity.class, ...)} 会造成 O(T × N) 的区块实体遍历。
 * 本缓存按 32 格粗网格与半径档位合并同 tick 查询；一旦 {@code gameTime} 推进立刻清空，
 * 绝不跨 tick 保留实体引用，零内存泄漏。</p>
 */
public final class TurretSpatialCache {

    private static final int CELL_SHIFT = 5; // 32 blocks per coarse cell
    private static final Map<ServerLevel, LevelCache> LEVEL_CACHES = new WeakHashMap<>();

    private static final class LevelCache {
        long tick = Long.MIN_VALUE;
        final Map<Long, List<LivingEntity>> queries = new HashMap<>();
    }

    private TurretSpatialCache() {
    }

    public static List<LivingEntity> queryLiving(ServerLevel level, double cx, double cy, double cz,
                                                 double horizRadius, double vertRadius) {
        if (level == null) return Collections.emptyList();
        long now = level.getGameTime();
        LevelCache cache = LEVEL_CACHES.computeIfAbsent(level, k -> new LevelCache());
        if (cache.tick != now) {
            cache.tick = now;
            cache.queries.clear();
        }

        int cellX = ((int) Math.floor(cx)) >> CELL_SHIFT;
        int cellZ = ((int) Math.floor(cz)) >> CELL_SHIFT;
        // 半径向上取整到 16 格档位，并外扩 16 格覆盖同格内任意炮塔偏移
        int rBucket = (((int) Math.ceil(horizRadius)) + 15) & ~15;
        long key = (((long) cellX & 0xFFFFFL) << 44)
                | (((long) cellZ & 0xFFFFFL) << 24)
                | ((long) rBucket & 0xFFFFFFL);

        List<LivingEntity> list = cache.queries.get(key);
        if (list == null) {
            double cellCenterX = (cellX << CELL_SHIFT) + 16.0D;
            double cellCenterZ = (cellZ << CELL_SHIFT) + 16.0D;
            double spanXZ = rBucket + 16.0D;
            double spanY = Math.max(vertRadius, 64.0D) + 16.0D;
            AABB box = new AABB(
                    cellCenterX - spanXZ, cy - spanY, cellCenterZ - spanXZ,
                    cellCenterX + spanXZ, cy + spanY, cellCenterZ + spanXZ);
            list = level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !e.isSpectator());
            cache.queries.put(key, list);
        }
        return list;
    }
}
