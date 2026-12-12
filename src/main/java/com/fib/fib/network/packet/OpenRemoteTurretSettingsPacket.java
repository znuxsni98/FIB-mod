package com.fib.fib.network.packet;

import com.fib.fib.gui.container.menu.TurretContainerAdapter;
import com.fib.fib.gui.container.menu.TurretMenu;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.network.ModMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * C2S：从电台界面（雷达或网络成员）远程打开指定炮塔的设置界面。
 */
public class OpenRemoteTurretSettingsPacket {

    private final int turretEntityId;
    @Nullable private final BlockPos returnRadioPos;

    public OpenRemoteTurretSettingsPacket(int turretEntityId, @Nullable BlockPos returnRadioPos) {
        this.turretEntityId = turretEntityId;
        this.returnRadioPos = returnRadioPos;
    }

    public OpenRemoteTurretSettingsPacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
        this.returnRadioPos = buf.readBoolean() ? buf.readBlockPos() : null;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
        buf.writeBoolean(this.returnRadioPos != null);
        if (this.returnRadioPos != null) {
            buf.writeBlockPos(this.returnRadioPos);
        }
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            Entity ent = sl.getEntity(this.turretEntityId);
            if (!(ent instanceof AbstractTurretEntity turret)) return;
            if (!turret.canAccess(player)) return;

            NetworkHooks.openScreen(player,
                    new SimpleMenuProvider(
                            (id, inv, p) -> new TurretMenu(
                                    id, inv, new TurretContainerAdapter(turret), false, true, this.returnRadioPos),
                            Component.literal(turret.getTurretAlias().isBlank() ? "远程炮塔设置" : turret.getTurretAlias())),
                    buf -> {
                        buf.writeVarInt(turret.getId());
                        buf.writeBoolean(false);
                        buf.writeBoolean(true);
                        buf.writeBoolean(this.returnRadioPos != null);
                        if (this.returnRadioPos != null) {
                            buf.writeBlockPos(this.returnRadioPos);
                        }
                    });

            ModMessages.sendToPlayer(turret.buildSyncDetailPacket(player), player);
        });
        ctx.setPacketHandled(true);
        return true;
    }
}
