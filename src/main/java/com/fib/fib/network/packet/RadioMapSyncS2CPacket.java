package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * S2C：服务端下发当前炮塔网络所有成员探索地图并集的区块色块。
 */
public class RadioMapSyncS2CPacket {

    private static final int MAX_TILES = 200;

    private final String dimensionId;
    private final Map<Long, int[]> tiles;

    public RadioMapSyncS2CPacket(String dimensionId, Map<Long, int[]> tiles) {
        this.dimensionId = dimensionId == null ? "" : dimensionId;
        this.tiles = tiles == null ? Map.of() : tiles;
    }

    public RadioMapSyncS2CPacket(FriendlyByteBuf buf) {
        this.dimensionId = buf.readUtf(128);
        int count = Math.min(buf.readVarInt(), MAX_TILES);
        Map<Long, int[]> map = new HashMap<>(count);
        for (int i = 0; i < count; i++) {
            long key = buf.readLong();
            int[] arr = new int[RadarMapUnionManager.TILE_LEN];
            for (int j = 0; j < arr.length; j++) {
                arr[j] = buf.readInt();
            }
            map.put(key, arr);
        }
        this.tiles = map;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeUtf(this.dimensionId, 128);
        int count = Math.min(this.tiles.size(), MAX_TILES);
        buf.writeVarInt(count);
        int written = 0;
        for (var e : this.tiles.entrySet()) {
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
        ctx.enqueueWork(() -> RadarMapUnionManager.putClientTiles(this.dimensionId, this.tiles));
        ctx.setPacketHandled(true);
    }
}
