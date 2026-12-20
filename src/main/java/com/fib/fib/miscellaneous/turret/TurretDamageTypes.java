package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * 炮塔 v5 与低温装备专用伤害类型工具：
 * <ul>
 *   <li>{@link #HIGH_TEMP_FIRE}：地狱火铝热剂“高温火焰伤害”（与普通火焰区分）；</li>
 *   <li>{@link #TURRET_FREEZE}：寒冰火箭弹 / 清理者低温武器“冻结伤害”。</li>
 * </ul>
 * <p>若数据包中的 {@code damage_type/*.json} 尚未加载，则安全回退到原版对应伤害类型，不会空指针。</p>
 */
public final class TurretDamageTypes {

    public static final ResourceKey<DamageType> HIGH_TEMP_FIRE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(FIBMod.MOD_ID, "high_temp_fire"));

    public static final ResourceKey<DamageType> TURRET_FREEZE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(FIBMod.MOD_ID, "turret_freeze"));

    private TurretDamageTypes() {
    }

    public static DamageSource highTempFire(ServerLevel level) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var holder = registry.getHolder(HIGH_TEMP_FIRE);
        if (holder.isPresent()) {
            return new DamageSource(holder.get());
        }
        return level.damageSources().lava();
    }

    public static DamageSource freeze(ServerLevel level) {
        return freeze(level, null, null);
    }

    public static DamageSource freeze(ServerLevel level, @Nullable Entity causingEntity) {
        return freeze(level, causingEntity, causingEntity);
    }

    public static DamageSource freeze(ServerLevel level, @Nullable Entity directEntity, @Nullable Entity causingEntity) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var holder = registry.getHolder(TURRET_FREEZE);
        if (holder.isPresent()) {
            if (directEntity != null || causingEntity != null) {
                return new DamageSource(holder.get(), directEntity, causingEntity);
            }
            return new DamageSource(holder.get());
        }
        return level.damageSources().freeze();
    }
}
