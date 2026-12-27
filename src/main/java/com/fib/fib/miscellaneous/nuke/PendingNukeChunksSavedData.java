package com.fib.fib.miscellaneous.nuke;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 核爆未加载区块的延迟处理存档数据。
 *
 * <p>核爆引爆时，只立刻处理已加载区块；超出玩家视距的未加载区块只在这里记录
 * {@code chunkPosLong -> NukeRecord id} 映射（每发核弹仅占十几 KB）。</p>
 *
 * <p>当玩家日后走到外围、区块触发 {@code ChunkEvent.Load} 时，做一次 O(1) 哈希查表；
 * 命中后从此处消费并交由 {@link BlockEditQueue} 在下一 tick 走 {@link FastChunkEditor}
 * 无缝补完，既不强载区块卡服，也避免视距边缘出现整齐的区块切面。</p>
 */
public class PendingNukeChunksSavedData extends SavedData {

    private static final String DATA_NAME = "fib_mod_pending_nuke_chunks";

    /** 单次核爆的完整空间参数快照。 */
    public static final class NukeRecord {
        public final int id;
        public final double cx;
        public final double cy;
        public final double cz;
        public final double fireballRadius;
        public final double blastRadius;
        public final double scorchRadius;
        public final double looseRadius;
        public final double thermalRadius;
        public final double glassRadius;
        public final float blastSurviveResistance;
        public final int outerHalfHeight;
        int remainingChunks;

        public NukeRecord(int id, double cx, double cy, double cz,
                          double fireballRadius, double blastRadius, double scorchRadius,
                          double looseRadius, double thermalRadius, double glassRadius,
                          float blastSurviveResistance, int outerHalfHeight) {
            this.id = id;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.fireballRadius = fireballRadius;
            this.blastRadius = blastRadius;
            this.scorchRadius = scorchRadius;
            this.looseRadius = looseRadius;
            this.thermalRadius = thermalRadius;
            this.glassRadius = glassRadius;
            this.blastSurviveResistance = blastSurviveResistance;
            this.outerHalfHeight = outerHalfHeight;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("id", id);
            tag.putDouble("cx", cx);
            tag.putDouble("cy", cy);
            tag.putDouble("cz", cz);
            tag.putDouble("fireball", fireballRadius);
            tag.putDouble("blast", blastRadius);
            tag.putDouble("scorch", scorchRadius);
            tag.putDouble("loose", looseRadius);
            tag.putDouble("thermal", thermalRadius);
            tag.putDouble("glass", glassRadius);
            tag.putFloat("resist", blastSurviveResistance);
            tag.putInt("outerH", outerHalfHeight);
            return tag;
        }

        public static NukeRecord load(CompoundTag tag) {
            return new NukeRecord(
                    tag.getInt("id"),
                    tag.getDouble("cx"),
                    tag.getDouble("cy"),
                    tag.getDouble("cz"),
                    tag.getDouble("fireball"),
                    tag.getDouble("blast"),
                    tag.getDouble("scorch"),
                    tag.getDouble("loose"),
                    tag.getDouble("thermal"),
                    tag.getDouble("glass"),
                    tag.getFloat("resist"),
                    tag.getInt("outerH")
            );
        }
    }

    private int nextRecordId = 1;
    private final Map<Integer, NukeRecord> records = new HashMap<>();
    private final Map<Long, List<Integer>> pendingChunks = new HashMap<>();

    public PendingNukeChunksSavedData() {
    }

    public static PendingNukeChunksSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                PendingNukeChunksSavedData::load,
                PendingNukeChunksSavedData::new,
                DATA_NAME);
    }

    public NukeRecord createRecord(double cx, double cy, double cz,
                                   double fireballRadius, double blastRadius, double scorchRadius,
                                   double looseRadius, double thermalRadius, double glassRadius,
                                   float blastSurviveResistance, int outerHalfHeight) {
        int id = nextRecordId++;
        return new NukeRecord(id, cx, cy, cz,
                fireballRadius, blastRadius, scorchRadius,
                looseRadius, thermalRadius, glassRadius,
                blastSurviveResistance, outerHalfHeight);
    }

    /** 批量登记未加载区块。 */
    public void registerUnloadedChunks(NukeRecord record, List<Long> unloadedChunkKeys) {
        if (unloadedChunkKeys.isEmpty()) {
            return;
        }
        records.put(record.id, record);
        for (long key : unloadedChunkKeys) {
            List<Integer> list = pendingChunks.computeIfAbsent(key, k -> new ArrayList<>(1));
            if (!list.contains(record.id)) {
                list.add(record.id);
                record.remainingChunks++;
            }
        }
        setDirty();
    }

    /** 单个区块在队列等待期间被卸载时重新登记。 */
    public void registerSingleUnloadedChunk(NukeRecord record, long chunkKey) {
        records.putIfAbsent(record.id, record);
        List<Integer> list = pendingChunks.computeIfAbsent(chunkKey, k -> new ArrayList<>(1));
        if (!list.contains(record.id)) {
            list.add(record.id);
            record.remainingChunks++;
            setDirty();
        }
    }

    /**
     * 区块加载时 O(1) 查表并消费待处理记录。
     * 未命中时零分配直接返回空列表。
     */
    public List<NukeRecord> consumeChunk(long chunkKey) {
        if (pendingChunks.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> ids = pendingChunks.remove(chunkKey);
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<NukeRecord> result = new ArrayList<>(ids.size());
        for (int id : ids) {
            NukeRecord rec = records.get(id);
            if (rec != null) {
                result.add(rec);
                rec.remainingChunks--;
                if (rec.remainingChunks <= 0) {
                    records.remove(id);
                }
            }
        }
        setDirty();
        return result;
    }

    public int getPendingChunkCount() {
        return pendingChunks.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("nextId", nextRecordId);

        ListTag recList = new ListTag();
        for (NukeRecord rec : records.values()) {
            recList.add(rec.save());
        }
        tag.put("records", recList);

        // 按 recordId 分桶存 long[]，紧凑且读写极快
        Map<Integer, List<Long>> byRec = new HashMap<>();
        for (Map.Entry<Long, List<Integer>> entry : pendingChunks.entrySet()) {
            long ck = entry.getKey();
            for (int id : entry.getValue()) {
                byRec.computeIfAbsent(id, k -> new ArrayList<>()).add(ck);
            }
        }
        ListTag bucketList = new ListTag();
        for (Map.Entry<Integer, List<Long>> entry : byRec.entrySet()) {
            CompoundTag b = new CompoundTag();
            b.putInt("id", entry.getKey());
            List<Long> keys = entry.getValue();
            long[] arr = new long[keys.size()];
            for (int i = 0; i < keys.size(); i++) {
                arr[i] = keys.get(i);
            }
            b.putLongArray("chunks", arr);
            bucketList.add(b);
        }
        tag.put("buckets", bucketList);
        return tag;
    }

    public static PendingNukeChunksSavedData load(CompoundTag tag) {
        PendingNukeChunksSavedData data = new PendingNukeChunksSavedData();
        data.nextRecordId = Math.max(1, tag.getInt("nextId"));

        ListTag recList = tag.getList("records", Tag.TAG_COMPOUND);
        for (int i = 0; i < recList.size(); i++) {
            NukeRecord rec = NukeRecord.load(recList.getCompound(i));
            data.records.put(rec.id, rec);
            if (rec.id >= data.nextRecordId) {
                data.nextRecordId = rec.id + 1;
            }
        }

        ListTag bucketList = tag.getList("buckets", Tag.TAG_COMPOUND);
        for (int i = 0; i < bucketList.size(); i++) {
            CompoundTag b = bucketList.getCompound(i);
            int id = b.getInt("id");
            NukeRecord rec = data.records.get(id);
            if (rec == null) {
                continue;
            }
            long[] arr = b.getLongArray("chunks");
            for (long ck : arr) {
                List<Integer> list = data.pendingChunks.computeIfAbsent(ck, k -> new ArrayList<>(1));
                list.add(id);
                rec.remainingChunks++;
            }
        }
        return data;
    }
}
