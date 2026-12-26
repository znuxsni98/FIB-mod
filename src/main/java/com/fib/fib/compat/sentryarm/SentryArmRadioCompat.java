package com.fib.fib.compat.sentryarm;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 战术电台 × Create: Sentry Mechanical Arm（机械动力：哨戒动力臂）零硬依赖软兼容桥接器。
 *
 * <p>严格遵循零编译期硬依赖原则：未安装 {@code sentrymechanicalarm} 模组时所有方法均为轻量无操作；
 * 安装后通过一次性缓存反射驱动 {@code euphy.upo.sentrymechanicalarm.content.SentryArmBlockEntity}：</p>
 * <ul>
 *   <li><b>便捷入网</b>：支持在电台界面一键扫描 256 格内已加载哨戒动力臂接入当前网络，也支持手持「战术电台」右键哨戒动力臂快速入网（潜行右键移出）；</li>
 *   <li><b>实时遥测</b>：每 10 tick 上报坐标、射程、RPM 动力百分比、TaCZ 弹药总量、当前锁定目标与工作状态到电台雷达与 Xaero 战术大地图；</li>
 *   <li><b>协同火控</b>：全面响应电台全局停火、单机启停、手动集火指派、战术大地图框选攻击、中键 2s 动态标记、联防模式（自动/防空/高危/手动）与总黑白名单 5 档策略。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SentryArmRadioCompat {

    public static final String MOD_ID = "sentrymechanicalarm";
    public static final String SENTRY_ARM_TYPE = "sentry_mechanical_arm";
    private static final String SENTRY_BE_CLASS_NAME =
            "euphy.upo.sentrymechanicalarm.content.SentryArmBlockEntity";

    private static volatile boolean reflectionInit = false;
    private static volatile boolean reflectionAvailable = false;

    private static Class<?> sentryBeClass;
    private static Field fCachedTarget;
    private static Field fCachedTargetBlock;
    private static Field fScanCooldown;
    private static Field fShootDelayAccumulator;
    private static Field fCurrentStatus;
    private static Field fAttachedAmmoBoxes;
    private static Method mGetHeldItem;
    private static Method mGetSentryRange;
    private static Method mSetTargetId;
    private static Method mGetBestTargetPos;
    private static Method mGetSpeed;

    private SentryArmRadioCompat() {
    }

    public static boolean isModLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    private static boolean ensureReflection() {
        if (!isModLoaded()) return false;
        if (reflectionInit) return reflectionAvailable;
        synchronized (SentryArmRadioCompat.class) {
            if (reflectionInit) return reflectionAvailable;
            try {
                Class<?> cls = Class.forName(SENTRY_BE_CLASS_NAME);
                sentryBeClass = cls;

                fCachedTarget = cls.getDeclaredField("cachedTarget");
                fCachedTarget.setAccessible(true);

                fCachedTargetBlock = cls.getDeclaredField("cachedTargetBlock");
                fCachedTargetBlock.setAccessible(true);

                fScanCooldown = cls.getDeclaredField("scanCooldown");
                fScanCooldown.setAccessible(true);

                fShootDelayAccumulator = cls.getDeclaredField("shootDelayAccumulator");
                fShootDelayAccumulator.setAccessible(true);

                fCurrentStatus = cls.getDeclaredField("currentStatus");
                fCurrentStatus.setAccessible(true);

                fAttachedAmmoBoxes = cls.getDeclaredField("attachedAmmoBoxes");
                fAttachedAmmoBoxes.setAccessible(true);

                mGetHeldItem = cls.getMethod("getHeldItem");
                mGetSpeed = cls.getMethod("getSpeed");

                mGetSentryRange = cls.getDeclaredMethod("getSentryRange");
                mGetSentryRange.setAccessible(true);

                mSetTargetId = cls.getDeclaredMethod("setTargetId", int.class);
                mSetTargetId.setAccessible(true);

                mGetBestTargetPos = cls.getDeclaredMethod("getBestTargetPos", LivingEntity.class);
                mGetBestTargetPos.setAccessible(true);

                reflectionAvailable = true;
            } catch (Throwable ignored) {
                reflectionAvailable = false;
            } finally {
                reflectionInit = true;
            }
        }
        return reflectionAvailable;
    }

    public static boolean isSentryArm(@Nullable BlockEntity be) {
        return be != null && ensureReflection() && sentryBeClass.isInstance(be);
    }

    public static boolean isSentrySnapshot(@Nullable TurretNetworkSavedData.MemberSnapshot snap) {
        return snap != null && SENTRY_ARM_TYPE.equals(snap.turretType);
    }

    public static UUID sentryUuid(ServerLevel level, BlockPos pos) {
        String key = "fib_sentry_arm:" + level.dimension().location() + ":" + pos.asLong();
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    // ==================================================================
    // 1. 便捷入网：手持战术电台右键哨戒动力臂 / 电台界面一键扫描
    // ==================================================================

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickSentryArm(PlayerInteractEvent.RightClickBlock event) {
        if (!isModLoaded() || event.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        if (held.isEmpty() || !held.is(ModBlocks.RADIO_STATION.get().asItem())) return;

        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!isSentryArm(be)) return;

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        if (!(event.getLevel() instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return;

        TurretNetworkSavedData data = TurretNetworkSavedData.get(sl);
        UUID sid = sentryUuid(sl, event.getPos());

        if (sp.isShiftKeyDown()) {
            TurretNetworkSavedData.NetworkEntry existingNet = findNetworkOfMember(data, sid);
            if (existingNet == null) {
                sp.displayClientMessage(Component.literal("§7该哨戒动力臂尚未接入任何电台网络"), true);
                return;
            }
            if (!existingNet.canManageDevices(sp.getUUID())) {
                sp.displayClientMessage(Component.literal("§c你没有权限管理网络「" + existingNet.displayName + "」的设备"), true);
                return;
            }
            data.removeMemberFromAllNetworks(sid);
            TurretFireLease.releaseManual(sid);
            sp.displayClientMessage(Component.literal("§e已将哨戒动力臂移出网络「" + existingNet.displayName + "」"), true);
            return;
        }

        List<TurretNetworkSavedData.NetworkEntry> playerNets = data.listPlayerNetworks(sp.getUUID());
        if (playerNets.isEmpty()) {
            sp.displayClientMessage(Component.literal("§c请先在战术电台创建或加入一个防御网络"), true);
            return;
        }
        TurretNetworkSavedData.NetworkEntry targetNet = playerNets.get(0);
        TurretNetworkSavedData.MemberSnapshot snap = buildSnapshot(sl, event.getPos(), be, targetNet, sl.getGameTime());
        if (data.assignTurretToNetwork(targetNet.networkId, snap, sl.getGameTime())) {
            sp.displayClientMessage(Component.literal("§a已将哨戒动力臂接入网络「" + targetNet.displayName + "」"), true);
        } else {
            sp.displayClientMessage(Component.literal("§c网络设备已达 128 上限，无法接入"), true);
        }
    }

    /** 电台界面一键扫描周边 256 格已加载区块内的哨戒动力臂并接入指定网络。 */
    public static int scanAndEnrollNearby(
            ServerLevel sl,
            @Nullable BlockPos center,
            TurretNetworkSavedData.NetworkEntry net,
            TurretNetworkSavedData data,
            ServerPlayer player) {
        if (!ensureReflection() || net == null) {
            player.sendSystemMessage(Component.literal("§c未检测到 Create: Sentry Mechanical Arm 模组。"));
            return 0;
        }
        if (!net.canManageDevices(player.getUUID())) {
            player.sendSystemMessage(Component.literal("§c你没有权限向该网络添加设备。"));
            return 0;
        }

        BlockPos origin = center != null ? center : player.blockPosition();
        int radiusBlocks = 256;
        double radiusSq = (double) radiusBlocks * radiusBlocks;
        int cCx = origin.getX() >> 4;
        int cCz = origin.getZ() >> 4;
        int chunkRadius = 16;

        int added = 0;
        int alreadyIn = 0;
        boolean hitLimit = false;
        long now = sl.getGameTime();

        for (int dz = -chunkRadius; dz <= chunkRadius && !hitLimit; dz++) {
            for (int dx = -chunkRadius; dx <= chunkRadius && !hitLimit; dx++) {
                int cx = cCx + dx;
                int cz = cCz + dz;
                if (!sl.hasChunk(cx, cz)) continue;
                LevelChunk chunk = sl.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!isSentryArm(be)) continue;
                    BlockPos pos = be.getBlockPos();
                    if (pos.distSqr(origin) > radiusSq) continue;

                    UUID sid = sentryUuid(sl, pos);
                    if (net.members.containsKey(sid)) {
                        alreadyIn++;
                        continue;
                    }
                    if (!net.canAddDevice(sid)) {
                        hitLimit = true;
                        break;
                    }
                    TurretNetworkSavedData.MemberSnapshot snap = buildSnapshot(sl, pos, be, net, now);
                    if (data.assignTurretToNetwork(net.networkId, snap, now)) {
                        added++;
                    }
                }
            }
        }

        if (added > 0) {
            player.sendSystemMessage(Component.literal("§a已扫描并接入 " + added + " 台哨戒动力臂到网络「" + net.displayName + "」"
                    + (hitLimit ? "§e（已达 128 上限）" : "")));
        } else if (alreadyIn > 0) {
            player.sendSystemMessage(Component.literal("§7周边 256 格内的 " + alreadyIn + " 台哨戒动力臂均已在网络中。"));
        } else {
            player.sendSystemMessage(Component.literal("§e周边 256 格已加载区块内未发现哨戒动力臂。"));
        }
        return added;
    }

    // ==================================================================
    // 2. 服务端 Tick：实时遥测心跳 + 电台火控指令执行
    // ==================================================================

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel sl)) return;
        if (!ensureReflection()) return;

        long now = sl.getGameTime();
        TurretNetworkSavedData data = TurretNetworkSavedData.get(sl);
        var allNetworks = data.listAllNetworks();
        if (allNetworks.isEmpty()) return;

        boolean telemetryTick = (now % 10L == 0L);
        boolean ruleTick = (now % 5L == 0L);

        for (TurretNetworkSavedData.NetworkEntry net : allNetworks) {
            if (net.members.isEmpty()) continue;

            List<UUID> removedIds = null;
            RuleCache ruleCache = null;

            for (TurretNetworkSavedData.MemberSnapshot snap : net.members.values()) {
                if (!isSentrySnapshot(snap)) continue;
                if (!sl.isLoaded(snap.pos)) continue;

                BlockEntity be = sl.getBlockEntity(snap.pos);
                if (!isSentryArm(be)) {
                    if (removedIds == null) removedIds = new ArrayList<>();
                    removedIds.add(snap.turretUuid);
                    continue;
                }

                // 1) 停火 / 禁用 / 策略关闭：立即解除锁定并抑制扫描开火
                if (net.globalCeasefire || !snap.enabled
                        || snap.listPolicy == TurretNetworkSavedData.ListPolicy.DISABLED) {
                    suppressFire(be);
                } else {
                    // 2) 手动指派集火目标（最高优先级）
                    UUID manualTargetId = TurretFireLease.getManualTarget(sl, snap.turretUuid);
                    boolean manualApplied = false;
                    if (manualTargetId != null) {
                        Entity e = sl.getEntity(manualTargetId);
                        if (e instanceof LivingEntity le && le.isAlive() && !le.isSpectator()) {
                            double range = getSentryRange(be);
                            if (le.distanceToSqr(snap.pos.getCenter()) <= range * range
                                    && hasLineOfSight(be, le)) {
                                setSentryTarget(be, le);
                                manualApplied = true;
                            }
                        } else {
                            TurretFireLease.releaseManual(snap.turretUuid);
                        }
                    }

                    if (!manualApplied) {
                        // 3) 手动联防模式：无手动指派且无标记目标时待命
                        LivingEntity marked = resolveMarkedTarget(sl, net, snap.pos, getSentryRange(be));
                        if (net.doctrine == TurretNetworkSavedData.Doctrine.MANUAL) {
                            if (marked != null && hasLineOfSight(be, marked)) {
                                setSentryTarget(be, marked);
                            } else {
                                suppressFire(be);
                            }
                        } else if (ruleTick) {
                            if (ruleCache == null) {
                                ruleCache = RuleCache.from(net);
                            }
                            enforceRulesAndDoctrine(sl, be, net, snap, ruleCache, marked, now);
                        }
                    }
                }

                // 4) 每 10 tick 上报一次实时遥测快照 + 共享威胁视野
                if (telemetryTick) {
                    updateSnapshotInPlace(sl, snap.pos, be, net, snap, now);
                    LivingEntity curTarget = getCachedTarget(be);
                    if (curTarget != null && curTarget.isAlive()) {
                        TurretFireLease.reportDetection(net.networkId, curTarget, now);
                    }
                }
            }

            if (removedIds != null) {
                for (UUID rid : removedIds) {
                    net.members.remove(rid);
                    TurretFireLease.releaseManual(rid);
                }
                data.setDirty();
            }
        }
    }

    /** 指令立即生效接口：在玩家下达集火/停火/解除指令的同一 tick 立刻同步到哨戒动力臂。 */
    public static boolean applyImmediateTarget(ServerLevel sl, BlockPos pos, LivingEntity target) {
        if (!ensureReflection() || !sl.isLoaded(pos)) return false;
        BlockEntity be = sl.getBlockEntity(pos);
        if (!isSentryArm(be)) return false;
        double range = getSentryRange(be);
        if (target.distanceToSqr(pos.getCenter()) > (range + 16.0D) * (range + 16.0D)) {
            return false;
        }
        if (target.distanceToSqr(pos.getCenter()) <= range * range && hasLineOfSight(be, target)) {
            setSentryTarget(be, target);
        }
        return true;
    }

    public static void clearImmediateTarget(ServerLevel sl, BlockPos pos) {
        if (!ensureReflection() || !sl.isLoaded(pos)) return;
        BlockEntity be = sl.getBlockEntity(pos);
        if (isSentryArm(be)) {
            clearTarget(be);
        }
    }

    public static void applyImmediateCeasefire(ServerLevel sl, TurretNetworkSavedData.NetworkEntry net) {
        if (!ensureReflection() || net == null || !net.globalCeasefire) return;
        for (TurretNetworkSavedData.MemberSnapshot snap : net.members.values()) {
            if (!isSentrySnapshot(snap) || !sl.isLoaded(snap.pos)) continue;
            BlockEntity be = sl.getBlockEntity(snap.pos);
            if (isSentryArm(be)) {
                suppressFire(be);
            }
        }
    }

    // ==================================================================
    // 3. 规则树与联防模式仲裁
    // ==================================================================

    private static void enforceRulesAndDoctrine(
            ServerLevel sl,
            BlockEntity be,
            TurretNetworkSavedData.NetworkEntry net,
            TurretNetworkSavedData.MemberSnapshot snap,
            RuleCache rules,
            @Nullable LivingEntity marked,
            long now) {
        boolean useRadioRules = snap.listPolicy == TurretNetworkSavedData.ListPolicy.FOLLOW_RADIO
                || snap.listPolicy == TurretNetworkSavedData.ListPolicy.HYBRID_RADIO_FIRST
                || snap.listPolicy == TurretNetworkSavedData.ListPolicy.HYBRID_TURRET_FIRST;

        LivingEntity current = getCachedTarget(be);

        // 1) 白名单与同网玩家保护：绝不误伤白名单目标或同网成员
        if (current != null) {
            if (!current.isAlive() || current.isSpectator()
                    || (useRadioRules && rules.isWhitelisted(current, net))) {
                clearTarget(be);
                current = null;
            } else if (snap.listPolicy == TurretNetworkSavedData.ListPolicy.FOLLOW_RADIO
                    && rules.hasAnyBlacklist() && !rules.isBlacklisted(current)) {
                clearTarget(be);
                current = null;
            }
        }

        // 2) 中键动态标记目标优先抢占
        if (marked != null && (!useRadioRules || !rules.isWhitelisted(marked, net))
                && hasLineOfSight(be, marked)) {
            if (current != marked) {
                setSentryTarget(be, marked);
            }
            return;
        }

        // 3) 当需要按电台黑名单或联防模式（防空 / 集火高危）选靶时，主动挑选最佳可见目标
        boolean needsCustomPick = (current == null && useRadioRules && rules.hasAnyBlacklist())
                || net.doctrine == TurretNetworkSavedData.Doctrine.ANTI_AIR
                || net.doctrine == TurretNetworkSavedData.Doctrine.FOCUS_BOSS;
        if (!needsCustomPick) return;

        double range = getSentryRange(be);
        if (range < 1.0D) return;
        Vec3 center = snap.pos.getCenter();
        double rangeSq = range * range;
        AABB box = new AABB(snap.pos).inflate(range);

        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (!e.isAlive() || e.isSpectator()) return false;
            if (e.distanceToSqr(center) > rangeSq) return false;
            if (useRadioRules && rules.isWhitelisted(e, net)) return false;

            if (snap.listPolicy == TurretNetworkSavedData.ListPolicy.FOLLOW_RADIO && rules.hasAnyBlacklist()) {
                return rules.isBlacklisted(e);
            }
            if (useRadioRules && rules.isBlacklisted(e)) {
                return true;
            }
            return e instanceof Enemy;
        });

        if (candidates.isEmpty()) return;

        LivingEntity best = candidates.stream()
                .filter(e -> hasLineOfSight(be, e))
                .max(Comparator.comparingDouble(e -> scoreCandidate(sl, snap.turretUuid, center, e, net.doctrine, rules)))
                .orElse(null);

        if (best != null && best != current) {
            setSentryTarget(be, best);
        }
    }

    private static double scoreCandidate(
            ServerLevel sl,
            UUID sentryId,
            Vec3 center,
            LivingEntity e,
            TurretNetworkSavedData.Doctrine doctrine,
            RuleCache rules) {
        double dist = Math.sqrt(e.distanceToSqr(center));
        double score = 100.0D - dist;
        if (dist < 16.0D) score += 180.0D;
        if (rules.isBlacklisted(e)) score += 60.0D;
        if (doctrine == TurretNetworkSavedData.Doctrine.ANTI_AIR && !e.onGround()) {
            score += 200.0D;
        }
        if (doctrine == TurretNetworkSavedData.Doctrine.FOCUS_BOSS && e.getMaxHealth() >= 100.0F) {
            score += 200.0D + Math.min(150.0D, e.getMaxHealth() * 0.25D);
        }
        if (TurretFireLease.shouldDeprioritize(sl, sentryId, e)) {
            score -= 40.0D;
        }
        return score;
    }

    @Nullable
    private static LivingEntity resolveMarkedTarget(
            ServerLevel sl, TurretNetworkSavedData.NetworkEntry net, BlockPos pos, double range) {
        if (net.markedTarget == null || sl.getGameTime() > net.markedTarget.expireTick) return null;
        Entity e = sl.getEntity(net.markedTarget.targetUuid);
        if (e instanceof LivingEntity le && le.isAlive() && !le.isSpectator()
                && le.distanceToSqr(pos.getCenter()) <= range * range) {
            return le;
        }
        return null;
    }

    // ==================================================================
    // 4. 遥测快照构建（状态 / RPM 动力 / TaCZ 弹药总量）
    // ==================================================================

    private static TurretNetworkSavedData.MemberSnapshot buildSnapshot(
            ServerLevel sl, BlockPos pos, BlockEntity be,
            TurretNetworkSavedData.NetworkEntry net, long now) {
        TurretNetworkSavedData.MemberSnapshot snap =
                new TurretNetworkSavedData.MemberSnapshot(sentryUuid(sl, pos));
        snap.turretType = SENTRY_ARM_TYPE;
        snap.pos = pos.immutable();
        snap.enabled = true;
        snap.listPolicy = TurretNetworkSavedData.ListPolicy.HYBRID_RADIO_FIRST;
        updateSnapshotInPlace(sl, pos, be, net, snap, now);
        return snap;
    }

    private static void updateSnapshotInPlace(
            ServerLevel sl, BlockPos pos, BlockEntity be,
            TurretNetworkSavedData.NetworkEntry net,
            TurretNetworkSavedData.MemberSnapshot snap, long now) {
        snap.turretType = SENTRY_ARM_TYPE;
        snap.pos = pos.immutable();
        snap.hp = 100.0F;
        snap.maxHp = 100.0F;
        snap.range = getSentryRange(be);

        float rpm = Math.abs(getSpeed(be));
        snap.energy = Math.min(256, Math.round(rpm));
        snap.maxEnergy = 256;

        ItemStack held = getHeldItem(be);
        if (!held.isEmpty()) {
            String gunName = held.getHoverName().getString();
            if (gunName.length() > 16) gunName = gunName.substring(0, 16);
            snap.name = "哨戒臂·" + gunName;
        } else {
            snap.name = "哨戒动力臂(空手)";
        }

        AmmoInfo ammo = readAmmoInfo(be, held);
        snap.ammoCount = ammo.count;
        snap.ammoSummary = ammo.summary;

        String statusName = getStatusName(be);
        if (rpm <= 0.01F) {
            snap.status = TurretNetworkSavedData.StatusCode.FAULT;
            snap.statusReason = "无动力(0 RPM)";
        } else if (held.isEmpty()) {
            snap.status = TurretNetworkSavedData.StatusCode.ISSUE;
            snap.statusReason = "未装备枪械";
        } else if ("NO_AMMO".equals(statusName)) {
            snap.status = TurretNetworkSavedData.StatusCode.ISSUE;
            snap.statusReason = "弹药耗尽";
        } else if ("COOLING".equals(statusName)) {
            snap.status = TurretNetworkSavedData.StatusCode.ISSUE;
            snap.statusReason = "过热冷却";
        } else if ("BROKEN".equals(statusName)) {
            snap.status = TurretNetworkSavedData.StatusCode.FAULT;
            snap.statusReason = "故障";
        } else if (net.globalCeasefire || !snap.enabled) {
            snap.status = TurretNetworkSavedData.StatusCode.ONLINE;
            snap.statusReason = "停火待命";
        } else if ("SHOOTING".equals(statusName)) {
            snap.status = TurretNetworkSavedData.StatusCode.ONLINE;
            snap.statusReason = "交战中";
        } else if ("RELOADING".equals(statusName)) {
            snap.status = TurretNetworkSavedData.StatusCode.ONLINE;
            snap.statusReason = "装弹中";
        } else {
            snap.status = TurretNetworkSavedData.StatusCode.ONLINE;
            snap.statusReason = "在线(" + Math.round(rpm) + " RPM)";
        }

        LivingEntity target = getCachedTarget(be);
        if (target != null && target.isAlive()) {
            snap.currentTargetUuid = target.getUUID();
            snap.currentTargetName = target.getName().getString();
        } else {
            snap.currentTargetUuid = null;
            snap.currentTargetName = "";
        }
        snap.lastHeartbeatTick = now;
    }

    private record AmmoInfo(int count, String summary) {}

    @SuppressWarnings("unchecked")
    private static AmmoInfo readAmmoInfo(BlockEntity be, ItemStack held) {
        if (held.isEmpty()) return new AmmoInfo(0, "无枪械");
        try {
            com.tacz.guns.api.item.IGun iGun = com.tacz.guns.api.item.IGun.getIGunOrNull(held);
            if (iGun == null) return new AmmoInfo(0, "非枪械");

            int total = iGun.useInventoryAmmo(held) ? 0 : iGun.getCurrentAmmoCount(held);
            boolean infinite = false;

            ResourceLocation requiredAmmoId = null;
            var gunIndexOpt = com.tacz.guns.api.TimelessAPI.getCommonGunIndex(iGun.getGunId(held));
            if (gunIndexOpt.isPresent()) {
                requiredAmmoId = gunIndexOpt.get().getGunData().getAmmoId();
            }

            Object boxesObj = fAttachedAmmoBoxes.get(be);
            if (boxesObj instanceof NonNullList<?> boxes) {
                for (Object itemObj : boxes) {
                    if (!(itemObj instanceof ItemStack box) || box.isEmpty()) continue;
                    if (box.getItem() instanceof com.tacz.guns.api.item.IAmmoBox iBox) {
                        if (iBox.isAllTypeCreative(box)) {
                            infinite = true;
                            break;
                        }
                        ResourceLocation boxAmmoId = iBox.getAmmoId(box);
                        if (requiredAmmoId == null || requiredAmmoId.equals(boxAmmoId)) {
                            if (iBox.isCreative(box)) {
                                infinite = true;
                                break;
                            }
                            total += iBox.getAmmoCount(box);
                        }
                    }
                }
            }
            if (infinite) return new AmmoInfo(99999, "∞");
            return new AmmoInfo(total, total + " 发");
        } catch (Throwable ignored) {
            return new AmmoInfo(0, "-");
        }
    }

    // ==================================================================
    // 5. 反射读写辅助
    // ==================================================================

    private static void suppressFire(BlockEntity be) {
        try {
            fCachedTarget.set(be, null);
            fCachedTargetBlock.set(be, null);
            mSetTargetId.invoke(be, -1);
            fScanCooldown.setInt(be, 25);
            float curDelay = fShootDelayAccumulator.getFloat(be);
            if (curDelay < 5.0F) {
                fShootDelayAccumulator.setFloat(be, 5.0F);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void clearTarget(BlockEntity be) {
        try {
            fCachedTarget.set(be, null);
            mSetTargetId.invoke(be, -1);
        } catch (Throwable ignored) {
        }
    }

    private static void setSentryTarget(BlockEntity be, LivingEntity target) {
        try {
            fCachedTarget.set(be, target);
            fCachedTargetBlock.set(be, null);
            mSetTargetId.invoke(be, target.getId());
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private static LivingEntity getCachedTarget(BlockEntity be) {
        try {
            Object obj = fCachedTarget.get(be);
            return obj instanceof LivingEntity le ? le : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static double getSentryRange(BlockEntity be) {
        try {
            Object v = mGetSentryRange.invoke(be);
            return v instanceof Number n ? n.doubleValue() : 16.0D;
        } catch (Throwable ignored) {
            return 16.0D;
        }
    }

    private static float getSpeed(BlockEntity be) {
        try {
            Object v = mGetSpeed.invoke(be);
            return v instanceof Number n ? n.floatValue() : 0.0F;
        } catch (Throwable ignored) {
            return 0.0F;
        }
    }

    private static ItemStack getHeldItem(BlockEntity be) {
        try {
            Object v = mGetHeldItem.invoke(be);
            return v instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    private static String getStatusName(BlockEntity be) {
        try {
            Object v = fCurrentStatus.get(be);
            return v instanceof Enum<?> e ? e.name() : "IDLE";
        } catch (Throwable ignored) {
            return "IDLE";
        }
    }

    private static boolean hasLineOfSight(BlockEntity be, LivingEntity target) {
        try {
            Object v = mGetBestTargetPos.invoke(be, target);
            return v instanceof Vec3;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private static TurretNetworkSavedData.NetworkEntry findNetworkOfMember(
            TurretNetworkSavedData data, UUID memberUuid) {
        for (TurretNetworkSavedData.NetworkEntry net : data.listAllNetworks()) {
            if (net.members.containsKey(memberUuid)) {
                return net;
            }
        }
        return null;
    }

    private static final class RuleCache {
        final Set<UUID> playerBl = new HashSet<>();
        final Set<ResourceLocation> entBl = new HashSet<>();
        final Set<ResourceLocation> entWl = new HashSet<>();
        final Map<ResourceLocation, Integer> wlPrio = new HashMap<>();
        final Set<String> modBl = new HashSet<>();
        final Set<String> modWl = new HashSet<>();
        final Set<String> nameBl = new HashSet<>();
        final Set<String> nameWl = new HashSet<>();

        static RuleCache from(TurretNetworkSavedData.NetworkEntry net) {
            RuleCache rc = new RuleCache();
            net.masterRuleTree.projectToFlatSets(
                    rc.playerBl, rc.entBl, rc.entWl, rc.wlPrio,
                    rc.modBl, rc.modWl, rc.nameBl, rc.nameWl);
            return rc;
        }

        boolean hasAnyBlacklist() {
            return !playerBl.isEmpty() || !entBl.isEmpty() || !modBl.isEmpty() || !nameBl.isEmpty();
        }

        boolean isBlacklisted(LivingEntity e) {
            if (e instanceof Player p && playerBl.contains(p.getUUID())) return true;
            ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            if (rl != null) {
                if (entBl.contains(rl)) return true;
                if (modBl.contains(rl.getNamespace().toLowerCase(Locale.ROOT))) return true;
            }
            return nameBl.contains(e.getName().getString());
        }

        boolean isWhitelisted(LivingEntity e, TurretNetworkSavedData.NetworkEntry net) {
            if (e instanceof Player p) {
                if (net.isMember(p.getUUID()) && !playerBl.contains(p.getUUID())) {
                    return true;
                }
            }
            ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            if (rl != null) {
                if (entWl.contains(rl)) return true;
                if (modWl.contains(rl.getNamespace().toLowerCase(Locale.ROOT))) return true;
            }
            return nameWl.contains(e.getName().getString());
        }
    }
}
