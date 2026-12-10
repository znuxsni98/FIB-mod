package com.fib.fib.fungified;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.capability.FungifiedDataProvider;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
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
 * 真菌化阵营规则中枢（与稳定度彻底解耦）：
 * 1. 真菌阵营：低阶（fib:fungal_lesser / 默认 spore:*）真中立，仅在玩家主动招惹时进入限时反击仇恨；
 *    高阶/蜂巢（fib:fungal_apex_hostiles）直连蜂巢意识，直接识破异端灵魂并敌对。
 * 2. 人类阵营：接受感染本身反人类，无论稳定与否均需佩戴伪装（fib:fungified_disguise 标签或 spore:gas_mask）。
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
    /** 攻击一只真菌生物时，周围目击并连带激怒的同类半径 */
    public static final double ALERT_ALLY_RADIUS = 12.0D;

    // MobUUID -> (PlayerUUID -> expireGameTime)
    private static final Map<UUID, Map<UUID, Long>> ANGER_MAP = new ConcurrentHashMap<>();

    private FungifiedNeutralityManager() {}

    public static boolean isFungified(Player player) {
        if (player == null) return false;
        return FungifiedDataProvider.get(player).map(d -> d.getStage() > 0).orElse(false);
    }

    public static boolean isSporeMob(LivingEntity entity) {
        if (entity == null) return false;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        return key != null && "spore".equals(key.getNamespace());
    }

    public static boolean isApexFungal(LivingEntity entity) {
        return entity != null && entity.getType().is(FUNGAL_APEX_HOSTILES_TAG);
    }

    /**
     * 核心源头判定：该怪物当前是否应当将此玩家视为“中立不可索敌目标”
     * 供 Mixin（LivingEntity#canAttack / Mob#setTarget）在 AI 索敌源头直接调用
     */
    public static boolean shouldSporeIgnorePlayer(LivingEntity mob, LivingEntity target) {
        if (!(target instanceof Player player)) return false;
        if (!isSporeMob(mob)) return false;
        if (!isFungified(player)) return false;
        // 高阶/蜂巢节点直接识破异端灵魂，永不中立
        if (isApexFungal(mob)) return false;
        // 若该怪物正在反击仇恨期内，解除中立
        if (isAngryAt(mob, player)) return false;
        return true;
    }

    public static boolean isAngryAt(LivingEntity mob, Player player) {
        Map<UUID, Long> perMob = ANGER_MAP.get(mob.getUUID());
        if (perMob == null) return false;
        Long expire = perMob.get(player.getUUID());
        if (expire == null) return false;
        long now = mob.level().getGameTime();
        if (now > expire) {
            perMob.remove(player.getUUID());
            if (perMob.isEmpty()) ANGER_MAP.remove(mob.getUUID());
            return false;
        }
        return true;
    }

    /** 玩家主动攻击真菌生物时，标记目标及其周围 12 格同类进入限时反击仇恨 */
    public static void provokeSporeMob(LivingEntity victim, Player attacker) {
        if (victim.level().isClientSide() || !isSporeMob(victim) || !isFungified(attacker)) return;
        long expire = victim.level().getGameTime() + ANGER_DURATION_TICKS;
        markAngry(victim, attacker, expire);

        AABB box = victim.getBoundingBox().inflate(ALERT_ALLY_RADIUS);
        for (Mob nearby : victim.level().getEntitiesOfClass(Mob.class, box,
                m -> m != victim && m.isAlive() && isSporeMob(m) && !isApexFungal(m))) {
            markAngry(nearby, attacker, expire);
        }
    }

    private static void markAngry(LivingEntity mob, Player player, long expireTime) {
        ANGER_MAP.computeIfAbsent(mob.getUUID(), k -> new ConcurrentHashMap<>())
                .put(player.getUUID(), expireTime);
    }

    public static void clearAngerForMob(UUID mobId) {
        ANGER_MAP.remove(mobId);
    }

    /** 定期清理过期仇恨表，避免长时运行内存增长 */
    public static void cleanupExpired(long currentGameTime) {
        Iterator<Map.Entry<UUID, Map<UUID, Long>>> it = ANGER_MAP.entrySet().iterator();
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

        // 兼容 Curios 头饰/身体槽佩戴 spore:gas_mask 或伪装饰品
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
