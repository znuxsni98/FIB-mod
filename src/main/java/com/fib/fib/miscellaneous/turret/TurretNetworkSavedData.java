package com.fib.fib.miscellaneous.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 维度级持久化防御塔网络注册表（v4）。
 *
 * <p>v4 核心升级：</p>
 * <ul>
 *   <li><b>默认无网络</b>：新世界、新玩家、新炮塔默认均不属于任何网络（{@code ""}），必须由玩家按名称手动创建；</li>
 *   <li><b>按名称创建 & 128 上限</b>：1 座炮塔同时最多加入 1 个网络；1 个网络最多 128 台设备；1 名玩家可加入多个网络；</li>
 *   <li><b>三级玩家权限（Owner > Admin > Member）</b>：支持邀请、踢人、升降级、60s 交互式所有权转让与二次确认删网；</li>
 *   <li><b>电台总黑白名单 & 5 档策略</b>：每个网络持有一份共享 {@link TurretRuleTree}，成员按 5 档策略仲裁；</li>
 *   <li><b>5 层递归成员分组</b>：与黑白名单共享 {@code MAX_DEPTH = 5}；</li>
 *   <li><b>全网动态追踪标记</b>：支持中键 2s 标记生物并实时同步坐标给所有成员与雷达。</li>
 * </ul>
 */
public final class TurretNetworkSavedData extends SavedData {

    private static final String DATA_NAME = "fib_turret_networks";
    /** v4 起默认无网络（空字符串表示未接入任何网络）。 */
    public static final String DEFAULT_NETWORK_ID = "";
    public static final int MAX_DEVICES_PER_NETWORK = 128;
    public static final int MAX_GROUP_DEPTH = 5;
    /** 超过 100 tick（5 秒）未收到心跳视为离线/区块未加载。 */
    public static final long OFFLINE_TIMEOUT_TICKS = 100L;
    /** 所有权转让请求有效期（60 秒 = 1200 tick）。 */
    public static final long TRANSFER_TIMEOUT_TICKS = 1200L;

    public enum Doctrine {
        AUTO("自动联防"),
        ANTI_AIR("优先防空"),
        FOCUS_BOSS("集火高危"),
        MANUAL("手动指派");

        public final String label;

        Doctrine(String label) {
            this.label = label;
        }
    }

    public enum StatusCode {
        ONLINE,
        ISSUE,
        FAULT,
        OFFLINE
    }

    public enum PlayerRole {
        OWNER("创建者"),
        ADMIN("管理员"),
        MEMBER("成员");

        public final String label;

        PlayerRole(String label) {
            this.label = label;
        }
    }

    public enum ListPolicy {
        FOLLOW_RADIO("跟随总黑名单"),
        FOLLOW_TURRET("跟随炮塔黑名单"),
        HYBRID_RADIO_FIRST("混合(电台>炮塔)"),
        HYBRID_TURRET_FIRST("混合2(炮塔>电台)"),
        DISABLED("关闭");

        public final String label;

        ListPolicy(String label) {
            this.label = label;
        }
    }

    public static final class NetworkPlayer {
        public final UUID playerUuid;
        public String playerName;
        public PlayerRole role;

        public NetworkPlayer(UUID playerUuid, String playerName, PlayerRole role) {
            this.playerUuid = playerUuid;
            this.playerName = (playerName == null || playerName.isBlank()) ? playerUuid.toString().substring(0, 8) : playerName;
            this.role = role == null ? PlayerRole.MEMBER : role;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", this.playerUuid);
            t.putString("Name", this.playerName);
            t.putString("Role", this.role.name());
            return t;
        }

        public static NetworkPlayer load(CompoundTag t) {
            PlayerRole r = PlayerRole.MEMBER;
            try {
                r = PlayerRole.valueOf(t.getString("Role"));
            } catch (Exception ignored) {
            }
            return new NetworkPlayer(t.getUUID("Id"), t.getString("Name"), r);
        }
    }

    public static final class MemberSnapshot {
        public final UUID turretUuid;
        public String name = "盖特地狱火防空机炮";
        public String turretType = "防空机炮";
        public BlockPos pos = BlockPos.ZERO;
        @Nullable public UUID groupId;
        public boolean enabled = true;
        public float hp = 300f;
        public float maxHp = 300f;
        public int energy = 0;
        public int maxEnergy = 200000;
        public String ammoSummary = "";
        public int ammoCount = 0;
        public StatusCode status = StatusCode.ONLINE;
        public String statusReason = "在线";
        public double range = 64.0;
        @Nullable public UUID currentTargetUuid;
        public String currentTargetName = "";
        public long lastHeartbeatTick = 0L;
        public ListPolicy listPolicy = ListPolicy.HYBRID_RADIO_FIRST;

        public MemberSnapshot(UUID turretUuid) {
            this.turretUuid = turretUuid;
        }

        public StatusCode resolveStatus(long currentGameTime) {
            if (currentGameTime - this.lastHeartbeatTick > OFFLINE_TIMEOUT_TICKS) {
                return StatusCode.OFFLINE;
            }
            return this.status;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", this.turretUuid);
            t.putString("Name", this.name);
            t.putString("Type", this.turretType);
            t.putLong("Pos", this.pos.asLong());
            if (this.groupId != null) t.putUUID("GroupId", this.groupId);
            t.putBoolean("Enabled", this.enabled);
            t.putFloat("Hp", this.hp);
            t.putFloat("MaxHp", this.maxHp);
            t.putInt("Energy", this.energy);
            t.putInt("MaxEnergy", this.maxEnergy);
            t.putString("Ammo", this.ammoSummary);
            t.putInt("AmmoCount", this.ammoCount);
            t.putString("Status", this.status.name());
            t.putString("Reason", this.statusReason);
            t.putDouble("Range", this.range);
            if (this.currentTargetUuid != null) t.putUUID("TargetId", this.currentTargetUuid);
            t.putString("TargetName", this.currentTargetName);
            t.putLong("Heartbeat", this.lastHeartbeatTick);
            t.putString("ListPolicy", this.listPolicy.name());
            return t;
        }

        public static MemberSnapshot load(CompoundTag t) {
            MemberSnapshot m = new MemberSnapshot(t.getUUID("Id"));
            m.name = t.getString("Name");
            m.turretType = t.getString("Type");
            m.pos = BlockPos.of(t.getLong("Pos"));
            if (t.hasUUID("GroupId")) m.groupId = t.getUUID("GroupId");
            m.enabled = !t.contains("Enabled") || t.getBoolean("Enabled");
            m.hp = t.getFloat("Hp");
            m.maxHp = Math.max(1f, t.getFloat("MaxHp"));
            m.energy = t.getInt("Energy");
            m.maxEnergy = Math.max(1, t.getInt("MaxEnergy"));
            m.ammoSummary = t.getString("Ammo");
            m.ammoCount = t.getInt("AmmoCount");
            try {
                m.status = StatusCode.valueOf(t.getString("Status"));
            } catch (Exception ignored) {
                m.status = StatusCode.OFFLINE;
            }
            m.statusReason = t.getString("Reason");
            m.range = t.contains("Range") ? t.getDouble("Range") : 64.0;
            if (t.hasUUID("TargetId")) m.currentTargetUuid = t.getUUID("TargetId");
            m.currentTargetName = t.getString("TargetName");
            m.lastHeartbeatTick = t.getLong("Heartbeat");
            try {
                if (t.contains("ListPolicy")) {
                    m.listPolicy = ListPolicy.valueOf(t.getString("ListPolicy"));
                }
            } catch (Exception ignored) {
                m.listPolicy = ListPolicy.HYBRID_RADIO_FIRST;
            }
            return m;
        }
    }

    public static final class NetworkGroup {
        public final UUID groupId;
        @Nullable public UUID parentGroupId;
        public String name;
        public boolean expanded = true;
        public boolean enabled = true;

        public NetworkGroup(UUID groupId, @Nullable UUID parentGroupId, String name) {
            this.groupId = groupId;
            this.parentGroupId = parentGroupId;
            this.name = (name == null || name.isBlank()) ? "新建防线" : name;
        }

        public NetworkGroup(UUID groupId, String name) {
            this(groupId, null, name);
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", this.groupId);
            if (this.parentGroupId != null) t.putUUID("ParentId", this.parentGroupId);
            t.putString("Name", this.name);
            t.putBoolean("Expanded", this.expanded);
            t.putBoolean("Enabled", this.enabled);
            return t;
        }

        public static NetworkGroup load(CompoundTag t) {
            UUID parent = t.hasUUID("ParentId") ? t.getUUID("ParentId") : null;
            NetworkGroup g = new NetworkGroup(t.getUUID("Id"), parent, t.getString("Name"));
            g.expanded = !t.contains("Expanded") || t.getBoolean("Expanded");
            g.enabled = !t.contains("Enabled") || t.getBoolean("Enabled");
            return g;
        }
    }

    public static final class MarkedTarget {
        public UUID targetUuid;
        public int entityId;
        public String name = "";
        public double x, y, z;
        @Nullable public UUID markedBy;
        public long expireTick;
    }

    public static final class PendingTransfer {
        public final String networkId;
        public final UUID fromOwner;
        public final UUID toPlayer;
        public final long expireTick;

        public PendingTransfer(String networkId, UUID fromOwner, UUID toPlayer, long expireTick) {
            this.networkId = networkId;
            this.fromOwner = fromOwner;
            this.toPlayer = toPlayer;
            this.expireTick = expireTick;
        }
    }

    public static final class NetworkEntry {
        public final String networkId;
        public String displayName;
        public Doctrine doctrine = Doctrine.AUTO;
        public boolean globalCeasefire = false;
        public final Map<UUID, NetworkPlayer> players = new LinkedHashMap<>();
        public final Map<UUID, NetworkGroup> groups = new LinkedHashMap<>();
        public final Map<UUID, MemberSnapshot> members = new LinkedHashMap<>();
        public final TurretRuleTree masterRuleTree = new TurretRuleTree();
        @Nullable public MarkedTarget markedTarget = null;

        public NetworkEntry(String networkId, String displayName) {
            this.networkId = networkId;
            this.displayName = (displayName == null || displayName.isBlank()) ? networkId : displayName;
        }

        public boolean canAddDevice(UUID deviceId) {
            return this.members.containsKey(deviceId) || this.members.size() < MAX_DEVICES_PER_NETWORK;
        }

        /**
         * 网络所有者的 UUID。
         *
         * <p>{@code NetworkEntry} 没有 {@code ownerUuid} 字段，所有者是通过
         * {@link #players} 中 {@code role == PlayerRole.OWNER} 的条目表示的。
         * 本方法统一提供该查询，避免各处自行遍历导致逻辑不一致。</p>
         */
        @Nullable
        public UUID ownerUuid() {
            for (Map.Entry<UUID, NetworkPlayer> e : this.players.entrySet()) {
                if (e.getValue().role == PlayerRole.OWNER) {
                    return e.getKey();
                }
            }
            return null;
        }

        @Nullable
        public PlayerRole getRole(UUID playerUuid) {
            NetworkPlayer p = this.players.get(playerUuid);
            return p == null ? null : p.role;
        }

        public boolean isMember(UUID playerUuid) {
            return this.players.containsKey(playerUuid);
        }

        public boolean canManageDevices(UUID playerUuid) {
            return isMember(playerUuid);
        }

        public boolean canEditMasterList(UUID playerUuid) {
            PlayerRole r = getRole(playerUuid);
            return r == PlayerRole.OWNER || r == PlayerRole.ADMIN;
        }

        public boolean canInviteOrKick(UUID actorUuid, @Nullable UUID targetUuid) {
            PlayerRole actor = getRole(actorUuid);
            if (actor == null || actor == PlayerRole.MEMBER) return false;
            if (targetUuid == null) return true;
            if (actorUuid.equals(targetUuid)) return false;
            PlayerRole target = getRole(targetUuid);
            if (target == PlayerRole.OWNER) return false;
            return actor == PlayerRole.OWNER || target == PlayerRole.MEMBER;
        }

        public boolean canChangeRole(UUID actorUuid, UUID targetUuid) {
            PlayerRole actor = getRole(actorUuid);
            PlayerRole target = getRole(targetUuid);
            if (actor == null || target == null) return false;
            if (target == PlayerRole.OWNER || actorUuid.equals(targetUuid)) return false;
            return actor == PlayerRole.OWNER || actor == PlayerRole.ADMIN;
        }

        public boolean isOwner(UUID playerUuid) {
            return getRole(playerUuid) == PlayerRole.OWNER;
        }

        public int getGroupDepth(@Nullable UUID groupId) {
            int depth = 0;
            UUID cur = groupId;
            int guard = 0;
            while (cur != null && guard++ < 16) {
                NetworkGroup g = this.groups.get(cur);
                if (g == null) break;
                depth++;
                cur = g.parentGroupId;
            }
            return depth;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Id", this.networkId);
            t.putString("DisplayName", this.displayName);
            t.putString("Doctrine", this.doctrine.name());
            t.putBoolean("Ceasefire", this.globalCeasefire);
            ListTag pList = new ListTag();
            for (NetworkPlayer p : this.players.values()) pList.add(p.save());
            t.put("Players", pList);
            ListTag gList = new ListTag();
            for (NetworkGroup g : this.groups.values()) gList.add(g.save());
            t.put("Groups", gList);
            ListTag mList = new ListTag();
            for (MemberSnapshot m : this.members.values()) mList.add(m.save());
            t.put("Members", mList);
            t.put("MasterRuleTree", this.masterRuleTree.save());
            return t;
        }

        public static NetworkEntry load(CompoundTag t) {
            String id = t.getString("Id");
            String name = t.contains("DisplayName") ? t.getString("DisplayName") : id;
            NetworkEntry ne = new NetworkEntry(id, name);
            try {
                ne.doctrine = Doctrine.valueOf(t.getString("Doctrine"));
            } catch (Exception ignored) {
                ne.doctrine = Doctrine.AUTO;
            }
            ne.globalCeasefire = t.getBoolean("Ceasefire");
            ListTag pList = t.getList("Players", Tag.TAG_COMPOUND);
            for (int i = 0; i < pList.size(); i++) {
                NetworkPlayer p = NetworkPlayer.load(pList.getCompound(i));
                ne.players.put(p.playerUuid, p);
            }
            ListTag gList = t.getList("Groups", Tag.TAG_COMPOUND);
            for (int i = 0; i < gList.size(); i++) {
                NetworkGroup g = NetworkGroup.load(gList.getCompound(i));
                ne.groups.put(g.groupId, g);
            }
            ListTag mList = t.getList("Members", Tag.TAG_COMPOUND);
            for (int i = 0; i < mList.size(); i++) {
                MemberSnapshot m = MemberSnapshot.load(mList.getCompound(i));
                ne.members.put(m.turretUuid, m);
            }
            if (t.contains("MasterRuleTree", Tag.TAG_COMPOUND)) {
                ne.masterRuleTree.load(t.getCompound("MasterRuleTree"));
                ne.masterRuleTree.validateAll(true);
            }
            return ne;
        }
    }

    private final Map<String, NetworkEntry> networks = new LinkedHashMap<>();
    private final Map<UUID, PendingTransfer> pendingTransfers = new LinkedHashMap<>();

    public static TurretNetworkSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                TurretNetworkSavedData::load,
                TurretNetworkSavedData::new,
                DATA_NAME);
    }

    @Nullable
    public NetworkEntry getNetwork(@Nullable String networkId) {
        if (networkId == null || networkId.isBlank()) return null;
        return this.networks.get(networkId.trim());
    }

    /** 兼容旧调用：仅当 networkId 非空时查找或创建。空 ID 返回 null（零默认网络）。 */
    @Nullable
    public NetworkEntry getOrCreateNetwork(@Nullable String networkId) {
        if (networkId == null || networkId.isBlank()) {
            return null;
        }
        String key = networkId.trim();
        return this.networks.computeIfAbsent(key, k -> {
            setDirty();
            return new NetworkEntry(k, k);
        });
    }

    /** 玩家按名字创建新网络，自动生成唯一 ID 并设为 Owner。 */
    public NetworkEntry createNetwork(String displayName, UUID ownerUuid, String ownerName) {
        String cleanName = (displayName == null || displayName.isBlank()) ? "未命名防御网" : displayName.trim();
        String id;
        do {
            id = "NET-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        } while (this.networks.containsKey(id));
        NetworkEntry ne = new NetworkEntry(id, cleanName);
        ne.players.put(ownerUuid, new NetworkPlayer(ownerUuid, ownerName, PlayerRole.OWNER));
        this.networks.put(id, ne);
        setDirty();
        return ne;
    }

    public boolean deleteNetwork(String networkId, UUID actorUuid) {
        NetworkEntry net = getNetwork(networkId);
        if (net == null || !net.isOwner(actorUuid)) return false;
        this.networks.remove(networkId);
        setDirty();
        return true;
    }

    public List<String> listNetworkIds() {
        return new ArrayList<>(this.networks.keySet());
    }

    public java.util.Collection<NetworkEntry> listAllNetworks() {
        return this.networks.values();
    }

    /** 列出指定玩家已加入的所有网络（1 名玩家可加入多个网络）。 */
    public List<NetworkEntry> listPlayerNetworks(UUID playerUuid) {
        List<NetworkEntry> out = new ArrayList<>();
        for (NetworkEntry ne : this.networks.values()) {
            if (ne.isMember(playerUuid)) {
                out.add(ne);
            }
        }
        return out;
    }

    /** 1 座炮塔同时最多加入 1 个网络：若原本属于其他网络则自动迁出。 */
    public boolean assignTurretToNetwork(String targetNetworkId, MemberSnapshot snap, long gameTime) {
        NetworkEntry target = getNetwork(targetNetworkId);
        if (target == null || !target.canAddDevice(snap.turretUuid)) {
            return false;
        }
        for (NetworkEntry ne : this.networks.values()) {
            if (!ne.networkId.equals(target.networkId)) {
                ne.members.remove(snap.turretUuid);
            }
        }
        snap.lastHeartbeatTick = gameTime;
        target.members.put(snap.turretUuid, snap);
        setDirty();
        return true;
    }

    /** 炮塔每 20 tick 调用一次心跳上报，仅当已接入有效网络时才写入。 */
    public void reportHeartbeat(@Nullable String networkId, MemberSnapshot incoming, long gameTime) {
        NetworkEntry net = getNetwork(networkId);
        if (net == null) {
            return;
        }
        if (!net.canAddDevice(incoming.turretUuid)) {
            return;
        }
        MemberSnapshot existing = net.members.get(incoming.turretUuid);
        boolean persistentChanged = (existing == null);
        if (existing != null) {
            incoming.groupId = existing.groupId;
            incoming.listPolicy = existing.listPolicy;
            if (!java.util.Objects.equals(existing.pos, incoming.pos)
                    || !java.util.Objects.equals(existing.name, incoming.name)
                    || existing.enabled != incoming.enabled) {
                persistentChanged = true;
            }
        }
        incoming.lastHeartbeatTick = gameTime;
        net.members.put(incoming.turretUuid, incoming);
        if (persistentChanged) {
            setDirty();
        }
    }

    /** 创建成员分组（最多 5 层）。 */
    @Nullable
    public NetworkGroup createGroup(String networkId, @Nullable UUID parentGroupId, String name) {
        NetworkEntry net = getNetwork(networkId);
        if (net == null) return null;
        if (parentGroupId != null && net.getGroupDepth(parentGroupId) >= MAX_GROUP_DEPTH) {
            return null;
        }
        NetworkGroup g = new NetworkGroup(UUID.randomUUID(), parentGroupId, name);
        net.groups.put(g.groupId, g);
        setDirty();
        return g;
    }

    /** 仅解散组 (^)：组内子组与成员保留，向上一级回退（parentGroupId）。 */
    public void dissolveGroup(String networkId, UUID groupId) {
        NetworkEntry net = getNetwork(networkId);
        if (net == null) return;
        NetworkGroup removed = net.groups.remove(groupId);
        if (removed != null) {
            UUID fallback = removed.parentGroupId;
            for (NetworkGroup cg : net.groups.values()) {
                if (groupId.equals(cg.parentGroupId)) {
                    cg.parentGroupId = fallback;
                }
            }
            for (MemberSnapshot m : net.members.values()) {
                if (groupId.equals(m.groupId)) {
                    m.groupId = fallback;
                }
            }
            setDirty();
        }
    }

    public void removeMember(@Nullable String networkId, UUID turretUuid) {
        NetworkEntry net = getNetwork(networkId);
        if (net != null && net.members.remove(turretUuid) != null) {
            setDirty();
        }
    }

    public void removeMemberFromAllNetworks(UUID turretUuid) {
        boolean changed = false;
        for (NetworkEntry net : this.networks.values()) {
            if (net.members.remove(turretUuid) != null) {
                changed = true;
            }
        }
        if (changed) setDirty();
    }

    // ---------- 交互式所有权转让（60s） ----------

    public boolean requestOwnershipTransfer(String networkId, UUID fromOwner, UUID toPlayer, long gameTime) {
        NetworkEntry net = getNetwork(networkId);
        if (net == null || !net.isOwner(fromOwner) || !net.isMember(toPlayer) || fromOwner.equals(toPlayer)) {
            return false;
        }
        this.pendingTransfers.put(toPlayer,
                new PendingTransfer(networkId, fromOwner, toPlayer, gameTime + TRANSFER_TIMEOUT_TICKS));
        return true;
    }

    @Nullable
    public PendingTransfer acceptOwnershipTransfer(UUID receiverUuid, long gameTime) {
        PendingTransfer pt = this.pendingTransfers.remove(receiverUuid);
        if (pt == null || gameTime > pt.expireTick) return null;
        NetworkEntry net = getNetwork(pt.networkId);
        if (net == null || !net.isOwner(pt.fromOwner) || !net.isMember(receiverUuid)) return null;
        net.players.get(pt.fromOwner).role = PlayerRole.ADMIN;
        net.players.get(receiverUuid).role = PlayerRole.OWNER;
        setDirty();
        return pt;
    }

    @Nullable
    public PendingTransfer declineOwnershipTransfer(UUID receiverUuid) {
        return this.pendingTransfers.remove(receiverUuid);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (NetworkEntry net : this.networks.values()) {
            list.add(net.save());
        }
        tag.put("Networks", list);
        return tag;
    }

    public static TurretNetworkSavedData load(CompoundTag tag) {
        TurretNetworkSavedData data = new TurretNetworkSavedData();
        ListTag list = tag.getList("Networks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            NetworkEntry ne = NetworkEntry.load(list.getCompound(i));
            if (!ne.networkId.isBlank()) {
                data.networks.put(ne.networkId, ne);
            }
        }
        return data;
    }
}
