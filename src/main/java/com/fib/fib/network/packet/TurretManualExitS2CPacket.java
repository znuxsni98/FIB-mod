package com.fib.fib.network.packet;

import com.fib.fib.client.render.custom.turret.TurretManualClientHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：当炮塔被摧毁、拆除或移除时，强制令当前手动操控该炮塔的玩家退出第一人称手动控制界面。
 */
public class TurretManualExitS2CPacket {

    private final int turretEntityId;

    public TurretManualExitS2CPacket(int turretEntityId) {
        this.turretEntityId = turretEntityId;
    }

    public TurretManualExitS2CPacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> TurretManualClientHandler.forceExitFromServer(this.turretEntityId)));
        ctx.setPacketHandled(true);
        return true;
    }
}
