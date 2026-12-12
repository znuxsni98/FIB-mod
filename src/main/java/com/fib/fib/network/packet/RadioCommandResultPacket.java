package com.fib.fib.network.packet;

import com.fib.fib.gui.container.screen.RadioScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：电台战术指令执行回执（显示顶部横幅“X/Y炮塔成功接受命令”）。
 */
public class RadioCommandResultPacket {

    public final int acceptedCount;
    public final int totalCount;

    public RadioCommandResultPacket(int acceptedCount, int totalCount) {
        this.acceptedCount = acceptedCount;
        this.totalCount = totalCount;
    }

    public RadioCommandResultPacket(FriendlyByteBuf buf) {
        this.acceptedCount = buf.readVarInt();
        this.totalCount = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.acceptedCount);
        buf.writeVarInt(this.totalCount);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                RadioScreen.showCommandBanner(this.acceptedCount, this.totalCount)));
        ctx.setPacketHandled(true);
        return true;
    }
}
