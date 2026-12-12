package com.fib.fib.init.block.custom;

import com.fib.fib.init.blockentity.TurretPowerSupplyBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 炮塔供电器方块。
 *
 * <p>替代旧方案「炮塔扫描周围方块抽电」——
 * 现在由供电器主动向半径内的炮塔推电，见
 * {@link TurretPowerSupplyBlockEntity}。</p>
 *
 * <p>右键显示当前电量，方便玩家判断是否接上了电。</p>
 */
public class TurretPowerSupplyBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public TurretPowerSupplyBlock(Properties props) {
        super(props);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    // ==================================================================
    // EntityBlock
    // ==================================================================

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TurretPowerSupplyBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof TurretPowerSupplyBlockEntity supply) {
                TurretPowerSupplyBlockEntity.serverTick(lvl, pos, st, supply);
            }
        };
    }

    /**
     * 右键显示电量 —— 让玩家能确认「电有没有进来、有没有推出去」。
     *
     * <p>没有 GUI：供电器不需要配置任何参数，
     * 加界面只会增加维护成本。</p>
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos,
                                 Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof TurretPowerSupplyBlockEntity supply) {
            int pct = supply.getEnergyPercent();
            int stored = supply.getEnergy().getEnergyStored();
            player.displayClientMessage(Component.literal(
                    String.format("§b炮塔供电器 §7| §f%d §7/ §f%d FE §7(§a%d%%§7) "
                                    + "§7| 半径 §f%.0f 格",
                            stored, TurretPowerSupplyBlockEntity.CAPACITY, pct,
                            TurretPowerSupplyBlockEntity.RADIUS)), false);
        }
        return InteractionResult.CONSUME;
    }
}
