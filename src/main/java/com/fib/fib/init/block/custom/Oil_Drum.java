package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Stream;

public class Oil_Drum extends Block {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** 油桶引爆半径（介于苦力怕 3.0 与 TNT 4.0 之间，附带少量火焰）。 */
    public static final float EXPLOSION_RADIUS = 3.5F;

    public static final VoxelShape SHAPE_S = Stream.of(
            Block.box(5.0052, 0, 0.75216, 11.0052, 20, 15.25216),
            Block.box(0.75, 0, 5, 15.25, 20, 11),
            Block.box(5.52817, 0, 0.53553, 11.52817, 20, 15.03553),
            Block.box(5, 0, 0.75, 11, 20, 15.25)
    ).reduce((v1, v2) -> Shapes.join(v1, v2, BooleanOp.OR)).get();
    public static final VoxelShape SHAPE_W = SHAPE_S;
    public static final VoxelShape SHAPE_E = SHAPE_S;
    public static final VoxelShape SHAPE_N = SHAPE_S;

    public Oil_Drum(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    public VoxelShape getShape(BlockState pState, BlockGetter pLevel, BlockPos pPos, CollisionContext pContext) {
        return switch (pState.getValue(FACING)) {
            case SOUTH -> SHAPE_S;
            case WEST -> SHAPE_W;
            case EAST -> SHAPE_E;
            default -> SHAPE_N;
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
        pBuilder.add(FACING);
    }

    /**
     * 弹射物命中引爆入口：
     * 覆盖原版弓箭/弩箭/三叉戟/火球、TaCZ 枪械子弹（EntityKineticBullet.onHitBlock 会调用 super.onHitBlock），
     * 以及绝大多数法术/模组弹射物。
     */
    @Override
    public void onProjectileHit(Level pLevel, BlockState pState, BlockHitResult pHit, Projectile pProjectile) {
        super.onProjectileHit(pLevel, pState, pHit, pProjectile);
        if (pLevel instanceof ServerLevel serverLevel && shouldProjectileDetonate(pProjectile)) {
            detonateNow(serverLevel, pHit.getBlockPos(), pProjectile.getOwner(), pProjectile);
        }
    }

    /**
     * 被其他爆炸波及摧毁时，排入短延迟连锁引爆队列（3~7 tick），形成递进连环爆炸并避免单 tick 递归卡顿。
     */
    @Override
    public void wasExploded(Level pLevel, BlockPos pPos, Explosion pExplosion) {
        if (pLevel instanceof ServerLevel serverLevel) {
            OilDrumExplosionHandler.scheduleChainDetonation(serverLevel, pPos, pExplosion.getIndirectSourceEntity());
        }
    }

    @Override
    public boolean dropFromExplosion(Explosion pExplosion) {
        return false;
    }

    /**
     * 过滤掉非攻击类实用抛射物（鱼漂、末影珍珠、经验瓶、药水、雪球、鸡蛋），
     * 保留弓箭、TaCZ 子弹、法术弹射物、火球、烟花火箭、三叉戟等所有攻击性弹射物。
     */
    public static boolean shouldProjectileDetonate(@Nullable Projectile projectile) {
        if (projectile == null) {
            return false;
        }
        return !(projectile instanceof FishingHook)
                && !(projectile instanceof ThrownEnderpearl)
                && !(projectile instanceof ThrownExperienceBottle)
                && !(projectile instanceof ThrownPotion)
                && !(projectile instanceof ThrownEgg)
                && !(projectile instanceof Snowball);
    }

    /**
     * 立即引爆指定位置的油桶（幂等：若该位置已不是油桶则直接跳过，避免重复触发）。
     */
    public static void detonateNow(ServerLevel level, BlockPos pos, @Nullable Entity igniter, @Nullable Entity directSource) {
        if (!(level.getBlockState(pos).getBlock() instanceof Oil_Drum)) {
            return;
        }
        level.removeBlock(pos, false);
        executeExplosion(level, pos, igniter, directSource);
    }

    /**
     * 在指定坐标执行油桶爆炸与火焰粒子效果。
     */
    public static void executeExplosion(ServerLevel level, BlockPos pos, @Nullable Entity igniter, @Nullable Entity directSource) {
        double cx = pos.getX() + 0.5D;
        double cy = pos.getY() + 0.5D;
        double cz = pos.getZ() + 0.5D;

        level.sendParticles(ParticleTypes.FLAME, cx, cy + 0.2D, cz, 18, 0.45D, 0.45D, 0.45D, 0.12D);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, cx, cy + 0.4D, cz, 10, 0.4D, 0.4D, 0.4D, 0.06D);

        DamageSource damageSource = level.damageSources().explosion(directSource, igniter);
        level.explode(
                directSource,
                damageSource,
                null,
                cx,
                cy,
                cz,
                EXPLOSION_RADIUS,
                true,
                Level.ExplosionInteraction.TNT
        );
    }
}
