package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.miscellaneous.turret.TurretAggro;
import com.fib.fib.miscellaneous.turret.TurretAmmoType;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretSmartChip;
import com.fib.fib.miscellaneous.turret.TurretBallistics;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.items.ItemStackHandler;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/**
 * 模块化炮塔实体。
 *
 * <h2>结构</h2>
 * <pre>
 *   底盘（不动） → 旋转平台（偏航） → 炮塔（俯仰） → 五选一的武器分支
 * </pre>
 * <p>实体自身的 yaw 只表示「底座摆位」，<b>不参与瞄准</b> —— 否则三脚架会跟着转。
 * 真正的瞄准全部由骨骼 {@code 旋转平台} / {@code 炮塔} 承担，见 {@code TurretModel}。</p>
 *
 * <h2>为什么不申请区块强加载</h2>
 * <p>见规格 §9.10 与项目踩坑记录：{@code addRegionTicket} 的 level 参数是反的，
 * 传 31 会同步生成 25 个区块、肉眼可见卡顿。炮塔是玩家防线，
 * 玩家不在场时本来也不该工作，所以<b>完全不申请票据</b>。</p>
 *
 * <h2>Create 工程师护目镜</h2>
 * <p>实现 {@code IHaveGoggleInformation}，戴上护目镜看炮塔就会显示
 * 电量 / 弹药 / 状态 / 目标。Create 会自己判断玩家戴没戴，
 * 我们只要把内容填进列表即可。</p>
 */
public class ModularTurretEntity extends Entity implements GeoEntity,
        com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {

    // ==================================================================
    // 同步数据
    // ==================================================================

    private static final EntityDataAccessor<Float> DATA_AIM_YAW =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_AIM_PITCH =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_WEAPON =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SPIN =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEAT =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ENERGY =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);
    /** 血量比例 0~1（客户端画血条用）。 */
    private static final EntityDataAccessor<Float> DATA_HEALTH =
            SynchedEntityData.defineId(ModularTurretEntity.class, EntityDataSerializers.FLOAT);

    // ==================================================================
    // 常量
    // ==================================================================

    /** 转向限速（度 / tick）。 */
    private static final float YAW_SPEED = 6.0F;
    private static final float PITCH_SPEED = 6.0F;

    /** 每次开火消耗的电量（FE）。 */
    private static final int ENERGY_PER_SHOT = 20;
    /** 电池容量。 */
    public static final int ENERGY_CAPACITY = 200_000;
    /** 最大充能速率。 */
    public static final int ENERGY_RECEIVE = 2_000;

    /** 放下炮塔时自带的初始电量（够打一会儿，避免「刚放就是坏的」错觉）。 */
    public static final int INITIAL_ENERGY = 20_000;

    /** 取电扫描半径（格）。范围内任意方块实体的 FE 都能被拉过来。 */
    private static final int POWER_SCAN_RADIUS = 4;

    /** 基础血量（作者指定 60）。 */
    public static final float MAX_HEALTH = 60.0F;
    /** 装甲槽有物品时的额外血量。 */
    public static final float ARMOR_BONUS_HEALTH = 150.0F;
    /** 装甲减伤倍率（受到伤害 ÷ 此值）。 */
    public static final float ARMOR_MULTIPLIER = 1.6F;
    /** 受击无敌帧（tick）。10 tick = 0.5 s，避免爆炸多段伤害秒杀。 */
    private static final int HURT_INVULNERABLE_TICKS = 10;

    /**
     * 待机时的扇形检测间隔（tick）。
     *
     * <p>5 tick = 0.25 秒，既保证及时响应，又不会每 tick 做 AABB 查询。</p>
     */
    private static final int SECTOR_POLL_TICKS = 5;

    /** 过热冷却速度（每秒回落量，百分比）。 */
    private static final float HEAT_COOL_PER_TICK = 0.6F;

    /** 加特林自旋角速度（度 / tick），仅在开火时累加。 */
    private static final float SPIN_SPEED = 18.0F;

    /**
     * 容器槽位布局。
     *
     * <pre>
     *   0=武器  1=智能  2=模块A  3=模块B  4=装甲  5=弹种
     *   6..17 = 弹药 3×4
     * </pre>
     *
     * <p>弹种槽复用现有容器、不新建物品：直接放 TACZ 的子弹改造附件
     * （{@code ammo_mod_fmj/hp/i/he}）。见 {@link TurretAmmoType}。</p>
     */
    public static final int SLOT_WEAPON = 0;
    public static final int SLOT_SMART = 1;
    public static final int SLOT_MODULE_A = 2;
    public static final int SLOT_MODULE_B = 3;
    public static final int SLOT_ARMOR = 4;
    /** 弹种槽：放 TACZ 弹药改造附件。 */
    public static final int SLOT_AMMO_MOD = 5;
    public static final int SLOT_AMMO_START = 6;
    public static final int SLOT_AMMO_COUNT = 12;
    public static final int INVENTORY_SIZE = 18;

    // ==================================================================
    // 运行时字段
    // ==================================================================

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** 17 槽容器。 */
    private final ItemStackHandler inventory = new ItemStackHandler(INVENTORY_SIZE) {
        @Override
        protected void onContentsChanged(int slot) {
            if (slot == SLOT_WEAPON) {
                refreshWeaponFromSlot();
            }
        }
    };

    /**
     * 自带电池（不占槽）。
     *
     * <h3>⚠ maxExtract 必须 &gt; 0</h3>
     * <p>{@code new EnergyStorage(capacity, maxReceive, maxExtract, energy)} 的
     * <b>第三个参数</b>是 {@code maxExtract}。它写成 0 会连锁导致：</p>
     * <pre>
     *   canExtract()   → maxExtract &lt;= 0 → false
     *   extractEnergy()→ 第一行 if(!canExtract()) return 0;   ← 永远返回 0
     * </pre>
     * <p>于是开火时的 {@code extractEnergy(ENERGY_PER_SHOT, true) < ENERGY_PER_SHOT}
     * 恒成立 → 每 tick 都跳到 {@code COOLDOWN} → <b>炮塔永远不开火</b>。</p>
     *
     * <p>这个坑在核弹项目里已经踩过一次（见交接文档「能量存储」），这里又踩了一次。
     * 取 {@link #ENERGY_RECEIVE} 同量级即可，反正外部不会真的来抽电
     * （{@code TurretEnergyCapability} 对外包了一层 {@code canExtract=false} 的包装）。</p>
     */
    private final EnergyStorage energy =
            new EnergyStorage(ENERGY_CAPACITY, ENERGY_RECEIVE, ENERGY_RECEIVE, 0);

    /** 服务端权威的瞄准角（pitch 语义：正 = 向下）。 */
    private float aimYaw;
    private float aimPitch;

    /** 待机扫视。 */
    private int sweepTimer;
    private float sweepTargetYaw;

    /** 开火节流。 */
    private int fireCooldown;
    /** 过热值 0~100。 */
    private float heat;
    /** 加特林自旋角（度）。 */
    private float spinAngle;

    /** 当前目标。 */
    private LivingEntity target;

    /**
     * 放置这座炮塔的玩家。
     *
     * <p>智能芯片用它做「正在攻击我的玩家」优先级判定（设计稿 §5.4）。
     * 客户端不可用，只在服务端赋值。</p>
     */
    private Player owner;

    /** 当前血量（服务端权威）。 */
    private float health = MAX_HEALTH;
    /** 上次受击的 gameTime，用于无敌帧。 */
    private long lastHurtTick = -1000L;

    /** 上次刷新武器时读到的槽位武器 id。 */
    private TurretWeaponId weaponId = TurretWeaponId.RIFLE;
    /** 是否真的有武器（槽位里放着枪）。 */
    private boolean hasWeapon;

    public ModularTurretEntity(EntityType<? extends ModularTurretEntity> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        this.setNoGravity(true);
    }

    public ModularTurretEntity(Level level, BlockPos pos, float baseYaw) {
        this(ModEntities.MODULAR_TURRET.get(), level);
        this.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        this.setYRot(baseYaw);
        this.yRotO = baseYaw;
        this.aimYaw = baseYaw;
    }

    // ==================================================================
    // 同步数据实现
    // ==================================================================

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_AIM_YAW, 0.0F);
        this.entityData.define(DATA_AIM_PITCH, 0.0F);
        this.entityData.define(DATA_STATE, TurretState.OFFLINE.ordinal());
        this.entityData.define(DATA_WEAPON, 0);
        this.entityData.define(DATA_SPIN, 0.0F);
        this.entityData.define(DATA_HEAT, 0.0F);
        this.entityData.define(DATA_ENERGY, 0.0F);
        this.entityData.define(DATA_HEALTH, 1.0F);
    }

    public float getAimYaw() {
        return this.entityData.get(DATA_AIM_YAW);
    }

    public float getAimPitch() {
        return this.entityData.get(DATA_AIM_PITCH);
    }

    /**
     * 渲染层平滑跟随（<b>不依赖任何时钟</b>）。
     *
     * <h3>为什么放弃"tickCount + partialTick"那套插值</h3>
     * <p>之前用 {@code (tickCount - 变化时刻 + partialTick)} 算插值进度，
     * 有两个不可靠的输入：</p>
     * <ul>
     *   <li>{@code tickCount} 是<b>客户端本地</b>的，与产生 {@code aimYaw} 的服务端不同步；</li>
     *   <li>网络包<b>成批到达</b>（一次 tick 收 0 个或 2+ 个），
     *       于是 {@code elapsed} 时大时小，渲染角度会在 prev/target 之间来回跳 ——
     *       这就是"偶然抖一下"的来源。</li>
     * </ul>
     *
     * <h3>现在的做法</h3>
     * <p>每帧朝目标<b>固定比例</b>靠近（指数平滑）。不读时钟、不看包时序，
     * 只要目标静止就必然收敛，目标移动就平滑跟随，<b>结构上不可能抖</b>。</p>
     * <p>代价是约 2~4 帧的视觉滞后（{@link #SMOOTH_FACTOR}=0.5 时约 67ms），
     * 而炮塔转速只有 6°/tick，折算滞后不到 8°，肉眼不可辨。</p>
     */
    public float getAimYawInterpolated(float partialTick) {
        float target = getAimYaw();
        if (!this.smoothInit) {
            // 首帧直接对齐，避免从 0 滑向目标（会看到"甩一下"）
            this.smoothYaw = target;
            this.smoothPitch = getAimPitch();
            this.smoothInit = true;
            return target;
        }
        this.smoothYaw = Mth.rotLerp(SMOOTH_FACTOR, this.smoothYaw, target);
        return this.smoothYaw;
    }

    /** 带平滑跟随的俯仰角（同上）。 */
    public float getAimPitchInterpolated(float partialTick) {
        float target = getAimPitch();
        if (!this.smoothInit) {
            return target;
        }
        this.smoothPitch = Mth.lerp(SMOOTH_FACTOR, this.smoothPitch, target);
        return this.smoothPitch;
    }

    /** 每帧朝目标靠近的比例。0.5 ≈ 4 帧（67ms）收敛。 */
    private static final float SMOOTH_FACTOR = 0.5F;

    /** 平滑跟随的当前值（仅客户端渲染用）。 */
    private float smoothYaw;
    private float smoothPitch;
    private boolean smoothInit;

    public TurretState getState() {
        return TurretState.byOrdinal(this.entityData.get(DATA_STATE));
    }

    /**
     * 当前装备的武器。
     *
     * <p>解码 {@link #DATA_WEAPON}：{@code 0} = 没装，{@code n} = 第 {@code n-1} 把。</p>
     */
    public TurretWeaponId getWeaponId() {
        int raw = this.entityData.get(DATA_WEAPON);
        return TurretWeaponId.byOrdinal(raw - 1);
    }

    public float getSpinAngle() {
        return this.entityData.get(DATA_SPIN);
    }

    public float getHeat() {
        return this.entityData.get(DATA_HEAT);
    }

    public float getEnergyRatio() {
        return this.entityData.get(DATA_ENERGY);
    }

    /** 血量比例 0~1（客户端 HUD 用）。 */
    public float getHealthRatio() {
        return this.entityData.get(DATA_HEALTH);
    }

    public ItemStackHandler getInventory() {
        return this.inventory;
    }

    /**
     * 武器槽里是否真的装了武器（客户端可用）。
     *
     * <p>客户端拿不到 {@code ItemStackHandler}，所以一律从同步值
     * {@link #DATA_WEAPON} 推断：{@code 0} 就是没装。
     * 服务端写入见 {@link #refreshWeaponFromSlot()}。</p>
     */
    /** 设置放置者（服务端调用）。 */
    public void setOwner(net.minecraft.world.entity.player.Player player) {
        this.owner = player;
    }

    /** 放置者（可能为 null，例如被 /summon 出来）。 */
    public net.minecraft.world.entity.player.Player getOwner() {
        return this.owner;
    }

    public boolean hasWeaponInSlot() {
        return this.entityData.get(DATA_WEAPON) > 0;
    }

    public EnergyStorage getEnergyStorage() {
        return this.energy;
    }

    private void setState(TurretState state) {
        this.entityData.set(DATA_STATE, state.ordinal());
    }

    // ==================================================================
    // 主循环
    // ==================================================================

    @Override
    public void tick() {
        super.tick();

        if (this.level().isClientSide) {
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        // 过热回落
        if (this.heat > 0.0F) {
            this.heat = Math.max(0.0F, this.heat - HEAT_COOL_PER_TICK);
        }

        // 加特林自旋：只在 ENGAGE 且是加特林时累加
        if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.GATLING) {
            this.spinAngle = (this.spinAngle + SPIN_SPEED) % 360.0F;
            this.entityData.set(DATA_SPIN, this.spinAngle);
        }

        if (this.fireCooldown > 0) {
            this.fireCooldown--;
        }

        // 每 10 tick 尝试从周围的供能方块取电
        if (this.tickCount % 10 == 0) {
            drawPowerFromNeighbors(level);
        }

        // 每 100 tick 清理过期火力租约，避免全局表长期累积
        if (this.tickCount % 100 == 0) {
            TurretFireLease.prune(level);
        }

        // 每 10 tick 驱动一次「敌人还手」逻辑：
        // 被本塔打中的怪物会朝这边走过来，贴近后咬一口。
        // 原版 AI 无法锁定 Entity（只认 LivingEntity），所以绕开 AI 目标层，
        // 直接操控导航与伤害 —— 详见 TurretAggro 类注释。
        if (this.tickCount % 10 == 0) {
            TurretAggro.tick(this, level, 2.5D);
        }

        // 同步电池比例给客户端（HUD / 指示灯用）
        this.entityData.set(DATA_ENERGY, (float) this.energy.getEnergyStored() / ENERGY_CAPACITY);
        // 同步血量比例
        this.entityData.set(DATA_HEALTH, Mth.clamp(this.health / maxHealth(), 0.0F, 1.0F));

        // 没有武器 / 没电 → OFFLINE，什么都不做
        if (!hasWeaponInSlot() || this.energy.getEnergyStored() <= 0) {
            this.target = null;
            setState(TurretState.OFFLINE);
            return;
        }

        TurretWeaponId weapon = this.weaponId;

        // ---------- 目标有效性 ----------
        if (this.target != null && !isTargetValid(this.target, weapon)) {
            // 目标失效 → 立刻释放火力租约，让别的塔接手（设计稿的"交接"）
            TurretFireLease.release(this.getUUID(), this.target);
            this.target = null;
        }

        // ---------- 无目标：待机扫视（低频检测） ----------
        if (this.target == null) {
            tickIdleSweep(level, weapon);
            return;
        }

        // ---------- 有目标：跟踪 / 瞄准 / 开火 ----------
        tickCombat(level, weapon, this.target);
    }

    /**
     * 从周围的供能方块取电。
     *
     * <p>为什么需要这段：RTG / 太阳能板的 {@code pushEnergy()} 都是
     * 「取相邻的 **BlockEntity** 的能力」，够不到实体。
     * 炮塔是实体不是方块，所以必须由炮塔<b>主动去拉</b>。</p>
     *
     * <p>扫描 {@link #POWER_SCAN_RADIUS} 格内的方块实体，取它们的
     * {@code ForgeCapabilities.ENERGY}，每 10 tick 拉一次，
     * 单次上限 {@link #ENERGY_RECEIVE}。</p>
     */
    private void drawPowerFromNeighbors(ServerLevel level) {
        if (this.energy.getEnergyStored() >= ENERGY_CAPACITY) {
            return;
        }
        BlockPos center = this.blockPosition();
        int r = POWER_SCAN_RADIUS;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (this.energy.getEnergyStored() >= ENERGY_CAPACITY) {
                return;
            }
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                continue;
            }
            be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ENERGY,
                    null).ifPresent(src -> {
                if (!src.canExtract() || src.getEnergyStored() <= 0) {
                    return;
                }
                int want = Math.min(ENERGY_RECEIVE, ENERGY_CAPACITY - this.energy.getEnergyStored());
                int got = src.extractEnergy(want, true);
                if (got <= 0) {
                    return;
                }
                int accepted = this.energy.receiveEnergy(got, false);
                if (accepted > 0) {
                    src.extractEnergy(accepted, false);
                }
            });
        }
    }

    /**
     * 待机随机扫视。
     *
     * <h3>为什么不能「只在转到位那一刻」检测</h3>
     * <p>旧实现只在 {@code |sweepTargetYaw - aimYaw| < 1°} 的那一 tick 做扇形检测。
     * 问题是：<b>那一 tick 可能恰好被跳过</b>——</p>
     * <ul>
     *   <li>转向被限速，误差可能直接从 1.2° 跨到 -4.8°，永远不等于「< 1°」；</li>
     *   <li>目标恰好在那一 tick 移动出了视锥；</li>
     *   <li>扫视目标角每 2~5 秒重抽一次，重置时立刻就不再「到位」。</li>
     * </ul>
     * <p>结果就是<b>炮塔永远发现不了目标，一直待机</b> —— 这是「不能开火」的主因之一。</p>
     *
     * <p>现在改为<b>每 {@link #SECTOR_POLL_TICKS} tick 无条件检测一次</b>。
     * 开销可控（一次 AABB 查询），而可靠性大幅提升。</p>
     */
    private void tickIdleSweep(ServerLevel level, TurretWeaponId weapon) {
        setState(TurretState.IDLE);

        if (this.sweepTimer <= 0) {
            // 挑一个新朝向：在 ±90° 内随机
            float delta = (this.random.nextFloat() * 2.0F - 1.0F) * 90.0F;
            this.sweepTargetYaw = this.aimYaw + delta;
            this.sweepTimer = 40 + this.random.nextInt(60);   // 2~5 s
        }
        this.sweepTimer--;

        // 限速转向（用吸附版，避免在目标角附近抖动）
        this.aimYaw = snapOrApproachAngle(this.aimYaw, this.sweepTargetYaw, effectiveYawSpeed());
        // 待机时缓慢回正俯仰
        this.aimPitch = snapOrApproach(this.aimPitch, 0.0F, effectiveYawSpeed());
        pushAimToClient();

        // 定期检测：不再依赖「恰好到位」
        if (this.tickCount % SECTOR_POLL_TICKS == 0) {
            LivingEntity found = findTargetInSector(level, weapon);
            if (found != null) {
                this.target = found;
                // 立刻打断扫视
                this.sweepTimer = 0;
            }
        }
    }

    /** 跟踪 / 瞄准 / 开火。 */
    private void tickCombat(ServerLevel level, TurretWeaponId weapon, LivingEntity target) {
        // 距离用「炮口 → 目标眼睛」，与真正的射击路径一致。
        // 之前用 position()（脚部）算距离，和眼睛位置差了 1 格多，
        // 近距离会出现「判定在射程内但射线其实打不到」的偏差。
        Vec3 muzzle = muzzlePosition();
        double dist = muzzle.distanceTo(target.getEyePosition());

        // 算瞄准点。
        // 有智能芯片：用真实的弹速做两轮迭代提前量 + 瞄弱点（头部）；
        // 没有芯片：直接瞄眼睛，不打提前量。
        Vec3 aimPoint;
        if (hasSmartModule()) {
            double bulletSpeed = TurretSmartChip.bulletSpeedOf(weapon);
            aimPoint = TurretSmartChip.predictAimPoint(target, muzzle, bulletSpeed);
            // 弱点瞄准：静止目标瞄头部更划算；移动目标仍用提前量（否则会打空）
            if (target.getDeltaMovement().lengthSqr() < 0.02D) {
                aimPoint = TurretSmartChip.weakPointOf(target);
            }
        } else {
            aimPoint = target.getEyePosition();
        }

        float wantYaw = yawTo(aimPoint);
        float wantPitch = weapon.clampPitchSafe(pitchTo(aimPoint));

        // 限速转向。
        //
        // 关键：转速必须**自适应**。转向限速 6°/tick 意味着每 tick 最多走 6°，
        // 而远处的角度容差只有 1~2°（1.5 格线性误差 / 40 格 ≈ 2.15°）。
        // 固定 6° 会让 aimYaw 在目标两侧来回跨过 6°，永远落不进容差窗口，
        // 表现为「炮塔一直抖、就是不开火」。
        //
        // 解法：误差小于 SNAP_DEG 时直接吸附到目标角（相当于对准的最后一步），
        // 误差大时才做限速逼近。这样既不抖，也不会一帧瞬移一大截。
        this.aimYaw = snapOrApproachAngle(this.aimYaw, wantYaw, effectiveYawSpeed());
        this.aimPitch = snapOrApproach(this.aimPitch, wantPitch, effectiveYawSpeed());
        pushAimToClient();

        // 「对准」判定基于**实际炮口方向**，而不是 wantYaw 与 aimYaw 的差：
        // 俯仰被限位夹住时 wantPitch 永远追不上，用 wantPitch 比较会一直算「没对准」。
        boolean aligned = isAlignedTo(aimPoint);

        // 距离判定
        if (dist > weapon.damageRange || dist < weapon.minRange) {
            setState(TurretState.TRACK);
            return;
        }
        if (!aligned) {
            setState(TurretState.AIM);
            return;
        }
        // 【视线判定】炮口到目标之间有实心方块 → 只跟踪不开火。
        //
        // 之前只靠 TurretBallistics 内部做遮挡检查，那是"打出去才发现打不中"：
        // 既浪费弹药，观感也很蠢（对着墙狂扫）。
        // 这里提前拦住，状态保持 TRACK（看得见、打不到）。
        if (!hasClearShot(level, aimPoint)) {
            setState(TurretState.TRACK);
            return;
        }
        if (this.heat >= maxHeat()) {
            setState(TurretState.COOLDOWN);
            return;
        }

        // 【火力租约】有智能芯片的塔之间协调，避免十台塔同时打同一只。
        //
        // 没装芯片 → 不参与协调，各打各的（也符合"模块化"的代价设计）。
        // 装了芯片 → 先申请租约；被别人租走就放弃这个目标（去扫别的）。
        if (hasSmartModule()) {
            int leaseTicks = Math.max(20, shotsInterval(weapon) * 3);
            if (!TurretFireLease.tryAcquire(level, this.getUUID(), target, leaseTicks)) {
                // 别人在打：保持预瞄（AIM）但不消耗弹药
                setState(TurretState.AIM);
                return;
            }
        }

        setState(TurretState.ENGAGE);
        tryFire(level, weapon, target);
    }

    /**
     * 炮口到瞄准点之间是否畅通（<b>玻璃不算墙</b>）。
     *
     * <h3>为什么不能用一次 {@code level.clip()} 判定</h3>
     * <p>{@code ClipContext.Block.COLLIDER} 会把玻璃也算成"挡住"，
     * 于是隔着玻璃窗就无法开火——但玻璃本来就该被打碎，不该当掩体。</p>
     *
     * <h3>做法</h3>
     * <p>先做一次 clip 拿到"第一个挡路的方块"：</p>
     * <ul>
     *   <li>没打到东西 → 畅通</li>
     *   <li>打到的是玻璃 → <b>不算阻挡</b>，从玻璃后方继续往下检测，
     *       直到打中非玻璃方块或到达目标</li>
     *   <li>打到非玻璃方块 → 被挡住</li>
     * </ul>
     * <p>循环上限 {@link #MAX_GLASS_LAYERS}，防止一整排玻璃造成无限递归。</p>
     */
    private boolean hasClearShot(ServerLevel level, Vec3 aimPoint) {
        Vec3 from = muzzlePosition();
        Vec3 cursor = from;

        for (int i = 0; i <= MAX_GLASS_LAYERS; i++) {
            net.minecraft.world.phys.BlockHitResult hit = level.clip(
                    new net.minecraft.world.level.ClipContext(
                            cursor, aimPoint,
                            net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE,
                            this));

            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                return true;   // 一路畅通
            }
            var state = level.getBlockState(hit.getBlockPos());
            if (!com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state)) {
                return false;  // 撞到真正的墙
            }
            // 是玻璃：跳过它继续往后测（稍微前移，避免同一个面被反复命中）
            Vec3 dir = aimPoint.subtract(cursor).normalize();
            cursor = hit.getLocation().add(dir.scale(0.05D));
        }
        // 玻璃层数超过上限，保守认为被挡
        return false;
    }

    /** 视线最多穿透几层玻璃。 */
    private static final int MAX_GLASS_LAYERS = 8;

    /**
     * 实际炮口是否已经指向该点。
     *
     * <p>用当前 {@code aimYaw/aimPitch} 构造视线向量，与「炮口 → 目标」比较夹角。</p>
     *
     * <h3>容差必须随距离放大，否则永远开不了火</h3>
     * <p>转向限速是 {@link #YAW_SPEED} 度/tick，而判定用的是固定 3°：
     * 目标在动、提前量在变，{@code aimYaw} 每 tick 只能追 6°，
     * 两者差值经常在 3° 附近反复震荡 —— 于是永远判「没对准」，
     * 炮塔就一直停 :AIM 状态不开火。</p>
     *
     * <p>正确做法：把「角度容差」换算成「线性误差」。
     * 目标在 40 格外时，3° 已经偏出 2 格多，本就该允许更大角度；
     * 在 5 格内时 3° 才 0.26 格，反而要求更严。这里取
     * <b>线性误差 ≤ 1.5 格</b>，再换算回角度。</p>
     */
    private boolean isAlignedTo(Vec3 point) {
        Vec3 muzzle = muzzlePosition();
        Vec3 toTarget = point.subtract(muzzle);
        double dist = toTarget.length();
        if (dist < 1e-4D) {
            return true;
        }
        Vec3 forward = viewVector(this.aimPitch, this.aimYaw).normalize();
        double dot = forward.dot(toTarget.scale(1.0D / dist));
        // 允许的线性偏差（格）→ 角度容差
        final double linearTolerance = 1.5D;
        double ratio = Math.min(1.0D, linearTolerance / Math.max(dist, 0.5D));
        double cosTolerance = Math.sqrt(Math.max(0.0D, 1.0D - ratio * ratio));
        return dot >= cosTolerance;
    }

    /**
     * 炮口位置。
     *
     * <p>必须与模型实际姿态一致，否则「瞄准方向」和「打出去的方向」会差一截，
     * 表现为「炮塔明明对着敌人却打不中/打偏」。</p>
     *
     * <p>模型数据（geo 单位 /16 = 格）：</p>
     * <ul>
     *   <li>俯仰轴 {@code 炮塔} pivot Y = 18.875 → <b>1.180 格</b></li>
     *   <li>枪口在俯仰轴前方约 1.455 格（沿 −Z 方向）</li>
     * </ul>
     * <p>所以炮口 = 俯仰轴位置 + 当前瞄准方向 × 力臂。</p>
     */
    private Vec3 muzzlePosition() {
        double axisY = this.getY() + PITCH_AXIS_HEIGHT;
        Vec3 axis = new Vec3(this.getX(), axisY, this.getZ());
        // 沿当前瞄准方向伸出枪管长度，得到真正的枪口
        Vec3 dir = viewVector(this.aimPitch, this.aimYaw).normalize();
        return axis.add(dir.scale(MUZZLE_ARM));
    }

    /** 俯仰轴离地高度（格）：geo pivot 18.875 / 16。 */
    private static final double PITCH_AXIS_HEIGHT = 18.875D / 16.0D;

    /** 枪口沿瞄准方向伸出俯仰轴的力臂（格）：geo 最远 −Z 23.29 / 16 − 轴心。 */
    private static final double MUZZLE_ARM = 1.0D;

    // ==================================================================
    // 开火
    // ==================================================================

    private void tryFire(ServerLevel level, TurretWeaponId weapon, LivingEntity target) {
        if (this.fireCooldown > 0) {
            return;
        }
        // 大威力枪：上一发动画没播完不开第二发（作者要求）
        if (heavyAnimBusy()) {
            return;
        }
        // 电量
        if (this.energy.extractEnergy(ENERGY_PER_SHOT, true) < ENERGY_PER_SHOT) {
            setState(TurretState.COOLDOWN);
            return;
        }
        // 弹药
        if (!consumeAmmo(level)) {
            setState(TurretState.COOLDOWN);
            return;
        }
        this.energy.extractEnergy(ENERGY_PER_SHOT, false);

        // 命中结算（按武器 + 当前弹种）
        TurretAmmoType ammo = getAmmoType();
        TurretBallistics.fire(level, this, weapon, target, ammo);

        // 施加仇恨：谁被我打中，谁就来打我（作者指定「谁打我我就打谁」）
        // 注意：原版 Mob#setTarget 只接受 LivingEntity，炮塔是 Entity，
        // 所以不能走 AI 目标那一层，见 TurretAggro 的类注释。
        TurretAggro.provoke(level, target, this.getUUID());

        // 过热与射速
        this.heat = Math.min(maxHeat(), this.heat + heatPerShot(weapon));
        this.entityData.set(DATA_HEAT, this.heat);
        int interval = shotsInterval(weapon);
        // 高爆弹：TACZ 的 ammo_mod_he 有 rpm ×0.85，即间隔 ÷0.85
        if (ammo.explosive) {
            interval = Math.max(1, Math.round(interval / 0.85F));
        }
        this.fireCooldown = interval;

        // 大威力枪：记下动画起点，并强制从第 0 帧重播，保证「一枪一动画」
        if (weapon == TurretWeaponId.HEAVY) {
            this.heavyAnimStartTick = this.tickCount;
            forcePlayHeavy();
        }

        level.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.NEUTRAL, 1.0F, 1.6F);
    }

    /** 每发产生的过热。 */
    private static float heatPerShot(TurretWeaponId weapon) {
        return switch (weapon) {
            case GATLING -> 1.0F;    // 射速翻倍后下调：净 +0.4/tick，满热约 12 秒（250 发）
            case ROCKET -> 22.0F;
            case HEAVY -> 30.0F;
            case RIFLE -> 3.5F;
            case FLAME -> 0.8F;
        };
    }

    /** 两发之间的间隔（tick）。 */
    private static int shotsInterval(TurretWeaponId weapon) {
        return switch (weapon) {
            case GATLING -> 1;    // 20 发/秒（设计稿 §5「射速 ~20/s」）
            case ROCKET -> 40;
            case HEAVY -> 60;      // 3 秒：等「大威力枪」动画放完
            case RIFLE -> 8;
            case FLAME -> 2;
        };
    }

    /** 调试用：清零过热，避免测试时必须等冷却。 */
    public void clearHeatForDebug() {
        this.heat = 0.0F;
        this.entityData.set(DATA_HEAT, 0.0F);
    }

    // ==================================================================
    // 模块系统（设计稿 §3 / §4 / §6.2 修正项）
    // ==================================================================

    /** 智能槽（四合一模块）是否装了东西。 */
    public boolean hasSmartModule() {
        return com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_SMART))
                == com.fib.fib.miscellaneous.turret.TurretModule.SMART;
    }

    /** 装甲槽是否装了装甲板。 */
    public boolean hasArmorPlate() {
        return com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_ARMOR))
                == com.fib.fib.miscellaneous.turret.TurretModule.ARMOR_PLATE;
    }

    /** 两个通用模块槽里是否有指定模块。 */
    public boolean hasModule(com.fib.fib.miscellaneous.turret.TurretModule m) {
        return com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_MODULE_A)) == m
                || com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_MODULE_B)) == m;
    }

    /**
     * 探测半径的实际倍率（设计稿 §6.2 修正项）。
     *
     * <table border="1">
     *   <caption>修正</caption>
     *   <tr><th>条件</th><th>R_sector</th><th>R_detect</th></tr>
     *   <tr><td>无智能模块</td><td>×0.5</td><td>×0.8</td></tr>
     *   <tr><td>有智能模块</td><td>×1.0</td><td>×1.0</td></tr>
     *   <tr><td>+ 热成像</td><td>×1.25</td><td>×1.25</td></tr>
     * </table>
     */
    public double sectorRadiusMultiplier() {
        double m = hasSmartModule() ? 1.0D : 0.5D;
        if (hasModule(com.fib.fib.miscellaneous.turret.TurretModule.THERMAL)) {
            m *= 1.25D;
        }
        return m;
    }

    public double detectRadiusMultiplier() {
        double m = hasSmartModule() ? 1.0D : 0.8D;
        if (hasModule(com.fib.fib.miscellaneous.turret.TurretModule.THERMAL)) {
            m *= 1.25D;
        }
        return m;
    }

    /**
     * 云台转速倍率（设计稿 §3：装甲 −20%、稳定器 −10%）。
     *
     * <p>转速就是玩家的走位空间：转得慢，绕后就容易。</p>
     */
    public float yawSpeedMultiplier() {
        float m = 1.0F;
        if (hasArmorPlate()) {
            m *= 0.80F;
        }
        if (hasModule(com.fib.fib.miscellaneous.turret.TurretModule.STABILIZER)) {
            m *= 0.90F;
        }
        return m;
    }

    /** 过热上限倍率（冷却组件 +80%）。 */
    public float heatCapMultiplier() {
        return hasModule(com.fib.fib.miscellaneous.turret.TurretModule.COOLING) ? 1.8F : 1.0F;
    }

    /** 过热上限（含冷却组件）。 */
    public float maxHeat() {
        return 100.0F * heatCapMultiplier();
    }

    /** 当前有效转速（度 / tick，含模块修正）。 */
    private float effectiveYawSpeed() {
        return YAW_SPEED * yawSpeedMultiplier();
    }

    // ==================================================================
    // 弹种（复用 TACZ 的子弹改造附件）
    // ==================================================================

    /**
     * 当前生效的弹种。
     *
     * <p>读弹种槽里的 TACZ 附件；若该弹种<b>这把武器不允许</b>
     * （例如给火焰喷射器装了高爆），则退回标准弹。</p>
     */
    public TurretAmmoType getAmmoType() {
        TurretAmmoType t = TurretAmmoType.fromStack(
                this.inventory.getStackInSlot(SLOT_AMMO_MOD));
        if (!t.isAllowedFor(this.weaponId)) {
            return TurretAmmoType.STANDARD;
        }
        return t;
    }

    // ==================================================================
    // 探测
    // ==================================================================

    /**
     * 在远视锥 + 近感圈内找目标。
     *
     * <p>只在待机「转到位」时调用，不要每 tick 调用。</p>
     */
    /**
     * 在远视锥 + 近感圈内找目标。
     *
     * <h3>为什么不能用「当前瞄准方向」判定视锥</h3>
     * <p>旧实现 {@code inSector()} 用的是 <b>当前 aimYaw</b>（正在扫视的那个方向）。
     * 待机时 aimYaw 在 ±90° 随机乱转，于是：</p>
     * <ul>
     *   <li>敌人明明在正南，炮塔此刻恰好扫向东 → 判定「不在视锥内」→ 发现不了；</li>
     *   <li>要等扫视随机转到南方才可能发现，<b>响应慢、且发现时炮口方向已经偏了</b>
     *       —— 这正是作者看到的「敌人在正南、炮管指向南偏东 50°」。</li>
     * </ul>
     *
     * <p>正确语义（设计稿 §6.1）：远视锥是「<b>枪口朝向的远程视野</b>」，
     * 但它应该是相对<b>底座朝向</b>（{@code getYRot()}，放置时确定的固定值）来算，
     * 而不是相对「此刻正在扫视的临时角度」。这样敌人只要在炮塔正面半球内就能被发现，
     * 发现后云台再转过去精确瞄准。</p>
     *
     * <p>另外，<b>近感圈是全向的</b>，任何方向 20 格内都能发现——这条保证绕后也不瞎。</p>
     */
    private LivingEntity findTargetInSector(ServerLevel level, TurretWeaponId weapon) {
        // 应用模块修正（智能模块 / 热成像）
        double sectorR = weapon.sectorRadius * sectorRadiusMultiplier();
        double detectR = weapon.detectRadius * detectRadiusMultiplier();
        double r = Math.max(sectorR, detectR);
        AABB box = new AABB(this.position(), this.position())
                .inflate(r, Math.max(r, 24.0D), r);

        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator() && isHostileToTurret(e));

        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        // 智能芯片启用「攻击玩家者优先 / 残血优先」的评分
        boolean smart = hasSmartModule();
        Player owner = this.owner;
        Vec3 pos = this.position();

        for (LivingEntity e : candidates) {
            double d2 = e.distanceToSqr(this);
            // 近感圈：全向，任何方向都能发现
            boolean near = d2 <= detectR * detectR;
            // 远视锥：相对**底座朝向**，而不是正在扫视的临时角度
            boolean sector = d2 <= sectorR * sectorR
                    && inSectorFromBase(e, weapon);
            if (!near && !sector) {
                continue;
            }
            // 有芯片：用评分（正在打玩家的 > 近的 > 残血的）
            // 没芯片：纯按距离
            double score = smart
                    ? TurretSmartChip.targetScore(e, pos, owner)
                    : d2;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    /**
     * 目标是否在「以底座朝向为中心」的远视锥内。
     *
     * <p>用 {@code getYRot()}（底座朝向，放置时固定）而不是 {@code aimYaw}
     * （扫视中的临时角度），否则发现目标会依赖扫视运气。</p>
     */
    private boolean inSectorFromBase(LivingEntity e, TurretWeaponId weapon) {
        Vec3 toTarget = e.position().subtract(this.position()).normalize();
        // 底座朝向的水平前向量（水平面，忽略俯仰）
        double yawRad = Math.toRadians(this.getYRot());
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad)).normalize();
        Vec3 toFlat = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (toFlat.lengthSqr() < 1e-6D) {
            return true;   // 正上/正下方，算在圈内
        }
        return forward.dot(toFlat.normalize())
                >= Math.cos(Math.toRadians(weapon.sectorHalfAngleDeg));
    }

    private boolean isTargetValid(LivingEntity e, TurretWeaponId weapon) {
        if (!e.isAlive() || e.isSpectator()) {
            return false;
        }
        if (!isHostileToTurret(e)) {
            return false;
        }
        double d2 = e.distanceToSqr(this);
        double far = Math.max(weapon.sectorRadius, weapon.detectRadius);
        return d2 <= far * far;
    }

    /**
     * 敌对判定。
     *
     * <p>按规格 §5.5，本阶段只实现第 2、4 条：</p>
     * <ol>
     *   <li>{@code instanceof Player} → 不打</li>
     *   <li>{@code instanceof Enemy} → 攻击（FIS 的真菌天然属于它）</li>
     * </ol>
     * <p>黑名单 / 队伍白名单留给 M4 的智能模块。</p>
     */
    /**
     * 敌对判定。
     *
     * <p><b>比之前宽松</b>，因为「真菌打不还手」比「误伤」严重得多：</p>
     * <ol>
     *   <li>{@code instanceof Player} → 不打（默认）</li>
     *   <li>{@code instanceof Enemy} → 攻击（FIS 真菌走这条）</li>
     *   <li><b>兜底</b>：{@code instanceof Monster} 也算 ——
     *       极少数模组的敌对生物没实现 {@code Enemy} 标记接口但继承 {@code Monster}，
     *       漏掉它们会让炮塔「看着敌人发呆」。</li>
     *   <li>黑名单里的玩家 → 攻击（留给 PVP / 服务器）</li>
     * </ol>
     */
    private boolean isHostileToTurret(Entity e) {
        // 1. 黑名单玩家 → 攻击（设计稿 §1 判定表第 1 条，优先级最高）
        if (e instanceof Player p) {
            return isPlayerBlacklisted(p);
        }

        // 2. IFF 白名单（装了智能芯片才生效）→ 不打
        //
        // 设计稿 §1：白名单（队伍 / 驯服生物）优先于 Enemy 判定。
        // 只有芯片才具备识别能力 —— 没装芯片的塔会误伤驯服生物，
        // 这是「模块有代价」的体现。
        if (hasSmartModule() && e instanceof LivingEntity le
                && TurretSmartChip.isFriendly(le)) {
            return false;
        }

        // 3. Enemy 接口 → 攻击（FIS 真菌走这条）
        if (e instanceof Enemy) {
            return true;
        }
        // 4. 兜底：Monster 但没实现 Enemy 的罕见情况
        if (e instanceof net.minecraft.world.entity.monster.Monster) {
            return true;
        }
        return false;
    }

    // ==================================================================
    // 玩家黑名单（设计稿 §10.2：唯一会打玩家的路径）
    // ==================================================================

    /** 黑名单玩家 UUID。 */
    private final java.util.Set<java.util.UUID> playerBlacklist = new java.util.HashSet<>();

    public java.util.Set<java.util.UUID> getPlayerBlacklist() {
        return this.playerBlacklist;
    }

    public boolean isPlayerBlacklisted(Player player) {
        return this.playerBlacklist.contains(player.getUUID());
    }

    public void togglePlayerBlacklist(Player player) {
        if (!this.playerBlacklist.remove(player.getUUID())) {
            this.playerBlacklist.add(player.getUUID());
        }
    }

    // ==================================================================
    // 数学工具
    // ==================================================================

    /** 与 {@code Entity.calculateViewVector} 同式，便于服务端算扇区。 */
    private static Vec3 viewVector(float pitch, float yaw) {
        float p = pitch * Mth.DEG_TO_RAD;
        float y = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y) * Mth.cos(p), -Mth.sin(p), Mth.cos(y) * Mth.cos(p));
    }

    private float yawTo(Vec3 point) {
        double dx = point.x - this.getX();
        double dz = point.z - this.getZ();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 到某点的俯仰角（MC 语义：正 = 向下），以炮口为起点。 */
    private float pitchTo(Vec3 point) {
        Vec3 muzzle = muzzlePosition();
        double dx = point.x - muzzle.x;
        double dy = point.y - muzzle.y;
        double dz = point.z - muzzle.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        return (float) -Math.toDegrees(Math.atan2(dy, horiz));
    }

    /**
     * 吸附阈值（度）。
     *
     * <p>误差小于它就直接对准，不再按限速一点点逼近。</p>
     * <p>取值要盖住最远的容差角：普通枪 72 格时 1.5 格 ≈ 1.19°，
     * 外加目标移动带来的抖动，给到 <b>2.5°</b> 留余量。</p>
     */
    private static final float SNAP_DEG = 2.5F;

    /**
     * 偏航：误差小则吸附，否则限速逼近。
     *
     * <p>这是「能开火」的关键。固定限速 {@link #YAW_SPEED}=6°/tick 时，
     * aimYaw 每 tick 跨 6°，而远处容差只有 1~2°，永远落不进窗口 → 永不开火。</p>
     */
    private static float snapOrApproachAngle(float current, float target, float speed) {
        float diff = Mth.wrapDegrees(target - current);
        if (Math.abs(diff) <= SNAP_DEG) {
            return Mth.wrapDegrees(target);
        }
        return Mth.wrapDegrees(current + Math.signum(diff) * speed);
    }

    /** 俯仰：同理，误差小则吸附。 */
    private static float snapOrApproach(float current, float target, float speed) {
        float diff = target - current;
        if (Math.abs(diff) <= SNAP_DEG) {
            return target;
        }
        return current + Math.signum(diff) * speed;
    }

    private void pushAimToClient() {
        this.entityData.set(DATA_AIM_YAW, Mth.wrapDegrees(this.aimYaw));
        this.entityData.set(DATA_AIM_PITCH, this.aimPitch);
    }

    // ==================================================================
    // 武器槽
    // ==================================================================

    /**
     * 槽位变化时刷新当前武器。
     *
     * <p>武器 id 用「+1 偏移」编码：{@code 0} 表示没装武器，{@code 1..N} 表示
     * {@code TurretWeaponId.values()[n-1]}。这样客户端只靠一条 INT 就能同时知道
     * 「有没有武器」和「是哪一把」，不必再加一个 BOOLEAN 同步字段。</p>
     */
    private void refreshWeaponFromSlot() {
        ItemStack stack = this.inventory.getStackInSlot(SLOT_WEAPON);
        if (stack.isEmpty()) {
            this.hasWeapon = false;
            this.entityData.set(DATA_WEAPON, 0);
            return;
        }
        this.weaponId = TurretItems.weaponOf(stack);
        this.hasWeapon = true;
        this.entityData.set(DATA_WEAPON, this.weaponId.ordinal() + 1);
    }

    /** 从弹药槽扣一发。 */
    private boolean consumeAmmo(ServerLevel level) {
        for (int i = SLOT_AMMO_START; i < SLOT_AMMO_START + SLOT_AMMO_COUNT; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            // 只吃当前武器对应的 TACZ 弹药，避免把任意物品当子弹消耗
            if (!ammo.isEmpty() && TurretItems.isAmmoFor(ammo, this.weaponId)) {
                ItemStack copy = ammo.copy();
                copy.shrink(1);
                this.inventory.setStackInSlot(i, copy.isEmpty() ? ItemStack.EMPTY : copy);
                return true;
            }
        }
        return false;
    }

    /**
     * 当前武器缺的是哪种弹药（给 HUD / 调试指令提示用）。
     *
     * <p>返回 {@code null} 表示这把武器是手写数值，不吃 TACZ 弹药。</p>
     */
    public net.minecraft.resources.ResourceLocation requiredAmmoId() {
        return this.weaponId.getTaczAmmoId();
    }

    /** 弹药槽里是否还有当前武器能用的弹药。 */
    public boolean hasAmmo() {
        for (int i = SLOT_AMMO_START; i < SLOT_AMMO_START + SLOT_AMMO_COUNT; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            if (!ammo.isEmpty() && TurretItems.isAmmoFor(ammo, this.weaponId)) {
                return true;
            }
        }
        return false;
    }

    /** 弹药槽里当前武器可用弹药的总发数。 */
    public int ammoCount() {
        int n = 0;
        for (int i = SLOT_AMMO_START; i < SLOT_AMMO_START + SLOT_AMMO_COUNT; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            if (!ammo.isEmpty() && TurretItems.isAmmoFor(ammo, this.weaponId)) {
                n += ammo.getCount();
            }
        }
        return n;
    }

    // ==================================================================
    // 交互 / 生存
    // ==================================================================

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (this.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // 潜行右击：拆回物品（连同容器内容一起掉落）
        // 复用 dropAllAndRemove，避免两处各写一遍遍历逻辑（其中一处漏改就会崩）
        if (player.isShiftKeyDown()) {
            dropAllAndRemove();
            return InteractionResult.CONSUME;
        }

        // 普通右击：打开 17 槽物品栏
        if (player instanceof ServerPlayer serverPlayer) {
            // 先把实体 id 写进包里，客户端靠它还原容器
            net.minecraftforge.network.NetworkHooks.openScreen(serverPlayer,
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new com.fib.fib.gui.container.menu.TurretMenu(
                                    id, inv, new com.fib.fib.gui.container.menu.TurretContainerAdapter(this)),
                            net.minecraft.network.chat.Component.translatable("entity.fib_mod.modular_turret")),
                    buf -> buf.writeVarInt(this.getId()));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    /**
     * 受击。
     *
     * <p>炮塔是 {@link Entity} 而不是 {@link LivingEntity}，没有 {@code getHealth()}，
     * 所以血量自己维护。</p>
     *
     * <h3>为什么之前「太脆了」</h3>
     * <p>旧实现 {@code hurt()} 直接 {@code return false} —— 炮塔根本掉不了血，
     * 但那也意味着任何伤害都不生效，看起来像「一下就没了」的错觉。
     * 现在改成真实扣血：</p>
     * <ul>
     *   <li>基础血量 {@link #MAX_HEALTH}，装甲槽有东西时再 ×{@link #ARMOR_MULTIPLIER}</li>
     *   <li>受击有 0.2 秒无敌帧，避免一次爆炸的多段伤害瞬间打空</li>
     *   <li>血量归零才拆除，并把容器内容全部掉落</li>
     * </ul>
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide || this.isRemoved()) {
            return false;
        }
        // 创造模式玩家：**必须潜行**才直接拆掉。
        //
        // 之前只要创造模式左键就秒拆，导致作者误以为「一碰就没」。
        // 现在普通左键只掉血（方便测血量），潜行左键才拆。
        if (source.getEntity() instanceof Player p && p.isCreative() && p.isShiftKeyDown()) {
            dropAllAndRemove();
            return true;
        }
        // 自身造成的伤害（例如自己的爆炸）不生效
        if (source.getEntity() == this) {
            return false;
        }

        // 无敌帧：一次爆炸会连续打几十点，不加这个会「一秒蒸发」
        long now = this.level().getGameTime();
        if (now - this.lastHurtTick < HURT_INVULNERABLE_TICKS) {
            return false;
        }
        this.lastHurtTick = now;

        float effective = amount * healthDamageMultiplier();
        this.health -= effective;
        this.entityData.set(DATA_HEALTH, Math.max(0.0F, this.health / maxHealth()));

        if (this.health <= 0.0F) {
            dropAllAndRemove();
            return true;
        }

        // 受击音效
        this.level().playSound(null, this.blockPosition(), SoundEvents.ANVIL_LAND,
                SoundSource.NEUTRAL, 0.6F, 1.4F);
        return true;
    }

    /** 装甲槽放了东西 → 减伤。 */
    private float healthDamageMultiplier() {
        boolean armored = !this.inventory.getStackInSlot(SLOT_ARMOR).isEmpty();
        return armored ? 1.0F / ARMOR_MULTIPLIER : 1.0F;
    }

    /** 当前最大血量（装甲会加成上限）。 */
    public float maxHealth() {
        boolean armored = !this.inventory.getStackInSlot(SLOT_ARMOR).isEmpty();
        return armored ? MAX_HEALTH + ARMOR_BONUS_HEALTH : MAX_HEALTH;
    }

    public float getHealth() {
        return this.health;
    }

    /**
     * 掉落所有内容并拆除。
     *
     * <p><b>用 {@code inventory.getSlots()} 而不是常量 {@link #INVENTORY_SIZE}。</b>
     * 之前这里写死常量，扩容器（17→18）时忘了同步就会
     * {@code Slot 17 not in valid range - [0,17)} 崩服。
     * 用 handler 自己报的槽数天然不会越界。</p>
     */
    private void dropAllAndRemove() {
        spawnAtLocation(new ItemStack(TurretItems.MODULAR_TURRET.get()));
        int slots = this.inventory.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack s = this.inventory.getStackInSlot(i);
            if (!s.isEmpty()) {
                spawnAtLocation(s);
                this.inventory.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        this.level().playSound(null, this.blockPosition(), SoundEvents.ITEM_BREAK,
                SoundSource.NEUTRAL, 1.0F, 0.8F);
        this.discard();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(double x, double y, double z) {
        // 炮塔是重型设备，不被推动
    }

    // ==================================================================
    // 存档
    // ==================================================================

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Inventory", this.inventory.serializeNBT());
        tag.putInt("Energy", this.energy.getEnergyStored());
        tag.putFloat("AimYaw", this.aimYaw);
        tag.putFloat("AimPitch", this.aimPitch);
        tag.putFloat("Heat", this.heat);
        tag.putFloat("Spin", this.spinAngle);
        tag.putFloat("Health", this.health);
        // 黑名单（设计稿 §10.2）
        net.minecraft.nbt.ListTag blacklist = new net.minecraft.nbt.ListTag();
        for (java.util.UUID id : this.playerBlacklist) {
            blacklist.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        }
        tag.put("Blacklist", blacklist);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Inventory")) {
            this.inventory.deserializeNBT(tag.getCompound("Inventory"));
        }
        if (tag.contains("Energy")) {
            this.energy.receiveEnergy(tag.getInt("Energy"), false);
        }
        this.aimYaw = tag.getFloat("AimYaw");
        this.aimPitch = tag.getFloat("AimPitch");
        this.heat = tag.getFloat("Heat");
        this.spinAngle = tag.getFloat("Spin");
        // 血量：没有该字段的旧存档按满血处理
        this.health = tag.contains("Health") ? tag.getFloat("Health") : MAX_HEALTH;
        // 黑名单
        this.playerBlacklist.clear();
        if (tag.contains("Blacklist")) {
            for (net.minecraft.nbt.Tag t : tag.getList("Blacklist", 8)) {
                try {
                    this.playerBlacklist.add(java.util.UUID.fromString(t.getAsString()));
                } catch (IllegalArgumentException ignored) {
                    // 跳过损坏的条目
                }
            }
        }
        // 武器状态一律由容器内容重新推导，避免存档里出现「有武器但槽是空的」
        refreshWeaponFromSlot();
        pushAimToClient();
    }

    // ==================================================================
    // GeckoLib
    // ==================================================================

    /**
     * 加特林转管动画：<b>只在攻击时循环播放</b>（作者要求）。
     *
     * <p>{@code thenLoop} 表示循环，攻击一停就 {@code STOP}，转管自然停住。</p>
     */
    private static final RawAnimation SPIN_ANIM =
            RawAnimation.begin().thenLoop("加特林-旋转");

    /**
     * 大威力枪：单发后坐动画，<b>播完才能打第二发</b>（作者要求）。
     *
     * <p>{@code thenPlay} 不循环；配合 {@link #HEAVY_ANIM_TICKS} 的开火门控，
     * 保证一个动画周期内只会响一枪。</p>
     */
    private static final RawAnimation HEAVY_ANIM =
            RawAnimation.begin().thenPlay("大威力枪");

    /**
     * 「大威力枪」动画时长（tick）。
     *
     * <p>动画文件 {@code animation_length = 0.56} 秒 → 11.2 tick，取整 12。
     * <b>改动画长度时这里必须同步改</b>，否则门控与观感会对不上。</p>
     */
    private static final int HEAVY_ANIM_TICKS = 12;

    /** 最近一次播放大威力枪动画的游戏刻。 */
    private int heavyAnimStartTick = -1000;

    /** 大威力枪是否还在播动画（用于开火门控）。 */
    private boolean heavyAnimBusy() {
        return getWeaponId() == TurretWeaponId.HEAVY
                && this.tickCount - this.heavyAnimStartTick < HEAVY_ANIM_TICKS;
    }

    /**
     * 把「大威力枪」控制器强制回到第 0 帧。
     *
     * <p>{@code AnimatableManager#getAnimationControllers()} 返回的是原始类型 map
     * （泛型被擦除成 {@code AnimationController<GeoAnimatable>}），所以这里做一次
     * 受抑制的强转。取不到控制器时静默跳过 —— 门控本身由
     * {@link #heavyAnimBusy()} 保证，动画只是表现层。</p>
     */
    @SuppressWarnings("unchecked")
    private void forcePlayHeavy() {
        try {
            var manager = getAnimatableInstanceCache().getManagerForId(this.getId());
            if (manager == null) {
                return;
            }
            Object raw = manager.getAnimationControllers().get("heavy");
            if (raw instanceof AnimationController<?> controller) {
                ((AnimationController<ModularTurretEntity>) controller).forceAnimationReset();
            }
        } catch (Throwable ignored) {
            // 动画重置失败不影响开火逻辑
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 加特林：攻击时循环
        controllers.add(new AnimationController<>(this, "spin", 0, state -> {
            if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.GATLING) {
                return state.setAndContinue(SPIN_ANIM);
            }
            return software.bernie.geckolib.core.object.PlayState.STOP;
        }));

        // 大威力枪：每发重播一次单发动画
        controllers.add(new AnimationController<>(this, "heavy", 0, state -> {
            if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.HEAVY) {
                return state.setAndContinue(HEAVY_ANIM);
            }
            return software.bernie.geckolib.core.object.PlayState.STOP;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    // ==================================================================
    // Create 工程师护目镜
    // ==================================================================

    /**
     * 护目镜提示内容。
     *
     * <p>Create 的 {@code GoggleOverlayRenderer} 会射线找实体，
     * 若它 {@code instanceof IHaveGoggleInformation} 就调用本方法；
     * 返回 {@code true} 表示「我有内容要显示」。</p>
     *
     * <p>每条都用 {@code Component.literal} 拼，不走 lang key：
     * 这样支持 Create 的默认格式（{@code \u00a7} 颜色码），
     * 也不会因为缺翻译键显示成 {@code fib_mod.xxx}。</p>
     */
    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip,
                                      boolean isPlayerSneaking) {
        TurretWeaponId w = getWeaponId();
        boolean hasWeapon = hasWeaponInSlot();

        // ---------- 标题 ----------
        tooltip.add(net.minecraft.network.chat.Component.literal("模块化炮塔")
                .withStyle(net.minecraft.ChatFormatting.GOLD));

        // ---------- 状态 ----------
        TurretState st = getState();
        String stateName;
        net.minecraft.ChatFormatting stateColor;
        switch (st) {
            case OFFLINE -> { stateName = "离线"; stateColor = net.minecraft.ChatFormatting.DARK_GRAY; }
            case IDLE -> { stateName = "待机扫视"; stateColor = net.minecraft.ChatFormatting.GRAY; }
            case TRACK -> { stateName = "跟踪"; stateColor = net.minecraft.ChatFormatting.AQUA; }
            case AIM -> { stateName = "瞄准"; stateColor = net.minecraft.ChatFormatting.YELLOW; }
            case ENGAGE -> { stateName = "开火"; stateColor = net.minecraft.ChatFormatting.RED; }
            default -> { stateName = "冷却"; stateColor = net.minecraft.ChatFormatting.GOLD; }
        }
        tooltip.add(line("状态：", stateName, stateColor));

        // ---------- 武器 ----------
        if (hasWeapon) {
            tooltip.add(line("武器：", w.name(), net.minecraft.ChatFormatting.WHITE));
        } else {
            tooltip.add(net.minecraft.network.chat.Component.literal("  未安装武器")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }

        // ---------- 电量 ----------
        // 注意：护目镜面板在**客户端**渲染，不能用服务端字段 this.energy ——
        // 客户端那个 EnergyStorage 永远是 0，会导致「左边 0% / 右边 100%」的矛盾。
        // 一律读同步值 DATA_ENERGY。
        int percent = (int) (getEnergyRatio() * 100.0F);
        int stored = (int) (getEnergyRatio() * ENERGY_CAPACITY);
        net.minecraft.ChatFormatting eColor = percent > 50
                ? net.minecraft.ChatFormatting.GREEN
                : (percent > 20 ? net.minecraft.ChatFormatting.YELLOW
                                : net.minecraft.ChatFormatting.RED);
        tooltip.add(line("电量：", percent + "% （" + stored + " / " + ENERGY_CAPACITY + " FE）", eColor));

        // ---------- 弹药 ----------
        int ammo = ammoCount();
        net.minecraft.network.chat.MutableComponent ammoLine =
                net.minecraft.network.chat.Component.literal("  弹药：")
                        .withStyle(net.minecraft.ChatFormatting.GRAY)
                        .append(net.minecraft.network.chat.Component.literal(ammo + " 发")
                                .withStyle(ammo > 0 ? net.minecraft.ChatFormatting.WHITE
                                                    : net.minecraft.ChatFormatting.RED));
        String hint = w.getAmmoHint();
        if (hint != null && !"—".equals(hint)) {
            ammoLine.append(net.minecraft.network.chat.Component.literal("  [" + hint + "]")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        tooltip.add(ammoLine);

        // ---------- 过热 ----------
        // 同样用同步值，客户端 this.heat 恒为 0
        float heat = getHeat();
        if (heat > 0.5F) {
            tooltip.add(line("过热：", String.format("%.0f%%", heat),
                    heat > 80 ? net.minecraft.ChatFormatting.RED
                              : net.minecraft.ChatFormatting.YELLOW));
        }

        // ---------- 潜行时显示更多 ----------
        if (isPlayerSneaking) {
            tooltip.add(net.minecraft.network.chat.Component.literal("  瞄准 yaw="
                            + String.format("%.1f", getAimYaw())
                            + "°  pitch=" + String.format("%.1f", getAimPitch()) + "°")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            tooltip.add(net.minecraft.network.chat.Component.literal("  视锥 "
                            + (int) w.sectorRadius + " 格 / ±" + (int) w.sectorHalfAngleDeg + "°"
                            + "   射程 " + (int) w.minRange + "~" + (int) w.damageRange)
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            tooltip.add(net.minecraft.network.chat.Component.literal("  俯仰 "
                            + String.format("%.1f", w.pitchMin) + "° ~ "
                            + String.format("%.1f", w.effectivePitchMax()) + "°")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            if (this.target != null) {
                tooltip.add(net.minecraft.network.chat.Component.literal("  目标："
                                + this.target.getName().getString()
                                + "  " + String.format("%.1f", distanceTo(this.target)) + " 格")
                        .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            }
        }

        return true;
    }

    /** 拼一条「标签 + 值」的护目镜行。 */
    private static net.minecraft.network.chat.MutableComponent line(
            String label, String value, net.minecraft.ChatFormatting color) {
        return net.minecraft.network.chat.Component.literal("  " + label)
                .withStyle(net.minecraft.ChatFormatting.GRAY)
                .append(net.minecraft.network.chat.Component.literal(value).withStyle(color));
    }
}
