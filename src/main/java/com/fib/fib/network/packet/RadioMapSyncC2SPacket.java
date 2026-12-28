package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.network.ModMessages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * C2S：客户端上报本地已探索的雷达地图区块色块（Xaero / JourneyMap / 原版），
 * 并请求当前炮塔网络所有成员的探索地图并集。
 */
public class RadioMapSyncC2SPacket {

    private static final int MAX_UPLOAD_TILES = 48;
    private static final long MIN_SYNC_INTERVAL_TICKS = 20L;
    private static final Map<UUID, Long> LAST_SYNC_TICK = new ConcurrentHashMap<>();

    public static void clearRateLimitCache() {
        LAST_SYNC_TICK.clear();
    }

    public static void clearPlayerRateLimit(UUID playerUuid) {
        LAST_SYNC_TICK.remove(playerUuid);
    }

    private final String networkId;
    private final int centerCx;
    private final int centerCz;
    private final int radiusChunks;
    private final Map<Long, int[]> uploadedTiles;

    public RadioMapSyncC2SPacket(String networkId, int centerCx, int centerCz, int radiusChunks,
                                 Map<Long, int[]> uploadedTiles) {
        this.networkId = networkId == null ? "" : networkId;
        this.centerCx = centerCx;
        this.centerCz = centerCz;
        this.radiusChunks = radiusChunks;
        this.uploadedTiles = uploadedTiles == null ? Map.of() : uploadedTiles;
    }

    public RadioMapSyncC2SPacket(FriendlyByteBuf buf) {
        this.networkId = buf.readUtf(64);
        this.centerCx = buf.readInt();
        this.centerCz = buf.readInt();
        this.radiusChunks = Mth.clamp(buf.readVarInt(), 1, 24);
        int count = Mth.clamp(buf.readVarInt(), 0, MAX_UPLOAD_TILES);
        Map<Long, int[]> map = new HashMap<>(count);
        for (int i = 0; i < count; i++) {
            long key = buf.readLong();
            int[] arr = new int[RadarMapUnionManager.TILE_LEN];
            for (int j = 0; j < arr.length; j++) {
                arr[j] = buf.readInt();
            }
            map.put(key, arr);
        }
        this.uploadedTiles = map;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeUtf(this.networkId, 64);
        buf.writeInt(this.centerCx);
        buf.writeInt(this.centerCz);
        buf.writeVarInt(Mth.clamp(this.radiusChunks, 1, 24));
        List<Map.Entry<Long, int[]>> valid = new ArrayList<>(Math.min(this.uploadedTiles.size(), MAX_UPLOAD_TILES));
        for (var e : this.uploadedTiles.entrySet()) {
            if (valid.size() >= MAX_UPLOAD_TILES) break;
            int[] arr = e.getValue();
            if (arr != null && arr.length == RadarMapUnionManager.TILE_LEN) {
                valid.add(e);
            }
        }
        buf.writeVarInt(valid.size());
        for (var e : valid) {
            buf.writeLong(e.getKey());
            for (int v : e.getValue()) {
                buf.writeInt(v);
            }
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (this.networkId.isEmpty()) return;

            long now = sl.getGameTime();
            Long lastTick = LAST_SYNC_TICK.get(player.getUUID());
            if (lastTick != null && now >= lastTick && now - lastTick < MIN_SYNC_INTERVAL_TICKS) {
                return;
            }
            LAST_SYNC_TICK.put(player.getUUID(), now);

            var saved = TurretNetworkSavedData.get(sl);
            var network = saved.getNetwork(this.networkId);
            if (network == null) return;
            if (!network.isMember(player.getUUID())) return;

            String dimId = sl.dimension().location().toString();
            if (!this.uploadedTiles.isEmpty()) {
                RadarMapUnionManager.mergeServerTiles(this.networkId, dimId, this.uploadedTiles);
            }
            RadarMapUnionManager.sampleOnlineMembersLoadedChunks(
                    sl, this.networkId, this.centerCx, this.centerCz, this.radiusChunks);

            Map<Long, int[]> window = RadarMapUnionManager.queryServerWindow(
                    this.networkId, dimId, this.centerCx, this.centerCz, this.radiusChunks, 160);
            if (!window.isEmpty()) {
                ModMessages.sendToPlayer(new RadioMapSyncS2CPacket(dimId, window), player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
