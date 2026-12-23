package com.fib.fib.network.packet;

import com.fib.fib.mindcontrol.MindControlManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端请求释放全部受控单位等操作的数据包 (C2S)。
 */
public class MindControlActionPacket {

    public static final int ACTION_RELEASE_ALL = 0;

    private final int action;

    public MindControlActionPacket(int action) {
        this.action = action;
    }

    public MindControlActionPacket(FriendlyByteBuf buf) {
        this.action = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(action);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            if (action == ACTION_RELEASE_ALL) {
                MindControlManager.releaseAllByOwner(player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
