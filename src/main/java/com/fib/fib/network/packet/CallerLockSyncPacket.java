package com.fib.fib.network.packet;

import com.fib.fib.client.render.custom.nuke.NukeClientEffects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 呼叫器状态同步包（服务端 → 客户端）。
 *
 * <p>把「锁定进度」与「核弹剩余倒计时」一起推给客户端，
 * 供 HUD 画圆圈进度条与屏幕顶部的倒计时。</p>
 */
public class CallerLockSyncPacket {

    /** 当前锁定进度：0~100（百分比）。 */
    private final int progress;
    /** 是否正在锁定。 */
    private final boolean locking;
    /** 核弹剩余 tick；-1 表示当前没有倒计时。 */
    private final int countdownTicks;

    public CallerLockSyncPacket(int progress, boolean locking, int countdownTicks) {
        this.progress = progress;
        this.locking = locking;
        this.countdownTicks = countdownTicks;
    }

    public CallerLockSyncPacket(FriendlyByteBuf buf) {
        this.progress = buf.readVarInt();
        this.locking = buf.readBoolean();
        // 编码时 +1，避免 -1 无法写入 VarInt
        this.countdownTicks = buf.readVarInt() - 1;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(progress);
        buf.writeBoolean(locking);
        buf.writeVarInt(Math.max(-1, countdownTicks) + 1);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> NukeClientEffects.onLockSync(
                        progress, locking, countdownTicks)));
        context.setPacketHandled(true);
        return true;
    }
}
