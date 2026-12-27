package com.fib.fib.init.particle;

import com.fib.fib.FIBMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 核爆专用粒子类型注册。
 *
 * <p>原版粒子（{@code LARGE_SMOKE} 等）寿命只有 1~2 秒、尺寸固定，
 * 做不出参考视频里那种能撑几十秒、翻滚膨胀的蘑菇云。
 * 这里注册几个自定义粒子，由 {@code NukeSmokeParticle} 统一驱动，
 * 通过 {@link #NUKE_SMOKE} 的 lifetime/scale 参数区分用途。</p>
 */
public class ModParticles {

    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, FIBMod.MOD_ID);

    /** 蘑菇云烟雾：长寿命、可放大、可染色。 */
    public static final RegistryObject<SimpleParticleType> NUKE_SMOKE =
            PARTICLE_TYPES.register("nuke_smoke", () -> new SimpleParticleType(false));

    /** 核爆火球碎屑：短寿命、发光。 */
    public static final RegistryObject<SimpleParticleType> NUKE_EMBER =
            PARTICLE_TYPES.register("nuke_ember", () -> new SimpleParticleType(false));

    public static void register(IEventBus bus) {
        PARTICLE_TYPES.register(bus);
    }
}