package com.fib.fib.init.sound;

import com.fib.fib.FIBMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.common.util.ForgeSoundType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENT =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, FIBMod.MOD_ID);
//放置PLACE  破坏BREAK  挖掘HIT  行走STEP  跌落FALL   无声音"empty"(应该)


    public static final RegistryObject<SoundEvent> BLOCK_PLACE = registerSoundEvent("block_place");
    public static final RegistryObject<SoundEvent> BLOCK_BREAK = registerSoundEvent("block_break");
    public static final RegistryObject<SoundEvent> BLOCK_HIT = registerSoundEvent("block_hit");
    public static final RegistryObject<SoundEvent> BLOCK_STEP = registerSoundEvent("block_step");
    public static final RegistryObject<SoundEvent> BLOCK_FALL = registerSoundEvent("block_fall");

    public static final RegistryObject<SoundEvent> HOOK_SHOOT = registerSoundEvent("hook_shoot");
    public static final RegistryObject<SoundEvent> HOOK_HIT_BLOCK = registerSoundEvent("hook_hit_block");
    public static final RegistryObject<SoundEvent> HOOK_HIT_ENTITY = registerSoundEvent("hook_hit_entity");
    public static final RegistryObject<SoundEvent> HOOK_PULL = registerSoundEvent("hook_pull");
    public static final RegistryObject<SoundEvent> HOOK_RETRACT = registerSoundEvent("hook_retract");
    public static final RegistryObject<SoundEvent> HOOK_DRILL = registerSoundEvent("hook_drill");

    public static final ForgeSoundType BLOCK_SOUND = new ForgeSoundType(1.0f, 1.0f,
            BLOCK_BREAK, BLOCK_STEP, BLOCK_PLACE, BLOCK_HIT, BLOCK_FALL);

    // 尸体方块：血肉黏腻挖掘/踩踏/放置 + 随机翻找物资音效
    public static final RegistryObject<SoundEvent> CORPSE_PLACE = registerSoundEvent("corpse_place");
    public static final RegistryObject<SoundEvent> CORPSE_BREAK = registerSoundEvent("corpse_break");
    public static final RegistryObject<SoundEvent> CORPSE_HIT = registerSoundEvent("corpse_hit");
    public static final RegistryObject<SoundEvent> CORPSE_STEP = registerSoundEvent("corpse_step");
    public static final RegistryObject<SoundEvent> CORPSE_FALL = registerSoundEvent("corpse_fall");
    public static final RegistryObject<SoundEvent> CORPSE_LOOT_OPEN = registerSoundEvent("corpse_loot_open");
    public static final RegistryObject<SoundEvent> CORPSE_LOOT_CLOSE = registerSoundEvent("corpse_loot_close");

    public static final ForgeSoundType CORPSE_SOUND = new ForgeSoundType(0.95f, 0.85f,
            CORPSE_BREAK, CORPSE_STEP, CORPSE_PLACE, CORPSE_HIT, CORPSE_FALL);

    public static RegistryObject<SoundEvent> registerSoundEvent(String name) {
        ResourceLocation id = new ResourceLocation(FIBMod.MOD_ID, name);
        return SOUND_EVENT.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }


    public static void register(IEventBus eventBus) {
        SOUND_EVENT.register(eventBus);
    }
}
