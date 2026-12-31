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
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 伪装的姜事件处理：
 * <ul>
 *   <li>使用隐藏 NBT 标记 {@code fib_disguised_ginger}，不改变物品 ID、名称、纹理或 Tooltip；</li>
 *   <li>玩家或生物食用后触发呛人反胃效果，并向食用玩家授予成就「伪装大师」。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DisguisedGingerHandler {

    public static final String TAG_DISGUISED = "fib_disguised_ginger";
    private static final ResourceLocation ADV_MASTER_OF_DISGUISE =
            new ResourceLocation(FIBMod.MOD_ID, "master_of_disguise");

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
    public static void onFinishUsingItem(LivingEntityUseItemEvent.Finish event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;

        ItemStack eaten = event.getItem();
        if (!isDisguisedGinger(eaten)) return;

        // 撤销原食物刚带来的饱食收益并施加反胃/缓慢
        if (entity instanceof ServerPlayer sp) {
            FoodProperties props = eaten.getFoodProperties(sp);
            if (props != null) {
                int nextFood = Math.max(0, sp.getFoodData().getFoodLevel() - props.getNutrition());
                sp.getFoodData().setFoodLevel(nextFood);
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
