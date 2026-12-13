package com.fib.fib.interaction.network;

import com.fib.fib.interaction.BlockInteractionRegistry;
import com.fib.fib.interaction.BlockInteractionRule;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * S2C：进服与 {@code /reload} 时同步服务端加载的全部方块交互规则到客户端。
 */
public class SyncBlockInteractionsS2CPacket {

    private final List<BlockInteractionRule> rules;

    public SyncBlockInteractionsS2CPacket(Collection<BlockInteractionRule> rules) {
        this.rules = new ArrayList<>(rules);
    }

    public static void encode(SyncBlockInteractionsS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.rules.size());
        for (BlockInteractionRule rule : msg.rules) {
            rule.toNetwork(buf);
        }
    }

    public static SyncBlockInteractionsS2CPacket decode(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<BlockInteractionRule> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(BlockInteractionRule.fromNetwork(buf));
        }
        return new SyncBlockInteractionsS2CPacket(list);
    }

    public static void handle(SyncBlockInteractionsS2CPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> BlockInteractionRegistry.INSTANCE.setClientRules(msg.rules));
        ctx.setPacketHandled(true);
    }
}
