package com.fib.fib.fungified.network;

import com.fib.fib.fungified.FungifiedManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -> 服务端：触发 3 阶真菌化主动回血与净化技能（原 kubejs:fungified_skill_health）
 */
public class FungifiedHealthSkillPacket {

    public FungifiedHealthSkillPacket() {}

    public static void encode(FungifiedHealthSkillPacket msg, FriendlyByteBuf buf) {
        // 无负载
    }

    public static FungifiedHealthSkillPacket decode(FriendlyByteBuf buf) {
        return new FungifiedHealthSkillPacket();
    }

    public static void handle(FungifiedHealthSkillPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                FungifiedManager.useHealthSkill(sender);
            }
        });
        ctx.setPacketHandled(true);
    }
}
