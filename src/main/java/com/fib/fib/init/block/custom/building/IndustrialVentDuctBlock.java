package com.fib.fib.init.block.custom.building;

import com.fib.fib.init.block.base.LitHorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 工业通风管道（新风换气单元）：
 * <ul>
 *     <li>继承 {@link LitHorizontalModelBlock}，支持右键或红石控制风机启停。</li>
 *     <li>运行中右键可吸入洁净新风，立即清除反胃与失明效果并喷出微弱气流粒子。</li>
 * </ul>
 */
public class IndustrialVentDuctBlock extends LitHorizontalModelBlock {

    public IndustrialVentDuctBlock(Properties properties, VoxelShape northShape) {
        super(properties, northShape, true, true);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (state.getValue(LIT) && !player.isShiftKeyDown()
                && (player.hasEffect(MobEffects.CONFUSION) || player.hasEffect(MobEffects.BLINDNESS))) {
            if (!level.isClientSide) {
                player.removeEffect(MobEffects.CONFUSION);
                player.removeEffect(MobEffects.BLINDNESS);
                level.playSound(null, pos, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.BLOCKS, 0.3F, 1.8F);
                if (level instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.CLOUD,
                            pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                            6, 0.3D, 0.2D, 0.3D, 0.03D);
                }
                player.displayClientMessage(Component.translatable("message.fib_mod.vent_duct.refreshed"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.use(state, level, pos, player, hand, hit);
    }
}
