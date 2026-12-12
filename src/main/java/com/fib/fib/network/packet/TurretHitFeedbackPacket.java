package com.fib.fib.network.packet;

import com.fib.fib.client.render.custom.turret.TurretManualClientHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：炮塔手动开火命中 / 爆头反馈包（驱动准星中心反色小交叉与 TACZ 风格爆头红框）。
 */
public class TurretHitFeedbackPacket {

    public final boolean headshot;

    public TurretHitFeedbackPacket(boolean headshot) {
        this.headshot = headshot;
    }

    public TurretHitFeedbackPacket(FriendlyByteBuf buf) {
        this.headshot = buf.readBoolean();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBoolean(this.headshot);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                TurretManualClientHandler.triggerHitFeedback(this.headshot)));
        ctx.setPacketHandled(true);
        return true;
    }
}
