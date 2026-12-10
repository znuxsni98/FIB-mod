package com.fib.fib.fungified.network;

import com.fib.fib.fungified.client.ClientFungifiedState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -> 客户端 同步玩家真菌化状态（用于 HUD、视觉滤镜、异形衍生物渲染与失控劫持）
 */
public class SyncFungifiedDataPacket {
    public final int stage;
    public final int biomass;
    public final int evolution;
    public final float stability;
    public final int feralTicks;

    public SyncFungifiedDataPacket(int stage, int biomass, int evolution, float stability, int feralTicks) {
        this.stage = stage;
        this.biomass = biomass;
        this.evolution = evolution;
        this.stability = stability;
        this.feralTicks = feralTicks;
    }

    public static void encode(SyncFungifiedDataPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.stage);
        buf.writeVarInt(msg.biomass);
        buf.writeVarInt(msg.evolution);
        buf.writeFloat(msg.stability);
        buf.writeVarInt(msg.feralTicks);
    }

    public static SyncFungifiedDataPacket decode(FriendlyByteBuf buf) {
        return new SyncFungifiedDataPacket(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt()
        );
    }

    public static void handle(SyncFungifiedDataPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientFungifiedState.update(msg.stage, msg.biomass, msg.evolution, msg.stability, msg.feralTicks)
        ));
        ctx.setPacketHandled(true);
    }
}
