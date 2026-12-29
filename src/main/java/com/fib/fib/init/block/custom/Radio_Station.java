package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 无线电台方块（模型占用 2×2 空间：主格 + 左侧 1 格 + 上方 1 格）。
 * <ul>
 *     <li>放置前校验左侧与上方溢出格是否为空，避免玩家手动摆放时穿墙/穿模（同时 100% 兼容旧存档与既有 NBT 结构）。</li>
 *     <li>右键调频广播当前天数、时间段、天气与坐标遥测信息。</li>
 * </ul>
 */
public class Radio_Station extends HorizontalDirectionalBlock {

    public static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    public Radio_Station(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext pContext) {
        Direction facing = pContext.getHorizontalDirection().getOpposite();
        BlockPos pos = pContext.getClickedPos();
        Level level = pContext.getLevel();
        // 模型在本地坐标系延伸至 X[-16..15], Y[0..32]：校验左侧 1 格与上方 1 格空间，防止玩家摆放穿模
        Direction leftDir = facing.getCounterClockWise();
        BlockPos leftPos = pos.relative(leftDir);
        BlockPos abovePos = pos.above();
        BlockPos leftAbovePos = leftPos.above();

        boolean spaceClear = level.isInWorldBounds(abovePos)
                && level.getBlockState(abovePos).canBeReplaced(pContext)
                && level.getBlockState(leftPos).canBeReplaced(pContext)
                && level.getBlockState(leftAbovePos).canBeReplaced(pContext);
        if (!spaceClear) {
            if (!level.isClientSide && pContext.getPlayer() != null) {
                pContext.getPlayer().displayClientMessage(
                        Component.translatable("message.fib_mod.radio_station.blocked"), true);
            }
            return null;
        }
        return this.defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (!level.isClientSide) {
            long day = level.getDayTime() / 24000L + 1L;
            long timeOfDay = level.getDayTime() % 24000L;
            int hours = (int) ((timeOfDay / 1000L + 6L) % 24L);
            int minutes = (int) ((timeOfDay % 1000L) * 60L / 1000L);
            String clock = String.format("%02d:%02d", hours, minutes);
            String weatherKey = level.isThundering()
                    ? "message.fib_mod.radio_station.weather_thunder"
                    : (level.isRaining()
                    ? "message.fib_mod.radio_station.weather_rain"
                    : "message.fib_mod.radio_station.weather_clear");

            player.displayClientMessage(Component.translatable(
                    "message.fib_mod.radio_station.status",
                    day, clock, Component.translatable(weatherKey),
                    pos.getX(), pos.getY(), pos.getZ()), true);
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.45F, 1.5F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public @NotNull BlockState rotate(BlockState pState, Rotation pRotation) {
        return pState.setValue(FACING, pRotation.rotate(pState.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(BlockState pState, Mirror pMirror) {
        return pState.rotate(pMirror.getRotation(pState.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        pBuilder.add(FACING);
    }
}
