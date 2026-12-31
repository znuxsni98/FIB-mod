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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 原型基因·达尔文（{@code fib_mod:archetype_darwin}）适应与强免疫核心处理器。
 * <ul>
 *   <li>按「武器物品 ID」或「伤害类型 ID」分别记录受击次数；</li>
 *   <li>每次受击按可配置曲线（默认 {@code [1.0, 0.8, 0.5, 0.2, 0.0]}）递减该类伤害，直至完全免疫；</li>
 *   <li>配合 {@link com.fib.fib.mixin.LivingEntityMixin} 在底层拦截 {@code hurt}、{@code die} 与绕过伤害管线的直接 {@code setHealth} 注入，
 *       并支持防护 {@code /kill}（{@code generic_kill}）与虚空致死伤害。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DarwinAdaptationHandler {

    public static final ResourceLocation DARWIN_GENE_ID = new ResourceLocation(FIBMod.MOD_ID, "archetype_darwin");

    /** 标记当前线程正处于合法的 hurt 或内部属性钳制流程中，允许正常扣血/上限对齐。 */
    private static final ThreadLocal<Integer> MANAGED_HURT_DEPTH = ThreadLocal.withInitial(() -> 0);

    /** 按实体与伤害键分别缓存同 tick 已结算结果，避免多伤害源同 tick 覆盖导致重复计数。 */
    private static final Map<LivingEntity, Map<String, LastHitRecord>> LAST_HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Long> LAST_FEEDBACK_TICK = new WeakHashMap<>();

    private record LastHitRecord(long gameTime, float multiplier) {}

    private DarwinAdaptationHandler() {}

    public static void enterManagedHurt() {
        MANAGED_HURT_DEPTH.set(MANAGED_HURT_DEPTH.get() + 1);
    }

    public static void exitManagedHurt() {
        int next = MANAGED_HURT_DEPTH.get() - 1;
        if (next <= 0) {
            MANAGED_HURT_DEPTH.remove();
        } else {
            MANAGED_HURT_DEPTH.set(next);
        }
    }

    public static boolean hasDarwinGene(LivingEntity entity) {
        if (entity == null) return false;
        return GeneDataProvider.get(entity)
                .map(d -> d.hasExpressedGene(DARWIN_GENE_ID))
                .orElse(false);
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

    /**
     * Mixin 底层拦截入口：判断 {@code LivingEntity#hurt} 是否应被达尔文强免疫直接阻断。
     */
    public static boolean shouldBlockHurt(LivingEntity entity, DamageSource source, float amount) {
        if (entity == null || entity.level().isClientSide || !hasDarwinGene(entity)) {
            return false;
        }
        if (isKillOrVoidDamage(source) && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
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
     * Mixin 底层 {@code setHealth} 注入防护：
     * 阻止外部模组绕过 {@code hurt()} 直接调用 {@code setHealth(0)} 或大幅削减血量；
     * 放行治疗与最大生命值下降时的合法上限钳制。
     */
    public static float filterSetHealth(LivingEntity entity, float currentHealth, float requestedHealth) {
        if (entity == null || entity.level().isClientSide || !Config.DARWIN_BLOCK_SET_HEALTH_INJECTION.get()) {
            return requestedHealth;
        }
        if (requestedHealth >= currentHealth || MANAGED_HURT_DEPTH.get() > 0) {
            return requestedHealth;
        }
        // 放行合法的最大生命值上限对齐（如卸下加血装备/基因）
        float maxHealth = entity.getMaxHealth();
        if (requestedHealth >= maxHealth - 0.001F || maxHealth < currentHealth - 0.001F) {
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
        return Math.max(1.0F, currentHealth - scaledDrop);
    }

    private static float consumeOrPeekMultiplier(LivingEntity entity, DamageSource source) {
        return consumeOrPeekKey(entity, resolveDamageKey(source));
    }

    private static float consumeOrPeekKey(LivingEntity entity, String key) {
        long now = entity.level().getGameTime();
        Map<String, LastHitRecord> entityMap = LAST_HITS.computeIfAbsent(entity, k -> new HashMap<>());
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
        if (entity.level().isClientSide || !hasDarwinGene(entity)) {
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
        if (isKillOrVoidDamage(event.getSource()) && Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            dmg = Math.min(dmg, Math.max(1.0F, entity.getMaxHealth() * 0.25F));
        }
        event.setAmount(dmg * mult);
        if (mult < 0.99F) {
            emitAdaptFeedback(entity);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !hasDarwinGene(entity)) {
            return;
        }
        String key = resolveDamageKey(event.getSource());
        long now = entity.level().getGameTime();
        Map<String, LastHitRecord> entityMap = LAST_HITS.get(entity);
        LastHitRecord rec = entityMap != null ? entityMap.get(key) : null;
        if (rec != null && rec.gameTime == now && rec.multiplier <= 0.0001F) {
            event.setAmount(0.0F);
            event.setCanceled(true);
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
                    entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * 0.25F));
                }
            } finally {
                exitManagedHurt();
            }
        } else {
            // 被任意伤害类型/武器致死时也计入一次达尔文适应（同 tick 去重，重生时由 PlayerEvent.Clone 保留）
            consumeOrPeekMultiplier(entity, event.getSource());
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
