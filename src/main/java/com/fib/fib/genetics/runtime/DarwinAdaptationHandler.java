package com.fib.fib.genetics.runtime;

import com.fib.fib.Config;
import com.fib.fib.FIBMod;
import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原型基因·达尔文（{@code fib_mod:archetype_darwin}）适应与终极强免疫核心处理器。
 * <ul>
 *   <li>按「武器物品 ID」或「伤害类型 ID」分别记录受击次数，按可配置曲线递减至完全免疫；</li>
 *   <li>钳制无限/巨额伤害（含不带 {@code BYPASSES_INVULNERABILITY} 的超模武器）与 {@code /kill}；</li>
 *   <li>配合 {@link com.fib.fib.mixin.LivingEntityMixin} 与 {@link com.fib.fib.mixin.EntityMixin}
 *       在底层拦截 {@code hurt}、{@code die}、{@code kill}、{@code setHealth}、非正常 {@code remove/discard}，
 *       以及绕过方法的 {@code SynchedEntityData}/反射篡改血量与 {@code dead/deathTime} 置位。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DarwinAdaptationHandler {

    public static final ResourceLocation DARWIN_GENE_ID = new ResourceLocation(FIBMod.MOD_ID, "archetype_darwin");

    /** 视作超模/寰宇级秒杀伤害的阈值（无视标签强制走上限钳制）。 */
    private static final float EXTREME_DAMAGE_THRESHOLD = 10000.0F;

    /** 标记当前线程正处于合法的 hurt 或内部属性钳制流程中，允许正常扣血/上限对齐。 */
    private static final ThreadLocal<Integer> MANAGED_HURT_DEPTH = ThreadLocal.withInitial(() -> 0);

    /** 标记当前线程正处于 LivingHurtEvent / LivingDamageEvent 外部监听器分发期，禁止监听器绕过 setHealth 防护。 */
    private static final ThreadLocal<Integer> IN_HURT_EVENT_DEPTH = ThreadLocal.withInitial(() -> 0);

    /** 标记当前线程正在执行 /darwinkill 管理员处决指令，临时绕过全部达尔文防护。 */
    private static final ThreadLocal<Integer> FORCE_KILL_BYPASS = ThreadLocal.withInitial(() -> 0);

    /** 按实体与伤害键分别缓存同 tick 已结算结果，避免多伤害源同 tick 覆盖导致重复计数。 */
    private static final Map<LivingEntity, Map<String, LastHitRecord>> LAST_HITS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Long> LAST_FEEDBACK_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** 记录各达尔文实体最近一次合法生命值，用于反制直接篡改 DATA_HEALTH_ID 或反射置零。 */
    private static final Map<LivingEntity, Float> LAST_KNOWN_HEALTH =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** 标记已通过未拦截正常死亡流程的实体，放行其自然死亡动画与清理，不误拦区块卸载。 */
    private static final Set<LivingEntity> LEGITIMATE_DEATHS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private record LastHitRecord(long gameTime, float multiplier) {}

    private DarwinAdaptationHandler() {}

    public static void enterManagedHurt() {
        MANAGED_HURT_DEPTH.set(MANAGED_HURT_DEPTH.get() + 1);
    }

    public static void exitManagedHurt() {
        int next = MANAGED_HURT_DEPTH.get() - 1;
        if (next <= 0) {
            MANAGED_HURT_DEPTH.remove();
            IN_HURT_EVENT_DEPTH.remove();
        } else {
            MANAGED_HURT_DEPTH.set(next);
        }
    }

    private static void enterHurtEvent() {
        IN_HURT_EVENT_DEPTH.set(IN_HURT_EVENT_DEPTH.get() + 1);
    }

    private static void exitHurtEvent() {
        int next = IN_HURT_EVENT_DEPTH.get() - 1;
        if (next <= 0) {
            IN_HURT_EVENT_DEPTH.remove();
        } else {
            IN_HURT_EVENT_DEPTH.set(next);
        }
    }

    private static boolean isManagedHurtAllowed() {
        return MANAGED_HURT_DEPTH.get() > 0 && IN_HURT_EVENT_DEPTH.get() <= 0;
    }

    public static boolean isForceKillBypassActive() {
        return FORCE_KILL_BYPASS.get() > 0;
    }

    /**
     * 管理员处决入口：临时穿透全部达尔文免疫与反抹除保护，安全击杀带有达尔文基因的存活目标生物。
     */
    public static boolean forceKillDarwinEntity(LivingEntity target) {
        if (target == null || target.level().isClientSide
                || !target.isAlive() || target.isDeadOrDying()
                || !hasDarwinGene(target)) {
            return false;
        }
        FORCE_KILL_BYPASS.set(FORCE_KILL_BYPASS.get() + 1);
        enterManagedHurt();
        try {
            markLegitimateDeath(target);
            target.kill();
            if (target.isAlive() && !target.isDeadOrDying()) {
                target.setHealth(0.0F);
                target.die(target.damageSources().genericKill());
            }
            if (target.isAlive() && !(target instanceof net.minecraft.world.entity.player.Player)) {
                target.discard();
            }
            return true;
        } finally {
            exitManagedHurt();
            int next = FORCE_KILL_BYPASS.get() - 1;
            if (next <= 0) {
                FORCE_KILL_BYPASS.remove();
            } else {
                FORCE_KILL_BYPASS.set(next);
            }
        }
    }

    public static boolean hasDarwinGene(LivingEntity entity) {
        if (entity == null || isForceKillBypassActive()) return false;
        return GeneDataProvider.get(entity)
                .map(d -> d.hasExpressedGene(DARWIN_GENE_ID))
                .orElse(false);
    }

    public static void markLegitimateDeath(LivingEntity entity) {
        if (entity != null) {
            LEGITIMATE_DEATHS.add(entity);
        }
    }

    public static void clearLegitimateDeath(LivingEntity entity) {
        if (entity != null) {
            LEGITIMATE_DEATHS.remove(entity);
        }
    }

    public static boolean isLegitimateDeath(LivingEntity entity) {
        return entity != null && LEGITIMATE_DEATHS.contains(entity);
    }

    public static void recordKnownHealth(LivingEntity entity, float health) {
        if (entity != null && Float.isFinite(health) && health > 0.0F) {
            LAST_KNOWN_HEALTH.put(entity, Math.min(health, Math.max(1.0F, entity.getMaxHealth())));
            LEGITIMATE_DEATHS.remove(entity);
        }
    }

    /**
     * 解析伤害来源键：若攻击者手持武器/道具则按武器 ID 区分，否则按伤害类型区分。
     */
    public static String resolveDamageKey(DamageSource source) {
        if (source == null) {
            return "dmg:unknown";
        }
        Entity attacker = source.getEntity();
        if (attacker instanceof LivingEntity living) {
            ItemStack main = living.getMainHandItem();
            if (!main.isEmpty()) {
                ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(main.getItem());
                if (itemId != null) {
                    return "weapon:" + itemId;
                }
            }
        }
        String msgId = source.getMsgId();
        if (msgId == null || msgId.isEmpty()) {
            msgId = "unknown";
        }
        return "dmg:" + msgId;
    }

    /**
     * 根据受击次数（本次之前已受击次数）计算伤害倍率（0.0 = 完全免疫）。
     */
    public static float getMultiplierForHits(int hitsBefore) {
        List<? extends Double> curve = Config.DARWIN_ADAPTATION_CURVE.get();
        if (curve == null || curve.isEmpty()) {
            float[] fallback = {1.0F, 0.8F, 0.5F, 0.2F, 0.0F};
            int idx = Math.max(0, Math.min(hitsBefore, fallback.length - 1));
            return fallback[idx];
        }
        int idx = Math.max(0, Math.min(hitsBefore, curve.size() - 1));
        double val = curve.get(idx);
        return (float) Math.max(0.0D, Math.min(1.0D, val));
    }

    public static int getHitsRequiredForImmunity() {
        List<? extends Double> curve = Config.DARWIN_ADAPTATION_CURVE.get();
        if (curve == null || curve.isEmpty()) {
            return 4;
        }
        for (int i = 0; i < curve.size(); i++) {
            if (curve.get(i) <= 0.0001D) {
                return i;
            }
        }
        return curve.size();
    }

    public static boolean isKillOrVoidDamage(DamageSource source) {
        if (source == null) return false;
        String msgId = source.getMsgId();
        return source.is(DamageTypes.GENERIC_KILL)
                || source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || "genericKill".equals(msgId)
                || "outOfWorld".equals(msgId);
    }

    public static boolean isExtremeDamage(float amount) {
        return Float.isNaN(amount) || Float.isInfinite(amount) || amount >= EXTREME_DAMAGE_THRESHOLD;
    }

    /**
     * Mixin 底层拦截入口：判断 {@code LivingEntity#hurt} 是否应被达尔文强免疫直接阻断。
     */
    public static boolean shouldBlockHurt(LivingEntity entity, DamageSource source, float amount) {
        if (entity == null || entity.level().isClientSide || !hasDarwinGene(entity)) {
            return false;
        }
        if ((isKillOrVoidDamage(source) || isExtremeDamage(amount)) && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            float mult = consumeOrPeekMultiplier(entity, source);
            if (mult <= 0.0001F) {
                emitImmuneFeedback(entity);
                return true;
            }
            return false;
        }

        String key = resolveDamageKey(source);
        IGeneData data = GeneDataProvider.get(entity).orElse(null);
        if (data == null) return false;
        int hits = data.getDarwinHits(key);
        if (getMultiplierForHits(hits) <= 0.0001F) {
            emitImmuneFeedback(entity);
            return true;
        }
        return false;
    }

    /**
     * Mixin 底层防死亡兜底：若致死伤害已被达尔文完全免疫或属于受防的 /kill，阻断死亡（经同 tick 去重记录）。
     */
    public static boolean shouldPreventDeath(LivingEntity entity, DamageSource source) {
        if (entity == null || entity.level().isClientSide || !hasDarwinGene(entity)) {
            return false;
        }
        if (isKillOrVoidDamage(source) && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            consumeOrPeekMultiplier(entity, source);
            emitImmuneFeedback(entity);
            return true;
        }
        String key = resolveDamageKey(source);
        IGeneData data = GeneDataProvider.get(entity).orElse(null);
        if (data != null && getMultiplierForHits(data.getDarwinHits(key)) <= 0.0001F) {
            emitImmuneFeedback(entity);
            return true;
        }
        return false;
    }

    /**
     * Mixin 底层非正常实体移除拦截（反制直接调用 {@code discard()} / {@code remove(KILLED)} 蒸发实体）：
     * 绝不阻断区块卸载、玩家下线或跨维度切换，仅拦截针对存活达尔文实体的 {@code KILLED/DISCARDED} 强制移除。
     */
    public static boolean shouldBlockRemoval(LivingEntity entity, Entity.RemovalReason reason) {
        if (entity == null || entity.level().isClientSide || !Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            return false;
        }
        if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.DISCARDED) {
            return false;
        }
        if (!hasDarwinGene(entity)) {
            return false;
        }
        // 已正常走完未拦截的死亡流程且生命值归零时放行（兼容原版 20 tick 死亡动画与瞬时移除的模组生物）
        if (isLegitimateDeath(entity) && entity.getHealth() <= 0.0F) {
            return false;
        }

        float mult = consumeOrPeekKey(entity, "dmg:entity_erasure");
        if (mult <= 0.0001F) {
            emitImmuneFeedback(entity);
            return true;
        }
        // 前 4 次将抹除企图降级为受控扣血（最低保留 1 滴血），同时阻断实体被删除
        float cur = entity.getHealth();
        if (cur > 1.0F) {
            float drop = Math.max(1.0F, entity.getMaxHealth() * 0.25F) * mult;
            float next = Math.max(1.0F, cur - drop);
            enterManagedHurt();
            try {
                entity.setHealth(next);
                recordKnownHealth(entity, next);
            } finally {
                exitManagedHurt();
            }
        }
        emitAdaptFeedback(entity);
        return true;
    }

    /**
     * Mixin 底层 {@code setHealth} 注入防护：
     * 阻止外部模组绕过 {@code hurt()} 直接调用 {@code setHealth(0)}、写入 {@code NaN} 或大幅削减血量；
     * 放行治疗与最大生命值下降时的合法上限钳制。
     */
    public static float filterSetHealth(LivingEntity entity, float currentHealth, float requestedHealth) {
        if (entity == null || entity.level().isClientSide || !Config.DARWIN_BLOCK_SET_HEALTH_INJECTION.get()) {
            return requestedHealth;
        }
        if (!Float.isFinite(requestedHealth)) {
            if (hasDarwinGene(entity)) {
                consumeOrPeekKey(entity, "dmg:direct_injection");
                emitImmuneFeedback(entity);
                float fallback = Float.isFinite(currentHealth) && currentHealth > 0.0F
                        ? currentHealth
                        : entity.getMaxHealth();
                return Math.max(1.0F, fallback);
            }
            return requestedHealth;
        }
        if (!Float.isFinite(currentHealth)) {
            float recovered = requestedHealth > 0.0F ? requestedHealth : Math.max(1.0F, entity.getMaxHealth());
            if (hasDarwinGene(entity)) {
                recordKnownHealth(entity, recovered);
            }
            return recovered;
        }
        if (requestedHealth >= currentHealth || isManagedHurtAllowed()) {
            if (requestedHealth > 0.0F && hasDarwinGene(entity)) {
                recordKnownHealth(entity, requestedHealth);
            }
            return requestedHealth;
        }
        // 放行合法的最大生命值上限对齐（如卸下加血装备/基因）
        float maxHealth = entity.getMaxHealth();
        if (requestedHealth >= maxHealth - 0.001F || maxHealth < currentHealth - 0.001F) {
            if (requestedHealth > 0.0F && hasDarwinGene(entity)) {
                recordKnownHealth(entity, requestedHealth);
            }
            return requestedHealth;
        }
        if (!hasDarwinGene(entity)) {
            return requestedHealth;
        }

        float mult = consumeOrPeekKey(entity, "dmg:direct_injection");
        if (mult <= 0.0001F) {
            emitImmuneFeedback(entity);
            return currentHealth;
        }
        float drop = currentHealth - requestedHealth;
        float scaledDrop = Math.min(drop * mult, Math.max(0.0F, currentHealth - 1.0F));
        float safe = Math.max(1.0F, currentHealth - scaledDrop);
        recordKnownHealth(entity, safe);
        return safe;
    }

    /**
     * 每 tick 完整性看门狗：反制直接写 {@code entityData.set(DATA_HEALTH_ID, 0)} 或反射篡改 {@code dead/deathTime}。
     * 返回应恢复的目标生命值（<= 0 表示无需恢复）。
     */
    public static float checkDirectTamperRecovery(LivingEntity entity, boolean isDeadFlag, int deathTimeVal) {
        if (entity == null || entity.level().isClientSide || !Config.DARWIN_BLOCK_SET_HEALTH_INJECTION.get()) {
            return -1.0F;
        }
        if (!hasDarwinGene(entity)) {
            return -1.0F;
        }
        float cur = entity.getHealth();
        if (isLegitimateDeath(entity)) {
            // 若下游模组取消了死亡并恢复了实体血量，则清除残留标记重新启用看门狗
            if (Float.isFinite(cur) && cur > 0.0F && !isDeadFlag && deathTimeVal == 0) {
                clearLegitimateDeath(entity);
            } else {
                return -1.0F;
            }
        }
        boolean tampered = !Float.isFinite(cur) || cur <= 0.0F || isDeadFlag || deathTimeVal > 0;
        if (!tampered) {
            recordKnownHealth(entity, cur);
            return -1.0F;
        }

        float mult = consumeOrPeekKey(entity, "dmg:direct_injection");
        float prev = LAST_KNOWN_HEALTH.getOrDefault(entity, Math.max(1.0F, entity.getMaxHealth() * 0.5F));
        float restored;
        if (mult <= 0.0001F) {
            restored = Math.max(1.0F, prev);
            emitImmuneFeedback(entity);
        } else {
            float drop = Math.max(1.0F, entity.getMaxHealth() * 0.25F) * mult;
            restored = Math.max(1.0F, prev - drop);
            emitAdaptFeedback(entity);
        }
        recordKnownHealth(entity, restored);
        return restored;
    }

    private static float consumeOrPeekMultiplier(LivingEntity entity, DamageSource source) {
        return consumeOrPeekKey(entity, resolveDamageKey(source));
    }

    private static float consumeOrPeekKey(LivingEntity entity, String key) {
        long now = entity.level().getGameTime();
        Map<String, LastHitRecord> entityMap = LAST_HITS.computeIfAbsent(entity, k -> new ConcurrentHashMap<>());
        LastHitRecord prev = entityMap.get(key);
        if (prev != null && prev.gameTime == now) {
            return prev.multiplier;
        }
        // 清理过期 tick 缓存，保持映射轻量
        if (entityMap.size() > 8) {
            entityMap.entrySet().removeIf(e -> e.getValue().gameTime != now);
        }

        IGeneData data = GeneDataProvider.get(entity).orElse(null);
        if (data == null) return 1.0F;

        int hitsBefore = data.getDarwinHits(key);
        float mult = getMultiplierForHits(hitsBefore);
        if (data.getDarwinAdaptations().size() < Config.DARWIN_MAX_TRACKED_TYPES.get()
                || data.getDarwinAdaptations().containsKey(key)) {
            data.recordDarwinHit(key);
            GeneRuntimeHandler.syncToClient(entity);
        }
        entityMap.put(key, new LastHitRecord(now, mult));
        return mult;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !hasDarwinGene(entity)) {
            return;
        }
        float mult = consumeOrPeekMultiplier(entity, event.getSource());
        if (mult <= 0.0001F) {
            event.setCanceled(true);
            emitImmuneFeedback(entity);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        enterHurtEvent();
        if (!hasDarwinGene(entity)) {
            return;
        }
        float mult = consumeOrPeekMultiplier(entity, event.getSource());
        if (mult <= 0.0001F) {
            event.setAmount(0.0F);
            event.setCanceled(true);
            emitImmuneFeedback(entity);
            return;
        }

        float dmg = event.getAmount();
        if ((isKillOrVoidDamage(event.getSource()) || isExtremeDamage(dmg))
                && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            dmg = Math.max(1.0F, entity.getMaxHealth() * 0.25F);
        }
        event.setAmount(dmg * mult);
        if (mult < 0.99F) {
            emitAdaptFeedback(entity);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onLivingHurtLowest(LivingHurtEvent event) {
        if (!event.getEntity().level().isClientSide) {
            exitHurtEvent();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        enterHurtEvent();
        if (!hasDarwinGene(entity)) {
            return;
        }
        String key = resolveDamageKey(event.getSource());
        long now = entity.level().getGameTime();
        Map<String, LastHitRecord> entityMap = LAST_HITS.get(entity);
        LastHitRecord rec = entityMap != null ? entityMap.get(key) : null;
        if (rec != null && rec.gameTime == now && rec.multiplier <= 0.0001F) {
            event.setAmount(0.0F);
            event.setCanceled(true);
            return;
        }
        float dmg = event.getAmount();
        if (isExtremeDamage(dmg) && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            float mult = rec != null && rec.gameTime == now ? rec.multiplier : 1.0F;
            event.setAmount(Math.max(1.0F, entity.getMaxHealth() * 0.25F) * mult);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onLivingDamageLowest(LivingDamageEvent event) {
        if (!event.getEntity().level().isClientSide) {
            exitHurtEvent();
        }
    }

    /**
     * Forge 事件层死亡兜底（ServerPlayer.die 不调用 super.die，必须在此层拦截 /kill 与已免疫致死伤害）。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !hasDarwinGene(entity)) {
            return;
        }
        if (shouldPreventDeath(entity, event.getSource())) {
            event.setCanceled(true);
            enterManagedHurt();
            try {
                if (entity.getHealth() <= 0.0F) {
                    float restored = Math.max(1.0F, entity.getMaxHealth() * 0.25F);
                    entity.setHealth(restored);
                    recordKnownHealth(entity, restored);
                }
            } finally {
                exitManagedHurt();
            }
        } else {
            // 被任意未免疫伤害致死时计入一次达尔文适应并标记为合法死亡，允许自然死亡流程完成
            consumeOrPeekMultiplier(entity, event.getSource());
            markLegitimateDeath(entity);
        }
    }

    private static boolean canEmitFeedback(LivingEntity entity) {
        long now = entity.level().getGameTime();
        Long last = LAST_FEEDBACK_TICK.get(entity);
        if (last != null && now - last < 10L) {
            return false;
        }
        LAST_FEEDBACK_TICK.put(entity, now);
        return true;
    }

    private static void emitAdaptFeedback(LivingEntity entity) {
        if (entity.level() instanceof ServerLevel sl && canEmitFeedback(entity)) {
            sl.sendParticles(ParticleTypes.ENCHANT,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.6D, entity.getZ(),
                    3, 0.3, 0.35, 0.3, 0.08);
        }
    }

    private static void emitImmuneFeedback(LivingEntity entity) {
        if (entity.level() instanceof ServerLevel sl && canEmitFeedback(entity)) {
            sl.sendParticles(ParticleTypes.END_ROD,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.6D, entity.getZ(),
                    2, 0.3, 0.35, 0.3, 0.03);
            sl.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.45F);
        }
    }
}
