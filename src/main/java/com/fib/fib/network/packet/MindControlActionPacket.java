package com.fib.fib.network.packet;

import com.fib.fib.init.item.custom.PsychicDominatorItem;
import com.fib.fib.mindcontrol.MindControlManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 心灵控制仪客户端操作数据包 (C2S)：释放全部受控单位、按 R 切换模式。
 */
public class MindControlActionPacket {

    public static final int ACTION_RELEASE_ALL = 0;
    public static final int ACTION_CYCLE_MODE = 1;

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
            } else if (action == ACTION_CYCLE_MODE) {
                ItemStack held = player.getMainHandItem();
                if (!(held.getItem() instanceof PsychicDominatorItem)) {
                    held = player.getOffhandItem();
                }
                if (held.getItem() instanceof PsychicDominatorItem) {
                    PsychicDominatorItem.cycleMode(player, held);
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
