package com.fib.fib.network.packet;

import com.fib.fib.client.render.custom.nuke.FalloutClientEffects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 辐射尘灰化强度同步包（服务端 → 客户端）。
 *
 * <p>每 20 tick 发一次，只在「玩家所处区域」变化时才有实义；
 * 客户端据此调整雾色与天空，实现「环境变灰」。</p>
 */
public class FalloutSyncPacket {

    private final float ashAmount;
    /** 服务端持久化的辐射区迷雾总开关。 */
    private final boolean fogEnabled;

    public FalloutSyncPacket(float ashAmount) {
        this(ashAmount, true);
    }

    public FalloutSyncPacket(float ashAmount, boolean fogEnabled) {
        this.ashAmount = ashAmount;
        this.fogEnabled = fogEnabled;
    }

    public FalloutSyncPacket(FriendlyByteBuf buf) {
        this.ashAmount = buf.readFloat();
        // 向后兼容：旧包若未携带 fogEnabled 字段则默认开启
        this.fogEnabled = buf.readableBytes() > 0 ? buf.readBoolean() : true;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeFloat(ashAmount);
        buf.writeBoolean(fogEnabled);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> FalloutClientEffects.onSync(ashAmount, fogEnabled)));
        context.setPacketHandled(true);
        return true;
    }
}
