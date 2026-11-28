package com.fib.fib.init.damage;

import com.fib.fib.FIBMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.Level;

/**
 * 核爆相关的自定义伤害类型。
 *
 * <p>对应的 JSON 定义位于 {@code data/fib_mod/damage_type/*.json}。
 * 三个类型都是「无归属」的环境伤害：不记录击杀者，不触发玩家击杀统计，
 * 死亡提示走 {@code death.attack.<message_id>} 语言键。</p>
 *
 * <ul>
 *   <li>{@link #NUKE}：核爆主干伤害（火球 / 爆轰 / 热辐射的普通伤害部分）</li>
 *   <li>{@link #NUKE_FIRE}：核爆的火焰伤害部分（受火焰保护影响）</li>
 *   <li>{@link #RADIATION}：辐射持续伤害</li>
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

    private ModDamageTypes() {
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation(FIBMod.MOD_ID, name));
    }

    /**
     * 构造一个无归属的伤害源。
     *
     * @param level 伤害发生的维度（用于取注册表）
     * @param key   伤害类型
     */
    public static DamageSource source(Level level, ResourceKey<DamageType> key) {
        return new DamageSource(level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(key));
    }
}
