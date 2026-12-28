package com.fib.fib.network.packet;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 切换炮塔的某个设置项（客户端 → 服务端）。
 *
 * <p>用「设置索引」而不是每个开关一个包：GUI 上一排按钮点哪个就传哪个索引，
 * 以后加开关只需要在 {@code TurretSettings.Toggle} 里加一项，协议不用改。</p>
 */
public class TurretToggleSettingPacket {

    private final int entityId;
    private final int settingIndex;
    /** 客户端希望设置成的值（服务端会校验，不盲目相信）。 */
    private final boolean value;

    public TurretToggleSettingPacket(int entityId, int settingIndex, boolean value) {
        this.entityId = entityId;
        this.settingIndex = settingIndex;
        this.value = value;
    }

    public TurretToggleSettingPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.settingIndex = buf.readVarInt();
        this.value = buf.readBoolean();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.settingIndex);
        buf.writeBoolean(this.value);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null) {
                return;
            }
            if (!(player.level().getEntity(this.entityId)
                    instanceof AbstractTurretEntity turret)) {
                return;
            }
            // 【权限校验】只有放置者或创造模式玩家能改设置。
            // 否则任何路过的玩家都能把别人的炮塔改成"炸墙"。
            var owner = turret.getOwner();
            boolean allowed = player.isCreative()
                    || (owner != null && owner.getUUID().equals(player.getUUID()));
            if (!allowed) {
                return;
            }
            // 距离校验：防止远程改设置
            if (player.distanceToSqr(turret) > 64.0D * 64.0D) {
                return;
            }
            turret.getSettings().set(this.settingIndex, this.value);
            turret.setChanged();
        });
        c.setPacketHandled(true);
    }
}
