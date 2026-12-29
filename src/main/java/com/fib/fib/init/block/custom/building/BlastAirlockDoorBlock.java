package com.fib.fib.init.block.custom.building;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

/**
 * 重型防爆气闸门（1×2 双格门）：
 * <ul>
 *     <li>兼具高抗爆（60.0F）与玩家手动右键直接启闭能力（同时兼容红石信号驱动）。</li>
 *     <li>避免原版铁门必须依赖外部按钮/踏板的痛点，且不触发僵尸破门机制。</li>
 * </ul>
 */
public class BlastAirlockDoorBlock extends DoorBlock {

    public BlastAirlockDoorBlock(Properties properties) {
        super(properties, BlockSetType.IRON);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        state = state.cycle(OPEN);
        boolean open = state.getValue(OPEN);
        level.setBlock(pos, state, 10);
        level.playSound(player, pos,
                open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 0.85F, open ? 0.8F : 0.7F);
        level.gameEvent(player, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
