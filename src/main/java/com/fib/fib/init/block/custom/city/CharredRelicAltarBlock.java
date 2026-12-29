package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.SimpleShapeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 焦黑遗迹石台：
 * 右键共鸣触发遗迹微光，释放灵魂火粒子并赋予短暂夜视与抗性感知（无常驻 Tick 开销）。
 */
public class CharredRelicAltarBlock extends SimpleShapeBlock {

    public CharredRelicAltarBlock(Properties properties, VoxelShape shape) {
        super(properties, shape);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (!level.isClientSide) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, false, false, true));
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.65F, 0.85F);
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        pos.getX() + 0.5D, pos.getY() + 0.85D, pos.getZ() + 0.5D,
                        10, 0.25D, 0.15D, 0.25D, 0.02D);
            }
            player.displayClientMessage(Component.translatable("message.fib_mod.relic_altar.resonated"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
