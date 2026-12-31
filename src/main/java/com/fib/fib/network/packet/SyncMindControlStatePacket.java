package com.fib.fib.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端同步心灵控制状态与控制者 HUD 计数至客户端的数据包。
 */
public class SyncMindControlStatePacket {

    public final boolean controlled;
    public final int remainingTicks;
    public final int maxTicks;
    public final int orderOrdinal;
    public final boolean hasSteerTarget;
    public final double targetX;
    public final double targetY;
    public final double targetZ;
    public final boolean attackMode;
    public final int ownedControlledCount;

    public SyncMindControlStatePacket(boolean controlled, int remainingTicks, int maxTicks,
                                      int orderOrdinal, boolean hasSteerTarget,
                                      double targetX, double targetY, double targetZ,
                                      boolean attackMode, int ownedControlledCount) {
        this.controlled = controlled;
        this.remainingTicks = remainingTicks;
        this.maxTicks = maxTicks;
        this.orderOrdinal = orderOrdinal;
        this.hasSteerTarget = hasSteerTarget;
        this.targetX = targetX;
        this.targetY = targetY;
        this.targetZ = targetZ;
        this.attackMode = attackMode;
        this.ownedControlledCount = ownedControlledCount;
    }

    public static SyncMindControlStatePacket clear(int ownedControlledCount) {
        return new SyncMindControlStatePacket(false, 0, 1, 0, false, 0, 0, 0, false, ownedControlledCount);
    }

    public SyncMindControlStatePacket(FriendlyByteBuf buf) {
        this.controlled = buf.readBoolean();
        this.remainingTicks = buf.readVarInt();
        this.maxTicks = buf.readVarInt();
        this.orderOrdinal = buf.readVarInt();
        this.hasSteerTarget = buf.readBoolean();
        this.targetX = buf.readDouble();
        this.targetY = buf.readDouble();
        this.targetZ = buf.readDouble();
        this.attackMode = buf.readBoolean();
        this.ownedControlledCount = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBoolean(controlled);
        buf.writeVarInt(remainingTicks);
        buf.writeVarInt(maxTicks);
        buf.writeVarInt(orderOrdinal);
        buf.writeBoolean(hasSteerTarget);
        buf.writeDouble(targetX);
        buf.writeDouble(targetY);
        buf.writeDouble(targetZ);
        buf.writeBoolean(attackMode);
        buf.writeVarInt(ownedControlledCount);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.fib.fib.mindcontrol.client.MindControlClientHandler.applySyncPacket(this)));
        ctx.setPacketHandled(true);
    }
}
