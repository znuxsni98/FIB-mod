package com.fib.fib.init.entity.custom;

import com.fib.fib.gui.container.menu.CryoBombMenu;
import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 冰冻炸弹实体（原尺寸 1:1 渲染，不缩放）。
 * <p>交互方式：</p>
 * <ul>
 *   <li>右键打开军用战术 C4 控制界面（设置 4 位起爆密码 → 确认密码 → 滑块定时 → 启动）；</li>
 *   <li>已启动时右键打开密码解除界面，输入正确 4 位密码可安全解除，输错会发出警报提示；</li>
 *   <li>未启动时潜行 + 空手右键可安全回收至背包；</li>
 *   <li>支持绊线引爆与爆炸殉爆。</li>
 * </ul>
 */
public class CryoBombEntity extends Entity implements MenuProvider {

    public static final int DATA_COUNT = 5;
    public static final int DATA_COUNTDOWN_SECONDS = 0;
    public static final int DATA_ARMED = 1;
    public static final int DATA_REMAINING_TICKS = 2;
    public static final int DATA_REDSTONE_ENABLED = 3;
    public static final int DATA_PIN_ERROR_SEQ = 4;

    public static final int MIN_COUNTDOWN_SECONDS = CryoBombBlockEntity.MIN_COUNTDOWN_SECONDS;
    public static final int MAX_COUNTDOWN_SECONDS = CryoBombBlockEntity.MAX_COUNTDOWN_SECONDS;

    private static final EntityDataAccessor<Boolean> SYNCHED_ARMED =
            SynchedEntityData.defineId(CryoBombEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SYNCHED_REMAINING_TICKS =
            SynchedEntityData.defineId(CryoBombEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SYNCHED_COUNTDOWN_SECONDS =
            SynchedEntityData.defineId(CryoBombEntity.class, EntityDataSerializers.INT);

    private int countdownSeconds = 15;
    private int remainingTicks = 0;
    private boolean redstoneEnabled = true;
    /** 仅服务端保存的 4 位密码（0..9999，-1 表示未设置）。绝不向客户端同步。 */
    private int pinCode = -1;
    /** 密码错误递增序号，供客户端 GUI 感知错误并弹出红色提示。 */
    private int pinErrorSeq = 0;
    private boolean detonated = false;

    private final ContainerData containerData = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_COUNTDOWN_SECONDS -> countdownSeconds;
                case DATA_ARMED -> isArmed() ? 1 : 0;
                case DATA_REMAINING_TICKS -> remainingTicks;
                case DATA_REDSTONE_ENABLED -> redstoneEnabled ? 1 : 0;
                case DATA_PIN_ERROR_SEQ -> pinErrorSeq;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            switch (index) {
                case DATA_COUNTDOWN_SECONDS -> setCountdownSeconds(value);
                case DATA_ARMED -> entityData.set(SYNCHED_ARMED, value != 0);
                case DATA_REMAINING_TICKS -> {
                    remainingTicks = Math.max(0, value);
                    entityData.set(SYNCHED_REMAINING_TICKS, remainingTicks);
                }
                case DATA_REDSTONE_ENABLED -> redstoneEnabled = value != 0;
                case DATA_PIN_ERROR_SEQ -> pinErrorSeq = value;
                default -> {
                }
            }
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public CryoBombEntity(EntityType<? extends CryoBombEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    public CryoBombEntity(Level level, double x, double y, double z) {
        this(ModEntities.CRYO_BOMB.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(SYNCHED_ARMED, false);
        this.entityData.define(SYNCHED_REMAINING_TICKS, 0);
        this.entityData.define(SYNCHED_COUNTDOWN_SECONDS, 15);
    }

    public ContainerData getContainerData() {
        return containerData;
    }

    public boolean isArmed() {
        return this.entityData.get(SYNCHED_ARMED);
    }

    public int getRemainingTicks() {
        return this.entityData.get(SYNCHED_REMAINING_TICKS);
    }

    public int getCountdownSeconds() {
        return this.entityData.get(SYNCHED_COUNTDOWN_SECONDS);
    }

    public boolean isRedstoneEnabled() {
        return redstoneEnabled;
    }

    public void setCountdownSeconds(int seconds) {
        if (isArmed()) return;
        this.countdownSeconds = Mth.clamp(seconds, MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        this.entityData.set(SYNCHED_COUNTDOWN_SECONDS, this.countdownSeconds);
    }

    public void toggleRedstoneEnabled() {
        this.redstoneEnabled = !this.redstoneEnabled;
        if (!level().isClientSide) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.BLOCKS, 0.6F, redstoneEnabled ? 1.2F : 0.85F);
        }
    }

    /**
     * 使用 4 位密码与倒计时秒数启动冰冻炸弹。
     */
    public void armWithPin(int seconds, int pin, @Nullable Player player) {
        if (isArmed() || level().isClientSide || detonated) return;
        this.countdownSeconds = Mth.clamp(seconds, MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        this.pinCode = Mth.clamp(pin, 0, 9999);
        this.remainingTicks = this.countdownSeconds * 20;
        this.entityData.set(SYNCHED_COUNTDOWN_SECONDS, this.countdownSeconds);
        this.entityData.set(SYNCHED_REMAINING_TICKS, this.remainingTicks);
        this.entityData.set(SYNCHED_ARMED, true);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, 1.1F, 1.35F);
    }

    /**
     * 尝试使用 4 位密码解除倒计时。
     */
    public boolean tryDisarmWithPin(int pin, @Nullable Player player) {
        if (!isArmed() || level().isClientSide || detonated) return false;
        if (this.pinCode < 0 || this.pinCode == pin) {
            this.entityData.set(SYNCHED_ARMED, false);
            this.remainingTicks = 0;
            this.entityData.set(SYNCHED_REMAINING_TICKS, 0);
            this.pinCode = -1;
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.BLOCKS, 1.05F, 1.1F);
            return true;
        } else {
            this.pinErrorSeq++;
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BASS.value(),
                    SoundSource.BLOCKS, 1.1F, 0.55F);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.VILLAGER_NO,
                    SoundSource.BLOCKS, 0.85F, 0.9F);
            return false;
        }
    }

    /**
     * 立即引爆（供绊线、爆炸殉爆等调用）。
     */
    public void detonateNow() {
        if (detonated || level().isClientSide) return;
        detonated = true;
        this.entityData.set(SYNCHED_ARMED, false);
        this.remainingTicks = 0;
        if (level() instanceof ServerLevel sl) {
            Vec3 center = this.position().add(0.0D, 0.45D, 0.0D);
            this.discard();
            CryoBombBlockEntity.executeDetonation(sl, center);
        }
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source) || level().isClientSide || detonated) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            detonateNow();
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // 未武装时：潜行 + 空手右键安全收回
        if (!isArmed() && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            if (!player.getAbilities().instabuild) {
                ItemStack drop = new ItemStack(ModItems.CRYO_BOMB.get());
                if (!player.getInventory().add(drop)) {
                    spawnAtLocation(drop);
                }
            }
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 1.05F);
            this.discard();
            return InteractionResult.CONSUME;
        }

        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer, this, buf -> buf.writeVarInt(this.getId()));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.isNoGravity()) {
            this.setDeltaMovement(this.getDeltaMovement().add(0.0D, -0.04D, 0.0D));
        }
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.onGround()) {
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.4D, 0.0D, 0.4D));
        }

        if (level().isClientSide || detonated) return;

        // 红石充能检测（未武装且开启红石触发时自动引爆）
        if (!isArmed() && redstoneEnabled && this.tickCount % 4 == 0
                && level().hasNeighborSignal(this.blockPosition())) {
            armWithPin(this.countdownSeconds, 0, null);
            return;
        }

        if (!isArmed()) return;

        remainingTicks--;
        this.entityData.set(SYNCHED_REMAINING_TICKS, Math.max(0, remainingTicks));

        int interval = remainingTicks > 100 ? 20 : (remainingTicks > 40 ? 10 : 4);
        if (remainingTicks > 0 && remainingTicks % interval == 0) {
            float pitch = remainingTicks > 100 ? 1.0F : (remainingTicks > 40 ? 1.4F : 1.85F);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.BLOCKS, 1.2F, pitch);
            if (level() instanceof ServerLevel sl) {
                int count = remainingTicks <= 40 ? 12 : 5;
                sl.sendParticles(ParticleTypes.SNOWFLAKE,
                        getX(), getY() + 0.75, getZ(),
                        count, 0.35, 0.25, 0.35, 0.04);
                if (remainingTicks <= 40) {
                    sl.sendParticles(ParticleTypes.CLOUD,
                            getX(), getY() + 0.6, getZ(),
                            6, 0.4, 0.2, 0.4, 0.03);
                }
            }
        }

        if (remainingTicks <= 0) {
            detonateNow();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("CountdownSeconds")) {
            countdownSeconds = Mth.clamp(tag.getInt("CountdownSeconds"), MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
            entityData.set(SYNCHED_COUNTDOWN_SECONDS, countdownSeconds);
        }
        boolean armed = tag.getBoolean("Armed");
        entityData.set(SYNCHED_ARMED, armed);
        remainingTicks = Math.max(0, tag.getInt("RemainingTicks"));
        entityData.set(SYNCHED_REMAINING_TICKS, remainingTicks);
        redstoneEnabled = !tag.contains("RedstoneEnabled") || tag.getBoolean("RedstoneEnabled");
        pinCode = tag.contains("PinCode") ? tag.getInt("PinCode") : -1;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("CountdownSeconds", countdownSeconds);
        tag.putBoolean("Armed", isArmed());
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putBoolean("RedstoneEnabled", redstoneEnabled);
        if (pinCode >= 0) {
            tag.putInt("PinCode", pinCode);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.fib_mod.cryo_bomb");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new CryoBombMenu(id, inv, this, this.containerData);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
