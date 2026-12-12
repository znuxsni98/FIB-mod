package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C：向电台「实体详情」界面推送生命、护甲、Buff 与射程内炮塔火力分配状态。
 */
public class SyncEntityDetailPacket {

    public record BuffEntry(
            String effectId,
            String displayName,
            int amplifier,
            int durationTicks,
            boolean beneficial
    ) {}

    public record TurretAssignEntry(
            UUID turretUuid,
            String name,
            BlockPos pos,
            double distance,
            TurretNetworkSavedData.StatusCode status,
            String statusReason,
            boolean assigned
    ) {}

    public final int entityId;
    public final UUID entityUuid;
    public final String displayName;
    public final float hp;
    public final float maxHp;
    public final float absorption;
    public final float armor;
    public final float toughness;
    public final boolean fireImmune;
    public final String aggroTargetName;
    public final List<BuffEntry> buffs;
    public final List<TurretAssignEntry> turretAssigns;

    public SyncEntityDetailPacket(int entityId, UUID entityUuid, String displayName,
                                  float hp, float maxHp, float absorption, float armor, float toughness,
                                  boolean fireImmune, String aggroTargetName,
                                  List<BuffEntry> buffs, List<TurretAssignEntry> turretAssigns) {
        this.entityId = entityId;
        this.entityUuid = entityUuid;
        this.displayName = displayName;
        this.hp = hp;
        this.maxHp = maxHp;
        this.absorption = absorption;
        this.armor = armor;
        this.toughness = toughness;
        this.fireImmune = fireImmune;
        this.aggroTargetName = aggroTargetName == null ? "" : aggroTargetName;
        this.buffs = buffs;
        this.turretAssigns = turretAssigns;
    }

    public SyncEntityDetailPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.entityUuid = buf.readUUID();
        this.displayName = buf.readUtf(64);
        this.hp = buf.readFloat();
        this.maxHp = buf.readFloat();
        this.absorption = buf.readFloat();
        this.armor = buf.readFloat();
        this.toughness = buf.readFloat();
        this.fireImmune = buf.readBoolean();
        this.aggroTargetName = buf.readUtf(64);

        int bc = buf.readVarInt();
        this.buffs = new ArrayList<>(bc);
        for (int i = 0; i < bc; i++) {
            this.buffs.add(new BuffEntry(
                    buf.readUtf(128), buf.readUtf(64),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
        }

        int tc = buf.readVarInt();
        this.turretAssigns = new ArrayList<>(tc);
        for (int i = 0; i < tc; i++) {
            this.turretAssigns.add(new TurretAssignEntry(
                    buf.readUUID(), buf.readUtf(64), buf.readBlockPos(),
                    buf.readDouble(), buf.readEnum(TurretNetworkSavedData.StatusCode.class),
                    buf.readUtf(64), buf.readBoolean()));
        }
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeUUID(this.entityUuid);
        buf.writeUtf(this.displayName, 64);
        buf.writeFloat(this.hp);
        buf.writeFloat(this.maxHp);
        buf.writeFloat(this.absorption);
        buf.writeFloat(this.armor);
        buf.writeFloat(this.toughness);
        buf.writeBoolean(this.fireImmune);
        buf.writeUtf(this.aggroTargetName, 64);

        buf.writeVarInt(this.buffs.size());
        for (BuffEntry b : this.buffs) {
            buf.writeUtf(b.effectId(), 128);
            buf.writeUtf(b.displayName(), 64);
            buf.writeVarInt(b.amplifier());
            buf.writeVarInt(b.durationTicks());
            buf.writeBoolean(b.beneficial());
        }

        buf.writeVarInt(this.turretAssigns.size());
        for (TurretAssignEntry a : this.turretAssigns) {
            buf.writeUUID(a.turretUuid());
            buf.writeUtf(a.name(), 64);
            buf.writeBlockPos(a.pos());
            buf.writeDouble(a.distance());
            buf.writeEnum(a.status());
            buf.writeUtf(a.statusReason(), 64);
            buf.writeBoolean(a.assigned());
        }
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientBridge.onEntityDetail(this));
        ctx.setPacketHandled(true);
        return true;
    }

    public static final class ClientBridge {
        public static java.util.function.Consumer<SyncEntityDetailPacket> handler;

        public static void onEntityDetail(SyncEntityDetailPacket pkt) {
            if (handler != null) handler.accept(pkt);
        }
    }
}
