package com.fib.fib.network.packet;

import com.fib.fib.init.blockentity.RadioBlockEntity;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * C2S：电台战术指令、多网络管理、三级权限、总黑白名单与 5 档策略控制包（v4）。
 */
public class RadioCommandPacket {

    private static final long MAX_NBT_BYTES = 262144L;
    private static final int MAX_UUID_LIST_SIZE = 64;
    private static final double MAX_RADIO_INTERACT_DIST_SQR = 64.0D * 64.0D;

    public enum Command {
        ASSIGN_TURRET,
        UNASSIGN_TURRET,
        ASSIGN_NETWORK_ALL,
        RELEASE_TARGET_ALL,
        SET_DOCTRINE,
        TOGGLE_GLOBAL_CEASEFIRE,
        // v4 多网络与权限
        CREATE_NETWORK,
        SWITCH_NETWORK,
        JOIN_TURRET_TO_NETWORK,
        LEAVE_TURRET_NETWORK,
        DELETE_NETWORK,
        INVITE_PLAYER,
        KICK_PLAYER,
        SET_PLAYER_ROLE,
        REQUEST_TRANSFER,
        ACCEPT_TRANSFER,
        DECLINE_TRANSFER,
        // v4 总黑白名单、5 档策略、5 层分组、手动接管
        UPDATE_MASTER_RULE_TREE,
        SET_TURRET_POLICY,
        CREATE_GROUP,
        DISSOLVE_GROUP,
        MOVE_TURRET_GROUP,
        MARK_TARGET,
        SET_TURRET_MANUAL_MODE,
        // v5 雷达右键战术指令
        TACTICAL_ATTACK,
        TACTICAL_ROCKET_STRIKE,
        // 兼容 Create: Sentry Mechanical Arm 一键扫描入网
        SCAN_SENTRY_ARMS
    }

    private final Command command;
    private final String networkId;
    @Nullable private final UUID turretUuid;
    @Nullable private final UUID targetUuid;
    private final int extraOrdinal;
    private final String textArg;
    @Nullable private final BlockPos radioPos;
    @Nullable private final CompoundTag nbtArg;

    public RadioCommandPacket(Command command, String networkId,
                              @Nullable UUID turretUuid, @Nullable UUID targetUuid, int extraOrdinal) {
        this(command, networkId, turretUuid, targetUuid, extraOrdinal, "", null, null);
    }

    public RadioCommandPacket(Command command, String networkId,
                              @Nullable UUID turretUuid, @Nullable UUID targetUuid,
                              int extraOrdinal, String textArg,
                              @Nullable BlockPos radioPos, @Nullable CompoundTag nbtArg) {
        this.command = command;
        this.networkId = networkId == null ? "" : networkId;
        this.turretUuid = turretUuid;
        this.targetUuid = targetUuid;
        this.extraOrdinal = extraOrdinal;
        this.textArg = textArg == null ? "" : textArg;
        this.radioPos = radioPos;
        this.nbtArg = nbtArg;
    }

    public RadioCommandPacket(FriendlyByteBuf buf) {
        this.command = buf.readEnum(Command.class);
        this.networkId = buf.readUtf(64);
        this.turretUuid = buf.readBoolean() ? buf.readUUID() : null;
        this.targetUuid = buf.readBoolean() ? buf.readUUID() : null;
        this.extraOrdinal = buf.readVarInt();
        this.textArg = buf.readUtf(128);
        this.radioPos = buf.readBoolean() ? buf.readBlockPos() : null;
        this.nbtArg = buf.readBoolean() ? buf.readNbt(new NbtAccounter(MAX_NBT_BYTES)) : null;
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeEnum(this.command);
        buf.writeUtf(this.networkId, 64);
        buf.writeBoolean(this.turretUuid != null);
        if (this.turretUuid != null) buf.writeUUID(this.turretUuid);
        buf.writeBoolean(this.targetUuid != null);
        if (this.targetUuid != null) buf.writeUUID(this.targetUuid);
        buf.writeVarInt(this.extraOrdinal);
        buf.writeUtf(this.textArg, 128);
        buf.writeBoolean(this.radioPos != null);
        if (this.radioPos != null) buf.writeBlockPos(this.radioPos);
        buf.writeBoolean(this.nbtArg != null);
        if (this.nbtArg != null) buf.writeNbt(this.nbtArg);
    }

    private static boolean canAccessRadio(ServerPlayer player, ServerLevel sl, @Nullable BlockPos pos) {
        return pos != null
                && sl.isLoaded(pos)
                && player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= MAX_RADIO_INTERACT_DIST_SQR;
    }

    private static boolean canCommandTurret(ServerPlayer player, ServerLevel sl,
                                            @Nullable TurretNetworkSavedData.NetworkEntry net,
                                            UUID turretUuid) {
        Entity te = sl.getEntity(turretUuid);
        if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
            return true;
        }
        return net != null && net.isMember(player.getUUID()) && net.members.containsKey(turretUuid);
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            var data = TurretNetworkSavedData.get(sl);
            var net = data.getNetwork(this.networkId);

            switch (this.command) {
                case CREATE_NETWORK -> {
                    var created = data.createNetwork(this.textArg, player.getUUID(), player.getGameProfile().getName());
                    if (canAccessRadio(player, sl, this.radioPos)
                            && sl.getBlockEntity(this.radioPos) instanceof RadioBlockEntity rbe) {
                        rbe.setPlayerSelectedNetwork(player.getUUID(), created.networkId);
                    }
                    if (this.turretUuid != null) {
                        Entity te = sl.getEntity(this.turretUuid);
                        if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
                            turret.setNetworkId(created.networkId);
                            var snap = new TurretNetworkSavedData.MemberSnapshot(turret.getUUID());
                            snap.name = turret.getTurretAlias().isBlank() ? "炮塔" : turret.getTurretAlias();
                            snap.pos = turret.blockPosition();
                            snap.listPolicy = turret.getListPolicy();
                            data.assignTurretToNetwork(created.networkId, snap, sl.getGameTime());
                            com.fib.fib.network.ModMessages.sendToPlayer(turret.buildSyncDetailPacket(player), player);
                        }
                    }
                    player.sendSystemMessage(Component.literal("§a已创建防御网络「" + created.displayName + "」"));
                }
                case SWITCH_NETWORK -> {
                    if (!canAccessRadio(player, sl, this.radioPos)) return;
                    if (!this.networkId.isEmpty() && (net == null || !net.isMember(player.getUUID()))) return;
                    if (sl.getBlockEntity(this.radioPos) instanceof RadioBlockEntity rbe) {
                        rbe.setPlayerSelectedNetwork(player.getUUID(), this.networkId);
                    }
                }
                case JOIN_TURRET_TO_NETWORK -> {
                    if (net == null || !net.canManageDevices(player.getUUID()) || this.turretUuid == null) return;
                    Entity te = sl.getEntity(this.turretUuid);
                    if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
                        var snap = new TurretNetworkSavedData.MemberSnapshot(turret.getUUID());
                        snap.name = turret.getTurretAlias().isBlank() ? "炮塔" : turret.getTurretAlias();
                        snap.pos = turret.blockPosition();
                        snap.listPolicy = turret.getListPolicy();
                        if (data.assignTurretToNetwork(net.networkId, snap, sl.getGameTime())) {
                            turret.setNetworkId(net.networkId);
                            com.fib.fib.network.ModMessages.sendToPlayer(turret.buildSyncDetailPacket(player), player);
                            if (net.members.size() > 5) {
                                com.fib.fib.miscellaneous.turret.TurretAdvancements.grant(
                                        player, com.fib.fib.miscellaneous.turret.TurretAdvancements.DEFENSE_POSITION);
                            }
                        } else {
                            player.sendSystemMessage(Component.literal("§c网络设备已达 128 上限，无法接入。"));
                        }
                    }
                }
                case LEAVE_TURRET_NETWORK -> {
                    if (this.turretUuid == null) return;
                    Entity te = sl.getEntity(this.turretUuid);
                    if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
                        data.removeMemberFromAllNetworks(turret.getUUID());
                        turret.setNetworkId("");
                        com.fib.fib.network.ModMessages.sendToPlayer(turret.buildSyncDetailPacket(player), player);
                    } else if (net != null && net.canManageDevices(player.getUUID())) {
                        var snap = net.members.get(this.turretUuid);
                        if (com.fib.fib.compat.sentryarm.SentryArmRadioCompat.isSentrySnapshot(snap)) {
                            data.removeMemberFromAllNetworks(this.turretUuid);
                            TurretFireLease.releaseManual(this.turretUuid);
                            com.fib.fib.compat.sentryarm.SentryArmRadioCompat.clearImmediateTarget(sl, snap.pos);
                            player.sendSystemMessage(Component.literal("§e已将哨戒动力臂移出网络「" + net.displayName + "」"));
                        }
                    }
                }
                case DELETE_NETWORK -> {
                    if (net != null && data.deleteNetwork(net.networkId, player.getUUID())) {
                        for (var m : net.members.values()) {
                            Entity te = sl.getEntity(m.turretUuid);
                            if (te instanceof AbstractTurretEntity turret) {
                                turret.setNetworkId("");
                            }
                        }
                        player.sendSystemMessage(Component.literal("§e已删除防御网络「" + net.displayName + "」"));
                    }
                }
                case INVITE_PLAYER -> {
                    if (net == null || !net.canInviteOrKick(player.getUUID(), null)) return;
                    ServerPlayer targetP = sl.getServer().getPlayerList().getPlayerByName(this.textArg.trim());
                    if (targetP != null) {
                        net.players.putIfAbsent(targetP.getUUID(),
                                new TurretNetworkSavedData.NetworkPlayer(
                                        targetP.getUUID(), targetP.getGameProfile().getName(),
                                        TurretNetworkSavedData.PlayerRole.MEMBER));
                        data.setDirty();
                        targetP.sendSystemMessage(Component.literal("§b你已被邀请加入防御网络「" + net.displayName + "」"));
                    }
                }
                case KICK_PLAYER -> {
                    if (net != null && this.targetUuid != null && net.canInviteOrKick(player.getUUID(), this.targetUuid)) {
                        net.players.remove(this.targetUuid);
                        data.setDirty();
                    }
                }
                case SET_PLAYER_ROLE -> {
                    if (net != null && this.targetUuid != null && net.canChangeRole(player.getUUID(), this.targetUuid)) {
                        var np = net.players.get(this.targetUuid);
                        if (np != null) {
                            np.role = (this.extraOrdinal == 1)
                                    ? TurretNetworkSavedData.PlayerRole.ADMIN
                                    : TurretNetworkSavedData.PlayerRole.MEMBER;
                            data.setDirty();
                        }
                    }
                }
                case REQUEST_TRANSFER -> {
                    if (net != null && this.targetUuid != null
                            && data.requestOwnershipTransfer(net.networkId, player.getUUID(), this.targetUuid, sl.getGameTime())) {
                        ServerPlayer receiver = sl.getServer().getPlayerList().getPlayer(this.targetUuid);
                        if (receiver != null) {
                            MutableComponent msg = Component.literal("[" + player.getGameProfile().getName()
                                    + "] 请求将防御网络「" + net.displayName + "」转让给你 —— ");
                            MutableComponent accept = Component.literal("[同意接收]")
                                    .withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                                    "/fib_net_accept " + net.networkId)));
                            MutableComponent decline = Component.literal(" [拒绝]")
                                    .withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                                    "/fib_net_decline " + net.networkId)));
                            receiver.sendSystemMessage(msg.append(accept).append(decline));
                        }
                    }
                }
                case ACCEPT_TRANSFER -> {
                    var pt = data.acceptOwnershipTransfer(player.getUUID(), sl.getGameTime());
                    if (pt != null) {
                        player.sendSystemMessage(Component.literal("§a你已成为防御网络的新创建者！"));
                    }
                }
                case DECLINE_TRANSFER -> data.declineOwnershipTransfer(player.getUUID());
                case UPDATE_MASTER_RULE_TREE -> {
                    if (net != null && net.canEditMasterList(player.getUUID()) && this.nbtArg != null) {
                        net.masterRuleTree.load(this.nbtArg);
                        net.masterRuleTree.validateAll(true);
                        data.setDirty();
                    }
                }
                case SET_TURRET_POLICY -> {
                    var policies = TurretNetworkSavedData.ListPolicy.values();
                    if (this.turretUuid != null && this.extraOrdinal >= 0 && this.extraOrdinal < policies.length) {
                        var pol = policies[this.extraOrdinal];
                        boolean authorized = false;
                        Entity te = sl.getEntity(this.turretUuid);
                        if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
                            turret.setListPolicy(pol);
                            authorized = true;
                        }
                        if (net != null && net.members.containsKey(this.turretUuid)
                                && (authorized || net.canManageDevices(player.getUUID()))) {
                            net.members.get(this.turretUuid).listPolicy = pol;
                            data.setDirty();
                        }
                    }
                }
                case CREATE_GROUP -> {
                    if (net != null && net.canManageDevices(player.getUUID())) {
                        data.createGroup(net.networkId, this.targetUuid, this.textArg);
                    }
                }
                case DISSOLVE_GROUP -> {
                    if (net != null && net.canManageDevices(player.getUUID()) && this.targetUuid != null) {
                        data.dissolveGroup(net.networkId, this.targetUuid);
                    }
                }
                case MOVE_TURRET_GROUP -> {
                    if (net != null && net.canManageDevices(player.getUUID()) && this.turretUuid != null) {
                        var m = net.members.get(this.turretUuid);
                        if (m != null) {
                            m.groupId = this.targetUuid;
                            data.setDirty();
                        }
                    }
                }
                case ASSIGN_TURRET -> {
                    if (this.turretUuid != null && this.targetUuid != null
                            && canCommandTurret(player, sl, net, this.turretUuid)) {
                        TurretFireLease.assignManual(sl, this.turretUuid, this.targetUuid, 0);
                    }
                }
                case UNASSIGN_TURRET -> {
                    if (this.turretUuid != null && canCommandTurret(player, sl, net, this.turretUuid)) {
                        TurretFireLease.releaseManual(this.turretUuid);
                        if (net != null) {
                            var snap = net.members.get(this.turretUuid);
                            if (com.fib.fib.compat.sentryarm.SentryArmRadioCompat.isSentrySnapshot(snap)) {
                                com.fib.fib.compat.sentryarm.SentryArmRadioCompat.clearImmediateTarget(sl, snap.pos);
                            }
                        }
                    }
                }
                case ASSIGN_NETWORK_ALL -> {
                    if (net != null && net.isMember(player.getUUID()) && this.targetUuid != null) {
                        for (var m : net.members.values()) {
                            TurretFireLease.assignManual(sl, m.turretUuid, this.targetUuid, 0);
                        }
                    }
                }
                case RELEASE_TARGET_ALL -> {
                    if (net != null && net.isMember(player.getUUID()) && this.targetUuid != null) {
                        for (var m : net.members.values()) {
                            if (this.targetUuid.equals(TurretFireLease.getManualTarget(sl, m.turretUuid))) {
                                TurretFireLease.releaseManual(m.turretUuid);
                            }
                        }
                    }
                }
                case SET_DOCTRINE -> {
                    if (net != null && net.isMember(player.getUUID())) {
                        var values = TurretNetworkSavedData.Doctrine.values();
                        if (this.extraOrdinal >= 0 && this.extraOrdinal < values.length) {
                            net.doctrine = values[this.extraOrdinal];
                            data.setDirty();
                        }
                    }
                }
                case TOGGLE_GLOBAL_CEASEFIRE -> {
                    if (net != null && net.isMember(player.getUUID())) {
                        net.globalCeasefire = !net.globalCeasefire;
                        data.setDirty();
                        com.fib.fib.compat.sentryarm.SentryArmRadioCompat.applyImmediateCeasefire(sl, net);
                    }
                }
                case MARK_TARGET -> {
                    if (net != null && net.isMember(player.getUUID()) && this.targetUuid != null) {
                        Entity e = sl.getEntity(this.targetUuid);
                        if (e instanceof LivingEntity le && le.isAlive()) {
                            var mt = new TurretNetworkSavedData.MarkedTarget();
                            mt.targetUuid = le.getUUID();
                            mt.entityId = le.getId();
                            mt.name = le.getName().getString();
                            mt.x = le.getX();
                            mt.y = le.getY();
                            mt.z = le.getZ();
                            mt.markedBy = player.getUUID();
                            mt.expireTick = sl.getGameTime() + 600L;
                            net.markedTarget = mt;
                        }
                    }
                }
                case SET_TURRET_MANUAL_MODE -> {
                    if (this.turretUuid != null) {
                        Entity te = sl.getEntity(this.turretUuid);
                        if (te instanceof AbstractTurretEntity turret && turret.canAccess(player)) {
                            turret.setManualOperator(this.extraOrdinal != 0 ? player : null);
                        }
                    }
                }
                case TACTICAL_ATTACK -> {
                    if (net == null || !net.isMember(player.getUUID()) || this.nbtArg == null) return;
                    var turretUuids = readUuidList(this.nbtArg, "TurretUuids");
                    var targetUuids = readUuidList(this.nbtArg, "TargetUuids");
                    if (targetUuids.isEmpty() && this.targetUuid != null) {
                        targetUuids.add(this.targetUuid);
                    }
                    java.util.List<LivingEntity> targets = new java.util.ArrayList<>();
                    for (UUID tid : targetUuids) {
                        Entity te = sl.getEntity(tid);
                        if (te instanceof LivingEntity le && le.isAlive()) {
                            targets.add(le);
                        }
                    }
                    java.util.List<AbstractTurretEntity> candidates = resolveCandidateTurrets(
                            sl, net, player, turretUuids,
                            targets.isEmpty() ? player.position() : targets.get(0).position());
                    java.util.List<TurretNetworkSavedData.MemberSnapshot> sentryCandidates = new java.util.ArrayList<>();
                    if (!turretUuids.isEmpty()) {
                        for (UUID uid : turretUuids) {
                            var snap = net.members.get(uid);
                            if (com.fib.fib.compat.sentryarm.SentryArmRadioCompat.isSentrySnapshot(snap)) {
                                sentryCandidates.add(snap);
                            }
                        }
                    } else {
                        for (var snap : net.members.values()) {
                            if (com.fib.fib.compat.sentryarm.SentryArmRadioCompat.isSentrySnapshot(snap)) {
                                sentryCandidates.add(snap);
                            }
                        }
                    }
                    int accepted = 0;
                    for (int i = 0; i < candidates.size(); i++) {
                        AbstractTurretEntity turret = candidates.get(i);
                        if (!turret.isAlive() || turret.isRemoved() || targets.isEmpty()) continue;
                        LivingEntity tgt = targets.get(i % targets.size());
                        if (turret.position().distanceTo(tgt.position()) <= Math.max(48.0D, turret.getWeaponId().damageRange + 16.0D)) {
                            TurretFireLease.assignManual(sl, turret.getUUID(), tgt.getUUID(), 1200);
                            accepted++;
                        }
                    }
                    for (int i = 0; i < sentryCandidates.size(); i++) {
                        if (targets.isEmpty()) break;
                        var snap = sentryCandidates.get(i);
                        LivingEntity tgt = targets.get((candidates.size() + i) % targets.size());
                        if (com.fib.fib.compat.sentryarm.SentryArmRadioCompat.applyImmediateTarget(sl, snap.pos, tgt)) {
                            TurretFireLease.assignManual(sl, snap.turretUuid, tgt.getUUID(), 1200);
                            accepted++;
                        }
                    }
                    com.fib.fib.network.ModMessages.sendToPlayer(
                            new RadioCommandResultPacket(accepted, candidates.size() + sentryCandidates.size()), player);
                }
                case SCAN_SENTRY_ARMS -> {
                    if (net != null && net.canManageDevices(player.getUUID())
                            && canAccessRadio(player, sl, this.radioPos)) {
                        com.fib.fib.compat.sentryarm.SentryArmRadioCompat.scanAndEnrollNearby(
                                sl, this.radioPos, net, data, player);
                    }
                }
                case TACTICAL_ROCKET_STRIKE -> {
                    if (net == null || !net.isMember(player.getUUID()) || this.nbtArg == null) return;
                    var turretUuids = readUuidList(this.nbtArg, "TurretUuids");
                    var kind = com.fib.fib.miscellaneous.turret.TurretRocketKind.byOrdinal(this.extraOrdinal);
                    double tx = this.nbtArg.getDouble("TargetX");
                    double ty = this.nbtArg.getDouble("TargetY");
                    double tz = this.nbtArg.getDouble("TargetZ");
                    if (!Double.isFinite(tx) || !Double.isFinite(ty) || !Double.isFinite(tz)) return;
                    net.minecraft.world.phys.Vec3 tgtPos = new net.minecraft.world.phys.Vec3(tx, ty, tz);
                    LivingEntity tgtEntity = null;
                    if (this.targetUuid != null && sl.getEntity(this.targetUuid) instanceof LivingEntity le && le.isAlive()) {
                        tgtEntity = le;
                        tgtPos = le.getBoundingBox().getCenter();
                    }
                    java.util.List<AbstractTurretEntity> candidates = resolveCandidateTurrets(sl, net, player, turretUuids, tgtPos);
                    int accepted = 0;
                    for (AbstractTurretEntity turret : candidates) {
                        if (!turret.isAlive() || turret.isRemoved()) continue;
                        if (turret.getManualRocketAmmo() <= 0) continue;
                        if (turret.position().distanceTo(tgtPos) > 160.0D) continue;
                        net.minecraft.world.phys.Vec3 from = turret.getEyePosition();
                        net.minecraft.world.phys.Vec3 dir = tgtPos.subtract(from).normalize();
                        com.fib.fib.miscellaneous.turret.TurretRocketManager.spawnRocket(
                                sl, turret, kind, from, dir,
                                kind != com.fib.fib.miscellaneous.turret.TurretRocketKind.FLARE,
                                kind == com.fib.fib.miscellaneous.turret.TurretRocketKind.HELLFIRE,
                                tgtEntity, tgtPos);
                        accepted++;
                    }
                    com.fib.fib.network.ModMessages.sendToPlayer(
                            new RadioCommandResultPacket(accepted, candidates.size()), player);
                }
            }
        });
        ctx.setPacketHandled(true);
        return true;
    }

    private static java.util.List<UUID> readUuidList(CompoundTag tag, String key) {
        java.util.List<UUID> out = new java.util.ArrayList<>();
        if (!tag.contains(key, net.minecraft.nbt.Tag.TAG_LIST)) return out;
        var list = tag.getList(key, net.minecraft.nbt.Tag.TAG_INT_ARRAY);
        int limit = Math.min(list.size(), MAX_UUID_LIST_SIZE);
        for (int i = 0; i < limit; i++) {
            out.add(net.minecraft.nbt.NbtUtils.loadUUID(list.get(i)));
        }
        return out;
    }

    private static java.util.List<AbstractTurretEntity> resolveCandidateTurrets(
            ServerLevel sl,
            TurretNetworkSavedData.NetworkEntry net,
            ServerPlayer player,
            java.util.List<UUID> selectedUuids,
            net.minecraft.world.phys.Vec3 sortCenter) {
        java.util.List<AbstractTurretEntity> list = new java.util.ArrayList<>();
        if (!selectedUuids.isEmpty()) {
            for (UUID uid : selectedUuids) {
                Entity e = sl.getEntity(uid);
                if (e instanceof AbstractTurretEntity t && t.isAlive()
                        && (net.members.containsKey(uid) || t.canAccess(player))) {
                    list.add(t);
                }
            }
        } else {
            for (UUID uid : net.members.keySet()) {
                Entity e = sl.getEntity(uid);
                if (e instanceof AbstractTurretEntity t && t.isAlive()) {
                    list.add(t);
                }
            }
            list.sort(java.util.Comparator.comparingDouble(t -> t.position().distanceToSqr(sortCenter)));
        }
        return list;
    }
}
