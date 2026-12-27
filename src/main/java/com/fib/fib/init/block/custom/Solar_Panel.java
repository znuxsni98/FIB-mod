package com.fib.fib.init.block.custom;

import com.fib.fib.init.blockentity.SolarPanelBlockEntity;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.block.base.HorizontalModelBlock;
import com.fib.fib.init.item.ModItems;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Stream;

/**
 * 太阳能板方块。
 * <p>
 * 支持水平四向放置，可右键安装/使用机械动力扳手拆除控制器（由 {@link #HAS_CONTROLLER} 方块状态统一控制模型、碰撞箱与发电逻辑），
 * 并在安装控制器后自动扫描同朝向相邻无控制器从板组成发电阵列。
 */
public class Solar_Panel extends Block implements EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** 是否已安装控制器（与 blockstates/solar_panel.json 的 has_controller 变体联动） */
    public static final BooleanProperty HAS_CONTROLLER = BooleanProperty.create("has_controller");

    // ==================== 太阳能板本体碰撞箱（北向基准 + 自动四向旋转） ====================
    public static final VoxelShape SHAPE_N = Stream.of(
            Block.box(3, 0, 14.5, 13, 1, 16),
            Block.box(13, 0, 1.5, 15, 1, 16),
            Block.box(1, 0, 1.5, 3, 1, 16),
            Block.box(0, 0, 0, 16, 2, 2),
            Block.box(0, 8.5, 7, 16, 9, 9.25),
            Block.box(0, 9, 7.5, 16, 9.5, 9.75),
            Block.box(0, 7.5, 6, 16, 8, 8.25),
            Block.box(0, 7, 5.5, 16, 7.5, 7.75),
            Block.box(0, 6.5, 5, 16, 7, 7.25),
            Block.box(0, 6, 4.5, 16, 6.5, 6.75),
            Block.box(0, 11.5, 10, 16, 12, 12.25),
            Block.box(0, 11, 9.5, 16, 11.5, 11.75),
            Block.box(0, 10.5, 9, 16, 11, 11.25),
            Block.box(0, 10, 8.5, 16, 10.5, 10.75),
            Block.box(0, 12, 10.5, 16, 12.5, 12.75),
            Block.box(0, 12.5, 11, 16, 13, 13),
            Block.box(0, 13, 11.5, 16, 13.5, 12.5),
            Block.box(0, 8, 6.5, 16, 8.5, 8.75),
            Block.box(0, 9.5, 8, 16, 10, 10.25),
            Block.box(0, 5.5, 4, 16, 6, 6.25),
            Block.box(0, 4, 2.5, 16, 4.5, 4.75),
            Block.box(0, 4.5, 3, 16, 5, 5.25),
            Block.box(0, 5, 3.5, 16, 5.5, 5.75),
            Block.box(0, 3.5, 2, 16, 4, 4.25),
            Block.box(0, 3, 1.5, 16, 3.5, 3.75),
            Block.box(0, 2.5, 1, 16, 3, 3.25),
            Block.box(0, 2, 0.5, 16, 2.5, 2.75),
            Block.box(1, 9, 11.35, 3, 9.5, 12.475),
            Block.box(1, 10.5, 11.1775, 3, 11, 12.0525),
            Block.box(1, 10, 10.9275, 3, 10.5, 12.0525),
            Block.box(1, 9.5, 11.1475, 3, 10, 12.2725),
            Block.box(1, 5, 13, 3, 5.5, 14.125),
            Block.box(1, 5.5, 12.8, 3, 6, 13.925),
            Block.box(1, 6, 12.58, 3, 6.5, 13.705),
            Block.box(1, 6.5, 12.38, 3, 7, 13.505),
            Block.box(1, 8.5, 11.56, 3, 9, 12.685),
            Block.box(1, 8, 11.76, 3, 8.5, 12.885),
            Block.box(1, 7.5, 11.95, 3, 8, 13.075),
            Block.box(1, 7, 12.18, 3, 7.5, 13.305),
            Block.box(1, 3, 13.84, 3, 3.5, 14.965),
            Block.box(1, 3.5, 13.63, 3, 4, 14.755),
            Block.box(1, 4, 13.42, 3, 4.5, 14.545),
            Block.box(1, 4.5, 13.2, 3, 5, 14.325),
            Block.box(1, 2.5, 14.0375, 3, 3, 15.1625),
            Block.box(1, 2, 14.24, 3, 2.5, 15.365),
            Block.box(1, 1.5, 14.46, 3, 2, 15.585),
            Block.box(1, 1, 14.6625, 3, 1.5, 15.7875),
            Block.box(13, 10.5, 11.1775, 15, 11, 12.0525),
            Block.box(13, 9, 11.35, 15, 9.5, 12.475),
            Block.box(13, 10, 10.9275, 15, 10.5, 12.0525),
            Block.box(13, 9.5, 11.1475, 15, 10, 12.2725),
            Block.box(13, 5, 13, 15, 5.5, 14.125),
            Block.box(13, 5.5, 12.8, 15, 6, 13.925),
            Block.box(13, 6, 12.58, 15, 6.5, 13.705),
            Block.box(13, 6.5, 12.38, 15, 7, 13.505),
            Block.box(13, 8.5, 11.56, 15, 9, 12.685),
            Block.box(13, 8, 11.76, 15, 8.5, 12.885),
            Block.box(13, 7.5, 11.95, 15, 8, 13.075),
            Block.box(13, 7, 12.18, 15, 7.5, 13.305),
            Block.box(13, 3, 13.84, 15, 3.5, 14.965),
            Block.box(13, 3.5, 13.63, 15, 4, 14.755),
            Block.box(13, 4, 13.42, 15, 4.5, 14.545),
            Block.box(13, 4.5, 13.2, 15, 5, 14.325),
            Block.box(13, 2.5, 14.0375, 15, 3, 15.1625),
            Block.box(13, 2, 14.24, 15, 2.5, 15.365),
            Block.box(13, 1.5, 14.46, 15, 2, 15.585),
            Block.box(13, 1, 14.6625, 15, 1.5, 15.7875)
    ).reduce((v1, v2) -> Shapes.join(v1, v2, BooleanOp.OR)).get();
    public static final VoxelShape SHAPE_S = HorizontalModelBlock.rotateNorthShape(SHAPE_N, Direction.SOUTH);
    public static final VoxelShape SHAPE_W = HorizontalModelBlock.rotateNorthShape(SHAPE_N, Direction.WEST);
    public static final VoxelShape SHAPE_E = HorizontalModelBlock.rotateNorthShape(SHAPE_N, Direction.EAST);

    // ==================== 控制器附加碰撞箱（北向基准 + 自动四向旋转） ====================
    public static final VoxelShape CTRL_SHAPE_N = Stream.of(
            Block.box(1.25, 1, 5.5, 4, 4, 12.5),
            Block.box(4.25, 1, 7, 10.75, 6, 12),
            Block.box(4.25, 1, 12, 11, 6, 16),
            Block.box(3, 0, 5.5, 11, 1, 14.5),
            Block.box(5, 6, 13, 11, 11, 16)
    ).reduce((v1, v2) -> Shapes.join(v1, v2, BooleanOp.OR)).get();
    public static final VoxelShape CTRL_SHAPE_S = HorizontalModelBlock.rotateNorthShape(CTRL_SHAPE_N, Direction.SOUTH);
    public static final VoxelShape CTRL_SHAPE_W = HorizontalModelBlock.rotateNorthShape(CTRL_SHAPE_N, Direction.WEST);
    public static final VoxelShape CTRL_SHAPE_E = HorizontalModelBlock.rotateNorthShape(CTRL_SHAPE_N, Direction.EAST);

    // ==================== 组合碰撞箱缓存（避免每帧 join） ====================
    private static final VoxelShape FULL_SHAPE_N = Shapes.join(SHAPE_N, CTRL_SHAPE_N, BooleanOp.OR);
    private static final VoxelShape FULL_SHAPE_S = Shapes.join(SHAPE_S, CTRL_SHAPE_S, BooleanOp.OR);
    private static final VoxelShape FULL_SHAPE_W = Shapes.join(SHAPE_W, CTRL_SHAPE_W, BooleanOp.OR);
    private static final VoxelShape FULL_SHAPE_E = Shapes.join(SHAPE_E, CTRL_SHAPE_E, BooleanOp.OR);

    public Solar_Panel(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(HAS_CONTROLLER, false));
    }

    @Override
    public VoxelShape getShape(BlockState pState, BlockGetter pLevel, BlockPos pPos, CollisionContext pContext) {
        boolean hasCtrl = pState.hasProperty(HAS_CONTROLLER) && pState.getValue(HAS_CONTROLLER);
        return switch (pState.getValue(FACING)) {
            case SOUTH -> hasCtrl ? FULL_SHAPE_S : SHAPE_S;
            case WEST  -> hasCtrl ? FULL_SHAPE_W : SHAPE_W;
            case EAST  -> hasCtrl ? FULL_SHAPE_E : SHAPE_E;
            default    -> hasCtrl ? FULL_SHAPE_N : SHAPE_N;
        };
    }

    @Override
    public BlockState rotate(BlockState pState, Rotation pRotation) {
        return pState.setValue(FACING, pRotation.rotate(pState.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState pState, Mirror pMirror) {
        return pState.rotate(pMirror.getRotation(pState.getValue(FACING)));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext pContext) {
        return this.defaultBlockState().setValue(FACING, pContext.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        pBuilder.add(FACING, HAS_CONTROLLER);
    }

    // ==================== 右键交互：安装 / 拆除控制器 ====================
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos,
                                 Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;

        ItemStack held = player.getItemInHand(hand);
        boolean hasCtrl = state.getValue(HAS_CONTROLLER);

        // 1. 手持控制器 → 安装
        if (held.is(ModItems.SOLAR_PANEL_CONTROLLER.get())) {
            if (!hasCtrl) {
                level.setBlock(pos, state.setValue(HAS_CONTROLLER, true), 3);
                level.updateNeighborsAt(pos, state.getBlock());
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                return InteractionResult.CONSUME;
            }
            return InteractionResult.FAIL;
        }

        // 2. 手持 Create Wrench → 拆除控制器（返还，不消耗扳手）
        if (AllItems.WRENCH.isIn(held)) {
            if (hasCtrl) {
                level.setBlock(pos, state.setValue(HAS_CONTROLLER, false), 3);
                level.updateNeighborsAt(pos, state.getBlock());
                ItemStack controller = new ItemStack(ModItems.SOLAR_PANEL_CONTROLLER.get());
                if (!player.addItem(controller)) {
                    player.drop(controller, false);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }

        return super.use(state, level, pos, player, hand, hit);
    }

    // ==================== BE 创建与 Ticker ====================
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos blockPos, BlockState blockState) {
        return new SolarPanelBlockEntity(blockPos, blockState);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level pLevel, BlockState pState, BlockEntityType<T> pBlockEntityType) {
        if (pLevel.isClientSide()) return null;
        return pBlockEntityType == ModBlockEntities.SOLAR_PANEL_BE.get()
                ? (lvl, pos, state, be) -> ((SolarPanelBlockEntity) be).tick()
                : null;
    }
}