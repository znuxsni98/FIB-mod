package com.fib.fib.init.block.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * 横向双格（2×1）工作台基类。
 *
 * <p>以 {@link #FACING} 基准朝向的左侧为主体（{@link WorkbenchPart#LEFT}），
 * 顺时针方向 {@code facing.getClockWise()} 相邻格为右侧（{@link WorkbenchPart#RIGHT}）。
 * 放置时自动校验右侧格是否可替换并成对生成，破坏任意半格时同步清除另一半，
 * 且两半碰撞箱均限制在单格 {@code [0..16]} 范围内，避免穿墙或阻碍村民 POI 寻路。</p>
 */
public class DoubleWorkbenchBlock extends HorizontalModelBlock {

    /** 双格工作台左右分部属性。 */
    public static final EnumProperty<WorkbenchPart> PART =
            EnumProperty.create("part", WorkbenchPart.class);

    private final Map<Direction, VoxelShape> rightShapes;

    /**
     * 构造横向双格工作台。
     *
     * @param properties     方块属性
     * @param northLeftShape 朝北放置时左半格的碰撞箱（会自动旋转至四向）
     * @param northRightShape 朝北放置时右半格的碰撞箱（会自动旋转至四向）
     */
    public DoubleWorkbenchBlock(Properties properties, VoxelShape northLeftShape, VoxelShape northRightShape) {
        super(properties, northLeftShape, true);
        this.rightShapes = buildRotatedShapes(northRightShape);
        this.registerDefaultState(this.defaultBlockState().setValue(PART, WorkbenchPart.LEFT));
    }

    private static Map<Direction, VoxelShape> buildRotatedShapes(VoxelShape northShape) {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            map.put(dir, rotateNorthShape(northShape, dir));
        }
        return map;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PART);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(PART) == WorkbenchPart.RIGHT) {
            return this.rightShapes.getOrDefault(state.getValue(FACING), super.getShape(state, level, pos, context));
        }
        return super.getShape(state, level, pos, context);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos rightPos = pos.relative(facing.getClockWise());
        if (!level.isInWorldBounds(rightPos) || !level.getBlockState(rightPos).canBeReplaced(context)) {
            return null;
        }
        return this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, WorkbenchPart.LEFT);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            BlockPos rightPos = pos.relative(state.getValue(FACING).getClockWise());
            level.setBlock(rightPos, state.setValue(PART, WorkbenchPart.RIGHT), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos currentPos, BlockPos neighborPos) {
        Direction mateDir = getMateDirection(state);
        if (direction == mateDir) {
            if (!neighborState.is(this) || neighborState.getValue(PART) == state.getValue(PART)) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighborState, level, currentPos, neighborPos);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            WorkbenchPart part = state.getValue(PART);
            if (part == WorkbenchPart.RIGHT) {
                BlockPos leftPos = pos.relative(getMateDirection(state));
                BlockState leftState = level.getBlockState(leftPos);
                if (leftState.is(this) && leftState.getValue(PART) == WorkbenchPart.LEFT) {
                    level.setBlock(leftPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                    level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, leftPos, Block.getId(leftState));
                }
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    private static Direction getMateDirection(BlockState state) {
        Direction facing = state.getValue(FACING);
        return state.getValue(PART) == WorkbenchPart.LEFT
                ? facing.getClockWise()
                : facing.getCounterClockWise();
    }

    /** 双格工作台左右枚举。 */
    public enum WorkbenchPart implements StringRepresentable {
        LEFT("left"),
        RIGHT("right");

        private final String name;

        WorkbenchPart(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }
}
