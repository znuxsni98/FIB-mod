package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.ExplosiveBandageEntity;
import com.fib.fib.miscellaneous.ExplosiveBandageHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 炸绷（爆性绷带）：
 * <ul>
 *   <li>右键生物或方块表面即可贴附，无叠加上限；</li>
 *   <li>用打火石、火焰弹或任意火焰/岩浆/爆炸即可引爆并触发连锁爆炸。</li>
 * </ul>
 */
public class ExplosiveBandageItem extends Item {

    public ExplosiveBandageItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        Level level = player.level();
        if (!target.isAlive()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            int total = ExplosiveBandageHandler.addBandageToMob(target, 1);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.WOOL_PLACE,
                    SoundSource.PLAYERS, 0.9F, 1.15F);
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.translatable("message.fib_mod.explosive_bandage.stuck_mob",
                                target.getDisplayName(), total).withStyle(ChatFormatting.GOLD),
                        true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction face = context.getClickedFace();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();

        if (level.getBlockState(pos).isAir()) {
            return InteractionResult.PASS;
        }

        if (!level.isClientSide) {
            double cx = pos.getX() + 0.5D + face.getStepX() * 0.52D;
            double cy = pos.getY() + 0.5D + face.getStepY() * 0.52D;
            double cz = pos.getZ() + 0.5D + face.getStepZ() * 0.52D;

            AABB searchBox = new AABB(cx - 0.35D, cy - 0.35D, cz - 0.35D, cx + 0.35D, cy + 0.35D, cz + 0.35D);
            List<ExplosiveBandageEntity> existing = level.getEntitiesOfClass(
                    ExplosiveBandageEntity.class, searchBox,
                    e -> e.isAlive() && e.getAttachedPos().equals(pos) && e.getAttachedFace() == face);

            int total;
            if (!existing.isEmpty()) {
                ExplosiveBandageEntity target = existing.get(0);
                total = target.addBandages(1);
            } else {
                ExplosiveBandageEntity entity = ExplosiveBandageEntity.createOnBlock(level, pos, face);
                level.addFreshEntity(entity);
                total = entity.getBandageCount();
            }

            if (player != null && !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.9F, 1.1F);
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.translatable("message.fib_mod.explosive_bandage.stuck_block", total)
                                .withStyle(ChatFormatting.GOLD),
                        true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.explosive_bandage.desc1").withStyle(ChatFormatting.RED));
        tooltip.add(Component.translatable("tooltip.fib_mod.explosive_bandage.desc2").withStyle(ChatFormatting.GRAY));
    }
}
