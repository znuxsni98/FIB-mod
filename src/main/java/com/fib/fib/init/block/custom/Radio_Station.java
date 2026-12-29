package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 无线电台方块（真实 2 格横向多方块结构：主格 MAIN + 左侧副格 SIDE）：
 * <ul>
 *     <li>放置时自动在左侧（facing 逆时针方向）生成真实占位副格，两格均具备完整碰撞箱与选框。</li>
 *     <li>右键任意一格均可调频广播当前天数、时间段、天气与坐标遥测信息。</li>
 *     <li>破坏任意一格将联动清理另一格，且仅由主格掉落 1 个物品，杜绝刷物品与悬空残留。</li>
 *     <li>默认状态为 {@code part=main}，100% 兼容旧存档与既有 NBT 结构。</li>
 * </ul>
 */
public class Radio_Station extends HorizontalDirectionalBlock {

    public enum RadioPart implements StringRepresentable {
        MAIN("main"),
        SIDE("side");

        private final String name;

        RadioPart(String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getSerializedName() {
            return this.name;
        }
    }

    public static final EnumProperty<RadioPart> PART = EnumProperty.create("part", RadioPart.class);
    public static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    public Radio_Station(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(PART, RadioPart.MAIN));
    }

    private static Direction getPartnerDirection(Direction facing, RadioPart part) {
        return part == RadioPart.MAIN ? facing.getCounterClockWise() : facing.getClockWise();
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return state.getValue(PART) == RadioPart.MAIN ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext pContext) {
        Direction facing = pContext.getHorizontalDirection().getOpposite();
        BlockPos pos = pContext.getClickedPos();
        Level level = pContext.getLevel();
        BlockPos sidePos = pos.relative(facing.getCounterClockWise());

        boolean spaceClear = level.isInWorldBounds(sidePos)
                && level.getBlockState(sidePos).canBeReplaced(pContext);
        if (!spaceClear) {
            if (!level.isClientSide && pContext.getPlayer() != null) {
                pContext.getPlayer().displayClientMessage(
                        Component.translatable("message.fib_mod.radio_station.blocked"), true);
            }
            return null;
        }
        return this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, RadioPart.MAIN);
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && state.getValue(PART) == RadioPart.MAIN) {
            BlockPos sidePos = pos.relative(state.getValue(FACING).getCounterClockWise());
            level.setBlock(sidePos, state.setValue(PART, RadioPart.SIDE), Block.UPDATE_ALL);
            level.blockUpdated(pos, Blocks.AIR);
            state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
        }
    }

    @Override
    public @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction direction,
                                           @NotNull BlockState neighborState, @NotNull LevelAccessor level,
                                           @NotNull BlockPos pos, @NotNull BlockPos neighborPos) {
        RadioPart part = state.getValue(PART);
        Direction partnerDir = getPartnerDirection(state.getValue(FACING), part);
        if (direction == partnerDir) {
            boolean partnerValid = neighborState.is(this)
                    && neighborState.getValue(PART) != part
                    && neighborState.getValue(FACING) == state.getValue(FACING);
            if (!partnerValid) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public void playerWillDestroy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                                  @NotNull Player player) {
        if (!level.isClientSide) {
            RadioPart part = state.getValue(PART);
            Direction partnerDir = getPartnerDirection(state.getValue(FACING), part);
            BlockPos partnerPos = pos.relative(partnerDir);
            BlockState partnerState = level.getBlockState(partnerPos);
            if (partnerState.is(this) && partnerState.getValue(PART) != part) {
                // 创造模式破坏副格时直接清除主格以防止多余掉落；生存模式破坏副格时由主格正常掉落 1 个物品
                if (player.isCreative()) {
                    level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                } else if (part == RadioPart.SIDE) {
                    level.destroyBlock(partnerPos, true, player);
                } else {
                    level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                }
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        BlockPos reportPos = state.getValue(PART) == RadioPart.SIDE
                ? pos.relative(state.getValue(FACING).getClockWise())
                : pos;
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
                    reportPos.getX(), reportPos.getY(), reportPos.getZ()), true);
            level.playSound(null, reportPos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.45F, 1.5F);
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
        pBuilder.add(FACING, PART);
    }
}
