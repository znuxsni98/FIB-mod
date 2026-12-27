package com.fib.fib.init.damage;

import com.fib.fib.FIBMod;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * 全模组自定义伤害类型统一入口。
 *
 * <p>对应的 JSON 定义位于 {@code data/fib_mod/damage_type/*.json}。</p>
 *
 * <ul>
 *   <li>{@link #NUKE} —— 核爆主体伤害（火球 / 爆轰 / 热辐射的普通伤害部分）</li>
 *   <li>{@link #NUKE_FIRE} —— 核爆火焰部分（受火焰保护影响）</li>
 *   <li>{@link #RADIATION} —— 辐射持续伤害</li>
 *   <li>{@link #TURRET} —— 炮塔子弹伤害（带 {@code minecraft:bypasses_cooldown} 标签）</li>
 *   <li>{@link #HIGH_TEMP_FIRE} —— 地狱火铝热剂“高温火焰伤害”（与普通火焰区分）</li>
 *   <li>{@link #TURRET_FREEZE} —— 寒冰火箭弹 / 清理者 / 低温武器的“冻结伤害”</li>
 * </ul>
 */
public final class ModDamageTypes {

    /** 核爆普通伤害。 */
    public static final ResourceKey<DamageType> NUKE = key("nuke");

    /** 核爆火焰伤害。 */
    public static final ResourceKey<DamageType> NUKE_FIRE = key("nuke_fire");

    /** 辐射伤害。 */
    public static final ResourceKey<DamageType> RADIATION = key("radiation");

    /** 炮塔子弹伤害（绕过受击无敌帧）。 */
    public static final ResourceKey<DamageType> TURRET = key("turret");

    /** 地狱火铝热剂高温火焰伤害。 */
    public static final ResourceKey<DamageType> HIGH_TEMP_FIRE = key("high_temp_fire");

    /** 低温武器与寒冰火箭弹冻结伤害。 */
    public static final ResourceKey<DamageType> TURRET_FREEZE = key("turret_freeze");

    private ModDamageTypes() {
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation(FIBMod.MOD_ID, name));
    }

    /**
     * 构造一个无归属的伤害源；若存档动态注册表缺少自定义伤害类型，
     * 则安全回退到原版类型，避免崩溃。
     */
    public static DamageSource source(Level level, ResourceKey<DamageType> key) {
        return source(level, key, null, null);
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> key, @Nullable Entity causingEntity) {
        return source(level, key, causingEntity, causingEntity);
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> key,
                                      @Nullable Entity directEntity, @Nullable Entity causingEntity) {
        Registry<DamageType> registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        Optional<Holder.Reference<DamageType>> holder = registry.getHolder(key);
        if (holder.isPresent()) {
            return createSource(holder.get(), directEntity, causingEntity);
        }

        ResourceKey<DamageType> fallbackKey;
        if (key == NUKE_FIRE) {
            fallbackKey = DamageTypes.IN_FIRE;
        } else if (key == HIGH_TEMP_FIRE) {
            fallbackKey = DamageTypes.LAVA;
        } else if (key == TURRET_FREEZE) {
            fallbackKey = DamageTypes.FREEZE;
        } else if (key == RADIATION) {
            fallbackKey = DamageTypes.MAGIC;
        } else if (key == TURRET) {
            fallbackKey = DamageTypes.ARROW;
        } else {
            fallbackKey = DamageTypes.EXPLOSION;
        }
        FIBMod.LOGGER.warn("[FIBMod] 存档动态注册表缺少伤害类型 {}，已回退至 {}",
                key.location(), fallbackKey.location());
        var fbHolder = registry.getHolderOrThrow(fallbackKey);
        return createSource(fbHolder, directEntity, causingEntity);
    }

    private static DamageSource createSource(Holder<DamageType> holder,
                                             @Nullable Entity directEntity, @Nullable Entity causingEntity) {
        if (directEntity != null || causingEntity != null) {
            return new DamageSource(holder, directEntity, causingEntity);
        }
        return new DamageSource(holder);
    }

    public static DamageSource highTempFire(ServerLevel level) {
        return source(level, HIGH_TEMP_FIRE);
    }

    public static DamageSource freeze(ServerLevel level) {
        return source(level, TURRET_FREEZE);
    }

    public static DamageSource freeze(ServerLevel level, @Nullable Entity causingEntity) {
        return source(level, TURRET_FREEZE, causingEntity, causingEntity);
    }

    public static DamageSource freeze(ServerLevel level, @Nullable Entity directEntity, @Nullable Entity causingEntity) {
        return source(level, TURRET_FREEZE, directEntity, causingEntity);
    }
}
