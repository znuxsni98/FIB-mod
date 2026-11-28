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

    public FalloutSyncPacket(float ashAmount) {
        this.ashAmount = ashAmount;
    }

    public FalloutSyncPacket(FriendlyByteBuf buf) {
        this.ashAmount = buf.readFloat();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeFloat(ashAmount);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> FalloutClientEffects.onSync(ashAmount)));
        return true;
    }
}
