package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.SnapHoneycombEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 炸脾（摔炮蜜脾）：
 * 投掷后触地或命中生物瞬间啪嗒炸裂，不破坏方块；
 * 受到碰撞或爆炸伤害的敌对生物会立刻失去当前追逐目标。
 */
public class SnapHoneycombItem extends Item {

    public SnapHoneycombItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.7F,
                0.9F + level.random.nextFloat() * 0.35F);

        if (!level.isClientSide) {
            SnapHoneycombEntity proj = new SnapHoneycombEntity(level, player);
            proj.setItem(stack);
            proj.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.55F, 1.0F);
            level.addFreshEntity(proj);
        }

        player.getCooldowns().addCooldown(this, 6);
        player.awardStat(Stats.ITEM_USED.get(this));
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.snap_honeycomb.desc1").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.fib_mod.snap_honeycomb.desc2").withStyle(ChatFormatting.GRAY));
    }
}
