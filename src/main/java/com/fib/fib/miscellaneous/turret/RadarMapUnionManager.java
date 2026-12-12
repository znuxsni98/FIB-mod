package com.fib.fib.miscellaneous.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 雷达网络成员探索地图并集缓存（v5.3）：
 * <ul>
 *   <li>每个炮塔网络按维度维护所有成员已加载/已探索区块的 4×4 缩略色块并集；</li>
 *   <li>来源包括：各成员客户端上报的 Xaero's World Map / JourneyMap / 原版已探索区块 + 服务端在线成员周边实时已加载区块；</li>
 *   <li>客户端同样维护一份当前维度的并集缓存，供 {@code RadarCanvasWidget} 绘制时补全其他网络成员探索过的区域。</li>
 * </ul>
 */
public final class RadarMapUnionManager {

    /** 每区块 4×4 采样（每格覆盖 4×4 方块，16 个 RGB int）。 */
    public static final int CELLS_PER_CHUNK = 4;
    public static final int TILE_LEN = CELLS_PER_CHUNK * CELLS_PER_CHUNK;

    private static final int MAX_CHUNKS_PER_NETWORK = 4096;

    // 服务端：key = networkId + "|" + dimensionId -> (chunkKey -> int[16] RGB)
    private static final Map<String, Map<Long, int[]>> SERVER_UNION = new ConcurrentHashMap<>();

    // 客户端：key = dimensionId -> (chunkKey -> int[16] RGB)
    private static final Map<String, Map<Long, int[]>> CLIENT_UNION = new ConcurrentHashMap<>();

    private RadarMapUnionManager() {
    }

    public static long chunkKey(int cx, int cz) {
        return ChunkPos.asLong(cx, cz);
    }

    /** 服务端合并一批由网络成员上报的区块缩略色块。 */
    public static void mergeServerTiles(String networkId, String dimId, Map<Long, int[]> tiles) {
        if (networkId == null || networkId.isEmpty() || dimId == null || tiles == null || tiles.isEmpty()) return;
        Map<Long, int[]> map = SERVER_UNION.computeIfAbsent(networkId + "|" + dimId, k -> new ConcurrentHashMap<>());
        for (var e : tiles.entrySet()) {
            int[] arr = e.getValue();
            if (arr == null || arr.length != TILE_LEN) continue;
            if (map.size() < MAX_CHUNKS_PER_NETWORK || map.containsKey(e.getKey())) {
                map.put(e.getKey(), arr);
            }
        }
    }

    /**
     * 服务端主动采样当前网络中所有在线成员周围的已加载区块并写入网络并集，
     * 这样即便其他成员当前没打开电台，其加载过的地图也会自动并入网络。
     */
    public static void sampleOnlineMembersLoadedChunks(ServerLevel sl, String networkId,
                                                       int centerCx, int centerCz, int radiusChunks) {
        if (networkId == null || networkId.isEmpty()) return;
        var saved = TurretNetworkSavedData.get(sl);
        var network = saved.getNetwork(networkId);
        if (network == null) return;

        String dimId = sl.dimension().location().toString();
        Map<Long, int[]> map = SERVER_UNION.computeIfAbsent(networkId + "|" + dimId, k -> new ConcurrentHashMap<>());
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

        int maxSample = 48;
        int sampled = 0;
        for (ServerPlayer sp : sl.players()) {
            UUID uid = sp.getUUID();
            boolean inNet = uid.equals(network.ownerUuid()) || network.members.containsKey(uid);
            if (!inNet) continue;
            int pcx = sp.blockPosition().getX() >> 4;
            int pcz = sp.blockPosition().getZ() >> 4;
            int r = 4;
            for (int dz = -r; dz <= r && sampled < maxSample; dz++) {
                for (int dx = -r; dx <= r && sampled < maxSample; dx++) {
                    int cx = pcx + dx;
                    int cz = pcz + dz;
                    if (Math.abs(cx - centerCx) > radiusChunks + 4 || Math.abs(cz - centerCz) > radiusChunks + 4) {
                        continue;
                    }
                    long key = chunkKey(cx, cz);
                    if (map.containsKey(key)) continue;
                    if (!sl.hasChunk(cx, cz)) continue;
                    int[] rgb = sampleServerChunk4x4(sl, cx, cz, mpos);
                    if (rgb != null && map.size() < MAX_CHUNKS_PER_NETWORK) {
                        map.put(key, rgb);
                        sampled++;
                    }
                }
            }
        }
    }

    /** 服务端提取指定视野范围内的网络并集色块（最多返回 limit 块）。 */
    public static Map<Long, int[]> queryServerWindow(String networkId, String dimId,
                                                     int centerCx, int centerCz, int radiusChunks, int limit) {
        Map<Long, int[]> result = new HashMap<>();
        Map<Long, int[]> map = SERVER_UNION.get(networkId + "|" + dimId);
        if (map == null || map.isEmpty()) return result;

        int r = Mth.clamp(radiusChunks, 1, 24);
        for (int dz = -r; dz <= r && result.size() < limit; dz++) {
            for (int dx = -r; dx <= r && result.size() < limit; dx++) {
                long key = chunkKey(centerCx + dx, centerCz + dz);
                int[] rgb = map.get(key);
                if (rgb != null) {
                    result.put(key, rgb);
                }
            }
        }
        return result;
    }

    @Nullable
    private static int[] sampleServerChunk4x4(ServerLevel sl, int cx, int cz, BlockPos.MutableBlockPos mpos) {
        int[] out = new int[TILE_LEN];
        boolean any = false;
        int baseX = cx << 4;
        int baseZ = cz << 4;
        int minY = sl.getMinBuildHeight();
        for (int rz = 0; rz < CELLS_PER_CHUNK; rz++) {
            int wz = baseZ + rz * 4 + 2;
            for (int rx = 0; rx < CELLS_PER_CHUNK; rx++) {
                int wx = baseX + rx * 4 + 2;
                int topY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz) - 1;
                mpos.set(wx, Math.max(minY, topY), wz);
                BlockState bs = sl.getBlockState(mpos);
                int col = bs.getMapColor(sl, mpos).col;
                if (col != 0) {
                    float shade = Mth.clamp(0.75F + (topY - 64) * 0.004F, 0.55F, 1.15F);
                    int r = Mth.clamp((int) (((col >> 16) & 0xFF) * shade), 0, 255);
                    int g = Mth.clamp((int) (((col >> 8) & 0xFF) * shade), 0, 255);
                    int b = Mth.clamp((int) ((col & 0xFF) * shade), 0, 255);
                    out[rz * CELLS_PER_CHUNK + rx] = (r << 16) | (g << 8) | b;
                    any = true;
                }
            }
        }
        return any ? out : null;
    }

    // ==================================================================
    // 客户端并集缓存
    // ==================================================================

    public static void putClientTiles(String dimId, Map<Long, int[]> tiles) {
        if (dimId == null || tiles == null || tiles.isEmpty()) return;
        Map<Long, int[]> map = CLIENT_UNION.computeIfAbsent(dimId, k -> new ConcurrentHashMap<>());
        for (var e : tiles.entrySet()) {
            if (e.getValue() != null && e.getValue().length == TILE_LEN) {
                if (map.size() < MAX_CHUNKS_PER_NETWORK || map.containsKey(e.getKey())) {
                    map.put(e.getKey(), e.getValue());
                }
            }
        }
    }

    /** 客户端查询网络并集缓存中的指定世界坐标 RGB（返回 0 表示无数据）。 */
    public static int sampleClientUnionRgb(String dimId, int wx, int wz) {
        Map<Long, int[]> map = CLIENT_UNION.get(dimId);
        if (map == null) return 0;
        int cx = wx >> 4;
        int cz = wz >> 4;
        int[] tile = map.get(chunkKey(cx, cz));
        if (tile == null || tile.length != TILE_LEN) return 0;
        int lx = (wx & 15) >> 2;
        int lz = (wz & 15) >> 2;
        return tile[lz * CELLS_PER_CHUNK + lx] & 0x00FFFFFF;
    }

    public static void clearClientCache() {
        CLIENT_UNION.clear();
    }

    public static void clearServerCache() {
        SERVER_UNION.clear();
    }
}
