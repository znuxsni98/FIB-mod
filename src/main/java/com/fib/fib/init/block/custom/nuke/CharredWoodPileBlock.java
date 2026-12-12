package com.fib.fib.init.block.custom.nuke;

import com.fib.fib.init.blockentity.CharredWoodPileBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 碳化木堆（Charred Wood Pile）。
 *
 * <p>核爆热辐射把木质方块（楼梯、半砖、栅栏、门、活板门等）烧成的残骸堆。
 * 形态与规则：</p>
 *
 * <ul>
 *   <li><b>重力</b>：悬空时下落；落地后变成自身的掉落物（木炭）而不是方块本身</li>
 *   <li><b>不完整方块</b>：碰撞箱只有 1/4 高，可以踩上去、能站人</li>
 *   <li><b>竖直合并</b>：若上方也是木堆，上方那个消失、下方这个升级为「大型木堆」</li>
 *   <li><b>大型堆</b>：视觉上占一格、碰撞箱更高，且有额外的合并扩散规则</li>
 * </ul>
 *
 * <p>合并扩散规则（由 {@link #randomTick} 与 {@link #onPlace} 触发）：</p>
 * <ul>
 *   <li>大型堆上方还有 1~3 个木堆 → 效果不变（就是普通的叠高）</li>
 *   <li>上方 4 个及以上 → 按上方数量在附近随机位置生成额外的木堆；
 *       如果随机到的那一格本来就是木堆，则把它升级为大型</li>
 * </ul>
 */
public class CharredWoodPileBlock extends Block implements net.minecraft.world.level.block.EntityBlock {

    /** 是否为大堆。 */
    public static final BooleanProperty LARGE = BooleanProperty.create("large");

    /**
     * 水平朝向（四向）。
     *
     * <p>木堆是几根交叉木板，从不同方向看观感不同，所以给四个朝向。
     * 放置时按玩家朝向自动决定。</p>
     */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

    /**
     * 小堆碰撞箱：与模型高度一致。
     *
     * <p>模型实测 Y 0..6.66（Blockbench 单位），即 0.42 格高，所以碰撞箱取 6.5 像素。</p>
     */
    private static final VoxelShape SHAPE_SMALL = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 6.5D, 16.0D);

    /**
     * 大堆碰撞箱：同样 0.42 格高，但横向更宽。
     *
     * <p>模型 X 跨度 23.25 单位 = 1.45 格，略超出方块边界；
     * 碰撞箱仍限制在 0~16 内（超出部分纯视觉），避免玩家被看不见的墙挡住。</p>
     */
    private static final VoxelShape SHAPE_LARGE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 6.5D, 16.0D);

    /** 触发一次下落检查的随机 tick 概率（1/8，与原版沙砾一致）。 */
    private static final int FALL_CHANCE = 8;

    /** 本注册项默认是不是大堆（创造栏用）。 */
    private final boolean defaultLarge;

    public CharredWoodPileBlock(Properties properties, boolean defaultLarge) {
        super(properties);
        this.defaultLarge = defaultLarge;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LARGE, defaultLarge)
                .setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LARGE);
        builder.add(FACING);
    }

    // ==================================================================
    // 碰撞箱
    // ==================================================================

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(LARGE) ? SHAPE_LARGE : SHAPE_SMALL;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(LARGE) ? SHAPE_LARGE : SHAPE_SMALL;
    }

    /** 不完整方块：不阻挡上方视线/光照传播的判定。 */
    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    // ==================================================================
    // 重力：悬空则下落
    // ==================================================================

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    /**
     * 随机 tick：检查是否悬空。
     *
     * <p>没有直接继承 {@code FallingBlock}，是为了让「落地」的行为可控——
     * 原版 FallingBlock 落地会变成方块本身，而我们要的是「掉出木炭」。</p>
     */
    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(FALL_CHANCE) != 0) {
            return;
        }
        if (isSupported(level, pos)) {
            return;
        }
        // 悬空：向下掉落并销毁，掉落物为木炭
        dropAsLoot(level, pos, state);
        level.removeBlock(pos, false);
        spawnFallingDebris(level, pos, state);
    }

    /** 下方是否有支撑。 */
    private static boolean isSupported(BlockGetter level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState belowState = level.getBlockState(below);
        if (belowState.isAir()) {
            return false;
        }
        if (belowState.getBlock() instanceof CharredWoodPileBlock) {
            return true;
        }
        return belowState.isCollisionShapeFullBlock(level, below);
    }

    /** 方块放置时也检查一次，避免刚放上去就浮空。 */
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (!level.isClientSide && !oldState.is(state.getBlock())) {
            // 稍后一 tick 再判定，确保周围方块已就位
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!isSupported(level, pos)) {
            dropAsLoot(level, pos, state);
            level.removeBlock(pos, false);
            spawnFallingDebris(level, pos, state);
            return;
        }
        tryMergeUpward(level, pos, state, random);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.UP) {
            level.scheduleTick(pos, this, 1);
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // ==================================================================
    // 合并规则
    // ==================================================================

    /**
     * 竖直合并与扩散。
     *
     * <p>核心规则：</p>
     * <ol>
     *   <li>上方是木堆 → 上方消失，本格升级为大型</li>
     *   <li>本格已经是大型，且上方连着 4 个以上木堆 → 在附近随机生成木堆，
     *       若随机到已有木堆则该格升级为大型</li>
     * </ol>
     */
    private void tryMergeUpward(ServerLevel level, BlockPos pos, BlockState state, RandomSource random) {
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);

        if (aboveState.getBlock() instanceof CharredWoodPileBlock) {
            // 上方是木堆：上方消失，本格变大
            level.removeBlock(above, false);
            if (!state.getValue(LARGE)) {
                level.setBlock(pos, state.setValue(LARGE, Boolean.TRUE), 3);
            }
            // 继续往上检查，形成连锁
            level.scheduleTick(pos, this, 1);
            return;
        }

        if (!state.getValue(LARGE)) {
            return;
        }

        // 大型堆：统计正上方连续的木堆数量
        int stacked = 0;
        BlockPos.MutableBlockPos cursor = above.mutable();
        while (stacked < 16 && level.getBlockState(cursor).getBlock() instanceof CharredWoodPileBlock) {
            stacked++;
            cursor.move(0, 1, 0);
        }

        if (stacked >= 4) {
            // 上方 4 个以上：按数量在附近生成，随机到已有木堆则升级
            int spawnCount = stacked - 3;
            for (int i = 0; i < spawnCount; i++) {
                BlockPos target = findSpreadPos(level, pos, random);
                if (target == null) {
                    continue;
                }
                BlockState existing = level.getBlockState(target);
                if (existing.getBlock() instanceof CharredWoodPileBlock) {
                    level.setBlock(target, existing.setValue(LARGE, Boolean.TRUE), 3);
                } else {
                    level.setBlock(target, defaultBlockState(), 3);
                }
            }
            // 清掉被消耗的堆，只留 3 个（「2 号上面有 3 个效果不变」）
            cursor = above.mutable();
            int keep = 3;
            int seen = 0;
            while (level.getBlockState(cursor).getBlock() instanceof CharredWoodPileBlock) {
                if (seen >= keep) {
                    level.removeBlock(cursor.immutable(), false);
                }
                seen++;
                cursor.move(0, 1, 0);
                if (seen > 20) {
                    break;
                }
            }
        }
    }

    /**
     * 在附近找一个可以放木堆的位置。
     *
     * <p>优先水平四个方向的一格，其次斜角，最后正上方——都是「贴着实心面」的位置，
     * 找不到就返回 null。</p>
     */
    private static BlockPos findSpreadPos(ServerLevel level, BlockPos origin, RandomSource random) {
        Direction[] horizontals = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        Direction dir = horizontals[random.nextInt(horizontals.length)];
        BlockPos side = origin.relative(dir);
        if (level.getBlockState(side).isAir() && isSupported(level, side)) {
            return side;
        }
        // 上方一格
        BlockPos up = origin.above();
        if (level.getBlockState(up).isAir()) {
            return up;
        }
        return null;
    }

    // ==================================================================
    // 掉落
    // ==================================================================

    /** 大堆掉落 1~3 个木炭；小堆这里也按大堆处理，具体数量在战利品表里区分。 */
    private static void dropAsLoot(ServerLevel level, BlockPos pos, BlockState state) {
        // 实际掉落由战利品表决定（见 data/fib_mod/loot_tables/blocks/carbonized_wood_pile.json），
        // 这里只负责触发破坏掉落
        Block.dropResources(state, level, pos, null);
    }

    /** 掉落一小撮扬尘，视觉上像「散了」。 */
    private static void spawnFallingDebris(ServerLevel level, BlockPos pos, BlockState state) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ASH,
                pos.getX() + 0.5D, pos.getY() + 0.25D, pos.getZ() + 0.5D,
                6, 0.3D, 0.1D, 0.3D, 0.01D);
    }

    // ==================================================================
    // 放置
    // ==================================================================

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    // ==================================================================
    // 方块实体（仅为 GeckoLib 3D 渲染）
    // ==================================================================

    @javax.annotation.Nullable
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(
            BlockPos pos, BlockState state) {
        return new CharredWoodPileBlockEntity(pos, state);
    }

    @Override
    public <T extends net.minecraft.world.level.block.entity.BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return null;
    }
}
