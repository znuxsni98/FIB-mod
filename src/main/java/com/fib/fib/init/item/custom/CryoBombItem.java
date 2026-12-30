package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.CryoBombEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 冰冻炸弹放置物品：右键地面/方块表面放置为 {@link CryoBombEntity} 实体。
 */
public class CryoBombItem extends Item {

    public CryoBombItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Vec3 loc = ctx.getClickLocation();
        if (!level.isClientSide) {
            CryoBombEntity bomb = new CryoBombEntity(level, loc.x, loc.y + 0.01D, loc.z);
            Player player = ctx.getPlayer();
            if (player != null) {
                // 朝向放置者，方便直接操作面板
                bomb.setYRot(player.getYRot() + 180.0F);
            }
            level.addFreshEntity(bomb);
            level.playSound(null, loc.x, loc.y, loc.z,
                    SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1.0F, 0.85F);
            if (player == null || !player.getAbilities().instabuild) {
                ctx.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_bomb").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_bomb.pickup_hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
