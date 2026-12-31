package com.fib.fib.init.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.List;

/**
 * 所有实体地雷的公共基类。
 * <ul>
 *   <li>支持铲子右键埋入土中（仅露出顶部一小部分）或挖出；</li>
 *   <li>支持潜行空手安全拆雷回收；</li>
 *   <li>放置后自带 40 tick（2 秒）安全布雷缓冲；</li>
 *   <li>爆炸后自动将爆心周围泥土/草方块转化为沙土、泥土、缠根泥土、灰化土混合弹坑地表；</li>
 *   <li>支持被绊线或外部爆炸直接引爆。</li>
 * </ul>
 */
public abstract class AbstractLandmineEntity extends Entity {

    private static final EntityDataAccessor<Boolean> DATA_BURIED =
            SynchedEntityData.defineId(AbstractLandmineEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ARMED =
            SynchedEntityData.defineId(AbstractLandmineEntity.class, EntityDataSerializers.BOOLEAN);

    private static final int ARM_DELAY_TICKS = 40;
    private int ageTicks = 0;
    private boolean detonated = false;
    private boolean landedSoundPlayed = false;

    protected AbstractLandmineEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_BURIED, false);
        this.entityData.define(DATA_ARMED, false);
    }

    public boolean isBuried() {
        return this.entityData.get(DATA_BURIED);
    }

    public void setBuried(boolean buried) {
        this.entityData.set(DATA_BURIED, buried);
    }

    public boolean isArmed() {
        return this.entityData.get(DATA_ARMED);
    }

    protected void setArmed(boolean armed) {
        this.entityData.set(DATA_ARMED, armed);
    }

    public abstract Item getDropItem();

    public abstract int getMineKindId();

    protected abstract boolean shouldTriggerFor(LivingEntity entity);

    protected abstract void onDetonate(ServerLevel level);

    /**
     * 外部触发接口（供绊线、连锁爆炸等直接引爆）。
     */
    public void triggerDetonation() {
        if (detonated || level().isClientSide) return;
        if (level() instanceof ServerLevel sl) {
            detonated = true;
            onDetonate(sl);
            this.discard();
        }
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source) || level().isClientSide || detonated) {
            return false;
        }
        // 受到爆炸或较大伤害直接殉爆
        if (amount >= 4.0F || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
            triggerDetonation();
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }

        // 铲子右键：埋入土里 / 挖出
        if (stack.getItem() instanceof ShovelItem) {
            BlockPos belowPos = BlockPos.containing(getX(), getY() - 0.15D, getZ());
            BlockState belowState = level().getBlockState(belowPos);
            if (!isBuried()) {
                if (belowState.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
                    setBuried(true);
                    stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                    level().playSound(null, getX(), getY(), getZ(),
                            SoundEvents.SHOVEL_FLATTEN, SoundSource.BLOCKS, 0.9F, 0.95F);
                    if (level() instanceof ServerLevel sl) {
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, belowState),
                                getX(), getY() + 0.08, getZ(), 10, 0.2, 0.05, 0.2, 0.05);
                    }
                    return InteractionResult.CONSUME;
                }
            } else {
                setBuried(false);
                level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.8F, 1.1F);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }

        // 潜行空手安全拆除回收
        if (player.isShiftKeyDown() && stack.isEmpty()) {
            if (!player.getAbilities().instabuild) {
                ItemStack drop = new ItemStack(getDropItem());
                if (!player.getInventory().add(drop)) {
                    spawnAtLocation(drop);
                }
            }
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.1F);
            this.discard();
            return InteractionResult.CONSUME;
        }

        return InteractionResult.PASS;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.isNoGravity()) {
            this.setDeltaMovement(this.getDeltaMovement().add(0.0D, -0.04D, 0.0D));
        }
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.onGround()) {
            if (!landedSoundPlayed && !level().isClientSide) {
                landedSoundPlayed = true;
                level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.75F, 0.95F);
            }
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.45D, 0.0D, 0.45D));
        } else {
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.985D, 0.985D, 0.985D));
        }

        if (level().isClientSide || detonated) return;

        if (this.onGround() || ageTicks > 0) {
            ageTicks++;
        }
        if (!isArmed() && ageTicks >= ARM_DELAY_TICKS) {
            setArmed(true);
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.55F, 1.4F);
        }

        if (isArmed()) {
            AABB triggerBox = this.getBoundingBox().inflate(0.18D, 0.22D, 0.18D);
            List<LivingEntity> entities = level().getEntitiesOfClass(
                    LivingEntity.class, triggerBox,
                    e -> e.isAlive() && !(e instanceof net.minecraft.world.entity.player.Player p && p.isSpectator()));
            for (LivingEntity entity : entities) {
                if (shouldTriggerFor(entity)) {
                    triggerDetonation();
                    return;
                }
            }
        }
    }

    /**
     * 爆炸后将范围内泥土/草方块随机转化为：[沙土(砂土), 泥土, 缠根泥土, 灰化土]。
     */
    protected static void scorchDirtCrater(ServerLevel level, BlockPos center, int radius) {
        RandomSource rand = level.getRandom();
        Block[] palette = new Block[]{
                Blocks.COARSE_DIRT,
                Blocks.DIRT,
                Blocks.ROOTED_DIRT,
                Blocks.PODZOL
        };
        int r2 = radius * radius;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!level.isLoaded(cursor)) continue;
                    BlockState st = level.getBlockState(cursor);
                    if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT)) {
                        Block chosen = palette[rand.nextInt(palette.length)];
                        level.setBlock(cursor, chosen.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    /**
     * 在与地面夹角 [minElevDeg, maxElevDeg] 的倒圆锥范围内向 360° 发射地雷破片（单枚 20–30 伤害）。
     */
    protected static void spawnConeShrapnel(ServerLevel level, Vec3 origin, int count,
                                            double minElevDeg, double maxElevDeg,
                                            double minSpeed, double maxSpeed) {
        RandomSource rand = level.getRandom();
        for (int i = 0; i < count; i++) {
            double azimuth = (Math.PI * 2.0D * i) / count + (rand.nextDouble() - 0.5D) * 0.35D;
            double elevDeg = minElevDeg + rand.nextDouble() * (maxElevDeg - minElevDeg);
            double elev = Math.toRadians(elevDeg);
            double speed = minSpeed + rand.nextDouble() * (maxSpeed - minSpeed);

            double vx = Math.cos(azimuth) * Math.cos(elev);
            double vy = Math.sin(elev);
            double vz = Math.sin(azimuth) * Math.cos(elev);

            float dmg = 20.0F + rand.nextFloat() * 10.0F;
            MineShrapnelEntity shard = new MineShrapnelEntity(
                    level, origin.x + vx * 0.35D, origin.y + 0.15D + vy * 0.25D, origin.z + vz * 0.35D, dmg);
            shard.setDeltaMovement(vx * speed, vy * speed, vz * speed);
            level.addFreshEntity(shard);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setBuried(tag.getBoolean("Buried"));
        setArmed(tag.getBoolean("Armed"));
        ageTicks = tag.getInt("AgeTicks");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putBoolean("Buried", isBuried());
        tag.putBoolean("Armed", isArmed());
        tag.putInt("AgeTicks", ageTicks);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
