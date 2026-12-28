package com.fib.fib.network.packet;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.network.ModMessages;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：客户端提交更新后的树形黑白名单，服务端直接写入炮塔实体 {@link AbstractTurretEntity#applyRuleTree}
 * 并执行权威校验、热路径投影与回传最新状态（彻底修复黑白名单不能保存的问题）。
 */
public class UpdateTurretRuleTreePacket {

    private static final long MAX_NBT_BYTES = 262144L;
    private static final double MAX_INTERACT_DIST_SQR = 64.0D * 64.0D;

    private final int turretEntityId;
    private final CompoundTag ruleTreeTag;

    public UpdateTurretRuleTreePacket(int turretEntityId, CompoundTag ruleTreeTag) {
        this.turretEntityId = turretEntityId;
        this.ruleTreeTag = ruleTreeTag == null ? new CompoundTag() : ruleTreeTag;
    }

    public UpdateTurretRuleTreePacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
        CompoundTag t = buf.readNbt(new NbtAccounter(MAX_NBT_BYTES));
        this.ruleTreeTag = t == null ? new CompoundTag() : t;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
        buf.writeNbt(this.ruleTreeTag);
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
            // 关键修复：真正写入炮塔实体的 ruleTree 并投影回 Set，标记持久化！
            turret.applyRuleTree(this.ruleTreeTag);
            ModMessages.sendToPlayer(new SyncTurretDetailPacket(
                    this.turretEntityId,
                    turret.getTurretAlias().isBlank() ? turret.getDisplayName().getString() : turret.getTurretAlias(),
                    turret.getNetworkId(),
                    turret.getRuleTree().save(),
                    new CompoundTag()), player);
        });
        ctx.setPacketHandled(true);
        return true;
    }
}
