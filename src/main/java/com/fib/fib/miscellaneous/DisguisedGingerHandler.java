package com.fib.fib.miscellaneous;

import com.fib.fib.FIBMod;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 伪装的姜事件处理：
 * <ul>
 *   <li>使用隐藏 NBT 标记 {@code fib_disguised_ginger}，不改变物品 ID、名称、纹理或 Tooltip；</li>
 *   <li>在开始进食时记录玩家进食前的饱食度与饱和度，吃完后精确回滚收益并施加反胃/缓慢；</li>
 *   <li>向食用玩家授予成就「伪装大师」。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DisguisedGingerHandler {

    public static final String TAG_DISGUISED = "fib_disguised_ginger";
    private static final ResourceLocation ADV_MASTER_OF_DISGUISE =
            new ResourceLocation(FIBMod.MOD_ID, "master_of_disguise");

    private static final Map<UUID, float[]> PRE_EAT_FOOD_STATE = new ConcurrentHashMap<>();

    private DisguisedGingerHandler() {}

    public static boolean isDisguisedGinger(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(TAG_DISGUISED);
    }

    public static void markDisguisedGinger(ItemStack stack) {
        stack.getOrCreateTag().putBoolean(TAG_DISGUISED, true);
    }

    /** 每 20 秒（20000ms）闪现一次姜的贴图（持续 420ms）。 */
    public static boolean shouldFlickerNow() {
        return (System.currentTimeMillis() % 20000L) < 420L;
    }

    @SubscribeEvent
    public static void onStartUsingItem(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer sp && isDisguisedGinger(event.getItem())) {
            PRE_EAT_FOOD_STATE.put(sp.getUUID(), new float[]{
                    sp.getFoodData().getFoodLevel(),
                    sp.getFoodData().getSaturationLevel()
            });
        }
    }

    @SubscribeEvent
    public static void onStopUsingItem(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PRE_EAT_FOOD_STATE.remove(sp.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            PRE_EAT_FOOD_STATE.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onFinishUsingItem(LivingEntityUseItemEvent.Finish event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;

        ItemStack eaten = event.getItem();
        if (!isDisguisedGinger(eaten)) {
            if (entity instanceof ServerPlayer sp) {
                PRE_EAT_FOOD_STATE.remove(sp.getUUID());
            }
            return;
        }

        // 精确回滚进食前的饱食度与饱和度（避免残留饱和度或在满饱食附近多扣饥饿值）
        if (entity instanceof ServerPlayer sp) {
            float[] prev = PRE_EAT_FOOD_STATE.remove(sp.getUUID());
            if (prev != null) {
                sp.getFoodData().setFoodLevel(Math.max(0, Math.min(20, Math.round(prev[0]))));
                sp.getFoodData().setSaturation(Math.max(0.0F, Math.min(prev[0], prev[1])));
            } else {
                FoodProperties props = eaten.getFoodProperties(sp);
                if (props != null) {
                    int nextFood = Math.max(0, sp.getFoodData().getFoodLevel() - props.getNutrition());
                    float satDelta = props.getNutrition() * props.getSaturationModifier() * 2.0F;
                    float nextSat = Math.max(0.0F, Math.min(nextFood, sp.getFoodData().getSaturationLevel() - satDelta));
                    sp.getFoodData().setFoodLevel(nextFood);
                    sp.getFoodData().setSaturation(nextSat);
                }
            }
            sp.displayClientMessage(
                    Component.translatable("message.fib_mod.disguised_ginger.bamboozled", eaten.getHoverName())
                            .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
                    true);
            grantMasterOfDisguiseAdvancement(sp);
        }

        entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0));
        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));

        if (entity.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, entity.getX(), entity.getY() + 1.1D, entity.getZ(),
                    18, 0.35D, 0.4D, 0.35D, 0.06D);
            sl.sendParticles(ParticleTypes.SNEEZE, entity.getX(), entity.getY() + 1.1D, entity.getZ(),
                    10, 0.3D, 0.35D, 0.3D, 0.04D);
        }
        entity.level().playSound(null, entity.blockPosition(), SoundEvents.VILLAGER_NO,
                SoundSource.PLAYERS, 1.0F, 1.15F);
    }

    private static void grantMasterOfDisguiseAdvancement(ServerPlayer player) {
        if (player.getServer() == null) return;
        Advancement adv = player.getServer().getAdvancements().getAdvancement(ADV_MASTER_OF_DISGUISE);
        if (adv != null) {
            player.getAdvancements().award(adv, "ate_disguised_ginger");
        }
    }
}
