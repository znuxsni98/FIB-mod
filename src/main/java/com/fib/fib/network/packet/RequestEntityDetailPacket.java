package com.fib.fib.network.packet;

import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.network.ModMessages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S：在电台雷达点击生物图标时请求该实体的完整详情（血量、Buff、火力分配）。
 */
public class RequestEntityDetailPacket {

    private static final double MAX_QUERY_DIST_SQR = 256.0D * 256.0D;

    private final int entityId;
    private final String networkId;

    public RequestEntityDetailPacket(int entityId, String networkId) {
        this.entityId = entityId;
        this.networkId = networkId == null ? TurretNetworkSavedData.DEFAULT_NETWORK_ID : networkId;
    }

    public RequestEntityDetailPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.networkId = buf.readUtf(64);
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeUtf(this.networkId, 64);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            var net = TurretNetworkSavedData.get(sl).getNetwork(this.networkId);
            if (net == null || !net.isMember(player.getUUID())) return;

            Entity entity = sl.getEntity(this.entityId);
            if (!(entity instanceof LivingEntity le)) return;
            if (player.distanceToSqr(le) > MAX_QUERY_DIST_SQR) return;

            float hp = le.getHealth();
            float maxHp = le.getMaxHealth();
            float absorption = le.getAbsorptionAmount();
            double armor = le.getAttributeValue(Attributes.ARMOR);
            double toughness = le.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            boolean fireImmune = le.fireImmune();
            String aggroName = "";
            if (le instanceof Mob mob && mob.getTarget() != null) {
                aggroName = mob.getTarget().getDisplayName().getString();
            }

            List<SyncEntityDetailPacket.BuffEntry> buffs = new ArrayList<>();
            for (MobEffectInstance inst : le.getActiveEffects()) {
                var rl = ForgeRegistries.MOB_EFFECTS.getKey(inst.getEffect());
                if (rl != null) {
                    buffs.add(new SyncEntityDetailPacket.BuffEntry(
                            rl.toString(),
                            inst.getEffect().getDisplayName().getString(),
                            inst.getAmplifier(),
                            inst.getDuration(),
                            inst.getEffect().isBeneficial()));
                }
            }

            // 汇总射程内网络炮塔对该目标的分配状态
            List<UUID> activeShooters = TurretFireLease.getShootersOf(sl, le.getUUID());
            List<SyncEntityDetailPacket.TurretAssignEntry> assigns = new ArrayList<>();
            long now = sl.getGameTime();
            for (var m : net.members.values()) {
                double dist = Math.sqrt(m.pos.distToCenterSqr(le.getX(), le.getY(), le.getZ()));
                if (dist <= m.range * 1.25) {
                    boolean assigned = activeShooters.contains(m.turretUuid)
                            || le.getUUID().equals(TurretFireLease.getManualTarget(sl, m.turretUuid));
                    assigns.add(new SyncEntityDetailPacket.TurretAssignEntry(
                            m.turretUuid, m.name, m.pos, dist, m.resolveStatus(now), m.statusReason, assigned));
                }
            }

            ModMessages.sendToPlayer(new SyncEntityDetailPacket(
                    this.entityId, le.getUUID(), le.getDisplayName().getString(),
                    hp, maxHp, absorption, (float) armor, (float) toughness, fireImmune,
                    aggroName, buffs, assigns), player);
        });
        ctx.setPacketHandled(true);
        return true;
    }
}
