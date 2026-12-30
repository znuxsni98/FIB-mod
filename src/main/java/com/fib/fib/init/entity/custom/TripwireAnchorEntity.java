package com.fib.fib.init.entity.custom;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.block.custom.CryoBombBlock;
import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 绊线锚点实体。
 * <ul>
 *   <li>右键扔出后自动钉入命中的方块表面，或直接绑定到地雷实体；</li>
 *   <li>2 个锚点为一组自动成对连线，最长 16 格；</li>
 *   <li>任何生物穿过连线时，立即向两端附着的方块输出原版红石充能，并引爆两端绑定的地雷/炸弹。</li>
 * </ul>
 */
public class TripwireAnchorEntity extends ThrowableProjectile {

    public static final double MAX_WIRE_LENGTH = 16.0D;

    private static final EntityDataAccessor<Boolean> DATA_STUCK =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HAS_PARTNER =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_PARTNER_X =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PARTNER_Y =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PARTNER_Z =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_PRIMARY =
            SynchedEntityData.defineId(TripwireAnchorEntity.class, EntityDataSerializers.BOOLEAN);

    @Nullable private UUID partnerUuid;
    @Nullable private UUID pendingPairUuid;
    @Nullable private UUID boundMineUuid;
    @Nullable private BlockPos attachedBlockPos;
    @Nullable private Direction attachedFace;
    private int armDelay = 20;
    private boolean triggered = false;

    public TripwireAnchorEntity(EntityType<? extends TripwireAnchorEntity> type, Level level) {
        super(type, level);
    }

    public TripwireAnchorEntity(Level level, LivingEntity thrower, @Nullable UUID pendingPairUuid) {
        super(ModEntities.TRIPWIRE_ANCHOR.get(), thrower, level);
        this.pendingPairUuid = pendingPairUuid;
    }

    public static TripwireAnchorEntity createBoundToMine(ServerLevel level, AbstractLandmineEntity mine,
                                                         @Nullable Player owner, @Nullable UUID pendingPairUuid) {
        TripwireAnchorEntity anchor = new TripwireAnchorEntity(ModEntities.TRIPWIRE_ANCHOR.get(), level);
        anchor.setOwner(owner);
        anchor.setPos(mine.getX(), mine.getY() + 0.14D, mine.getZ());
        anchor.setDeltaMovement(Vec3.ZERO);
        anchor.setNoGravity(true);
        anchor.setStuck(true);
        anchor.boundMineUuid = mine.getUUID();
        anchor.attachedBlockPos = mine.blockPosition().below();
        anchor.attachedFace = Direction.UP;
        anchor.pendingPairUuid = pendingPairUuid;
        level.addFreshEntity(anchor);
        anchor.tryPairWithPending(level, owner);
        return anchor;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_STUCK, false);
        this.entityData.define(DATA_HAS_PARTNER, false);
        this.entityData.define(DATA_PARTNER_X, 0.0F);
        this.entityData.define(DATA_PARTNER_Y, 0.0F);
        this.entityData.define(DATA_PARTNER_Z, 0.0F);
        this.entityData.define(DATA_PRIMARY, false);
    }

    public boolean isStuck() {
        return this.entityData.get(DATA_STUCK);
    }

    private void setStuck(boolean stuck) {
        this.entityData.set(DATA_STUCK, stuck);
    }

    public boolean hasPartner() {
        return this.entityData.get(DATA_HAS_PARTNER);
    }

    public boolean isPrimaryRenderer() {
        return this.entityData.get(DATA_PRIMARY);
    }

    public Vec3 getPartnerPos() {
        return new Vec3(
                this.entityData.get(DATA_PARTNER_X),
                this.entityData.get(DATA_PARTNER_Y),
                this.entityData.get(DATA_PARTNER_Z));
    }

    @Override
    protected float getGravity() {
        return isStuck() ? 0.0F : 0.05F;
    }

    @Override
    public boolean isPickable() {
        return isStuck() && !this.isRemoved();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!level().isClientSide && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            if (!player.getAbilities().instabuild) {
                ItemStack drop = new ItemStack(ModItems.TRIPWIRE.get());
                if (!player.getInventory().add(drop)) {
                    spawnAtLocation(drop);
                }
            }
            if (level() instanceof ServerLevel sl && partnerUuid != null) {
                Entity partner = sl.getEntity(partnerUuid);
                if (partner instanceof TripwireAnchorEntity other) {
                    other.unlinkPartner();
                }
            }
            this.discard();
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide || isStuck()) return;
        if (result.getEntity() instanceof AbstractLandmineEntity mine) {
            this.setPos(mine.getX(), mine.getY() + 0.14D, mine.getZ());
            this.setDeltaMovement(Vec3.ZERO);
            this.setNoGravity(true);
            this.setStuck(true);
            this.boundMineUuid = mine.getUUID();
            this.attachedBlockPos = mine.blockPosition().below();
            this.attachedFace = Direction.UP;
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.9F, 1.15F);
            if (level() instanceof ServerLevel sl) {
                tryPairWithPending(sl, getOwner() instanceof Player p ? p : null);
            }
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide || isStuck()) return;
        Vec3 loc = result.getLocation();
        Direction face = result.getDirection();
        this.setPos(
                loc.x + face.getStepX() * 0.04D,
                loc.y + face.getStepY() * 0.04D,
                loc.z + face.getStepZ() * 0.04D);
        this.setDeltaMovement(Vec3.ZERO);
        this.setNoGravity(true);
        this.setStuck(true);
        this.attachedBlockPos = result.getBlockPos();
        this.attachedFace = face;

        level().playSound(null, getX(), getY(), getZ(),
                SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.9F, 1.0F);

        if (level() instanceof ServerLevel sl) {
            tryPairWithPending(sl, getOwner() instanceof Player p ? p : null);
        }
    }

    private void tryPairWithPending(ServerLevel level, @Nullable Player owner) {
        if (pendingPairUuid == null) return;
        Entity e = level.getEntity(pendingPairUuid);
        pendingPairUuid = null;
        if (!(e instanceof TripwireAnchorEntity other) || !other.isAlive() || other == this) {
            return;
        }
        double dist = this.position().distanceTo(other.position());
        if (dist > MAX_WIRE_LENGTH) {
            if (owner != null) {
                owner.displayClientMessage(
                        Component.translatable("message.fib_mod.tripwire.too_far", (int) MAX_WIRE_LENGTH), true);
            }
            return;
        }
        if (dist < 0.25D) {
            return;
        }

        // 建立双向配对
        boolean thisPrimary = this.getUUID().compareTo(other.getUUID()) < 0;
        this.linkPartner(other, thisPrimary);
        other.linkPartner(this, !thisPrimary);

        level.playSound(null, getX(), getY(), getZ(),
                SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 1.0F, 1.25F);
        if (owner != null) {
            owner.displayClientMessage(
                    Component.translatable("message.fib_mod.tripwire.linked", String.format("%.1f", dist)), true);
        }
    }

    private void linkPartner(TripwireAnchorEntity other, boolean primary) {
        this.partnerUuid = other.getUUID();
        this.entityData.set(DATA_HAS_PARTNER, true);
        this.entityData.set(DATA_PARTNER_X, (float) other.getX());
        this.entityData.set(DATA_PARTNER_Y, (float) other.getY());
        this.entityData.set(DATA_PARTNER_Z, (float) other.getZ());
        this.entityData.set(DATA_PRIMARY, primary);
    }

    public void unlinkPartner() {
        this.partnerUuid = null;
        this.entityData.set(DATA_HAS_PARTNER, false);
        this.entityData.set(DATA_PRIMARY, false);
    }

    @Override
    public void tick() {
        if (!isStuck()) {
            super.tick();
            return;
        }
        this.baseTick();

        if (level().isClientSide || triggered) return;
        if (!(level() instanceof ServerLevel sl)) return;

        // 绑定到地雷时跟随地雷位置；若地雷已消失则保留原坐标
        if (boundMineUuid != null) {
            Entity m = sl.getEntity(boundMineUuid);
            if (m instanceof AbstractLandmineEntity mine && mine.isAlive()) {
                this.setPos(mine.getX(), mine.getY() + 0.14D, mine.getZ());
            }
        } else if (attachedBlockPos != null && sl.getBlockState(attachedBlockPos).isAir()) {
            // 附着方块被挖掉时断开绊线
            if (partnerUuid != null && sl.getEntity(partnerUuid) instanceof TripwireAnchorEntity other) {
                other.unlinkPartner();
            }
            this.discard();
            return;
        }

        if (armDelay > 0) {
            armDelay--;
            return;
        }

        // 仅由主锚点每 2 tick 执行线段碰撞检测，避免双倍计算
        if (partnerUuid != null && isPrimaryRenderer() && this.tickCount % 2 == 0) {
            Entity partnerEnt = sl.getEntity(partnerUuid);
            if (!(partnerEnt instanceof TripwireAnchorEntity partner) || !partner.isAlive()) {
                unlinkPartner();
                return;
            }
            // 刷新同步坐标
            this.entityData.set(DATA_PARTNER_X, (float) partner.getX());
            this.entityData.set(DATA_PARTNER_Y, (float) partner.getY());
            this.entityData.set(DATA_PARTNER_Z, (float) partner.getZ());

            Vec3 pA = this.position();
            Vec3 pB = partner.position();
            AABB searchBox = new AABB(pA, pB).inflate(0.5D);
            List<LivingEntity> entities = sl.getEntitiesOfClass(LivingEntity.class, searchBox, LivingEntity::isAlive);
            for (LivingEntity entity : entities) {
                AABB bb = entity.getBoundingBox().inflate(0.08D);
                Optional<Vec3> hit = bb.clip(pA, pB);
                if (hit.isPresent() || bb.contains(pA) || bb.contains(pB)) {
                    triggerTripwirePair(sl, partner);
                    return;
                }
            }
        }
    }

    private void triggerTripwirePair(ServerLevel level, TripwireAnchorEntity partner) {
        this.triggered = true;
        partner.triggered = true;

        level.playSound(null, getX(), getY(), getZ(),
                SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 1.2F, 0.85F);
        level.playSound(null, partner.getX(), partner.getY(), partner.getZ(),
                SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 1.2F, 0.85F);

        activateEndpoint(level);
        partner.activateEndpoint(level);

        this.discard();
        partner.discard();
    }

    private void activateEndpoint(ServerLevel level) {
        // 1. 直接引爆绑定的地雷实体
        if (boundMineUuid != null) {
            Entity e = level.getEntity(boundMineUuid);
            if (e instanceof AbstractLandmineEntity mine && mine.isAlive()) {
                mine.triggerDetonation();
            }
        }
        // 也检查紧邻 1.2 格内的地雷实体
        AABB near = new AABB(position(), position()).inflate(1.2D);
        for (AbstractLandmineEntity mine : level.getEntitiesOfClass(AbstractLandmineEntity.class, near, Entity::isAlive)) {
            mine.triggerDetonation();
        }
        for (CryoBombEntity cryo : level.getEntitiesOfClass(CryoBombEntity.class, near.inflate(0.5D), Entity::isAlive)) {
            cryo.detonateNow();
        }

        // 2. 对附着方块执行原版红石充能 / 引爆连接的炸弹方块
        if (attachedBlockPos != null) {
            BlockState attached = level.getBlockState(attachedBlockPos);
            if (attached.getBlock() instanceof CryoBombBlock
                    && level.getBlockEntity(attachedBlockPos) instanceof CryoBombBlockEntity cryoBomb) {
                cryoBomb.detonateNow();
                return;
            }
            if (attached.is(Blocks.TNT)) {
                TntBlock.explode(level, attachedBlockPos);
                level.removeBlock(attachedBlockPos, false);
                return;
            }

            // 在锚点紧邻附着方块的空气位放置 20-tick 隐形原版红石脉冲方块，给附着方块及其周围强充能
            BlockPos pulsePos = attachedFace != null
                    ? attachedBlockPos.relative(attachedFace)
                    : this.blockPosition();
            BlockState pulseAt = level.getBlockState(pulsePos);
            if (pulseAt.isAir() || pulseAt.canBeReplaced()) {
                level.setBlock(pulsePos, ModBlocks.TRIPWIRE_PULSE.get().defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Stuck", isStuck());
        tag.putBoolean("Primary", isPrimaryRenderer());
        tag.putInt("ArmDelay", armDelay);
        if (partnerUuid != null) tag.putUUID("Partner", partnerUuid);
        if (boundMineUuid != null) tag.putUUID("BoundMine", boundMineUuid);
        if (attachedBlockPos != null) {
            tag.putInt("AttX", attachedBlockPos.getX());
            tag.putInt("AttY", attachedBlockPos.getY());
            tag.putInt("AttZ", attachedBlockPos.getZ());
        }
        if (attachedFace != null) {
            tag.putInt("AttFace", attachedFace.get3DDataValue());
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setStuck(tag.getBoolean("Stuck"));
        if (isStuck()) setNoGravity(true);
        this.entityData.set(DATA_PRIMARY, tag.getBoolean("Primary"));
        armDelay = tag.getInt("ArmDelay");
        if (tag.hasUUID("Partner")) {
            partnerUuid = tag.getUUID("Partner");
            this.entityData.set(DATA_HAS_PARTNER, true);
        }
        if (tag.hasUUID("BoundMine")) {
            boundMineUuid = tag.getUUID("BoundMine");
        }
        if (tag.contains("AttX")) {
            attachedBlockPos = new BlockPos(tag.getInt("AttX"), tag.getInt("AttY"), tag.getInt("AttZ"));
        }
        if (tag.contains("AttFace")) {
            attachedFace = Direction.from3DDataValue(tag.getInt("AttFace"));
        }
    }
}
