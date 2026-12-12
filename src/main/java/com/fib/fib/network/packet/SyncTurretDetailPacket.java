package com.fib.fib.network.packet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：同步炮塔详细信息（网络 ID、网络显示名、5 档名单策略、可用网络列表、电台总表、规则树 NBT）。
 */
public class SyncTurretDetailPacket {

    public final int turretEntityId;
    public final String turretName;
    public final String networkId;
    public final String networkDisplayName;
    public final int listPolicyOrdinal;
    public final CompoundTag ruleTreeTag;
    public final CompoundTag networkSnapshotTag;
    public final CompoundTag masterRuleTreeTag;

    public SyncTurretDetailPacket(int turretEntityId, String turretName, String networkId,
                                  CompoundTag ruleTreeTag, CompoundTag networkSnapshotTag) {
        this(turretEntityId, turretName, networkId, "", 2, ruleTreeTag, networkSnapshotTag, new CompoundTag());
    }

    public SyncTurretDetailPacket(int turretEntityId, String turretName, String networkId,
                                  String networkDisplayName, int listPolicyOrdinal,
                                  CompoundTag ruleTreeTag, CompoundTag networkSnapshotTag,
                                  CompoundTag masterRuleTreeTag) {
        this.turretEntityId = turretEntityId;
        this.turretName = turretName == null ? "" : turretName;
        this.networkId = networkId == null ? "" : networkId;
        this.networkDisplayName = networkDisplayName == null ? "" : networkDisplayName;
        this.listPolicyOrdinal = listPolicyOrdinal;
        this.ruleTreeTag = ruleTreeTag == null ? new CompoundTag() : ruleTreeTag;
        this.networkSnapshotTag = networkSnapshotTag == null ? new CompoundTag() : networkSnapshotTag;
        this.masterRuleTreeTag = masterRuleTreeTag == null ? new CompoundTag() : masterRuleTreeTag;
    }

    public SyncTurretDetailPacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
        this.turretName = buf.readUtf(128);
        this.networkId = buf.readUtf(64);
        this.networkDisplayName = buf.readUtf(64);
        this.listPolicyOrdinal = buf.readVarInt();
        CompoundTag rt = buf.readNbt();
        this.ruleTreeTag = rt == null ? new CompoundTag() : rt;
        CompoundTag nt = buf.readNbt();
        this.networkSnapshotTag = nt == null ? new CompoundTag() : nt;
        CompoundTag mt = buf.readNbt();
        this.masterRuleTreeTag = mt == null ? new CompoundTag() : mt;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
        buf.writeUtf(this.turretName, 128);
        buf.writeUtf(this.networkId, 64);
        buf.writeUtf(this.networkDisplayName, 64);
        buf.writeVarInt(this.listPolicyOrdinal);
        buf.writeNbt(this.ruleTreeTag);
        buf.writeNbt(this.networkSnapshotTag);
        buf.writeNbt(this.masterRuleTreeTag);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketBridge.onSyncTurretDetail(this));
        ctx.setPacketHandled(true);
        return true;
    }

    public static final class ClientPacketBridge {
        public static java.util.function.Consumer<SyncTurretDetailPacket> handler;

        public static void onSyncTurretDetail(SyncTurretDetailPacket pkt) {
            if (handler != null) {
                handler.accept(pkt);
            }
        }
    }
}
