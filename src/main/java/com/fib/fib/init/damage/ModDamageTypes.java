package com.fib.fib.init.damage;

import com.fib.fib.FIBMod;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * 自定义伤害类型。
 *
 * <p>对应的 JSON 定义位于 {@code data/fib_mod/damage_type/*.json}。</p>
 *
 * <ul>
 *   <li>{@link #NUKE} —— 核爆主体伤害（火球 / 爆轰 / 热辐射的普通伤害部分）</li>
 *   <li>{@link #NUKE_FIRE} —— 核爆火焰部分（受火焰保护影响）</li>
 *   <li>{@link #RADIATION} —— 辐射持续伤害</li>
 *   <li>{@link #TURRET} —— 炮塔子弹伤害。
 *       <b>这个类型打了 {@code minecraft:bypasses_cooldown} 标签</b>，
 *       否则加特林（1 tick/发）会被原版 10 tick 受击无敌帧吞掉 90% 的伤害。</li>
 * </ul>
 */
public final class ModDamageTypes {

    /** 核爆普通伤害。 */
    public static final ResourceKey<DamageType> NUKE =
            key("nuke");

    /** 核爆火焰伤害。 */
    public static final ResourceKey<DamageType> NUKE_FIRE =
            key("nuke_fire");

    /** 辐射伤害。 */
    public static final ResourceKey<DamageType> RADIATION =
            key("radiation");

    /**
     * 炮塔子弹伤害。
     *
     * <p>对应 {@code data/fib_mod/damage_type/turret.json}，
     * 并在 {@code data/minecraft/tags/damage_type/bypasses_cooldown.json}
     * 中登记，从而绕过受击无敌帧。</p>
     */
    public static final ResourceKey<DamageType> TURRET =
            key("turret");

    private ModDamageTypes() {
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation(FIBMod.MOD_ID, name));
    }

    /**
     * 构造一个无归属的伤害源；若存档动态注册表缺少自定义伤害类型，
     * 则安全回退到原版类型，避免崩溃。
     *
     * @param level 伤害发生的维度（用于取注册表）
     * @param key   伤害类型
     */
    public static DamageSource source(Level level, ResourceKey<DamageType> key) {
        return source(level, key, null);
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> key,
                                      @javax.annotation.Nullable net.minecraft.world.entity.Entity causingEntity) {
        Registry<DamageType> registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        Optional<Holder.Reference<DamageType>> holder = registry.getHolder(key);
        if (holder.isPresent()) {
            return causingEntity != null ? new DamageSource(holder.get(), causingEntity) : new DamageSource(holder.get());
        }

        ResourceKey<DamageType> fallbackKey;
        if (key == NUKE_FIRE) {
            fallbackKey = DamageTypes.IN_FIRE;
        } else if (key == RADIATION) {
            fallbackKey = DamageTypes.MAGIC;
        } else if (key == TURRET) {
            // 炮塔回退用箭矢（同为投射物伤害），仍保留合理观感
            fallbackKey = DamageTypes.ARROW;
        } else {
            fallbackKey = DamageTypes.EXPLOSION;
        }
        FIBMod.LOGGER.warn("[FIBMod] 存档动态注册表缺少伤害类型 {}，已回退至 {}",
                key.location(), fallbackKey.location());
        var fbHolder = registry.getHolderOrThrow(fallbackKey);
        return causingEntity != null ? new DamageSource(fbHolder, causingEntity) : new DamageSource(fbHolder);
    }
}