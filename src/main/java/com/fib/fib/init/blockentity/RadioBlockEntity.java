package com.fib.fib.init.blockentity;

import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.RadioRadarDataPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 战术电台方块实体（v4）：负责 10 tick 雷达扫描、多网络切换同步、总黑白名单与动态标记目标坐标追踪。
 */
public class RadioBlockEntity extends BlockEntity {

    public static final double SCAN_RADIUS = 256.0D;
    public static final int SCAN_INTERVAL = 10;

    /** v4 起默认无网络（空字符串）。 */
    private String networkId = "";
    private final java.util.Set<UUID> viewers = new java.util.HashSet<>();
    private final Map<UUID, String> playerSelectedNetworks = new HashMap<>();

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RADIO_BE.get(), pos, state);
    }

    public String getNetworkId() {
        return this.networkId;
    }

    public void setNetworkId(String id) {
        this.networkId = (id == null || id.isBlank()) ? "" : id.trim();
        setChanged();
    }

    public void setPlayerSelectedNetwork(UUID playerUuid, String netId) {
        if (playerUuid != null) {
            this.playerSelectedNetworks.put(playerUuid, netId == null ? "" : netId);
        }
    }

    public void addViewer(Player player) {
        if (player != null) {
            this.viewers.add(player.getUUID());
        }
    }

    public void removeViewer(Player player) {
        if (player != null) {
            this.viewers.remove(player.getUUID());
        }
    }

    private boolean hasViewer() {
        return !this.viewers.isEmpty();
    }

    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos,
                                  BlockState state, RadioBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (level.getGameTime() % SCAN_INTERVAL != 0) return;

        if (!be.hasViewer()) return;
        be.viewers.removeIf(id -> serverLevel.getPlayerByUUID(id) == null);
        if (!be.hasViewer()) {
            be.playerSelectedNetworks.keySet().removeIf(id -> serverLevel.getPlayerByUUID(id) == null);
            return;
        }
        be.scanAndBroadcast(serverLevel, pos);
    }

    private void scanAndBroadcast(ServerLevel level, BlockPos pos) {
        List<RadioRadarDataPacket.RadarEntityEntry> entities = scanEntities(level, pos);
        var data = TurretNetworkSavedData.get(level);

        for (UUID viewerId : new ArrayList<>(this.viewers)) {
            Player p = level.getPlayerByUUID(viewerId);
            if (!(p instanceof ServerPlayer sp)) {
                this.viewers.remove(viewerId);
                continue;
            }
            if (sp.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 4096.0D) {
                continue;
            }

            List<TurretNetworkSavedData.NetworkEntry> playerNets = data.listPlayerNetworks(viewerId);
            String activeNetId = this.playerSelectedNetworks.getOrDefault(viewerId, this.networkId);
            var entry = data.getNetwork(activeNetId);
            if (entry == null && !playerNets.isEmpty()) {
                entry = playerNets.get(0);
                activeNetId = entry.networkId;
                this.playerSelectedNetworks.put(viewerId, activeNetId);
            }

            CompoundTag availTag = new CompoundTag();
            ListTag netList = new ListTag();
            for (var ne : playerNets) {
                CompoundTag nt = new CompoundTag();
                nt.putString("Id", ne.networkId);
                nt.putString("Name", ne.displayName);
                nt.putInt("Count", ne.members.size());
                netList.add(nt);
            }
            availTag.put("Networks", netList);

            List<RadioRadarDataPacket.RadarTurretEntry> turrets = entry != null
                    ? scanTurrets(level, pos, entry) : List.of();
            String displayName = entry != null ? entry.displayName : "";
            int deviceCount = entry != null ? entry.members.size() : 0;
            int roleOrd = -1;
            TurretNetworkSavedData.Doctrine doctrine = TurretNetworkSavedData.Doctrine.AUTO;
            boolean ceasefire = false;
            CompoundTag playersTag = new CompoundTag();
            CompoundTag groupsTag = new CompoundTag();
            CompoundTag masterTag = new CompoundTag();
            UUID markedUuid = null;
            int markedEid = -1;
            String markedName = "";
            double mx = 0, my = 0, mz = 0;

            if (entry != null) {
                var r = entry.getRole(viewerId);
                roleOrd = r == null ? -1 : r.ordinal();
                doctrine = entry.doctrine;
                ceasefire = entry.globalCeasefire;

                ListTag pList = new ListTag();
                for (var np : entry.players.values()) pList.add(np.save());
                playersTag.put("Players", pList);

                ListTag gList = new ListTag();
                for (var ng : entry.groups.values()) gList.add(ng.save());
                groupsTag.put("Groups", gList);

                masterTag = entry.masterRuleTree.save();

                if (entry.markedTarget != null && level.getGameTime() <= entry.markedTarget.expireTick) {
                    Entity live = level.getEntity(entry.markedTarget.targetUuid);
                    if (live != null && live.isAlive()) {
                        entry.markedTarget.x = live.getX();
                        entry.markedTarget.y = live.getY();
                        entry.markedTarget.z = live.getZ();
                        entry.markedTarget.entityId = live.getId();
                    }
                    markedUuid = entry.markedTarget.targetUuid;
                    markedEid = entry.markedTarget.entityId;
                    markedName = entry.markedTarget.name;
                    mx = entry.markedTarget.x;
                    my = entry.markedTarget.y;
                    mz = entry.markedTarget.z;
                }
            }

            RadioRadarDataPacket pkt = new RadioRadarDataPacket(
                    activeNetId, displayName, deviceCount, TurretNetworkSavedData.MAX_DEVICES_PER_NETWORK,
                    roleOrd, doctrine, ceasefire, entities, turrets,
                    playersTag, groupsTag, masterTag, availTag,
                    markedUuid, markedEid, markedName, mx, my, mz);
            ModMessages.sendToPlayer(pkt, sp);
        }
    }

    private List<RadioRadarDataPacket.RadarEntityEntry> scanEntities(ServerLevel level, BlockPos pos) {
        List<RadioRadarDataPacket.RadarEntityEntry> out = new ArrayList<>();
        AABB box = new AABB(pos).inflate(SCAN_RADIUS);

        for (Entity e : level.getEntities((Entity) null, box, ent -> ent instanceof LivingEntity)) {
            if (!(e instanceof LivingEntity le) || !le.isAlive()) continue;
            RadioRadarDataPacket.RadarKind kind = classify(le);
            String typeId = "unknown", modId = "unknown";
            try {
                ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(le.getType());
                if (rl != null) {
                    typeId = rl.toString();
                    modId = rl.getNamespace();
                }
            } catch (Throwable t) {
                com.fib.fib.FIBMod.LOGGER.debug("Failed to resolve entity registry key for radar: {}", t.getMessage());
            }

            out.add(new RadioRadarDataPacket.RadarEntityEntry(
                    le.getId(), le.getUUID(), le.getName().getString(),
                    modId, typeId, kind,
                    le.getX(), le.getY(), le.getZ(),
                    le.getHealth(), le.getMaxHealth(), isHostile(le)));
        }
        return out;
    }

    private static RadioRadarDataPacket.RadarKind classify(LivingEntity le) {
        if (le instanceof Player) return RadioRadarDataPacket.RadarKind.PLAYER;
        String typeId = "";
        try {
            ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(le.getType());
            typeId = rl == null ? "" : rl.toString();
        } catch (Throwable e) {
            com.fib.fib.FIBMod.LOGGER.debug("Failed to classify radar entity type: {}", e.getMessage());
        }
        if (typeId.equals("spore:proto") || typeId.equals("spore:reconstructor")
                || typeId.startsWith("spore:hohlfresser") || typeId.startsWith("spore:leviathan")
                || typeId.startsWith("spore:howitzer") || typeId.startsWith("spore:hindenburg")
                || typeId.startsWith("spore:kraken") || typeId.startsWith("spore:verfall")) {
            return RadioRadarDataPacket.RadarKind.BOSS;
        }
        if (!le.onGround()) {
            for (int dy = 1; dy <= 8; dy++) {
                BlockPos below = le.blockPosition().below(dy);
                if (!le.level().getBlockState(below).isAir()) {
                    if (le.getY() - (below.getY() + 1) > 2.0D) {
                        return RadioRadarDataPacket.RadarKind.FLYING_HOSTILE;
                    }
                    break;
                }
            }
        }
        if (le instanceof Monster || le instanceof Enemy) {
            return RadioRadarDataPacket.RadarKind.GROUND_HOSTILE;
        }
        return RadioRadarDataPacket.RadarKind.PASSIVE;
    }

    private static boolean isHostile(LivingEntity le) {
        return le instanceof Enemy || le instanceof Monster;
    }

    private List<RadioRadarDataPacket.RadarTurretEntry> scanTurrets(
            ServerLevel level, BlockPos pos, TurretNetworkSavedData.NetworkEntry entry) {
        List<RadioRadarDataPacket.RadarTurretEntry> out = new ArrayList<>();
        long now = level.getGameTime();
        for (var snap : entry.members.values()) {
            if (snap.pos.distSqr(pos) > SCAN_RADIUS * SCAN_RADIUS) continue;
            int entityId = -1;
            Entity e = level.getEntity(snap.turretUuid);
            if (e != null) entityId = e.getId();
            var status = snap.resolveStatus(now);
            int energyPct = snap.maxEnergy > 0 ? (int) (snap.energy * 100L / snap.maxEnergy) : 0;

            out.add(new RadioRadarDataPacket.RadarTurretEntry(
                    entityId, snap.turretUuid, snap.name,
                    snap.pos.getX() + 0.5D, snap.pos.getY() + 0.5D, snap.pos.getZ() + 0.5D,
                    snap.range, status, snap.statusReason,
                    snap.hp, snap.maxHp, energyPct,
                    snap.ammoSummary, snap.ammoCount,
                    snap.currentTargetUuid, snap.currentTargetName,
                    snap.enabled, snap.groupId, snap.listPolicy.ordinal()));
        }
        return out;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("NetworkId", this.networkId == null ? "" : this.networkId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        this.networkId = tag.contains("NetworkId") ? tag.getString("NetworkId") : "";
    }
}
