package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.nuke.CallerLockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端向服务端上报「锁定目标 + 爆炸高度」。
 *
 * <p>俯视自由视角下，目标方块与爆炸高度都由客户端算出来（相机数值只有客户端有），
 * 服务端只做范围与合法性校验，记下 {@code blastHeight}，
 * 起爆时把爆心抬到「目标地表 + 该高度」。</p>
 */
public class CallerTargetPacket {

    private final BlockPos pos;
    /** 爆炸高度（相对地表，0~320）。 */
    private final int blastHeight;

    public CallerTargetPacket(BlockPos pos, int blastHeight) {
        this.pos = pos;
        this.blastHeight = blastHeight;
    }

    public CallerTargetPacket(FriendlyByteBuf buf) {
        this.pos = buf.readBlockPos();
        this.blastHeight = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(Math.max(0, blastHeight));
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                CallerLockManager.onTargetSubmitted(player, pos, blastHeight);
            }
        });
        context.setPacketHandled(true);
        return true;
    }
}
