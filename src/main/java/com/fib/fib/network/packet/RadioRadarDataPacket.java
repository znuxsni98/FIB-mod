package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C：战术电台雷达与网络总控实时帧数据包（v4）。
 */
public class RadioRadarDataPacket {

    public enum RadarKind {
        PLAYER,
        GROUND_HOSTILE,
        FLYING_HOSTILE,
        MISSILE,
        BOSS,
        PASSIVE
    }

    public record RadarEntityEntry(
            int entityId,
            UUID uuid,
            String name,
            String modId,
            String typeId,
            RadarKind kind,
            double x, double y, double z,
            float hp, float maxHp,
            boolean isHostile
    ) {}

    public record RadarTurretEntry(
            int entityId,
            UUID uuid,
            String name,
            double x, double y, double z,
            double range,
            TurretNetworkSavedData.StatusCode status,
            String statusReason,
            float hp, float maxHp,
            int energyPct,
            String ammoSummary,
            int ammoCount,
            @Nullable UUID targetUuid,
            String targetName,
            boolean enabled,
            @Nullable UUID groupId,
            int listPolicyOrdinal
    ) {}

    public final String networkId;
    public final String networkDisplayName;
    public final int deviceCount;
    public final int maxDevices;
    public final int playerRoleOrdinal; // -1 = 非成员, 0 = OWNER, 1 = ADMIN, 2 = MEMBER
    public final TurretNetworkSavedData.Doctrine doctrine;
    public final boolean globalCeasefire;
    public final List<RadarEntityEntry> entities;
    public final List<RadarTurretEntry> turrets;
    public final CompoundTag playersTag;
    public final CompoundTag groupsTag;
    public final CompoundTag masterRuleTreeTag;
    public final CompoundTag availableNetworksTag;
    @Nullable public final UUID markedTargetUuid;
    public final int markedEntityId;
    public final String markedName;
    public final double markedX, markedY, markedZ;

    public RadioRadarDataPacket(
            String networkId,
            String networkDisplayName,
            int deviceCount,
            int maxDevices,
            int playerRoleOrdinal,
            TurretNetworkSavedData.Doctrine doctrine,
            boolean globalCeasefire,
            List<RadarEntityEntry> entities,
            List<RadarTurretEntry> turrets,
            CompoundTag playersTag,
            CompoundTag groupsTag,
            CompoundTag masterRuleTreeTag,
            CompoundTag availableNetworksTag,
            @Nullable UUID markedTargetUuid,
            int markedEntityId,
            String markedName,
            double markedX, double markedY, double markedZ) {
        this.networkId = networkId == null ? "" : networkId;
        this.networkDisplayName = networkDisplayName == null ? "" : networkDisplayName;
        this.deviceCount = deviceCount;
        this.maxDevices = maxDevices;
        this.playerRoleOrdinal = playerRoleOrdinal;
        this.doctrine = doctrine == null ? TurretNetworkSavedData.Doctrine.AUTO : doctrine;
        this.globalCeasefire = globalCeasefire;
        this.entities = entities;
        this.turrets = turrets;
        this.playersTag = playersTag == null ? new CompoundTag() : playersTag;
        this.groupsTag = groupsTag == null ? new CompoundTag() : groupsTag;
        this.masterRuleTreeTag = masterRuleTreeTag == null ? new CompoundTag() : masterRuleTreeTag;
        this.availableNetworksTag = availableNetworksTag == null ? new CompoundTag() : availableNetworksTag;
        this.markedTargetUuid = markedTargetUuid;
        this.markedEntityId = markedEntityId;
        this.markedName = markedName == null ? "" : markedName;
        this.markedX = markedX;
        this.markedY = markedY;
        this.markedZ = markedZ;
    }

    public RadioRadarDataPacket(FriendlyByteBuf buf) {
        this.networkId = buf.readUtf(64);
        this.networkDisplayName = buf.readUtf(64);
        this.deviceCount = buf.readVarInt();
        this.maxDevices = buf.readVarInt();
        this.playerRoleOrdinal = buf.readVarInt();
        this.doctrine = buf.readEnum(TurretNetworkSavedData.Doctrine.class);
        this.globalCeasefire = buf.readBoolean();

        int ec = buf.readVarInt();
        this.entities = new ArrayList<>(ec);
        for (int i = 0; i < ec; i++) {
            this.entities.add(new RadarEntityEntry(
                    buf.readVarInt(),
                    buf.readUUID(),
                    buf.readUtf(64),
                    buf.readUtf(64),
                    buf.readUtf(128),
                    buf.readEnum(RadarKind.class),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(),
                    buf.readBoolean()));
        }

        int tc = buf.readVarInt();
        this.turrets = new ArrayList<>(tc);
        for (int i = 0; i < tc; i++) {
            int eid = buf.readVarInt();
            UUID uid = buf.readUUID();
            String name = buf.readUtf(64);
            double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
            double range = buf.readDouble();
            var st = buf.readEnum(TurretNetworkSavedData.StatusCode.class);
            String reason = buf.readUtf(64);
            float hp = buf.readFloat(), maxHp = buf.readFloat();
            int ep = buf.readVarInt();
            String ammo = buf.readUtf(64);
            int ac = buf.readVarInt();
            UUID tid = buf.readBoolean() ? buf.readUUID() : null;
            String tname = buf.readUtf(64);
            boolean en = buf.readBoolean();
            UUID gid = buf.readBoolean() ? buf.readUUID() : null;
            int pol = buf.readVarInt();
            this.turrets.add(new RadarTurretEntry(
                    eid, uid, name, x, y, z, range, st, reason, hp, maxHp, ep, ammo, ac, tid, tname, en, gid, pol));
        }

        CompoundTag pt = buf.readNbt();
        this.playersTag = pt == null ? new CompoundTag() : pt;
        CompoundTag gt = buf.readNbt();
        this.groupsTag = gt == null ? new CompoundTag() : gt;
        CompoundTag mt = buf.readNbt();
        this.masterRuleTreeTag = mt == null ? new CompoundTag() : mt;
        CompoundTag at = buf.readNbt();
        this.availableNetworksTag = at == null ? new CompoundTag() : at;
        this.markedTargetUuid = buf.readBoolean() ? buf.readUUID() : null;
        this.markedEntityId = buf.readVarInt();
        this.markedName = buf.readUtf(64);
        this.markedX = buf.readDouble();
        this.markedY = buf.readDouble();
        this.markedZ = buf.readDouble();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeUtf(this.networkId, 64);
        buf.writeUtf(this.networkDisplayName, 64);
        buf.writeVarInt(this.deviceCount);
        buf.writeVarInt(this.maxDevices);
        buf.writeVarInt(this.playerRoleOrdinal);
        buf.writeEnum(this.doctrine);
        buf.writeBoolean(this.globalCeasefire);

        buf.writeVarInt(this.entities.size());
        for (RadarEntityEntry e : this.entities) {
            buf.writeVarInt(e.entityId());
            buf.writeUUID(e.uuid());
            buf.writeUtf(e.name(), 64);
            buf.writeUtf(e.modId(), 64);
            buf.writeUtf(e.typeId(), 128);
            buf.writeEnum(e.kind());
            buf.writeDouble(e.x());
            buf.writeDouble(e.y());
            buf.writeDouble(e.z());
            buf.writeFloat(e.hp());
            buf.writeFloat(e.maxHp());
            buf.writeBoolean(e.isHostile());
        }

        buf.writeVarInt(this.turrets.size());
        for (RadarTurretEntry t : this.turrets) {
            buf.writeVarInt(t.entityId());
            buf.writeUUID(t.uuid());
            buf.writeUtf(t.name(), 64);
            buf.writeDouble(t.x());
            buf.writeDouble(t.y());
            buf.writeDouble(t.z());
            buf.writeDouble(t.range());
            buf.writeEnum(t.status());
            buf.writeUtf(t.statusReason(), 64);
            buf.writeFloat(t.hp());
            buf.writeFloat(t.maxHp());
            buf.writeVarInt(t.energyPct());
            buf.writeUtf(t.ammoSummary(), 64);
            buf.writeVarInt(t.ammoCount());
            buf.writeBoolean(t.targetUuid() != null);
            if (t.targetUuid() != null) buf.writeUUID(t.targetUuid());
            buf.writeUtf(t.targetName(), 64);
            buf.writeBoolean(t.enabled());
            buf.writeBoolean(t.groupId() != null);
            if (t.groupId() != null) buf.writeUUID(t.groupId());
            buf.writeVarInt(t.listPolicyOrdinal());
        }

        buf.writeNbt(this.playersTag);
        buf.writeNbt(this.groupsTag);
        buf.writeNbt(this.masterRuleTreeTag);
        buf.writeNbt(this.availableNetworksTag);
        buf.writeBoolean(this.markedTargetUuid != null);
        if (this.markedTargetUuid != null) buf.writeUUID(this.markedTargetUuid);
        buf.writeVarInt(this.markedEntityId);
        buf.writeUtf(this.markedName, 64);
        buf.writeDouble(this.markedX);
        buf.writeDouble(this.markedY);
        buf.writeDouble(this.markedZ);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientBridge.onRadarData(this));
        ctx.setPacketHandled(true);
        return true;
    }

    public static final class ClientBridge {
        public static java.util.function.Consumer<RadioRadarDataPacket> handler;

        public static void onRadarData(RadioRadarDataPacket pkt) {
            if (handler != null) handler.accept(pkt);
        }
    }
}
