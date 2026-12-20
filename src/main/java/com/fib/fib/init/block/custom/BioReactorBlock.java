package com.fib.fib.init.block.custom;

import com.fib.fib.init.ModBlockEntities;
import com.fib.fib.init.blockentity.BioReactorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 生化反应炉（1×3×1 柱状多方块）：致敬红警《尤里的复仇》生化反应炉。
 * <p>底座持有 {@link BioReactorBlockEntity}，中层为透明生物培养舱，顶层为紫钢生物电线圈；
 * 每台仅容纳 1 名体型 ≤ 宽1×高2.5 的活体生物、女仆或玩家，实现无损永续发电。</p>
 */
public class BioReactorBlock extends BaseEntityBlock {

    public enum Part implements StringRepresentable {
        BOTTOM("bottom"),
        MIDDLE("middle"),
        TOP("top");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static final VoxelShape SHAPE_BOTTOM = Block.box(0, 0, 0, 16, 16, 16);
    private static final VoxelShape SHAPE_MIDDLE = Block.box(1, 0, 1, 15, 16, 15);
    private static final VoxelShape SHAPE_TOP = Block.box(0, 0, 0, 16, 16, 16);

    public BioReactorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(PART, Part.BOTTOM)
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FACING, LIT);
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return switch (state.getValue(PART)) {
            case BOTTOM -> SHAPE_BOTTOM;
            case MIDDLE -> SHAPE_MIDDLE;
            case TOP -> SHAPE_TOP;
        };
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(@NotNull BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Level level = ctx.getLevel();
        if (pos.getY() > level.getMaxBuildHeight() - 3) {
            return null;
        }
        if (!level.getBlockState(pos.above(1)).canBeReplaced(ctx)
                || !level.getBlockState(pos.above(2)).canBeReplaced(ctx)) {
            return null;
        }
        return this.defaultBlockState()
                .setValue(PART, Part.BOTTOM)
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(LIT, false);
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && state.getValue(PART) == Part.BOTTOM) {
            Direction facing = state.getValue(FACING);
            level.setBlock(pos.above(1), state.setValue(PART, Part.MIDDLE).setValue(FACING, facing), 3);
            level.setBlock(pos.above(2), state.setValue(PART, Part.TOP).setValue(FACING, facing), 3);
        }
    }

    public static BlockPos getBasePos(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof BioReactorBlock)) return pos;
        return switch (state.getValue(PART)) {
            case BOTTOM -> pos;
            case MIDDLE -> pos.below(1);
            case TOP -> pos.below(2);
        };
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos basePos = getBasePos(pos, state);
        if (level.getBlockEntity(basePos) instanceof BioReactorBlockEntity be && player instanceof ServerPlayer sp) {
            return be.handleInteract(sp, hand);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void playerWillDestroy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                                  @NotNull Player player) {
        if (!level.isClientSide) {
            BlockPos basePos = getBasePos(pos, state);
            if (level.getBlockEntity(basePos) instanceof BioReactorBlockEntity be) {
                be.releaseOccupantOnBreak();
            }
            // 创造模式或破坏上/中段时同步清理其余部分，避免残留悬浮方块
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos target = basePos.above(dy);
                if (target.equals(pos)) continue;
                BlockState s = level.getBlockState(target);
                if (s.getBlock() instanceof BioReactorBlock) {
                    boolean drop = (dy == 0) && !player.isCreative();
                    level.setBlock(target, Blocks.AIR.defaultBlockState(), 35);
                    if (drop) {
                        Block.dropResources(s, level, target, null, player, player.getMainHandItem());
                    }
                }
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                         @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (state.getValue(PART) == Part.BOTTOM
                    && level.getBlockEntity(pos) instanceof BioReactorBlockEntity be) {
                be.releaseOccupantOnBreak();
            }
            BlockPos basePos = getBasePos(pos, state);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos target = basePos.above(dy);
                if (!target.equals(pos) && level.getBlockState(target).getBlock() instanceof BioReactorBlock) {
                    level.setBlock(target, Blocks.AIR.defaultBlockState(), 35);
                }
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public void animateTick(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull RandomSource random) {
        if (!state.getValue(LIT)) return;
        Part part = state.getValue(PART);
        if (part == Part.MIDDLE && random.nextInt(2) == 0) {
            double x = pos.getX() + 0.25D + random.nextDouble() * 0.5D;
            double y = pos.getY() + 0.1D + random.nextDouble() * 0.7D;
            double z = pos.getZ() + 0.25D + random.nextDouble() * 0.5D;
            level.addParticle(ParticleTypes.HAPPY_VILLAGER, x, y, z, 0.0D, 0.04D, 0.0D);
        } else if (part == Part.TOP && random.nextInt(3) == 0) {
            double x = pos.getX() + 0.35D + random.nextDouble() * 0.3D;
            double y = pos.getY() + 0.95D;
            double z = pos.getZ() + 0.35D + random.nextDouble() * 0.3D;
            level.addParticle(ParticleTypes.WITCH, x, y, z,
                    (random.nextDouble() - 0.5D) * 0.06D, 0.05D, (random.nextDouble() - 0.5D) * 0.06D);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return state.getValue(PART) == Part.BOTTOM ? new BioReactorBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(@NotNull Level level, @NotNull BlockState state,
                                                                  @NotNull BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(PART) != Part.BOTTOM) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.BIO_REACTOR_BE.get(),
                (lvl, p, s, be) -> be.serverTick());
    }

    @Override
    public @NotNull BlockState rotate(@NotNull BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(@NotNull BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
