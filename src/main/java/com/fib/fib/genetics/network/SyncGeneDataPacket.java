package com.fib.fib.genetics.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：同步实体的基因 Capability 数据到客户端。
 */
public class SyncGeneDataPacket {

    private final int entityId;
    private final CompoundTag data;

    public SyncGeneDataPacket(int entityId, CompoundTag data) {
        this.entityId = entityId;
        this.data = data == null ? new CompoundTag() : data;
    }

    public SyncGeneDataPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        CompoundTag read = buf.readNbt();
        this.data = read == null ? new CompoundTag() : read;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeNbt(data);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientGeneSyncHandler.handle(entityId, data)));
        ctx.setPacketHandled(true);
    }
}
