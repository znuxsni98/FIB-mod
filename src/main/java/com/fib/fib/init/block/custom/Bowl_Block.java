package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 应急清洗盆 / 碗方块：
 * <ul>
 *     <li>手持水桶或牛奶桶右键：冲洗净化自身的中毒、反胃或着火状态（不消耗桶）。</li>
 *     <li>空手潜行右键：快捷收起入背包。</li>
 * </ul>
 */
public class Bowl_Block extends Block {

    public static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 5, 13);

    public Bowl_Block(Properties pProperties) {
        super(pProperties);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return SHAPE;
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.WATER_BUCKET) || held.is(Items.MILK_BUCKET)) {
            if (!level.isClientSide) {
                boolean cleaned = false;
                if (player.isOnFire()) {
                    player.clearFire();
                    cleaned = true;
                }
                if (player.removeEffect(MobEffects.POISON)) {
                    cleaned = true;
                }
                if (player.removeEffect(MobEffects.CONFUSION)) {
                    cleaned = true;
                }
                level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.5F, 1.15F);
                if (cleaned) {
                    player.displayClientMessage(Component.translatable("message.fib_mod.bowl_block.rinsed"), true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (player.isShiftKeyDown() && held.isEmpty()) {
            if (!level.isClientSide) {
                level.removeBlock(pos, false);
                if (!player.getAbilities().instabuild) {
                    ItemStack drop = new ItemStack(this.asItem());
                    if (!player.getInventory().add(drop)) {
                        player.drop(drop, false);
                    }
                }
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }
}