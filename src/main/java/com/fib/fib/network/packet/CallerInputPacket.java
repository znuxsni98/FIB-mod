package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.nuke.CallerLockManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 呼叫器「开始/停止长按」请求包（客户端 → 服务端）。
 *
 * <p>负责处理：俯视角下按 Z 退出、以及长按右键缩短/取消。</p>
 */
public class CallerInputPacket {

    public static final int ACTION_PRESS = 0;
    public static final int ACTION_RELEASE = 1;
    public static final int ACTION_CANCEL = 2;

    private final int action;

    public CallerInputPacket(int action) {
        this.action = action;
    }

    public CallerInputPacket(FriendlyByteBuf buf) {
        this.action = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(action);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            switch (action) {
                case ACTION_PRESS -> CallerLockManager.onPress(player);
                case ACTION_RELEASE -> CallerLockManager.onRelease(player);
                case ACTION_CANCEL -> CallerLockManager.onCancel(player);
                default -> {
                }
            }
        });
        context.setPacketHandled(true);
        return true;
    }
}
