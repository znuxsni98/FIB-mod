package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 魔导基因稳定剂：融合魔法催化剂与生物缓冲液。
 * <ul>
 *   <li>右键饮用：立减 40% 排异值，并清除中毒、反胃与虚弱状态。</li>
 *   <li>机器催化：可放入温控培养箱修复样本稳定度，或放入基因重组催化仪作为魔法催化剂解锁禁忌基因。</li>
 * </ul>
 */
public class StabilizerElixirItem extends Item {

    public StabilizerElixirItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            IGeneData data = GeneDataProvider.get(player).orElse(null);
            if (data != null) {
                data.addRejection(-40.0F);
                player.removeEffect(MobEffects.POISON);
                player.removeEffect(MobEffects.CONFUSION);
                player.removeEffect(MobEffects.WEAKNESS);
                GeneRuntimeHandler.syncToClient(player);
            }
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1.0, player.getZ(),
                        24, 0.4, 0.6, 0.4, 0.2);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.2F);
            player.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.stabilized")
                            .withStyle(ChatFormatting.AQUA), true);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.stabilizer_elixir.drink")
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.fib_mod.stabilizer_elixir.catalyst")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
