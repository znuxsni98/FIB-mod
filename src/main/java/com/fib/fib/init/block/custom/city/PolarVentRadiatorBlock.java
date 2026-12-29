package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.LitHorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 极地壁挂暖气片：
 * <ul>
 *     <li>继承 {@link LitHorizontalModelBlock}，支持右键开关与红石信号控制。</li>
 *     <li>开启状态下通过零常驻开销的 {@link #randomTick} 融化周围 3 格内的积雪与薄冰。</li>
 *     <li>玩家处于冻伤/失温状态时右键开启中的暖气片可立刻取暖驱寒。</li>
 * </ul>
 */
public class PolarVentRadiatorBlock extends LitHorizontalModelBlock {

    public PolarVentRadiatorBlock(Properties properties, VoxelShape northShape,
                                  boolean rotateFromNorth, boolean defaultLit) {
        super(properties, northShape, rotateFromNorth, defaultLit);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (state.getValue(LIT) && player.getTicksFrozen() > 0 && !player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                player.setTicksFrozen(0);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.35F, 1.4F);
                player.displayClientMessage(Component.translatable("message.fib_mod.polar_radiator.warmed"), true);
                if (level instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.CLOUD,
                            pos.getX() + 0.5D, pos.getY() + 0.7D, pos.getZ() + 0.5D,
                            6, 0.25D, 0.15D, 0.25D, 0.02D);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.use(state, level, pos, player, hand, hit);
    }

    @Override
    public void randomTick(@NotNull BlockState state, @NotNull ServerLevel level,
                           @NotNull BlockPos pos, @NotNull RandomSource random) {
        if (!state.getValue(LIT)) {
            return;
        }
        BlockPos target = pos.offset(random.nextInt(7) - 3, random.nextInt(3) - 1, random.nextInt(7) - 3);
        BlockState targetState = level.getBlockState(target);
        if (targetState.is(Blocks.SNOW) || targetState.is(Blocks.POWDER_SNOW)) {
            level.removeBlock(target, false);
        } else if (targetState.is(Blocks.ICE) || targetState.is(Blocks.FROSTED_ICE)) {
            level.setBlockAndUpdate(target, Blocks.WATER.defaultBlockState());
        }
    }
}
