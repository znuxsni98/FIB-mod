package com.fib.fib.init.item.custom;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 不稳定的姜（紫红黑闪烁故障食物）：
 * 可与任意食物合成伪装的姜（不消耗原食物）；直接生吃会辣到反胃并短暂加速。
 */
public class UnstableGingerItem extends Item {

    public static final FoodProperties FOOD = new FoodProperties.Builder()
            .nutrition(1)
            .saturationMod(0.1F)
            .alwaysEat()
            .build();

    public UnstableGingerItem(Properties properties) {
        super(properties.food(FOOD));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (!level.isClientSide) {
            entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 180, 0));
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 1));
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.WITCH, entity.getX(), entity.getY() + 1.0D, entity.getZ(),
                        16, 0.35D, 0.4D, 0.35D, 0.06D);
            }
            level.playSound(null, entity.blockPosition(), SoundEvents.VILLAGER_NO,
                    SoundSource.PLAYERS, 1.0F, 1.25F);
            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.fib_mod.unstable_ginger.raw_eat")
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.unstable_ginger.desc1").withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("tooltip.fib_mod.unstable_ginger.desc2").withStyle(ChatFormatting.GRAY));
    }
}
