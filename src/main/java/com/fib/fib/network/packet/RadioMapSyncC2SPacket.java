package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.network.ModMessages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * C2S：客户端上报本地已探索的雷达地图区块色块（Xaero / JourneyMap / 原版），
 * 并请求当前炮塔网络所有成员的探索地图并集。
 */
public class RadioMapSyncC2SPacket {

    private static final int MAX_UPLOAD_TILES = 48;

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
        this.radiusChunks = buf.readVarInt();
        int count = Math.min(buf.readVarInt(), MAX_UPLOAD_TILES);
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
        buf.writeVarInt(this.radiusChunks);
        int count = Math.min(this.uploadedTiles.size(), MAX_UPLOAD_TILES);
        buf.writeVarInt(count);
        int written = 0;
        for (var e : this.uploadedTiles.entrySet()) {
            if (written >= count) break;
            int[] arr = e.getValue();
            if (arr == null || arr.length != RadarMapUnionManager.TILE_LEN) continue;
            buf.writeLong(e.getKey());
            for (int v : arr) {
                buf.writeInt(v);
            }
            written++;
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (this.networkId.isEmpty()) return;

            var saved = TurretNetworkSavedData.get(sl);
            var network = saved.getNetwork(this.networkId);
            if (network == null) return;
            boolean isMember = player.getUUID().equals(network.ownerUuid())
                    || network.members.containsKey(player.getUUID());
            if (!isMember) return;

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
