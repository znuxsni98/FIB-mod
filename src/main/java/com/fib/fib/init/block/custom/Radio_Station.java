package com.fib.fib.init.block.custom;


import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 战术电台方块。
 *
 * <h2>v3：从普通 Block 升级为 EntityBlock</h2>
 * <p>作者要求「电台每 10 tick 扫描一次」。扫描必须在服务端持续进行，
 * 而普通 {@code Block} 没有 tick —— 所以必须挂 {@code BlockEntity}。</p>
 *
 * <p>方块实体只做雷达扫描与数据下发，<b>不存物品</b>，
 * 所以界面上没有槽位，也不需要 {@code Container}。</p>
 */
public class Radio_Station extends Block
        implements net.minecraft.world.level.block.EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    // 单方块无线电台工作台，碰撞箱限制在标准网格内，防止阻碍村民寻路
    public static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);
    public Radio_Station(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    public VoxelShape getShape(BlockState pState, BlockGetter pLevel, BlockPos pPos, CollisionContext pContext) {
        return SHAPE;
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
        pBuilder.add(FACING);
    }

    /**
     * 右键打开战术电台界面（v3 对接）。
     *
     * <h3>潜行右键不打开</h3>
     * <p>和炮塔保持一致：潜行时让位给其它操作，避免误触。</p>
     *
     * <h3>打开时登记观众</h3>
     * <p>方块实体只在「有人在看」时才扫描（省性能），
     * 所以这里要把玩家登记进 {@code viewers}。</p>
     */
    @Override
    public net.minecraft.world.InteractionResult use(
            BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player,
            net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {

        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            // 网络号从方块实体取（若存在），否则用默认值
            String netId = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData
                    .DEFAULT_NETWORK_ID;
            if (level.getBlockEntity(pos) instanceof com.fib.fib.init.blockentity.RadioBlockEntity be) {
                netId = be.getNetworkId();
                // 登记观众：方块实体只在"有人在看"时才扫描，省性能
                be.addViewer(player);
            }
            final String finalNetId = netId;
            net.minecraftforge.network.NetworkHooks.openScreen(
                    serverPlayer,
                    new net.minecraft.world.SimpleMenuProvider(
                            (cid, inv, p) -> new com.fib.fib.gui.container.menu.RadioMenu(
                                    cid, inv, pos, finalNetId),
                            net.minecraft.network.chat.Component.literal("战术电台")),
                    buf -> com.fib.fib.gui.container.menu.RadioMenu
                            .writeExtraData(buf, pos, finalNetId));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    // ==================================================================
    // EntityBlock（方块实体 + ticker）
    // ==================================================================

    /**
     * 创建方块实体。
     *
     * <p>注意这里返回的是 {@code new RadioBlockEntity(pos, state)} ——
     * 不要用带 {@code EntityType} 的构造器，Forge 会用我们注册的
     * {@code RADIO_BE} 类型去校验。</p>
     */
    @Override
    public @Nullable net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(
            BlockPos pos, BlockState state) {
        return new com.fib.fib.init.blockentity.RadioBlockEntity(pos, state);
    }

    /**
     * 服务端 ticker。
     *
     * <p>只在服务端返回（客户端返回 {@code null}）—— 扫描是服务端的事，
     * 客户端不需要定时器。</p>
     */
    @Override
    public <T extends net.minecraft.world.level.block.entity.BlockEntity>
    @Nullable net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            net.minecraft.world.level.Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof com.fib.fib.init.blockentity.RadioBlockEntity radio) {
                com.fib.fib.init.blockentity.RadioBlockEntity.serverTick(lvl, pos, st, radio);
            }
        };
    }
}
