package com.fib.fib.miscellaneous.nuke;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 辐射尘区域的存档数据。
 *
 * <p><b>范围口径：一个区块</b>。核爆会把爆心所在的那个区块标记为污染区，
 * 不再是原先 120 格的球形范围——既好理解，也几乎不耗性能。</p>
 *
 * <p>每条 {@link Zone} 记录：区块坐标、爆心高度（用于粒子与找地表）、起爆时刻、强度。
 * 区域存活 {@link #LIFETIME_DAYS} 个游戏日，期间：</p>
 * <ul>
 *   <li>空中有灰白飘落粒子，地表会逐渐积起放射性灰尘（雪层）</li>
 *   <li>环境变灰（客户端雾色）</li>
 *   <li>禁止自然生成生物、树叶枯死、骨粉失效、树木无法生长</li>
 *   <li>1~3 级辐射（6 天后降为 1~2 级）</li>
 * </ul>
 */
public class FalloutSavedData extends SavedData {

    private static final String DATA_NAME = "fib_mod_fallout";

    /** 一个游戏日的 tick 数。 */
    public static final long TICKS_PER_DAY = 24000L;
    /** 区域寿命：10 个游戏日。 */
    public static final long LIFETIME_DAYS = 10L;
    /** 6 天后辐射等级降一档。 */
    public static final long DECAY_DAY = 6L;

    /** 单条辐射尘区域记录（一个区块）。 */
    public static final class Zone {
        public int chunkX;
        public int chunkZ;
        /** 爆心所在的高度，用于粒子起点与「向下找地表」的起点。 */
        public int y;
        public long startTick;
        public float intensity;

        public Zone() {
        }

        public Zone(int chunkX, int chunkZ, int y, long startTick, float intensity) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.y = y;
            this.startTick = startTick;
            this.intensity = intensity;
        }

        /** 该区块的中心点（XZ 中心，Y 取爆心高度）。 */
        public Vec3 center() {
            // chunkX/chunkZ 是区块坐标，转方块坐标要 *16 再取区块内中心 +8。
            // 原写法 `ChunkPos.getX(chunkX) == 0 ? ... : ...` 两支相同，条件形同虚设；
            // 且把区块坐标误当成区块内坐标传给了 ChunkPos.getX。
            return new Vec3(chunkX * 16 + 8, y, chunkZ * 16 + 8);
        }

        public boolean matches(int otherChunkX, int otherChunkZ) {
            return this.chunkX == otherChunkX && this.chunkZ == otherChunkZ;
        }

        /** 该位置的方块坐标是否落在本区块内。 */
        public boolean contains(BlockPos pos) {
            return SectionPos.blockToSectionCoord(pos.getX()) == chunkX
                    && SectionPos.blockToSectionCoord(pos.getZ()) == chunkZ;
        }

        public boolean contains(double x, double z) {
            return (int) Math.floor(x) >> 4 == chunkX && (int) Math.floor(z) >> 4 == chunkZ;
        }

        public boolean isExpired(long now) {
            return now - startTick > LIFETIME_DAYS * TICKS_PER_DAY;
        }

        public boolean hasDecayed(long now) {
            return now - startTick > DECAY_DAY * TICKS_PER_DAY;
        }

        /** 0~1 的剩余强度，用于粒子密度与灰雾浓度的衰减。 */
        public float remaining(long now) {
            double progress = (double) (now - startTick) / (double) (LIFETIME_DAYS * TICKS_PER_DAY);
            return (float) Math.max(0.0D, 1.0D - progress) * intensity;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("chunkX", chunkX);
            tag.putInt("chunkZ", chunkZ);
            tag.putInt("y", y);
            tag.putLong("start", startTick);
            tag.putFloat("intensity", intensity);
            return tag;
        }

        public static Zone load(CompoundTag tag) {
            return new Zone(tag.getInt("chunkX"), tag.getInt("chunkZ"), tag.getInt("y"),
                    tag.getLong("start"), tag.getFloat("intensity"));
        }
    }

    private final List<Zone> zones = new ArrayList<>();

    public FalloutSavedData() {
    }

    public static FalloutSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                FalloutSavedData::load,
                FalloutSavedData::new,
                DATA_NAME);
    }

    public static FalloutSavedData load(CompoundTag tag) {
        FalloutSavedData data = new FalloutSavedData();
        ListTag list = tag.getList("zones", CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            data.zones.add(Zone.load(list.getCompound(i)));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Zone zone : zones) {
            list.add(zone.save());
        }
        tag.put("zones", list);
        return tag;
    }

    /**
     * 把爆心周围半径 {@link RadiationHelper#FALLOUT_RADIUS} 内的区块标记为污染区。
     *
     * <p><b>不再是单区块</b>：核爆的放射性沉降是面状的，只污染一个区块
     * 会让 120 格辐射范围只剩 16 格，与设计文档不符。</p>
     *
     * <p>实现上按区块登记（而不是记录一个圆心算距离），这样判断
     * 「某点是否在污染区」只需查区块坐标，不需要每次算距离；
     * 已存在的区块只刷新时间与强度，不重复添加。</p>
     */
    public void addZone(ServerLevel level, Vec3 center, long now) {
        int y = (int) Math.floor(center.y);
        int radiusChunks = (int) Math.ceil(RadiationHelper.FALLOUT_RADIUS / 16.0D);
        int centerChunkX = SectionPos.blockToSectionCoord((int) Math.floor(center.x));
        int centerChunkZ = SectionPos.blockToSectionCoord((int) Math.floor(center.z));
        double radiusSqr = RadiationHelper.FALLOUT_RADIUS * RadiationHelper.FALLOUT_RADIUS;

        for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
            for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                // 用区块中心到爆心的水平距离判定，避免把只擦到一点边的区块算进来
                double blockX = (cx << 4) + 8.0D;
                double blockZ = (cz << 4) + 8.0D;
                double distSqr = (blockX - center.x) * (blockX - center.x)
                        + (blockZ - center.z) * (blockZ - center.z);
                if (distSqr > radiusSqr) {
                    continue;
                }

                Zone existing = find(cx, cz);
                if (existing != null) {
                    existing.startTick = now;
                    existing.y = y;
                    existing.intensity = 1.0F;
                } else {
                    zones.add(new Zone(cx, cz, y, now, 1.0F));
                }
            }
        }
        setDirty();
    }

    private Zone find(int chunkX, int chunkZ) {
        for (Zone zone : zones) {
            if (zone.matches(chunkX, chunkZ)) {
                return zone;
            }
        }
        return null;
    }

    public List<Zone> zones() {
        return zones;
    }

    /** 清理过期区域，返回是否有变化。 */
    public boolean prune(long now) {
        boolean removed = zones.removeIf(zone -> zone.isExpired(now));
        if (removed) {
            setDirty();
        }
        return removed;
    }

    /** 查询某坐标所属的污染区块；不在任何区域内返回 null。 */
    public Zone zoneAt(double x, double z, long now) {
        int cx = SectionPos.blockToSectionCoord((int) Math.floor(x));
        int cz = SectionPos.blockToSectionCoord((int) Math.floor(z));
        for (Zone zone : zones) {
            if (zone.isExpired(now)) {
                continue;
            }
            if (zone.matches(cx, cz)) {
                return zone;
            }
        }
        return null;
    }

    public Zone zoneAt(Vec3 pos, long now) {
        return zoneAt(pos.x, pos.z, now);
    }

    /**
     * 该位置当前的辐射等级（1~3，爆炸 6 天后降为 1~2）。
     * 区块内按「离爆心的水平距离」在 16 格内分档。
     */
    public int radiationLevelAt(Vec3 pos, long now) {
        Zone zone = zoneAt(pos, now);
        if (zone == null) {
            return 0;
        }
        double dist = pos.distanceTo(new Vec3(pos.x, zone.y, pos.z));
        // 区块内以 Y 为轴的距离没有意义，改用离区块中心的高度忽略
        double horizontal = Math.hypot(pos.x - (zone.chunkX * 16 + 8), pos.z - (zone.chunkZ * 16 + 8));
        double vertical = Math.abs(pos.y - zone.y);
        boolean decayed = zone.hasDecayed(now);

        int level;
        if (vertical <= 24.0D && horizontal <= 5.0D) {
            level = 3;
        } else if (vertical <= 48.0D) {
            level = 2;
        } else {
            level = 1;
        }
        if (decayed) {
            level = Math.max(1, level - 1);
        }
        return level;
    }

    /** 是否处于任何未过期区域内。 */
    public boolean isInsideAny(Vec3 pos, long now) {
        return zoneAt(pos, now) != null;
    }

    /** 玩家是否在辐射尘内（同一区块）。 */
    public boolean isPlayerInside(Player player, long now) {
        return zoneAt(player.getX(), player.getZ(), now) != null;
    }

    /** 生物是否在辐射尘内。 */
    public boolean isEntityInside(LivingEntity entity, long now) {
        return zoneAt(entity.getX(), entity.getZ(), now) != null;
    }

    /** 该区块的辐射尘强度（0~1），供粒子与雾效使用。 */
    public float intensityAt(double x, double z, long now) {
        Zone zone = zoneAt(x, z, now);
        return zone == null ? 0.0F : zone.remaining(now);
    }
}
