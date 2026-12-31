package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.ExplosiveBandageHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 贴附在方块表面上的炸绷实体（支持无限叠加层数，遇火/打火石/火焰弹/爆炸即引爆）。
 */
public class ExplosiveBandageEntity extends Entity {

    public static final double HALF_HEIGHT = 0.21D;

    private static final EntityDataAccessor<Integer> DATA_COUNT =
            SynchedEntityData.defineId(ExplosiveBandageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Direction> DATA_FACE =
            SynchedEntityData.defineId(ExplosiveBandageEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<BlockPos> DATA_ATTACHED_POS =
            SynchedEntityData.defineId(ExplosiveBandageEntity.class, EntityDataSerializers.BLOCK_POS);

    private boolean detonating = false;

    public ExplosiveBandageEntity(EntityType<? extends ExplosiveBandageEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ExplosiveBandageEntity createOnBlock(Level level, BlockPos pos, Direction face) {
        ExplosiveBandageEntity entity = new ExplosiveBandageEntity(ModEntities.EXPLOSIVE_BANDAGE.get(), level);
        entity.setAttached(pos, face);
        entity.setBandageCount(1);
        return entity;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_COUNT, 1);
        this.entityData.define(DATA_FACE, Direction.UP);
        this.entityData.define(DATA_ATTACHED_POS, BlockPos.ZERO);
    }

    public void setAttached(BlockPos pos, Direction face) {
        this.entityData.set(DATA_ATTACHED_POS, pos.immutable());
        this.entityData.set(DATA_FACE, face);
        double cx = pos.getX() + 0.5D + face.getStepX() * 0.52D;
        double cy = pos.getY() + 0.5D + face.getStepY() * 0.52D;
        double cz = pos.getZ() + 0.5D + face.getStepZ() * 0.52D;
        this.setPos(cx, cy - HALF_HEIGHT, cz);
    }

    public BlockPos getAttachedPos() {
        return this.entityData.get(DATA_ATTACHED_POS);
    }

    public Direction getAttachedFace() {
        return this.entityData.get(DATA_FACE);
    }

    public int getBandageCount() {
        return Math.max(1, this.entityData.get(DATA_COUNT));
    }

    public void setBandageCount(int count) {
        this.entityData.set(DATA_COUNT, Math.max(1, count));
    }

    public int addBandages(int delta) {
        int next = Math.max(1, getBandageCount() + delta);
        setBandageCount(next);
        return next;
    }

    public boolean isDetonating() {
        return this.detonating;
    }

    /** 标记并销毁当前实体，返回引爆前的层数，供迭代连锁引爆队列安全调用。 */
    public int consumeForDetonation() {
        if (this.detonating || !this.isAlive()) {
            return 0;
        }
        this.detonating = true;
        int stacks = getBandageCount();
        this.discard();
        return stacks;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (this.tickCount % 16 == 0) {
                this.level().addParticle(ParticleTypes.SMOKE,
                        this.getX() + (this.random.nextDouble() - 0.5D) * 0.25D,
                        this.getY() + HALF_HEIGHT,
                        this.getZ() + (this.random.nextDouble() - 0.5D) * 0.25D,
                        0.0D, 0.015D, 0.0D);
            }
            return;
        }

        // 遇火 / 岩浆 / 身处或紧贴火方块（含 UP 面相邻格）立即引爆
        BlockPos frontPos = getAttachedPos().relative(getAttachedFace());
        if (this.isOnFire() || this.isInLava()
                || this.level().getBlockState(this.blockPosition()).is(BlockTags.FIRE)
                || this.level().getBlockState(frontPos).is(BlockTags.FIRE)) {
            detonate(null);
            return;
        }

        // 依附方块被挖掉时掉落全部炸绷
        if (this.tickCount % 10 == 0) {
            BlockPos attached = getAttachedPos();
            if (this.level().isLoaded(attached) && this.level().getBlockState(attached).isAir()) {
                dropBandages(getBandageCount());
                this.discard();
            }
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE)) {
            if (!this.level().isClientSide) {
                if (!player.getAbilities().instabuild) {
                    if (held.is(Items.FLINT_AND_STEEL)) {
                        held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                    } else {
                        held.shrink(1);
                    }
                }
                this.level().playSound(null, this.blockPosition(), SoundEvents.FLINTANDSTEEL_USE,
                        SoundSource.BLOCKS, 1.0F, 1.0F);
                detonate(player);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (held.is(ModItems.EXPLOSIVE_BANDAGE.get())) {
            if (!this.level().isClientSide) {
                int total = addBandages(1);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                this.level().playSound(null, this.blockPosition(), SoundEvents.WOOL_PLACE,
                        SoundSource.BLOCKS, 0.9F, 1.1F);
                if (player instanceof ServerPlayer sp) {
                    sp.displayClientMessage(
                            Component.translatable("message.fib_mod.explosive_bandage.stuck_block", total)
                                    .withStyle(ChatFormatting.GOLD),
                            true);
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.interact(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide || this.detonating) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
            detonate(source.getEntity());
            return true;
        }
        // 玩家徒手/非火焰攻击可回收贴附的炸绷（潜行一次全拆）
        if (source.getEntity() instanceof Player player) {
            int current = getBandageCount();
            int remove = player.isShiftKeyDown() ? current : 1;
            if (!player.getAbilities().instabuild) {
                dropBandages(remove);
            }
            if (current - remove <= 0) {
                this.discard();
            } else {
                setBandageCount(current - remove);
            }
            this.level().playSound(null, this.blockPosition(), SoundEvents.WOOL_BREAK,
                    SoundSource.BLOCKS, 0.8F, 1.0F);
            return true;
        }
        return false;
    }

    public void detonate(@Nullable Entity igniter) {
        if (this.level().isClientSide || !(this.level() instanceof ServerLevel sl)) {
            return;
        }
        int stacks = consumeForDetonation();
        if (stacks <= 0) return;
        ExplosiveBandageHandler.triggerBandageBlast(sl, this.getX(), this.getY() + HALF_HEIGHT, this.getZ(),
                stacks, igniter, null);
    }

    private void dropBandages(int count) {
        int remaining = count;
        while (remaining > 0) {
            int drop = Math.min(64, remaining);
            this.spawnAtLocation(new ItemStack(ModItems.EXPLOSIVE_BANDAGE.get(), drop));
            remaining -= drop;
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setBandageCount(tag.getInt("Count"));
        Direction face = Direction.byName(tag.getString("Face"));
        if (face == null) face = Direction.UP;
        BlockPos pos = new BlockPos(tag.getInt("AttachX"), tag.getInt("AttachY"), tag.getInt("AttachZ"));
        setAttached(pos, face);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Count", getBandageCount());
        tag.putString("Face", getAttachedFace().getName());
        BlockPos pos = getAttachedPos();
        tag.putInt("AttachX", pos.getX());
        tag.putInt("AttachY", pos.getY());
        tag.putInt("AttachZ", pos.getZ());
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
