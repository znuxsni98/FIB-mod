package com.fib.fib.init.effect;

import com.fib.fib.FIBMod;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModEffects {

    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, FIBMod.MOD_ID);

    public static final RegistryObject<MobEffect> FREEZING =
            MOB_EFFECTS.register("freezing", FreezingMobEffect::new);

    /** 寒冰封冻：持续受低温喷射 8 秒后触发 3 秒，禁止移动和攻击并替换为冰块纹理。 */
    public static final RegistryObject<MobEffect> FROZEN_SOLID =
            MOB_EFFECTS.register("frozen_solid", FrozenSolidMobEffect::new);

    /** 辐射：核爆核心 Debuff，等级 1~5 由 amplifier 区分（0~4）。 */
    public static final RegistryObject<MobEffect> RADIATION =
            MOB_EFFECTS.register("radiation", RadiationMobEffect::new);

    public static void register(IEventBus eventBus) {
        MOB_EFFECTS.register(eventBus);
    }
}
