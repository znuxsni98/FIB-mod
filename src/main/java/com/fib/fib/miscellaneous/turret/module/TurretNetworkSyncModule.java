package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import com.fib.fib.network.packet.SyncTurretDetailPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * 炮塔网络同步与电台心跳组件：负责构建客户端详情包、解析网络总规则树与上报定时心跳。
 */
public final class TurretNetworkSyncModule {

    private TurretNetworkSyncModule() {
    }

    @Nullable
    public static TurretRuleTree resolveRadioMasterTree(AbstractTurretEntity turret, ServerLevel sl) {
        String networkId = turret.getNetworkId();
        if (networkId == null || networkId.isBlank()) {
            return null;
        }
        var net = TurretNetworkSavedData.get(sl).getNetwork(networkId);
        return net != null ? net.masterRuleTree : null;
    }

    public static SyncTurretDetailPacket buildSyncDetailPacket(
            AbstractTurretEntity turret, @Nullable ServerPlayer player) {
        turret.getRuleTree().validateAll(true);
        String netDisplayName = "";
        CompoundTag availTag = new CompoundTag();
        CompoundTag masterTag = new CompoundTag();
        if (turret.level() instanceof ServerLevel sl) {
            var data = TurretNetworkSavedData.get(sl);
            var net = data.getNetwork(turret.getNetworkId());
            if (net != null) {
                netDisplayName = net.displayName;
                masterTag = net.masterRuleTree.save();
            }
            if (player != null) {
                ListTag list = new ListTag();
                for (var ne : data.listPlayerNetworks(player.getUUID())) {
                    CompoundTag nt = new CompoundTag();
                    nt.putString("Id", ne.networkId);
                    nt.putString("Name", ne.displayName);
                    nt.putInt("Count", ne.members.size());
                    list.add(nt);
                }
                availTag.put("Networks", list);
            }
        }
        String alias = turret.getTurretAlias();
        return new SyncTurretDetailPacket(
                turret.getId(),
                alias == null || alias.isBlank() ? turret.turretDisplayNamePublic() : alias,
                turret.getNetworkId(),
                netDisplayName,
                turret.getListPolicy().ordinal(),
                turret.getRuleTree().save(),
                availTag,
                masterTag);
    }

    public static void reportNetworkHeartbeat(AbstractTurretEntity turret, ServerLevel level) {
        try {
            if (!turret.getSettings().isNetworkShare()) {
                return;
            }
            var data = TurretNetworkSavedData.get(level);
            var snap = new TurretNetworkSavedData.MemberSnapshot(turret.getUUID());
            String alias = turret.getTurretAlias();
            snap.name = alias == null || alias.isBlank() ? turret.turretDisplayNamePublic() : alias;
            snap.turretType = turret.turretDisplayNamePublic();
            snap.pos = turret.blockPosition();
            snap.enabled = true;
            snap.hp = turret.getHealth();
            snap.maxHp = turret.maxHealth();

            int e = turret.getEnergyStorage().getEnergyStored();
            int eMax = Math.max(1, turret.getEnergyStorage().getMaxEnergyStored());
            snap.energy = e;
            snap.maxEnergy = eMax;
            snap.ammoCount = turret.ammoCount();
            String ammoLabel = turret.syncedAmmoLabel();
            snap.ammoSummary = ammoLabel == null ? "" : ammoLabel;
            snap.range = turret.effectiveDamageRangePublic(turret.getWeaponId());

            LivingEntity tgt = turret.getTargetEntity();
            if (tgt != null) {
                snap.currentTargetUuid = tgt.getUUID();
                snap.currentTargetName = tgt.getName().getString();
            }

            float energyRatio = (float) e / eMax;
            int ammo = snap.ammoCount;
            if (e <= 0 || ammo <= 0) {
                snap.status = TurretNetworkSavedData.StatusCode.FAULT;
                snap.statusReason = e <= 0 ? "无电力" : "无弹药";
            } else if (energyRatio < 0.2F || ammo < 15) {
                snap.status = TurretNetworkSavedData.StatusCode.ISSUE;
                snap.statusReason = energyRatio < 0.2F ? "电力不足" : "弹药不足";
            } else {
                snap.status = TurretNetworkSavedData.StatusCode.ONLINE;
                snap.statusReason = "在线";
            }

            data.reportHeartbeat(turret.getNetworkId(), snap, level.getGameTime());
        } catch (Throwable ex) {
            FIBMod.LOGGER.debug("Turret heartbeat report failed for {}: {}", turret.getUUID(), ex.getMessage());
        }
    }
}
