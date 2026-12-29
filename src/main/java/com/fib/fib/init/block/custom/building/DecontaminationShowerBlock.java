package com.fib.fib.init.block.custom.building;

import com.fib.fib.init.block.base.SimpleShapeBlock;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * 应急洗消喷淋头（洁净室气闸专用，吸顶安装）：
 * 右键或红石充能时向下喷洒高压洗消雾幕，立即清除下方 2.5 格内玩家的火焰、中毒、虚弱、反胃与凋零状态。
 */
public class DecontaminationShowerBlock extends SimpleShapeBlock {

    public DecontaminationShowerBlock(Properties properties, VoxelShape shape) {
        super(properties, shape);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (!level.isClientSide) {
            triggerSpray(level, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void neighborChanged(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                @NotNull Block neighborBlock, @NotNull BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && level.hasNeighborSignal(pos)) {
            triggerSpray(level, pos);
        }
    }

    private static void triggerSpray(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, 0.7F, 1.35F);
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.FALLING_WATER,
                    pos.getX() + 0.5D, pos.getY() + 0.65D, pos.getZ() + 0.5D,
                    24, 0.35D, 0.35D, 0.35D, 0.05D);
            serverLevel.sendParticles(ParticleTypes.SPLASH,
                    pos.getX() + 0.5D, pos.getY() - 1.2D, pos.getZ() + 0.5D,
                    16, 0.45D, 0.2D, 0.45D, 0.05D);
        }
        AABB zone = new AABB(pos.getX() - 1.0D, pos.getY() - 3.0D, pos.getZ() - 1.0D,
                pos.getX() + 2.0D, pos.getY() + 1.0D, pos.getZ() + 2.0D);
        List<Player> players = level.getEntitiesOfClass(Player.class, zone);
        for (Player p : players) {
            p.clearFire();
            p.removeEffect(MobEffects.POISON);
            p.removeEffect(MobEffects.WEAKNESS);
            p.removeEffect(MobEffects.CONFUSION);
            p.removeEffect(MobEffects.WITHER);
            p.displayClientMessage(Component.translatable("message.fib_mod.decon_shower.cleansed"), true);
        }
    }
}
