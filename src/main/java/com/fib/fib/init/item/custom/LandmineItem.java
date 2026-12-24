package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.AbstractLandmineEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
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
 * 通用实体地雷放置物品（反坦克地雷 / 地雷 / 跳雷 / 冰冻地雷共用）。
 */
public class LandmineItem extends Item {

    @FunctionalInterface
    public interface MineFactory {
        AbstractLandmineEntity create(Level level, double x, double y, double z);
    }

    private final MineFactory factory;
    private final String tooltipKey;

    public LandmineItem(Properties properties, MineFactory factory, String tooltipKey) {
        super(properties);
        this.factory = factory;
        this.tooltipKey = tooltipKey;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (ctx.getClickedFace() != Direction.UP) {
            return InteractionResult.PASS;
        }
        Vec3 loc = ctx.getClickLocation();
        if (!level.isClientSide) {
            AbstractLandmineEntity mine = factory.create(level, loc.x, loc.y + 0.01D, loc.z);
            Player player = ctx.getPlayer();
            if (player != null) {
                mine.setYRot(player.getYRot());
            }
            level.addFreshEntity(mine);
            level.playSound(null, loc.x, loc.y, loc.z,
                    SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.85F, 0.9F);
            if (player == null || !player.getAbilities().instabuild) {
                ctx.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.landmine.bury_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
