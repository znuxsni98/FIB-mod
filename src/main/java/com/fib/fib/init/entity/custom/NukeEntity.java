package com.fib.fib.init.entity.custom;

import java.util.UUID;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.miscellaneous.nuke.NukeExplosion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 核武器实体。
 *
 * <p>从爆心上方 400 格自由下落（受重力与空气阻力），
 * 当与目标的垂直距离 ≤ 10 格时起爆。</p>
 *
 * <p>为了防止服务器因为「核弹所在区块没人加载」而永远不落，
 * 实体在存活期间会持有目标区块的强加载票据。</p>
 */
public class NukeEntity extends Entity implements GeoEntity {

    /** 目标爆心 XZ。 */
    private static final EntityDataAccessor<BlockPos> DATA_TARGET =
            SynchedEntityData.defineId(NukeEntity.class, EntityDataSerializers.BLOCK_POS);

    /** 下落到「距目标多少格」时触发爆炸（判定余量，不是爆炸高度）。 */
    public static final double DETONATE_HEIGHT = 10.0D;

    /** 爆炸高度上限（相对地表）。 */
    public static final int MAX_BLAST_HEIGHT = 320;

    /** 是否为「惰性」核弹：悬停展示模型、永不爆炸（调试观察模型用）。 */
    private static final EntityDataAccessor<Boolean> DATA_INERT =
            SynchedEntityData.defineId(NukeEntity.class, EntityDataSerializers.BOOLEAN);

    /** 下落终端速度（格/tick）。 */
    private static final double TERMINAL_VELOCITY = 1.2D;
    /** 最大存活时间（防止卡住：400 格 / 1.2 格每 tick ≈ 333 tick，给到 1200 tick 足够）。 */
    private static final int MAX_LIFETIME = 1200;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** 强加载票据是否已经申请。 */
    private boolean ticketHeld;
    /** 发起核爆的玩家（可为 null，例如指令/装置触发）。 */
    private ServerPlayer owner;
    /** 发起核爆玩家的 UUID（持久化到 NBT，重启/跨维度后延迟解析）。 */
    private UUID ownerUUID;

    /**
     * 爆炸高度：相对目标地表的格数。
     *
     * <p>0 表示正好贴地起爆；由滚轮设定（0~320）。</p>
     *
     * <p>注意与 {@link #DETONATE_HEIGHT} 的区别：后者是「核弹下落到距目标这么近时触发」的
     * 判定余量（固定 10 格），不是爆炸高度。早期版本把两者混用，
     * 导致 {@code setDetonateOffset(400)} 被算成「在地表上方 390 格爆炸」。</p>
     */
    private int blastHeight = 0;

    public NukeEntity(EntityType<? extends NukeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        this.setNoGravity(false);
    }

    public NukeEntity(ServerLevel level, BlockPos target, ServerPlayer owner) {
        this(ModEntities.NUKE.get(), level);
        this.setTarget(target);
        this.owner = owner;
        this.ownerUUID = owner != null ? owner.getUUID() : null;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TARGET, BlockPos.ZERO);
        this.entityData.define(DATA_INERT, false);
    }

    public BlockPos getTarget() {
        return this.entityData.get(DATA_TARGET);
    }

    public void setTarget(BlockPos pos) {
        this.entityData.set(DATA_TARGET, pos);
    }

    /** 惰性核弹：只展示模型，不下落、不爆炸。 */
    public boolean isInert() {
        return this.entityData.get(DATA_INERT);
    }

    public void setInert(boolean inert) {
        this.entityData.set(DATA_INERT, inert);
    }

    /**
     * 设置「距地表多少格起爆」。
     *
     * <p>{@code offset} 是生成点（400 格）到起爆点的距离；减掉基础余量
     * {@link #DETONATE_HEIGHT} 后就是真正的爆炸高度。</p>
     */
    public void setBlastHeight(int height) {
        this.blastHeight = Math.max(0, Math.min(MAX_BLAST_HEIGHT, height));
    }

    public int getBlastHeight() {
        return this.blastHeight;
    }

    // ==================================================================
    // 生命周期
    // ==================================================================

    @Override
    public void tick() {
        super.tick();

        if (this.level().isClientSide) {
            // 惰性核弹是纯展示用的，别在它周围一直喷烟冒火
            if (!this.isInert()) {
                spawnClientTrail();
            }
            return;
        }

        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        // ---------- 惰性核弹：悬停展示模型 ----------
        //
        // 必须放在强加载之前！
        //
        // 旧实现先申请 5×5 区块的 level-2 强加载票据（addRegionTicket(..., 31, ...)
        // → 票据等级 33-31 = 2，也就是「实体 tick」级），再判断 isInert()。
        // 于是每用 /fibnuke inert 生成一颗调试核弹，服务端就要**同步**加载/生成
        // 周围 25 个区块——这正是「生成调试核弹时卡顿」的真正原因，
        // 和爆炸扫描（BlockEditQueue）毫无关系：调试核弹从不爆炸。
        //
        // 而且惰性核弹永远不会 detonate()，票据也就永远不释放，
        // 生成几颗之后整个世界就被这些强制加载区块拖住了。
        if (this.isInert()) {
            // 固定在原点不动，缓慢自转方便观察模型四周
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            this.setYRot(this.getYRot() + 0.5F);
            // 每隔一段时间给个提示，免得以为卡住了
            if (this.tickCount % 200 == 0) {
                for (ServerPlayer p : level.players()) {
                    if (p.distanceToSqr(this) < 64.0D * 64.0D) {
                        p.displayClientMessage(
                                net.minecraft.network.chat.Component.literal(
                                        "[FIB] 惰性核弹（不爆炸）· 用 /kill 或 /fibnuke inert off 清除"),
                                true);
                    }
                }
            }
            return;
        }

        // 强加载目标区块（只有真正会爆炸的核弹才需要）
        if (!this.ticketHeld) {
            this.ticketHeld = true;
            NukeExplosion.forceLoad(level, this.getTarget());
        }

        // 重力下落（自带空气阻力，避免像铁砧一样瞬间砸下来）
        Vec3 motion = this.getDeltaMovement();
        double vy = Math.max(-TERMINAL_VELOCITY, motion.y - 0.04D);
        this.setDeltaMovement(motion.x * 0.98D, vy, motion.z * 0.98D);
        this.move(MoverType.SELF, this.getDeltaMovement());

        // 拖尾烟与呼啸声全部交给客户端（见 spawnClientTrail）。
        //
        // 旧实现每 4 tick 在服务端调一次 level.playSound(...)，会向 16 格内
        // 每个玩家各广播一个音效包；400 格高空下落约 330 tick，即 80 多次广播，
        // 而且 sendParticles 与客户端拖尾是重复的。现在服务端一个包都不发。

        // 起爆判定：与目标的垂直距离 ≤ 10 格
        BlockPos target = this.getTarget();
        double targetY = target.getY() + 1.0D;
        if (this.getY() <= targetY + DETONATE_HEIGHT + this.blastHeight) {
            detonate(level, target);
            return;
        }

        // 兜底：万一目标区块刚好没加载或被卸载，超时也能起爆
        if (this.tickCount > MAX_LIFETIME) {
            FIBMod.LOGGER.warn("[FIBMod] 核弹超时，强制在当前位置起爆 @ {}", this.blockPosition());
            detonate(level, this.blockPosition());
        }
    }

    private void detonate(ServerLevel level, BlockPos target) {
        // 爆心 = 目标地表上方 blastHeight 格（0 就是贴地）
        Vec3 center = new Vec3(target.getX() + 0.5D,
                target.getY() + 1.0D + this.blastHeight, target.getZ() + 0.5D);
        NukeExplosion.detonate(level, center, resolveOwner(level));
        // 不在这里释放票据：下面的 discard() 会触发 remove()，
        // remove() 里已经释放过一次；这里再释放就会**双释放**，
        // 在引用计数下会把计数减到负数、误拆别的核弹的票据。
        this.discard();
    }

    /**
     * 延迟解析发起核爆的玩家：优先复用缓存引用，若已失效或从存档恢复则按 {@link #ownerUUID} 查询。
     */
    private ServerPlayer resolveOwner(ServerLevel level) {
        if (this.owner != null && !this.owner.isRemoved()) {
            return this.owner;
        }
        if (this.ownerUUID != null) {
            var player = level.getPlayerByUUID(this.ownerUUID);
            if (player instanceof ServerPlayer sp) {
                this.owner = sp;
                return sp;
            }
        }
        return null;
    }

    /**
     * 客户端拖尾：烟 + 火。
     *
     * <p>改到客户端做有两点好处：服务端不必每 4 tick 给所有玩家广播粒子包；
     * 而且能按与本地玩家的距离自动降级，远到看不见时直接不画。</p>
     */
    private void spawnClientTrail() {
        var level = this.level();
        // 160 格外没必要再画（粒子在屏幕上也就一两个像素）
        if (level.getNearestPlayer(this, 160.0D) == null) {
            return;
        }
        for (int i = 0; i < 3; i++) {
            level.addParticle(ParticleTypes.LARGE_SMOKE,
                    this.getX() + (this.random.nextDouble() - 0.5D) * 2.0D,
                    this.getY() + 1.0D + (this.random.nextDouble() - 0.5D) * 2.0D,
                    this.getZ() + (this.random.nextDouble() - 0.5D) * 2.0D,
                    0.0D, 0.05D, 0.0D);
        }
        if (this.tickCount % 3 == 0) {
            level.addParticle(ParticleTypes.FLAME,
                    this.getX(), this.getY() + 0.5D, this.getZ(),
                    0.0D, -0.1D, 0.0D);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        // 只有**真正申请过**票据的核弹才释放。
        //
        // 之前是无条件调用 releaseForceLoad：惰性调试核弹（isInert）从不申请票据
        // （ticketHeld 恒为 false），但 remove 时也会去释放，
        // 结果把「附近另一颗真核弹」的票据多减一次（引用计数下会出错），
        // 那颗核弹就可能掉出加载范围。
        if (this.ticketHeld && !this.level().isClientSide
                && this.level() instanceof ServerLevel level) {
            NukeExplosion.releaseForceLoad(level, this.getTarget());
            this.ticketHeld = false;
        }
        super.remove(reason);
    }

    // ==================================================================
    // 杂项
    // ==================================================================

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Target", net.minecraft.nbt.NbtUtils.writeBlockPos(this.getTarget()));
        tag.putInt("BlastHeight", this.blastHeight);
        tag.putBoolean("Inert", this.isInert());
        if (this.ownerUUID != null) {
            tag.putUUID("OwnerUUID", this.ownerUUID);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Target")) {
            this.setTarget(net.minecraft.nbt.NbtUtils.readBlockPos(tag.getCompound("Target")));
        }
        if (tag.contains("BlastHeight")) {
            this.blastHeight = Math.max(0, Math.min(MAX_BLAST_HEIGHT, tag.getInt("BlastHeight")));
        }
        if (tag.contains("Inert")) {
            this.setInert(tag.getBoolean("Inert"));
        }
        if (tag.hasUUID("OwnerUUID")) {
            this.ownerUUID = tag.getUUID("OwnerUUID");
        }
    }

    // ==================================================================
    // GeckoLib
    // ==================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 下落期间循环播放 fall 动画（由 Blockbench 里导出的 experimental_nuclear_weapons.animation.json 提供）
        controllers.add(new AnimationController<>(this, "fall", 0,
                event -> event.setAndContinue(RawAnimation.begin().thenLoop("fall"))));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
