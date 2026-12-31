package com.fib.fib.mindcontrol;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.init.entity.custom.BioReactorSeatEntity;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.SyncMindControlStatePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 心灵控制仪核心调度器（参考红警2：尤里的复仇）。
 * <p>特性：</p>
 * <ul>
 *   <li>无负载上限限制；</li>
 *   <li>炮塔等机械单位免疫控制（铁傀儡与雪傀儡不算机械，可正常控制）；</li>
 *   <li>普通生物暂停并备份原始 {@code goalSelector / targetSelector}，注入战术指挥 AI，解除后无损还原；</li>
 *   <li>玩家为限时控制（默认 10 秒），结束后赋予 30 秒抗性冷却，期间禁止丢弃物品；</li>
 *   <li>支持 4 种战术指令模式：脉冲控制 / 移动驻守 / 集火攻击 / 跟随护卫。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MindControlManager {

    public static final double PULSE_RADIUS = 16.0D;
    public static final double MAX_CONTROL_DISTANCE_SQR = 96.0D * 96.0D;
    public static final int PULSE_COOLDOWN_TICKS = 300;        // 15 秒
    public static final int PLAYER_CONTROL_TICKS = 200;        // 10 秒
    public static final int PLAYER_IMMUNITY_TICKS = 600;       // 30 秒抗性

    public static final DustParticleOptions PSYCHIC_DUST =
            new DustParticleOptions(new Vector3f(0.76F, 0.32F, 1.0F), 1.35F);
    public static final DustParticleOptions PSYCHIC_DUST_SOFT =
            new DustParticleOptions(new Vector3f(0.86F, 0.56F, 1.0F), 0.95F);

    public enum OrderType {
        FOLLOW,
        MOVE_HOLD,
        ATTACK
    }

    public static final class ControlledMobEntry {
        public final UUID mobUuid;
        public final UUID ownerUuid;
        public final List<WrappedGoal> savedGoals;
        public final List<WrappedGoal> savedTargets;
        public ResourceKey<Level> dimension;
        public OrderType order = OrderType.FOLLOW;
        @Nullable public BlockPos holdPos;
        @Nullable public UUID attackTargetUuid;

        ControlledMobEntry(UUID mobUuid, UUID ownerUuid, ResourceKey<Level> dimension,
                           List<WrappedGoal> savedGoals, List<WrappedGoal> savedTargets) {
            this.mobUuid = mobUuid;
            this.ownerUuid = ownerUuid;
            this.dimension = dimension;
            this.savedGoals = savedGoals;
            this.savedTargets = savedTargets;
        }
    }

    public static final class ControlledPlayerEntry {
        public final UUID targetUuid;
        public final UUID ownerUuid;
        public final long startTick;
        public final long expireTick;
        public OrderType order = OrderType.FOLLOW;
        @Nullable public BlockPos holdPos;
        @Nullable public UUID attackTargetUuid;

        ControlledPlayerEntry(UUID targetUuid, UUID ownerUuid, long startTick, long expireTick) {
            this.targetUuid = targetUuid;
            this.ownerUuid = ownerUuid;
            this.startTick = startTick;
            this.expireTick = expireTick;
        }
    }

    private static final Map<UUID, ControlledMobEntry> CONTROLLED_MOBS = new ConcurrentHashMap<>();
    private static final Map<UUID, ControlledPlayerEntry> CONTROLLED_PLAYERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> PLAYER_IMMUNITY_UNTIL = new ConcurrentHashMap<>();

    private MindControlManager() {
    }

    // ==================== 免疫与可控制判定 ====================

    /**
     * 判断实体是否为可被心灵控制的目标。
     * <p>炮塔等机械单位免疫，但铁傀儡（IronGolem）与雪傀儡（SnowGolem）不算机械，允许被控制。</p>
     */
    public static boolean isControllable(LivingEntity target, Player caster) {
        if (target == null || !target.isAlive() || target == caster) {
            return false;
        }
        // 铁傀儡、雪傀儡明确不算机械，允许控制
        boolean isGolem = target instanceof IronGolem || target instanceof SnowGolem;
        if (!isGolem) {
            // 模组炮塔与机械单位免疫
            if ((Entity) target instanceof AbstractTurretEntity) {
                return false;
            }
            if (target instanceof ArmorStand) {
                return false;
            }
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
            if (id != null) {
                String path = id.getPath().toLowerCase();
                if (path.contains("turret") || path.contains("robot") || path.contains("mech")
                        || path.contains("drone") || path.contains("automaton")
                        || path.contains("cannon") || path.contains("vehicle")
                        || path.contains("tank") || path.contains("helicopter")) {
                    return false;
                }
            }
        }
        if (target instanceof Player p) {
            if (p.isCreative() || p.isSpectator()) {
                return false;
            }
            Long immuneUntil = PLAYER_IMMUNITY_UNTIL.get(p.getUUID());
            if (immuneUntil != null && p.level().getGameTime() < immuneUntil) {
                return false;
            }
        }
        return true;
    }

    public static boolean isControlledBy(Entity entity, UUID ownerUuid) {
        if (entity == null || ownerUuid == null) return false;
        ControlledMobEntry mobEntry = CONTROLLED_MOBS.get(entity.getUUID());
        if (mobEntry != null && mobEntry.ownerUuid.equals(ownerUuid)) return true;
        ControlledPlayerEntry plEntry = CONTROLLED_PLAYERS.get(entity.getUUID());
        return plEntry != null && plEntry.ownerUuid.equals(ownerUuid);
    }

    public static boolean isMindControlledPlayer(UUID playerUuid) {
        return CONTROLLED_PLAYERS.containsKey(playerUuid);
    }

    public static int getControlledCount(UUID ownerUuid) {
        int count = 0;
        for (ControlledMobEntry e : CONTROLLED_MOBS.values()) {
            if (e.ownerUuid.equals(ownerUuid)) count++;
        }
        for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) {
            if (e.ownerUuid.equals(ownerUuid)) count++;
        }
        return count;
    }

    // ==================== 脉冲范围控制 ====================

    /**
     * 以施法者为中心释放半径 16 格的心灵控制脉冲波。
     *
     * @return 本次新控制的单位总数
     */
    public static int triggerDominatorPulse(ServerPlayer caster) {
        ServerLevel level = caster.serverLevel();
        Vec3 origin = caster.position().add(0.0, 1.0, 0.0);

        // 扩散冲击波粒子环
        spawnPsychicWave(level, origin, PULSE_RADIUS);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 0.65F);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.3F, 0.72F);

        AABB box = new AABB(origin, origin).inflate(PULSE_RADIUS);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e.distanceToSqr(origin) <= PULSE_RADIUS * PULSE_RADIUS);

        int newlyControlled = 0;
        for (LivingEntity target : candidates) {
            if (!isControllable(target, caster)) continue;
            if (isControlledBy(target, caster.getUUID())) continue;

            if (target instanceof Mob mob) {
                takeControlOfMob(mob, caster);
                newlyControlled++;
            } else if (target instanceof ServerPlayer victim) {
                takeControlOfPlayer(victim, caster);
                newlyControlled++;
            }
        }

        if (newlyControlled > 0) {
            caster.displayClientMessage(
                    Component.translatable("message.fib_mod.psychic_dominator.captured", newlyControlled),
                    true);
        } else {
            caster.displayClientMessage(
                    Component.translatable("message.fib_mod.psychic_dominator.none"),
                    true);
        }
        syncOwnerHudCount(caster);
        return newlyControlled;
    }

    private static void takeControlOfMob(Mob mob, ServerPlayer owner) {
        // 如果之前被其他玩家控制，先释放还原原 AI
        if (CONTROLLED_MOBS.containsKey(mob.getUUID())) {
            releaseMob(mob, mob.getServer() != null ? (ServerLevel) mob.level() : null);
        }

        List<WrappedGoal> savedGoals = new ArrayList<>(mob.goalSelector.getAvailableGoals());
        List<WrappedGoal> savedTargets = new ArrayList<>(mob.targetSelector.getAvailableGoals());

        // 关闭并清空原有 AI 目标（不设置 setNoAi，保留物理/重力/动画）
        mob.setTarget(null);
        mob.getNavigation().stop();
        for (WrappedGoal wg : savedGoals) {
            mob.goalSelector.removeGoal(wg.getGoal());
        }
        for (WrappedGoal wg : savedTargets) {
            mob.targetSelector.removeGoal(wg.getGoal());
        }

        ControlledMobEntry entry = new ControlledMobEntry(mob.getUUID(), owner.getUUID(), mob.level().dimension(), savedGoals, savedTargets);
        CONTROLLED_MOBS.put(mob.getUUID(), entry);

        // 注入受控战术 AI
        mob.goalSelector.addGoal(1, new ControlledAttackGoal(mob, entry));
        mob.goalSelector.addGoal(2, new ControlledMoveOrFollowGoal(mob, entry));
        mob.targetSelector.addGoal(1, new ControlledTargetGoal(mob, entry));

        // 附近未被控制的野生同类视其为叛徒并尝试反击
        if (mob.level() instanceof ServerLevel sl) {
            AABB near = mob.getBoundingBox().inflate(14.0);
            for (Mob other : sl.getEntitiesOfClass(Mob.class, near,
                    o -> o != mob && o.isAlive() && o.getType() == mob.getType()
                            && !CONTROLLED_MOBS.containsKey(o.getUUID()))) {
                if (other.getTarget() == null) {
                    other.setTarget(mob);
                }
            }
            sl.sendParticles(PSYCHIC_DUST, mob.getX(), mob.getY() + mob.getBbHeight() + 0.3, mob.getZ(),
                    16, 0.35, 0.25, 0.35, 0.04);
        }
    }

    private static void takeControlOfPlayer(ServerPlayer victim, ServerPlayer owner) {
        long now = victim.level().getGameTime();
        ControlledPlayerEntry entry = new ControlledPlayerEntry(
                victim.getUUID(), owner.getUUID(), now, now + PLAYER_CONTROL_TICKS);
        CONTROLLED_PLAYERS.put(victim.getUUID(), entry);

        syncPlayerVictimState(victim, entry, now);
        victim.displayClientMessage(
                Component.translatable("message.fib_mod.psychic_dominator.victim_controlled"),
                true);
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.7F, 1.35F);
    }

    // ==================== 战术指挥接口 ====================

    public static void issueFollowOrder(ServerPlayer owner) {
        UUID ownerId = owner.getUUID();
        int count = 0;
        for (ControlledMobEntry e : CONTROLLED_MOBS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.FOLLOW;
                e.holdPos = null;
                e.attackTargetUuid = null;
                count++;
            }
        }
        for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.FOLLOW;
                e.holdPos = null;
                e.attackTargetUuid = null;
                ServerPlayer vp = owner.server.getPlayerList().getPlayer(e.targetUuid);
                if (vp != null) syncPlayerVictimState(vp, e, owner.level().getGameTime());
                count++;
            }
        }
        owner.displayClientMessage(
                Component.translatable("message.fib_mod.psychic_dominator.order_follow", count), true);
    }

    public static void issueMoveOrder(ServerPlayer owner, BlockPos pos) {
        UUID ownerId = owner.getUUID();
        int count = 0;
        for (ControlledMobEntry e : CONTROLLED_MOBS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.MOVE_HOLD;
                e.holdPos = pos.immutable();
                e.attackTargetUuid = null;
                count++;
            }
        }
        for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.MOVE_HOLD;
                e.holdPos = pos.immutable();
                e.attackTargetUuid = null;
                ServerPlayer vp = owner.server.getPlayerList().getPlayer(e.targetUuid);
                if (vp != null) syncPlayerVictimState(vp, e, owner.level().getGameTime());
                count++;
            }
        }
        ServerLevel sl = owner.serverLevel();
        sl.sendParticles(PSYCHIC_DUST, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                24, 0.5, 0.15, 0.5, 0.02);
        sl.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.15F);
        owner.displayClientMessage(
                Component.translatable("message.fib_mod.psychic_dominator.order_move", count), true);
    }

    public static void issueAttackOrder(ServerPlayer owner, LivingEntity target) {
        if (target == null || !target.isAlive() || isControlledBy(target, owner.getUUID())) {
            return;
        }
        UUID ownerId = owner.getUUID();
        int count = 0;
        for (ControlledMobEntry e : CONTROLLED_MOBS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.ATTACK;
                e.attackTargetUuid = target.getUUID();
                count++;
            }
        }
        for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) {
            if (e.ownerUuid.equals(ownerId)) {
                e.order = OrderType.ATTACK;
                e.attackTargetUuid = target.getUUID();
                ServerPlayer vp = owner.server.getPlayerList().getPlayer(e.targetUuid);
                if (vp != null) syncPlayerVictimState(vp, e, owner.level().getGameTime());
                count++;
            }
        }
        ServerLevel sl = owner.serverLevel();
        sl.sendParticles(PSYCHIC_DUST, target.getX(), target.getY() + target.getBbHeight() + 0.4, target.getZ(),
                22, 0.3, 0.25, 0.3, 0.04);
        sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9F, 0.55F);
        owner.displayClientMessage(
                Component.translatable("message.fib_mod.psychic_dominator.order_attack",
                        target.getDisplayName(), count), true);
    }

    public static void releaseAllByOwner(ServerPlayer owner) {
        UUID ownerId = owner.getUUID();
        List<UUID> mobIds = new ArrayList<>();
        for (ControlledMobEntry e : CONTROLLED_MOBS.values()) {
            if (e.ownerUuid.equals(ownerId)) mobIds.add(e.mobUuid);
        }
        for (UUID id : mobIds) {
            releaseMobById(id, owner.serverLevel());
        }
        List<UUID> playerIds = new ArrayList<>();
        for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) {
            if (e.ownerUuid.equals(ownerId)) playerIds.add(e.targetUuid);
        }
        for (UUID id : playerIds) {
            releasePlayer(id, owner.server.getPlayerList().getPlayer(id), owner.level().getGameTime(), true);
        }
        int total = mobIds.size() + playerIds.size();
        if (total > 0) {
            owner.displayClientMessage(
                    Component.translatable("message.fib_mod.psychic_dominator.released", total), true);
        }
        syncOwnerHudCount(owner);
    }

    private static void releaseMobById(UUID mobId, ServerLevel level) {
        ControlledMobEntry entry = CONTROLLED_MOBS.remove(mobId);
        if (entry == null || level == null) return;
        Entity entity = level.getServer().overworld().getEntity(mobId);
        if (entity == null) {
            for (ServerLevel sl : level.getServer().getAllLevels()) {
                entity = sl.getEntity(mobId);
                if (entity != null) break;
            }
        }
        if (entity instanceof Mob mob && mob.isAlive()) {
            restoreMobAi(mob, entry);
        }
    }

    private static void releaseMob(Mob mob, @Nullable ServerLevel level) {
        ControlledMobEntry entry = CONTROLLED_MOBS.remove(mob.getUUID());
        if (entry != null && mob.isAlive()) {
            restoreMobAi(mob, entry);
        }
    }

    private static void restoreMobAi(Mob mob, ControlledMobEntry entry) {
        mob.setTarget(null);
        mob.getNavigation().stop();
        List<WrappedGoal> currentGoals = new ArrayList<>(mob.goalSelector.getAvailableGoals());
        List<WrappedGoal> currentTargets = new ArrayList<>(mob.targetSelector.getAvailableGoals());
        for (WrappedGoal wg : currentGoals) {
            mob.goalSelector.removeGoal(wg.getGoal());
        }
        for (WrappedGoal wg : currentTargets) {
            mob.targetSelector.removeGoal(wg.getGoal());
        }
        for (WrappedGoal wg : entry.savedGoals) {
            mob.goalSelector.addGoal(wg.getPriority(), wg.getGoal());
        }
        for (WrappedGoal wg : entry.savedTargets) {
            mob.targetSelector.addGoal(wg.getPriority(), wg.getGoal());
        }
    }

    private static void releasePlayer(UUID victimId, @Nullable ServerPlayer victim, long now, boolean grantImmunity) {
        ControlledPlayerEntry removed = CONTROLLED_PLAYERS.remove(victimId);
        if (removed == null) return;
        if (grantImmunity) {
            PLAYER_IMMUNITY_UNTIL.put(victimId, now + PLAYER_IMMUNITY_TICKS);
        }
        if (victim != null) {
            ModMessages.sendToPlayer(SyncMindControlStatePacket.clear(getControlledCount(victimId)), victim);
            victim.displayClientMessage(
                    Component.translatable("message.fib_mod.psychic_dominator.victim_released"), true);
        }
    }

    // ==================== 同步与粒子特效 ====================

    private static void syncPlayerVictimState(ServerPlayer victim, ControlledPlayerEntry entry, long now) {
        int remaining = (int) Math.max(0L, entry.expireTick - now);
        Vec3 steerTarget = resolvePlayerSteerTarget(victim, entry);
        boolean hasTarget = steerTarget != null;
        ModMessages.sendToPlayer(new SyncMindControlStatePacket(
                true, remaining, PLAYER_CONTROL_TICKS,
                entry.order.ordinal(),
                hasTarget,
                hasTarget ? steerTarget.x : 0.0,
                hasTarget ? steerTarget.y : 0.0,
                hasTarget ? steerTarget.z : 0.0,
                entry.order == OrderType.ATTACK,
                getControlledCount(victim.getUUID())
        ), victim);
    }

    private static void syncOwnerHudCount(ServerPlayer owner) {
        if (CONTROLLED_PLAYERS.containsKey(owner.getUUID())) {
            return;
        }
        ModMessages.sendToPlayer(SyncMindControlStatePacket.clear(getControlledCount(owner.getUUID())), owner);
    }

    @Nullable
    private static Vec3 resolvePlayerSteerTarget(ServerPlayer victim, ControlledPlayerEntry entry) {
        ServerLevel sl = victim.serverLevel();
        if (entry.order == OrderType.MOVE_HOLD && entry.holdPos != null) {
            return Vec3.atCenterOf(entry.holdPos);
        }
        if (entry.order == OrderType.ATTACK && entry.attackTargetUuid != null) {
            Entity t = sl.getEntity(entry.attackTargetUuid);
            if (t instanceof LivingEntity le && le.isAlive()) {
                return le.position();
            }
        }
        ServerPlayer owner = victim.server.getPlayerList().getPlayer(entry.ownerUuid);
        if (owner != null && owner.isAlive() && owner.level() == sl) {
            if (owner.distanceToSqr(victim) > 16.0) {
                return owner.position();
            }
        }
        return null;
    }

    private static void spawnPsychicWave(ServerLevel level, Vec3 origin, double maxRadius) {
        int points = 40;
        for (int ring = 1; ring <= 3; ring++) {
            double r = maxRadius * (ring / 3.0);
            for (int i = 0; i < points; i++) {
                double angle = (Math.PI * 2.0 * i) / points;
                double px = origin.x + Math.cos(angle) * r;
                double pz = origin.z + Math.sin(angle) * r;
                level.sendParticles(ring == 2 ? PSYCHIC_DUST : PSYCHIC_DUST_SOFT,
                        px, origin.y + 0.15, pz, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }
        level.sendParticles(ParticleTypes.WITCH, origin.x, origin.y + 0.5, origin.z,
                32, 1.5, 0.6, 1.5, 0.08);
    }

    // ==================== Forge 事件监听 ====================

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        long now = server.overworld().getGameTime();

        if (now % 5L != 0L) return;

        // 1. 维护受控生物
        List<UUID> mobsToRelease = new ArrayList<>();
        for (ControlledMobEntry entry : CONTROLLED_MOBS.values()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerUuid);
            ServerLevel cachedLevel = server.getLevel(entry.dimension);
            Entity found = cachedLevel != null ? cachedLevel.getEntity(entry.mobUuid) : null;
            if (found == null) {
                for (ServerLevel sl : server.getAllLevels()) {
                    if (sl == cachedLevel) continue;
                    found = sl.getEntity(entry.mobUuid);
                    if (found != null) {
                        entry.dimension = sl.dimension();
                        break;
                    }
                }
            }
            if (!(found instanceof Mob mob) || !mob.isAlive()) {
                mobsToRelease.add(entry.mobUuid);
                continue;
            }
            if (owner == null || !owner.isAlive() || owner.level() != mob.level()
                    || owner.distanceToSqr(mob) > MAX_CONTROL_DISTANCE_SQR) {
                mobsToRelease.add(entry.mobUuid);
                continue;
            }
            // 头顶淡紫心灵波纹粒子
            if (now % 10L == 0L && mob.level() instanceof ServerLevel sl) {
                sl.sendParticles(PSYCHIC_DUST_SOFT,
                        mob.getX(), mob.getY() + mob.getBbHeight() + 0.35, mob.getZ(),
                        2, 0.22, 0.08, 0.22, 0.01);
            }
        }
        for (UUID id : mobsToRelease) {
            releaseMobById(id, server.overworld());
        }

        // 2. 维护受控玩家
        List<UUID> playersToRelease = new ArrayList<>();
        for (ControlledPlayerEntry entry : CONTROLLED_PLAYERS.values()) {
            ServerPlayer victim = server.getPlayerList().getPlayer(entry.targetUuid);
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerUuid);
            if (victim == null || !victim.isAlive() || owner == null || !owner.isAlive()
                    || victim.level() != owner.level()
                    || now >= entry.expireTick
                    || owner.distanceToSqr(victim) > MAX_CONTROL_DISTANCE_SQR) {
                playersToRelease.add(entry.targetUuid);
                continue;
            }
            syncPlayerVictimState(victim, entry, now);
            if (now % 10L == 0L) {
                victim.serverLevel().sendParticles(PSYCHIC_DUST_SOFT,
                        victim.getX(), victim.getY() + victim.getBbHeight() + 0.35, victim.getZ(),
                        2, 0.22, 0.08, 0.22, 0.01);
            }
        }
        for (UUID id : playersToRelease) {
            releasePlayer(id, server.getPlayerList().getPlayer(id), now, true);
        }

        // 定期同步控制者 HUD 计数
        if (now % 20L == 0L) {
            Set<UUID> owners = new java.util.HashSet<>();
            for (ControlledMobEntry e : CONTROLLED_MOBS.values()) owners.add(e.ownerUuid);
            for (ControlledPlayerEntry e : CONTROLLED_PLAYERS.values()) owners.add(e.ownerUuid);
            for (UUID ownerId : owners) {
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
                if (owner != null) syncOwnerHudCount(owner);
            }
        }
    }

    @Nullable
    private static UUID getControllerUuid(Entity entity) {
        ControlledMobEntry mobEntry = CONTROLLED_MOBS.get(entity.getUUID());
        if (mobEntry != null) return mobEntry.ownerUuid;
        ControlledPlayerEntry plEntry = CONTROLLED_PLAYERS.get(entity.getUUID());
        return plEntry != null ? plEntry.ownerUuid : null;
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        Entity attacker = event.getSource().getEntity();
        if (victim.level().isClientSide || attacker == null || victim == attacker) return;
        if (CONTROLLED_MOBS.isEmpty() && CONTROLLED_PLAYERS.isEmpty()) return;

        // O(1) 判定：同主人受控单位与主人之间免疫误伤
        UUID victimOwner = getControllerUuid(victim);
        UUID attackerOwner = getControllerUuid(attacker);
        boolean friendly = (victimOwner != null && (victimOwner.equals(attacker.getUUID()) || victimOwner.equals(attackerOwner)))
                || (attackerOwner != null && attackerOwner.equals(victim.getUUID()));
        if (friendly) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onItemToss(ItemTossEvent event) {
        Player p = event.getPlayer();
        if (p != null && !p.level().isClientSide && isMindControlledPlayer(p.getUUID())) {
            // 防止被控玩家被恶意丢弃装备；仅当背包能容纳时回收并取消丢弃，避免满背包吞物品
            ItemStack tossed = event.getEntity().getItem();
            if (!tossed.isEmpty() && p.getInventory().add(tossed.copy())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide) return;
        CONTROLLED_MOBS.remove(dead.getUUID());
        if (dead instanceof ServerPlayer sp) {
            releasePlayer(sp.getUUID(), sp, sp.level().getGameTime(), false);
            releaseAllByOwner(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Player p = event.getEntity();
        if (p instanceof ServerPlayer sp) {
            releasePlayer(sp.getUUID(), sp, sp.level().getGameTime(), false);
            releaseAllByOwner(sp);
            PLAYER_IMMUNITY_UNTIL.remove(sp.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            releaseAllByOwner(sp);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CONTROLLED_MOBS.clear();
        CONTROLLED_PLAYERS.clear();
        PLAYER_IMMUNITY_UNTIL.clear();
    }

    // ==================== 受控生物自定义战术 AI ====================

    private static final class ControlledMoveOrFollowGoal extends Goal {
        private final Mob mob;
        private final ControlledMobEntry entry;
        private int recalcTicks = 0;

        ControlledMoveOrFollowGoal(Mob mob, ControlledMobEntry entry) {
            this.mob = mob;
            this.entry = entry;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (entry.order == OrderType.ATTACK && mob.getTarget() != null) return false;
            return true;
        }

        @Override
        public void tick() {
            if (recalcTicks-- > 0) return;
            recalcTicks = 10;

            Level lvl = mob.level();
            if (!(lvl instanceof ServerLevel sl)) return;

            if (entry.order == OrderType.MOVE_HOLD && entry.holdPos != null) {
                Vec3 dest = Vec3.atCenterOf(entry.holdPos);
                if (mob.position().distanceToSqr(dest) > 4.0) {
                    mob.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.15);
                } else {
                    mob.getNavigation().stop();
                }
                return;
            }

            ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(entry.ownerUuid);
            if (owner == null || owner.level() != sl) return;

            double distSqr = mob.distanceToSqr(owner);
            if (distSqr > 48.0 * 48.0 && mob instanceof PathfinderMob) {
                mob.teleportTo(owner.getX() + (mob.getRandom().nextDouble() - 0.5) * 3.0,
                        owner.getY(),
                        owner.getZ() + (mob.getRandom().nextDouble() - 0.5) * 3.0);
                return;
            }
            if (distSqr > 16.0) {
                mob.getNavigation().moveTo(owner, 1.15);
            } else if (distSqr < 9.0) {
                mob.getNavigation().stop();
            }
            mob.getLookControl().setLookAt(owner, 30.0F, 30.0F);
        }
    }

    private static final class ControlledAttackGoal extends Goal {
        private final Mob mob;
        private final ControlledMobEntry entry;
        private int attackCooldown = 0;

        ControlledAttackGoal(Mob mob, ControlledMobEntry entry) {
            this.mob = mob;
            this.entry = entry;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = mob.getTarget();
            return target != null && target.isAlive()
                    && !target.getUUID().equals(entry.ownerUuid)
                    && !isControlledBy(target, entry.ownerUuid);
        }

        @Override
        public void tick() {
            LivingEntity target = mob.getTarget();
            if (target == null || !target.isAlive()) return;

            mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
            mob.getNavigation().moveTo(target, 1.25);

            if (attackCooldown > 0) attackCooldown--;
            double reach = Math.max(2.4, mob.getBbWidth() * 1.8 + target.getBbWidth());
            if (mob.distanceToSqr(target) <= reach * reach && attackCooldown <= 0) {
                attackCooldown = 18;
                mob.swing(InteractionHand.MAIN_HAND);
                double dmg = 4.0;
                if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
                    dmg = Math.max(2.0, mob.getAttributeValue(Attributes.ATTACK_DAMAGE));
                }
                target.hurt(mob.damageSources().mobAttack(mob), (float) dmg);
            }
        }
    }

    private static final class ControlledTargetGoal extends Goal {
        private final Mob mob;
        private final ControlledMobEntry entry;
        private int scanTicks = 0;

        ControlledTargetGoal(Mob mob, ControlledMobEntry entry) {
            this.mob = mob;
            this.entry = entry;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (scanTicks-- > 0) return false;
            scanTicks = 8;
            if (!(mob.level() instanceof ServerLevel sl)) return false;

            if (entry.order == OrderType.ATTACK && entry.attackTargetUuid != null) {
                Entity t = sl.getEntity(entry.attackTargetUuid);
                if (t instanceof LivingEntity le && le.isAlive()
                        && !le.getUUID().equals(entry.ownerUuid)
                        && !isControlledBy(le, entry.ownerUuid)) {
                    mob.setTarget(le);
                    return true;
                }
                entry.attackTargetUuid = null;
                entry.order = OrderType.FOLLOW;
            }

            // 跟随/驻守模式下自动反击攻击主人或自身的敌人
            ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(entry.ownerUuid);
            LivingEntity retaliate = mob.getLastHurtByMob();
            if (retaliate == null && owner != null) {
                retaliate = owner.getLastHurtByMob();
            }
            if (retaliate != null && retaliate.isAlive()
                    && !retaliate.getUUID().equals(entry.ownerUuid)
                    && !isControlledBy(retaliate, entry.ownerUuid)
                    && retaliate.distanceToSqr(mob) <= 24.0 * 24.0) {
                mob.setTarget(retaliate);
                return true;
            }
            return false;
        }
    }
}
