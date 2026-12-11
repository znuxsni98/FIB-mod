package com.fib.fib.fungified;

import com.fib.fib.fungified.capability.FungifiedDataProvider;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 真菌化阵营与生态位仇恨中枢（感染重做 v1）：
 * 1. 生态位阶梯：感染体(1) < 进化体(2) < 超进化=未知=类器官(3) < 灾厄(4) < 心智(5)
 *    - 玩家高一级可免除仇恨（如 5 阶类心智免除 4 阶灾厄仇恨）；心智（Proto）对玩家始终敌对
 * 2. 心智广播夺权：心智会将对玩家的仇恨同步给附近 32 格内无仇恨的真菌生物，优先级高于阶梯免除
 * 3. 类心智协同：5 阶类心智玩家攻击非真菌目标时，附近 20 格内 <= 超进化级别（tier <= 3）的未反水菌群同步攻击该目标（绝不内斗）
 * 4. 僵尸猪人式反击共享：玩家攻击感染生物时，目标及周围 10 格内同类进入限时反击仇恨
 * 5. 人类阵营：佩戴 fib:fungified_disguise 或 spore:gas_mask 伪装（与稳定度解耦）
 */
public final class FungifiedNeutralityManager {

    public static final TagKey<EntityType<?>> FUNGAL_LESSER_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("fib", "fungal_lesser"));
    public static final TagKey<EntityType<?>> FUNGAL_APEX_HOSTILES_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("fib", "fungal_apex_hostiles"));
    public static final TagKey<Item> DISGUISE_ITEM_TAG =
            TagKey.create(Registries.ITEM, new ResourceLocation("fib", "fungified_disguise"));

    private static final ResourceLocation GAS_MASK_ID = new ResourceLocation("spore", "gas_mask");

    /** 主动招惹后的反击仇恨持续时间（40 秒 = 800 ticks） */
    public static final long ANGER_DURATION_TICKS = 800L;
    /** 攻击感染生物时的小范围同类仇恨共享半径（约 10 格，类似僵尸猪人） */
    public static final double ALERT_ALLY_RADIUS = 10.0D;
    /** 心智（Proto）向附近无仇恨菌群广播仇恨的范围与续期时长 */
    public static final double HIVEMIND_BROADCAST_RADIUS = 32.0D;
    public static final long HIVEMIND_OVERRIDE_TICKS = 100L;
    /** 类心智同步 <= 超进化级菌群协同攻击外敌的范围 */
    public static final double PSEUDO_HIVEMIND_SYNC_RADIUS = 20.0D;

    // MobUUID -> (PlayerUUID -> expireGameTime)
    private static final Map<UUID, Map<UUID, Long>> ANGER_MAP = new ConcurrentHashMap<>();
    // 心智强制广播敌对表：MobUUID -> (PlayerUUID -> expireGameTime)
    private static final Map<UUID, Map<UUID, Long>> HIVEMIND_OVERRIDE_MAP = new ConcurrentHashMap<>();

    private FungifiedNeutralityManager() {}

    public static int getPlayerStage(Player player) {
        if (player == null) return 0;
        return FungifiedDataProvider.get(player).map(d -> d.getStage()).orElse(0);
    }

    public static boolean isFungified(Player player) {
        return getPlayerStage(player) > 0;
    }

    public static boolean isSporeMob(LivingEntity entity) {
        return SporeHierarchy.isSporeMob(entity);
    }

    public static boolean isApexFungal(LivingEntity entity) {
        if (entity == null) return false;
        return SporeHierarchy.isHivemind(entity) || entity.getType().is(FUNGAL_APEX_HOSTILES_TAG);
    }

    /**
     * 核心源头判定：该真菌生物当前是否应当对目标免疫/免除仇恨
     * 供 Mixin（LivingEntity#canAttack / TargetingConditions#test / Mob#setTarget）在 AI 索敌源头调用
     */
    public static boolean shouldSporeIgnorePlayer(LivingEntity mob, LivingEntity target) {
        if (!(target instanceof Player player)) return false;
        if (!SporeHierarchy.isSporeMob(mob)) return false;

        int playerStage = getPlayerStage(player);
        if (playerStage <= 0) return false;

        int mobTier = SporeHierarchy.getMobTier(mob);
        // 心智对玩家始终敌对
        if (mobTier >= SporeHierarchy.TIER_HIVEMIND) return false;
        // 若附近心智正在广播仇恨夺权，解除免除
        if (isHivemindOverridden(mob, player)) return false;
        // 若处于反击仇恨期内，解除免除
        if (isAngryAt(mob, player)) return false;

        // 高一级可免除仇恨（如 5 阶类心智免除 4 阶灾厄）
        return SporeHierarchy.canIgnoreMobAggro(playerStage, mobTier);
    }

    /** 防止真菌阵营在类心智协同索敌或误伤时出现内斗 */
    public static boolean shouldPreventSporeInfighting(LivingEntity mob, LivingEntity target) {
        return SporeHierarchy.isSporeMob(mob) && SporeHierarchy.isSporeMob(target);
    }

    public static boolean isAngryAt(LivingEntity mob, Player player) {
        return isEntryActive(ANGER_MAP, mob, player);
    }

    public static boolean isHivemindOverridden(LivingEntity mob, Player player) {
        return isEntryActive(HIVEMIND_OVERRIDE_MAP, mob, player);
    }

    private static boolean isEntryActive(Map<UUID, Map<UUID, Long>> table, LivingEntity mob, Player player) {
        Map<UUID, Long> perMob = table.get(mob.getUUID());
        if (perMob == null) return false;
        Long expire = perMob.get(player.getUUID());
        if (expire == null) return false;
        long now = mob.level().getGameTime();
        if (now > expire) {
            perMob.remove(player.getUUID());
            if (perMob.isEmpty()) table.remove(mob.getUUID());
            return false;
        }
        return true;
    }

    /** 玩家主动攻击真菌生物时，标记目标及其周围 10 格同类进入限时反击仇恨（同僵尸猪人） */
    public static void provokeSporeMob(LivingEntity victim, Player attacker) {
        if (victim.level().isClientSide() || !SporeHierarchy.isSporeMob(victim) || !isFungified(attacker)) return;
        long expire = victim.level().getGameTime() + ANGER_DURATION_TICKS;
        markEntry(ANGER_MAP, victim, attacker, expire);
        if (victim instanceof Mob mobVictim && mobVictim.isAlive()) {
            mobVictim.setTarget(attacker);
        }

        AABB box = victim.getBoundingBox().inflate(ALERT_ALLY_RADIUS);
        for (Mob nearby : victim.level().getEntitiesOfClass(Mob.class, box,
                m -> m != victim && m.isAlive() && SporeHierarchy.isSporeMob(m))) {
            markEntry(ANGER_MAP, nearby, attacker, expire);
            if (nearby.getTarget() == null) {
                nearby.setTarget(attacker);
            }
        }
    }

    /**
     * 心智仇恨同步（服务端每 20 tick 调用）：
     * 若真菌化玩家附近 32 格内存在存活的心智（Proto），则心智将对玩家的仇恨同步给其周围 32 格内无仇恨的真菌生物
     */
    public static void tickHivemindBroadcast(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || !isFungified(player)) return;
        AABB search = player.getBoundingBox().inflate(HIVEMIND_BROADCAST_RADIUS);
        var hiveminds = player.level().getEntitiesOfClass(Mob.class, search,
                m -> m.isAlive() && SporeHierarchy.isHivemind(m));
        if (hiveminds.isEmpty()) return;

        long expire = player.level().getGameTime() + HIVEMIND_OVERRIDE_TICKS;
        for (Mob hive : hiveminds) {
            if (hive.getTarget() == null) {
                hive.setTarget(player);
            }
            AABB linkBox = hive.getBoundingBox().inflate(HIVEMIND_BROADCAST_RADIUS);
            for (Mob linked : player.level().getEntitiesOfClass(Mob.class, linkBox,
                    m -> m != hive && m.isAlive() && SporeHierarchy.isSporeMob(m) && m.getTarget() == null)) {
                markEntry(HIVEMIND_OVERRIDE_MAP, linked, player, expire);
                linked.setTarget(player);
            }
        }
    }

    /**
     * 类心智（5 阶）同步仇恨：
     * 玩家攻击非真菌目标时，周围 20 格内 <= 超进化级别（tier <= 3）且未反水的感染生物同步攻击该目标（不内斗）
     */
    public static void syncPseudoHivemindTarget(ServerPlayer player, LivingEntity victim) {
        if (victim == null || !victim.isAlive() || victim == player) return;
        if (getPlayerStage(player) < 5) return;
        // 绝不引导菌群攻击真菌同类，防止内斗
        if (SporeHierarchy.isSporeMob(victim)) return;

        AABB box = player.getBoundingBox().inflate(PSEUDO_HIVEMIND_SYNC_RADIUS);
        for (Mob ally : player.level().getEntitiesOfClass(Mob.class, box, m -> {
            if (!m.isAlive() || !SporeHierarchy.isSporeMob(m)) return false;
            int tier = SporeHierarchy.getMobTier(m);
            if (tier <= SporeHierarchy.TIER_NONE || tier > SporeHierarchy.TIER_HYPER_MID) return false;
            if (isAngryAt(m, player) || isHivemindOverridden(m, player)) return false;
            return true;
        })) {
            ally.setTarget(victim);
        }
    }

    private static void markEntry(Map<UUID, Map<UUID, Long>> table, LivingEntity mob, Player player, long expireTime) {
        table.computeIfAbsent(mob.getUUID(), k -> new ConcurrentHashMap<>())
                .put(player.getUUID(), expireTime);
    }

    public static void clearAngerForMob(UUID mobId) {
        ANGER_MAP.remove(mobId);
        HIVEMIND_OVERRIDE_MAP.remove(mobId);
    }

    /** 定期清理过期仇恨表，避免长时运行内存增长 */
    public static void cleanupExpired(long currentGameTime) {
        cleanupTable(ANGER_MAP, currentGameTime);
        cleanupTable(HIVEMIND_OVERRIDE_MAP, currentGameTime);
    }

    private static void cleanupTable(Map<UUID, Map<UUID, Long>> table, long currentGameTime) {
        Iterator<Map.Entry<UUID, Map<UUID, Long>>> it = table.entrySet().iterator();
        while (it.hasNext()) {
            Map<UUID, Long> inner = it.next().getValue();
            inner.entrySet().removeIf(e -> currentGameTime > e.getValue());
            if (inner.isEmpty()) it.remove();
        }
    }

    /**
     * 检查真菌化玩家是否佩戴了人类阵营伪装
     * - 头盔槽佩戴带 fib:fungified_disguise 标签的装备或 spore:gas_mask
     * - 或 Curios 任意槽位佩戴防毒面具/伪装饰品
     */
    public static boolean isDisguisedForHumans(Player player) {
        if (player == null) return false;
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (isDisguiseStack(head)) return true;

        try {
            return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                    .map(inv -> !inv.findCurios(FungifiedNeutralityManager::isDisguiseStack).isEmpty())
                    .orElse(false);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isDisguiseStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(DISGUISE_ITEM_TAG)) return true;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return GAS_MASK_ID.equals(id);
    }
}
