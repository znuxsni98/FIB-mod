package com.fib.fib.init.entity.custom;

import com.fib.fib.init.block.custom.BioReactorBlock;
import com.fib.fib.init.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;

/**
 * 生化反应炉玩家并入电网时使用的隐形挂载座椅实体。
 * <p>玩家坐入后悬浮于玻璃培养舱中央，无损永续发电；按潜行键安全弹出至反应炉前方。</p>
 */
public class BioReactorSeatEntity extends Entity {

    private BlockPos reactorPos = BlockPos.ZERO;

    public BioReactorSeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public BioReactorSeatEntity(Level level, BlockPos reactorPos) {
        this(ModEntities.BIO_REACTOR_SEAT.get(), level);
        this.reactorPos = reactorPos.immutable();
        this.setPos(reactorPos.getX() + 0.5D, reactorPos.getY() + 1.15D, reactorPos.getZ() + 0.5D);
    }

    public BlockPos getReactorPos() {
        return reactorPos;
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        if (tag.contains("ReactorX")) {
            this.reactorPos = new BlockPos(tag.getInt("ReactorX"), tag.getInt("ReactorY"), tag.getInt("ReactorZ"));
        }
    }

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        tag.putInt("ReactorX", this.reactorPos.getX());
        tag.putInt("ReactorY", this.reactorPos.getY());
        tag.putInt("ReactorZ", this.reactorPos.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;

        if (!this.isVehicle()) {
            this.discard();
            return;
        }
        BlockState state = level().getBlockState(reactorPos);
        if (!(state.getBlock() instanceof BioReactorBlock)
                || state.getValue(BioReactorBlock.PART) != BioReactorBlock.Part.BOTTOM) {
            this.ejectPassengers();
            this.discard();
            return;
        }

        // 维持舱内玩家无损（满氧气、无摔落累计）
        for (Entity passenger : getPassengers()) {
            passenger.setAirSupply(passenger.getMaxAirSupply());
            passenger.resetFallDistance();
        }
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.0D;
    }

    @Override
    public @NotNull Vec3 getDismountLocationForPassenger(@NotNull LivingEntity passenger) {
        BlockState state = level().getBlockState(reactorPos);
        Direction facing = Direction.NORTH;
        if (state.getBlock() instanceof BioReactorBlock && state.hasProperty(BioReactorBlock.FACING)) {
            facing = state.getValue(BioReactorBlock.FACING);
        }
        BlockPos front = reactorPos.relative(facing);
        if (level().getBlockState(front).getCollisionShape(level(), front).isEmpty()
                && level().getBlockState(front.above()).getCollisionShape(level(), front.above()).isEmpty()) {
            return new Vec3(front.getX() + 0.5D, front.getY() + 0.1D, front.getZ() + 0.5D);
        }
        return new Vec3(reactorPos.getX() + 0.5D, reactorPos.getY() + 3.05D, reactorPos.getZ() + 0.5D);
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public @NotNull Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
