package com.fib.fib.network.packet;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：修改炮塔网络显示名或所属防御网络 ID。
 */
public class UpdateTurretIdentityPacket {

    private static final double MAX_INTERACT_DIST_SQR = 64.0D * 64.0D;

    private final int turretEntityId;
    private final String newName;
    private final String newNetworkId;

    public UpdateTurretIdentityPacket(int turretEntityId, String newName, String newNetworkId) {
        this.turretEntityId = turretEntityId;
        this.newName = newName == null ? "" : newName.trim();
        this.newNetworkId = newNetworkId == null ? TurretNetworkSavedData.DEFAULT_NETWORK_ID : newNetworkId.trim();
    }

    public UpdateTurretIdentityPacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
        this.newName = buf.readUtf(64);
        this.newNetworkId = buf.readUtf(64);
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
        buf.writeUtf(this.newName, 64);
        buf.writeUtf(this.newNetworkId, 64);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            if (!(player.level().getEntity(this.turretEntityId) instanceof AbstractTurretEntity turret)) {
                return;
            }
            if (!turret.canAccess(player) || player.distanceToSqr(turret) > MAX_INTERACT_DIST_SQR) {
                return;
            }
            if (!this.newName.isEmpty()) {
                turret.setCustomName(Component.literal(this.newName));
            }
            if (player.level() instanceof ServerLevel sl) {
                var data = TurretNetworkSavedData.get(sl);
                var net = data.getNetwork(this.newNetworkId);
                if (net != null && net.canManageDevices(player.getUUID())) {
                    if (!this.newNetworkId.equals(turret.getNetworkId())) {
                        var snap = new TurretNetworkSavedData.MemberSnapshot(turret.getUUID());
                        snap.name = this.newName.isEmpty()
                                ? (turret.getTurretAlias().isBlank() ? "炮塔" : turret.getTurretAlias())
                                : this.newName;
                        snap.pos = turret.blockPosition();
                        snap.listPolicy = turret.getListPolicy();
                        if (data.assignTurretToNetwork(net.networkId, snap, sl.getGameTime())) {
                            turret.setNetworkId(net.networkId);
                        }
                    } else {
                        var snap = net.members.get(turret.getUUID());
                        if (snap != null && !this.newName.isEmpty()) {
                            snap.name = this.newName;
                            data.setDirty();
                        }
                    }
                } else {
                    var currentNet = data.getNetwork(turret.getNetworkId());
                    if (currentNet != null) {
                        var snap = currentNet.members.get(turret.getUUID());
                        if (snap != null && !this.newName.isEmpty()) {
                            snap.name = this.newName;
                            data.setDirty();
                        }
                    }
                }
            }
        });
        ctx.setPacketHandled(true);
        return true;
    }
}
