package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 市政消防栓方块：
 * <ul>
 *     <li>手持空铁桶右键：从地下管网取水装满水桶。</li>
 *     <li>手持玻璃瓶右键：装满水瓶。</li>
 *     <li>着火时右键：瞬间喷水扑灭自身火焰。</li>
 * </ul>
 */
public class StreetHydrantBlock extends HorizontalModelBlock {

    public StreetHydrantBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.BUCKET)) {
            if (!level.isClientSide) {
                ItemStack filled = ItemUtils.createFilledResult(held, player, new ItemStack(Items.WATER_BUCKET));
                player.setItemInHand(hand, filled);
                level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8F, 1.0F);
                spawnSplash(level, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (held.is(Items.GLASS_BOTTLE)) {
            if (!level.isClientSide) {
                ItemStack waterBottle = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
                ItemStack filled = ItemUtils.createFilledResult(held, player, waterBottle);
                player.setItemInHand(hand, filled);
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.8F, 1.0F);
                spawnSplash(level, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (player.isOnFire()) {
            if (!level.isClientSide) {
                player.clearFire();
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 1.2F);
                spawnSplash(level, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    private static void spawnSplash(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SPLASH,
                    pos.getX() + 0.5D, pos.getY() + 0.95D, pos.getZ() + 0.5D,
                    8, 0.25D, 0.15D, 0.25D, 0.05D);
        }
    }
}
