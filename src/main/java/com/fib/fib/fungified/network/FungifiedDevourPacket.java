package com.fib.fib.fungified.network;

import com.fib.fib.fungified.FungifiedManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -> 服务端：主动触发「高两级活吞」按键（默认 V）
 */
public class FungifiedDevourPacket {

    public FungifiedDevourPacket() {}

    public static void encode(FungifiedDevourPacket msg, FriendlyByteBuf buf) {}

    public static FungifiedDevourPacket decode(FriendlyByteBuf buf) {
        return new FungifiedDevourPacket();
    }

    public static void handle(FungifiedDevourPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                FungifiedManager.tryActiveDevourKey(sender);
            }
        });
        ctx.setPacketHandled(true);
    }
}
