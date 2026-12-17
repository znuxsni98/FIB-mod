package com.fib.fib.compat.lsobodymod;

import com.fib.fib.FIBMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * {@code lsobodymod} 公共 Java API 零编译期软依赖接入桥。
 * <p>
 * 仅在运行时检测到 {@code lsobodymod} 已加载时，通过反射注册：
 * <ul>
 *   <li>真菌共生独立轨道 {@code fib_mod:fungal}（暗紫红 UI 主题 + 生物排异机制）</li>
 *   <li>真菌器官与异形利爪的 {@code IBodyPartBehavior} 行为钩子（含肩部精细操作能力、被动稳定、主动孢子脉冲）</li>
 *   <li>跨命名空间 GeckoLib 3D 渲染规范 {@code IBodyPartRenderSpec}</li>
 * </ul>
 */
public final class LsoBodyModFungalCompat {
    private static final String LSO_BODY_MOD_ID = "lsobodymod";
    public static final ResourceLocation TRACK_FUNGAL = new ResourceLocation(FIBMod.MOD_ID, "fungal");

    public static final ResourceLocation ID_SYNAPSE_CORE = new ResourceLocation(FIBMod.MOD_ID, "fungal_synapse_core");
    public static final ResourceLocation ID_MYCELIAL_TENDRIL = new ResourceLocation(FIBMod.MOD_ID, "mycelial_shoulder_tendril");
    public static final ResourceLocation ID_SPORE_GLAND = new ResourceLocation(FIBMod.MOD_ID, "spore_burst_gland");
    public static final ResourceLocation ID_CHITIN_CLAW = new ResourceLocation(FIBMod.MOD_ID, "chitin_scythe_claw");

    private static volatile boolean registered = false;

    private LsoBodyModFungalCompat() {
    }

    public static void init() {
        if (registered || !ModList.get().isLoaded(LSO_BODY_MOD_ID)) {
            return;
        }
        synchronized (LsoBodyModFungalCompat.class) {
            if (registered) {
                return;
            }
            try {
                registerViaReflection();
                registered = true;
                FIBMod.LOGGER.info("[FIBMod] 已通过 lsobodymod Public API 注册真菌共生轨道 (fib_mod:fungal) 与 4 项真菌器官/义肢。");
            } catch (Throwable t) {
                FIBMod.LOGGER.warn("[FIBMod] 注册 lsobodymod 真菌轨道失败（请确认 lsobodymod 版本包含 BodyModApi）: {}", t.getMessage());
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerViaReflection() throws Exception {
        Class<?> apiCls = Class.forName("com.lsobodymod.api.BodyModApi");
        Class<?> trackCls = Class.forName("com.lsobodymod.api.IBodyTrackDefinition");
        Class<?> behaviorCls = Class.forName("com.lsobodymod.api.IBodyPartBehavior");
        Class<?> renderSpecCls = Class.forName("com.lsobodymod.api.IBodyPartRenderSpec");
        Class<? extends Enum> capEnumCls = (Class<? extends Enum>) Class.forName("com.lsobodymod.api.BodyCapability");

        // 1. Register fib_mod:fungal track
        Method simpleTrack = trackCls.getMethod(
                "simple",
                ResourceLocation.class, Component.class,
                int.class, int.class, int.class,
                boolean.class, boolean.class
        );
        Object fungalTrack = simpleTrack.invoke(
                null,
                TRACK_FUNGAL,
                Component.translatable("track.fib_mod.fungal"),
                0xFFB8336A,
                0xFF9D4EDD,
                0xE61F1321,
                false,
                false
        );
        Method registerTrack = apiCls.getMethod("registerTrack", trackCls);
        registerTrack.invoke(null, fungalTrack);

        // Resolve BodyCapability enum constants
        Enum<?> capFineManip = Enum.valueOf(capEnumCls, "FINE_MANIPULATION");
        Enum<?> capCombatMain = Enum.valueOf(capEnumCls, "COMBAT_HAND_MAIN");
        Enum<?> capCombatOff = Enum.valueOf(capEnumCls, "COMBAT_HAND_OFF");

        Set<?> mainOnly = makeEnumSet(capEnumCls, capCombatMain);
        Set<?> offOnly = makeEnumSet(capEnumCls, capCombatOff);

        Method registerBehavior = apiCls.getMethod("registerPartBehavior", ResourceLocation.class, behaviorCls);
        Method registerRenderSpec = apiCls.getMethod("registerRenderSpec", ResourceLocation.class, renderSpecCls);
        Method specOf = renderSpecCls.getMethod(
                "of",
                ResourceLocation.class, ResourceLocation.class, ResourceLocation.class, ResourceLocation.class
        );

        // 2. Register part behaviors
        registerBehavior.invoke(null, ID_SYNAPSE_CORE, createBehaviorProxy(behaviorCls, new FungalBehaviorHandler(
                "SYNAPSE_CORE", Collections.emptySet(), mainOnly, offOnly, 0.85f
        )));
        registerBehavior.invoke(null, ID_MYCELIAL_TENDRIL, createBehaviorProxy(behaviorCls, new FungalBehaviorHandler(
                "MYCELIAL_TENDRIL", makeEnumSet(capEnumCls, capFineManip), mainOnly, offOnly, 0.75f
        )));
        registerBehavior.invoke(null, ID_SPORE_GLAND, createBehaviorProxy(behaviorCls, new FungalBehaviorHandler(
                "SPORE_GLAND", Collections.emptySet(), mainOnly, offOnly, 1.0f
        )));
        registerBehavior.invoke(null, ID_CHITIN_CLAW, createBehaviorProxy(behaviorCls, new FungalBehaviorHandler(
                "CHITIN_CLAW", makeEnumSet(capEnumCls, capCombatMain, capCombatOff), mainOnly, offOnly, 1.05f
        )));

        // 3. Register cross-namespace GeckoLib render specs (graceful fallback if geo asset is absent)
        for (ResourceLocation id : new ResourceLocation[]{ID_SYNAPSE_CORE, ID_MYCELIAL_TENDRIL, ID_SPORE_GLAND, ID_CHITIN_CLAW}) {
            String path = id.getPath();
            Object spec = specOf.invoke(
                    null,
                    new ResourceLocation(FIBMod.MOD_ID, "geo/bodymod/" + path + ".geo.json"),
                    new ResourceLocation(FIBMod.MOD_ID, "textures/geo/bodymod/" + path + ".png"),
                    new ResourceLocation(FIBMod.MOD_ID, "textures/geo/bodymod/" + path + "_glowmask.png"),
                    new ResourceLocation(FIBMod.MOD_ID, "animations/bodymod/" + path + ".animation.json")
            );
            registerRenderSpec.invoke(null, id, spec);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Set<?> makeEnumSet(Class<? extends Enum> enumCls, Enum<?>... values) {
        EnumSet set = EnumSet.noneOf(enumCls);
        for (Enum<?> v : values) {
            set.add(v);
        }
        return Collections.unmodifiableSet(set);
    }

    private static Object createBehaviorProxy(Class<?> behaviorCls, InvocationHandler handler) {
        return Proxy.newProxyInstance(behaviorCls.getClassLoader(), new Class<?>[]{behaviorCls}, handler);
    }

    private static final class FungalBehaviorHandler implements InvocationHandler {
        private final String kind;
        private final Set<?> capabilities;
        private final Set<?> mainHandOnly;
        private final Set<?> offHandOnly;
        private final float stabilityMultiplier;

        private FungalBehaviorHandler(String kind,
                                      Set<?> capabilities,
                                      Set<?> mainHandOnly,
                                      Set<?> offHandOnly,
                                      float stabilityMultiplier) {
            this.kind = kind;
            this.capabilities = capabilities;
            this.mainHandOnly = mainHandOnly;
            this.offHandOnly = offHandOnly;
            this.stabilityMultiplier = stabilityMultiplier;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            switch (name) {
                case "getTrackId":
                    return TRACK_FUNGAL;
                case "getProvidedCapabilities": {
                    if ("CHITIN_CLAW".equals(kind) && args != null && args.length >= 3 && args[2] != null) {
                        String slotName = args[2].toString();
                        if ("RIGHT_HAND".equals(slotName)) {
                            return mainHandOnly;
                        }
                        if ("LEFT_HAND".equals(slotName)) {
                            return offHandOnly;
                        }
                    }
                    return capabilities;
                }
                case "canInstallInProstheticSlot": {
                    if ("CHITIN_CLAW".equals(kind) && args != null && args.length >= 2 && args[1] != null) {
                        String slotName = args[1].toString();
                        return "LEFT_HAND".equals(slotName) || "RIGHT_HAND".equals(slotName);
                    }
                    return false;
                }
                case "canInstallInInterfaceSlot": {
                    if (args != null && args.length >= 2 && args[1] != null) {
                        String slotName = args[1].toString();
                        if ("SYNAPSE_CORE".equals(kind)) {
                            return "CHEST".equals(slotName);
                        }
                        if ("MYCELIAL_TENDRIL".equals(kind)) {
                            return "LEFT_SHOULDER".equals(slotName) || "RIGHT_SHOULDER".equals(slotName);
                        }
                        if ("SPORE_GLAND".equals(kind)) {
                            return "BACK".equals(slotName) || "LEFT_ABDOMEN".equals(slotName) || "RIGHT_ABDOMEN".equals(slotName);
                        }
                    }
                    return false;
                }
                case "onServerSecondTick": {
                    if ("SYNAPSE_CORE".equals(kind) && args != null && args.length >= 1 && args[0] instanceof ServerPlayer player) {
                        if (player.getHealth() < player.getMaxHealth() && player.tickCount % 60 == 0) {
                            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 50, 0, false, false, true));
                        }
                    }
                    return null;
                }
                case "onActiveSkill": {
                    if (args != null && args.length >= 1 && args[0] instanceof ServerPlayer player) {
                        boolean hasMetabolicReserve = player.isCreative() || player.getFoodData().getFoodLevel() >= 4;
                        if (!hasMetabolicReserve) {
                            return Boolean.FALSE;
                        }
                        if ("SPORE_GLAND".equals(kind)) {
                            if (!player.isCreative()) {
                                player.causeFoodExhaustion(2.5f);
                            }
                            triggerSporeBurst(player);
                            return Boolean.TRUE;
                        }
                        if ("SYNAPSE_CORE".equals(kind)) {
                            if (!player.isCreative()) {
                                player.causeFoodExhaustion(2.0f);
                            }
                            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 1, false, false, true));
                            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 0, false, false, true));
                            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                    SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.7f, 1.25f);
                            return Boolean.TRUE;
                        }
                    }
                    return Boolean.FALSE;
                }
                case "getStabilityDrainMultiplier":
                    return stabilityMultiplier;
                case "onInstalled":
                case "onRemoved":
                    return null;
                case "toString":
                    return "FungalBehavior[" + kind + "]";
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return args != null && args.length == 1 && proxy == args[0];
                default:
                    if (method.isDefault()) {
                        return InvocationHandler.invokeDefault(proxy, method, args);
                    }
                    return null;
            }
        }

        private static void triggerSporeBurst(ServerPlayer player) {
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            AABB box = player.getBoundingBox().inflate(5.5D);
            List<LivingEntity> targets = level.getEntitiesOfClass(
                    LivingEntity.class,
                    box,
                    e -> e != player && e.isAlive() && e instanceof Enemy
            );
            for (LivingEntity target : targets) {
                target.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0));
            }
            level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    28, 1.6, 0.8, 1.6, 0.05);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.85f, 0.7f);
        }
    }
}
