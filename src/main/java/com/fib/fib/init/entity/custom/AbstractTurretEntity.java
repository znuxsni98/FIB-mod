package com.fib.fib.init.entity.custom;

import com.fib.fib.miscellaneous.turret.TurretAggro;
import com.fib.fib.miscellaneous.turret.TurretAmmoType;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretSmartChip;
import com.fib.fib.miscellaneous.turret.TurretBallistics;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretTargetMark;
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
public abstract class AbstractTurretEntity extends Entity implements GeoEntity,
        com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {

    // ==================================================================
    // 同步数据
    // ==================================================================

    private static final EntityDataAccessor<Float> DATA_AIM_YAW =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_AIM_PITCH =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_WEAPON =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SPIN =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEAT =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ENERGY =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    /** 血量比例 0~1（客户端画血条用）。 */
    private static final EntityDataAccessor<Float> DATA_HEALTH =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    /** 弹药总发数（客户端 HUD / 护目镜用；客户端拿不到容器）。 */
    private static final EntityDataAccessor<Integer> DATA_AMMO =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.INT);
    /**
     * 弹药槽里实际装的弹种标签（客户端 HUD 用）。
     *
     * <p>旧实现 HUD 读的是武器预设口径，导致「煤球弹显示成 308」。
     * 现在把真实标签同步过来。</p>
     */
    private static final EntityDataAccessor<String> DATA_AMMO_LABEL =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.STRING);
    /**
     * 过热上限（客户端 HUD 用）。
     *
     * <p>客户端算不出真实上限（见 {@link #maxHeat()} 注释），必须同步。</p>
     */
    private static final EntityDataAccessor<Float> DATA_MAX_HEAT =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.FLOAT);
    /**
     * 设置项的位打包（客户端 GUI 用）。
     *
     * <p>客户端读不到 {@code ItemStackHandler}，也就没法自己算设置；
     * 用位标记同步整组开关，见 {@code TurretSettings#pack()}。</p>
     */
    private static final EntityDataAccessor<Integer> DATA_SETTINGS =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.INT);
    /** 当前生效的子弹改造弹种序号（客户端 HUD 用）。 */
    private static final EntityDataAccessor<Integer> DATA_AMMO_MOD =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.INT);
    /** 背包中三种火箭弹数量与物品ID同步串（格式：c0,c1,c2|id0|id1|id2）。 */
    private static final EntityDataAccessor<String> DATA_ROCKET_SYNC =
            SynchedEntityData.defineId(AbstractTurretEntity.class, EntityDataSerializers.STRING);

    // ==================================================================
    // 常量
    // ==================================================================

    /** 转向限速（度 / tick）。 */
    private static final float YAW_SPEED = 12.0F;

    /** 每次开火消耗的电量（FE）。 */
    protected static final int ENERGY_PER_SHOT = 20;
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

    // ==================================================================
    // 型号可覆写钩子（供 HellfireTurretEntity 等子类定制数值）
    // ==================================================================

    /** 本型号血量上限。默认 {@link #MAX_HEALTH}。 */
    protected float baseMaxHealth() {
        return MAX_HEALTH;
    }

    /** 本型号电量上限。默认 {@link #ENERGY_CAPACITY}；子类覆写以扩容。 */
    protected int energyCapacity() {
        return ENERGY_CAPACITY;
    }

    /** 本型号过热冷却速度（每 tick）。 */
    protected float heatCoolPerTick() {
        return HEAT_COOL_PER_TICK;
    }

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

    /**
     * 每个弹药格的容量上限（个）。
     *
     * <p>128 = 原版堆叠上限 64 的 2 倍。配合 12 格弹药舱，
     * 总容量 1536 发，比 20 格 × 64 的旧配置还高 20%。</p>
     *
     * <p><b>必须声明在 {@code inventory} 之前</b>：
     * 它被下面的匿名 {@code ItemStackHandler} 引用，
     * 且 Javadoc 里的 {@code {@link #AMMO_STACK_LIMIT}} 在声明前无法解析。</p>
     */
    public static final int AMMO_STACK_LIMIT = 128;

    /** 17 槽容器。 */
    private final ItemStackHandler inventory = new ItemStackHandler(INVENTORY_SIZE) {
        @Override
        protected void onContentsChanged(int slot) {
            if (slot == SLOT_WEAPON) {
                refreshWeaponFromSlot();
            }
        }

        /**
         * 弹药格的<b>单格容量上限</b>。
         *
         * <h3>为什么只覆写 getSlotLimit 不够</h3>
         * <p>Forge 的 {@code ItemStackHandler} 里真正决定"能塞多少"的是：</p>
         * <pre>
         *   protected int getStackLimit(int slot, ItemStack stack) {
         *       return Math.min(getSlotLimit(slot), stack.getMaxStackSize());
         *   }
         * </pre>
         * <p>注意那个 {@code Math.min}：只把 {@code getSlotLimit} 抬到 128 没用，
         * 弹药物品自身的 {@code getMaxStackSize()} 是 64，结果还是被压回 64 ——
         * 用户反馈的「弹药不能堆叠」就是这个。</p>
         *
         * <p>所以两个都要覆写：{@code getSlotLimit} 给 UI 看，
         * {@code getStackLimit} 才是插入时真正生效的那一道。</p>
         */
        @Override
        public int getSlotLimit(int slot) {
            if (slot >= SLOT_AMMO_START) {
                return AMMO_STACK_LIMIT;
            }
            return super.getSlotLimit(slot);
        }

        /**
         * 插入时的真实上限（<b>这才是关键</b>）。
         *
         * <p>弹药格不再受 {@code stack.getMaxStackSize()}（64）限制，
         * 直接按 {@link # AMMO_STACK_LIMIT} 判定。</p>
         *
         * <p>非弹药格仍走父类逻辑（{@code min(slotLimit, 物品自身上限)}），
         * 保证武器/模块这些 {@code stacksTo(1)} 的装备不会堆叠。</p>
         */
        @Override
        protected int getStackLimit(int slot, ItemStack stack) {
            if (slot >= SLOT_AMMO_START) {
                return AMMO_STACK_LIMIT;
            }
            return super.getStackLimit(slot, stack);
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
     *
     * <h3>⚠ 内部写入不能走 receiveEnergy</h3>
     * <p>{@code receiveEnergy} 受 {@code maxReceive}（2000）限流。而以下三处都是
     * <b>内部直接设定</b>，不该被限流：</p>
     * <ol>
     *   <li>从 NBT 恢复电量 —— 旧写法用 {@code receiveEnergy(200000)}，
     *       实际只恢复到 2000，<b>每次重载丢掉 99% 电量</b>；</li>
     *   <li>首次放置注入 {@code INITIAL_ENERGY}（20000）—— 只拿到 2000；</li>
     *   <li>{@code /fibturret power} 指令想充满 —— 只加 2000 却提示"已充满"。</li>
     * </ol>
     * <p>所以改用 {@link TurretEnergyStorage}，提供 {@code setEnergy/addEnergy}
     * 直接写 {@code energy} 字段的通道（与本模组 {@code SolarPanelBlockEntity} 同一范式）。</p>
     */
    /** 电池。容量由 {@link #energyCapacity()} 决定，在构造函数里初始化（子类可覆写）。 */
    private TurretEnergyStorage energy;

    /**
     * 支持内部直写的储能。
     *
     * <p>{@code EnergyStorage.energy} 是 protected 字段，子类可以直接赋值 ——
     * 这正是官方允许"绕过 maxReceive 限流"的标准做法。</p>
     */
    public static class TurretEnergyStorage extends EnergyStorage {

        public TurretEnergyStorage(int capacity, int maxReceive, int maxExtract) {
            super(capacity, maxReceive, maxExtract, 0);
        }

        /** 直接设定电量（读档 / 调试指令用），夹到 [0, capacity]。 */
        public void setEnergy(int value) {
            this.energy = Math.max(0, Math.min(this.capacity, value));
        }

        /** 直接增加电量（放置初始供电用），返回实际增加量。 */
        public int addEnergy(int amount) {
            if (amount <= 0) {
                return 0;
            }
            int added = Math.min(amount, Math.max(this.capacity - this.energy, 0));
            this.energy += added;
            return added;
        }

        /** 当前电量（与 getEnergyStored 同义，便于内部调用处语义清晰）。 */
        public int getStored() {
            return this.energy;
        }
    }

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

    /** 放置者 UUID（随 NBT 持久化，区块卸载/重载后用于恢复归属与操作权限）。 */
    private java.util.UUID ownerUUID;

    /** 目标真实位移速度追踪器（EMA 平滑，抵消 MC 地面摩擦与伪重力对 getDeltaMovement 的畸变）。 */
    private java.util.UUID trackedVelTargetId;
    private Vec3 trackedVelLastPos;
    private Vec3 trackedVelEma = Vec3.ZERO;
    private int trackedVelSamples;
    private int trackedVelLastTick = -1;

    /** 当前血量（服务端权威）。初值在构造函数里按 {@link #baseMaxHealth()} 设定。 */
    private float health;
    /** 上次受击的 gameTime，用于无敌帧。 */
    private long lastHurtTick = -1000L;

    /**
     * 最近一次真正开火的游戏刻（初值取一个很远的过去值）。
     *
     * <p>过热的冷却门控靠它判断「是否已经停火足够久」，
     * 比布尔 flag 更抗「换目标时短暂不开火」的抖动。</p>
     */
    private long lastFireGameTick = Long.MIN_VALUE / 2;

    /**
     * 停火多久之后才开始散热的宽限期（tick）。
     *
     * <p>取 8 tick（0.4 秒）：足以跨过「换目标 / 重新对准」的短暂间歇，
     * 又不会让真正停火后的冷却显得迟钝。</p>
     */
    private static final int HEAT_COOL_DELAY_TICKS = 8;

    /** 上次刷新武器时读到的槽位武器 id。 */
    private TurretWeaponId weaponId = TurretWeaponId.RIFLE;
    /** 是否真的有武器（槽位里放着枪）。 */
    private boolean hasWeapon;

    protected AbstractTurretEntity(EntityType<? extends AbstractTurretEntity> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        this.setNoGravity(true);
        // 电池在这里初始化：容量由 energyCapacity() 决定，子类覆写后自动生效
        this.energy = new TurretEnergyStorage(energyCapacity(), ENERGY_RECEIVE, ENERGY_RECEIVE);
        // 【必须用 baseMaxHealth()】之前写死 MAX_HEALTH=60，
        // 导致地狱火覆写的 300 血从未生效（"炮塔的 5 倍血量"完全没体现）。
        this.health = baseMaxHealth();
    }

    /**
     * 碰撞箱向北（−Z）的偏移量（格）。
     *
     * <p>作者要求：<b>碰撞箱往北移 5 像素</b>。5 / 16 = <b>0.3125 格</b>。</p>
     *
     * <p>为什么需要单独偏移：模型的几何中心与实体的 AABB 中心并不重合 ——
     * 炮塔的底座在南侧、炮管朝北伸出，按方块中心（+0.5）摆放时，
     * 可点击/可受击的区域会整体偏南一截。这里把 AABB 往北推 5px 对齐模型。</p>
     *
     * <p><b>只偏移 AABB，不移动实体坐标</b>：
     * 实体坐标还影响着瞄准、炮口位置、存档位置，
     * 动它会让所有射线计算跟着跑偏。用 {@link #makeBoundingBox()} 单独推碰撞箱最安全。</p>
     */
    protected static final double HITBOX_NORTH_OFFSET = 5.0D / 16.0D;

    /**
     * 碰撞箱（覆盖原版实现，整体向北偏移）。
     *
     * <p>{@code Entity#makeBoundingBox()} 默认按实体坐标 + 尺寸生成。
     * 这里在 Z 轴上减去 {@link #HITBOX_NORTH_OFFSET}，让判定区与模型对齐。</p>
     */
    @Override
    protected net.minecraft.world.phys.AABB makeBoundingBox() {
        net.minecraft.world.phys.AABB box = super.makeBoundingBox();
        return box.move(0.0D, 0.0D, -HITBOX_NORTH_OFFSET);
    }

    /**
     * 从方块位置构造 —— <b>必须由子类传入自己的 EntityType</b>。
     *
     * <p>基类不能写死 {@code ModEntities.MODULAR_TURRET}：
     * 旧版这个构造器属于「简易炮塔专用类」，可以硬编码；
     * 抽成基类后如果仍硬编码，防空炮走这条路径会变回简易炮塔。</p>
     *
     * <p>也不用 {@code defaultEntityType()} 抽象钩子 ——
     * Java 规定 {@code this(...)} 之前不能调用实例方法，那样写编译不过。
     * 直接要求子类传参是最简单可靠的做法。</p>
     */
    protected AbstractTurretEntity(EntityType<? extends AbstractTurretEntity> type,
                                  Level level, BlockPos pos, float baseYaw) {
        this(type, level);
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
        this.entityData.define(DATA_AMMO, 0);
        this.entityData.define(DATA_AMMO_LABEL, "");
        this.entityData.define(DATA_MAX_HEAT, 100.0F);
        this.entityData.define(DATA_SETTINGS, 0);
        this.entityData.define(DATA_AMMO_MOD, 0);
        this.entityData.define(DATA_ROCKET_SYNC, "0,0,0,0||||");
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
    /**
     * 瞄准角平滑（<b>在客户端 tick 里推进，渲染层只读</b>）。
     *
     * <h3>为什么不能在渲染回调里推进</h3>
     * <p>旧实现把 {@code smoothYaw = rotLerp(0.5, ...)} 写在 {@code setCustomAnimations} 里，
     * 而那个方法<b>每帧</b>都会被调用（60 / 144 / 240 FPS，开光影一帧还可能多次）。
     * 于是：</p>
     * <ul>
     *   <li>刷新率越高收敛越快 —— 同一个炮塔在 240 FPS 下比 60 FPS 转得快，<b>行为依赖帧率</b>；</li>
     *   <li>渲染与 tick 解耦后，平滑值会在两次同步之间被反复外推，产生<b>过冲抖动</b>。</li>
     * </ul>
     *
     * <p>现在改成：客户端 {@code tick()} 里每 tick 推进一次
     * （{@code prev = curr; curr = approach(curr, target)}），
     * 渲染层用 {@link Mth#rotLerp(float, float, float)} 在两帧之间插值只读结果。</p>
     */
    public float getAimYawInterpolated(float partialTick) {
        if (!this.smoothInit || this.level() == null
                || Math.abs(this.level().getGameTime() - this.lastSmoothGameTime) > 2L) {
            return getAimYaw();
        }
        return Mth.rotLerp(partialTick, this.smoothYawPrev, this.smoothYaw);
    }

    /** 带平滑跟随的俯仰角（同上）。 */
    public float getAimPitchInterpolated(float partialTick) {
        if (!this.smoothInit || this.level() == null
                || Math.abs(this.level().getGameTime() - this.lastSmoothGameTime) > 2L) {
            return getAimPitch();
        }
        return Mth.lerp(partialTick, this.smoothPitchPrev, this.smoothPitch);
    }

    /** 每 tick 朝目标靠近的比例。0.5 ≈ 2 tick 收敛。 */
    private static final float SMOOTH_FACTOR = 0.5F;

    /** 平滑跟随的当前 / 上一 tick 值（仅客户端，渲染只读）。 */
    private float smoothYaw;
    private float smoothYawPrev;
    private float smoothPitch;
    private float smoothPitchPrev;
    private boolean smoothInit;
    private long lastSmoothGameTime = Long.MIN_VALUE;

    /**
     * 客户端每 tick 推进一次平滑状态。
     *
     * <p>只有客户端需要；服务端的这一份永远不会被渲染读取。
     * 记录 lastSmoothGameTime，若在模组包中被性能模组节流跳过了客户端 tick，
     * 渲染层会自动回退直接读取实时同步角，避免炮塔冻结在 0°。</p>
     */
    private void tickClientSmoothing() {
        if (this.level() != null) {
            this.lastSmoothGameTime = this.level().getGameTime();
        }
        float targetYaw = getAimYaw();
        float targetPitch = getAimPitch();
        this.smoothYawPrev = this.smoothYaw;
        this.smoothPitchPrev = this.smoothPitch;
        if (!this.smoothInit) {
            // 首 tick 直接对齐，避免从 0 滑向目标（会看到"甩一下"）
            this.smoothYaw = targetYaw;
            this.smoothPitch = targetPitch;
            this.smoothYawPrev = targetYaw;
            this.smoothPitchPrev = targetPitch;
            this.smoothInit = true;
            return;
        }
        this.smoothYaw = Mth.rotLerp(SMOOTH_FACTOR, this.smoothYaw, targetYaw);
        this.smoothPitch = Mth.lerp(SMOOTH_FACTOR, this.smoothPitch, targetPitch);
    }

    public TurretState getState() {
        return TurretState.byOrdinal(this.entityData.get(DATA_STATE));
    }

    /**
     * 当前装备的武器。
     *
     * <p>解码 {@link #DATA_WEAPON}：{@code 0} = 没装，{@code n} = 第 {@code n-1} 把。</p>
     */
    /**
     * 当前装备的武器。
     *
     * <p>解码 {@link #DATA_WEAPON}：{@code 0} = 没装，{@code n} = 第 {@code n-1} 把。</p>
     *
     * <p><b>可覆写</b>：内置武器的型号（如盖特地狱火的双管机炮）没有武器槽物品，
     * 必须直接返回内置的 {@link TurretWeaponId}，否则会一直停在默认的 RIFLE ——
     * 射速、口径、射程全部按步枪结算。</p>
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

    /**
     * 是否应因过热而停止开火（可覆写）。
     *
     * <p>默认「热量达到上限才停」—— 即被动过热。
     * 盖特地狱火覆写为「高于 85% 就提前收手」，实现主动避免过热。</p>
     */
    protected boolean shouldHoldFireForHeat() {
        return this.heat >= maxHeat();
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
        this.ownerUUID = player != null ? player.getUUID() : null;
        // 新炮塔落地时注入配置里的默认黑白名单（作者要求可配置）
        applyDefaultLists();
    }

    /**
     * 把配置里的默认黑白名单注入本炮塔。
     *
     * <h3>为什么在这里做</h3>
     * <p>{@link #setOwner} 只在<b>放置时</b>被调用一次（
     * {@code ModularTurretItem#useOn}），是「新塔初始化」的唯一入口。
     * 放到构造器里会导致读档时也重跑一遍，把玩家手动改过的名单冲掉。</p>
     *
     * <h3>幂等性</h3>
     * <p>只在名单为空时注入，所以重复调用不会叠加。
     * 玩家删光名单后再放一次也不会突然变回来（因为 {@code setOwner} 不会再被调用）。</p>
     */
    private void applyDefaultLists() {
        try {
            if (this.playerBlacklist.isEmpty()) {
                for (String name : com.fib.fib.miscellaneous.turret.TurretConfig
                        .defaultBlacklistPlayers()) {
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    // 按玩家名解析 UUID：只能解析「服务器见过」的玩家
                    java.util.UUID id = resolvePlayerUuidByName(name);
                    if (id != null) {
                        this.playerBlacklist.add(id);
                    }
                }
            }
            // 实体类型白/黑名单
            if (this.entityWhitelist.isEmpty()) {
                for (String raw : com.fib.fib.miscellaneous.turret.TurretConfig
                        .defaultEntityWhitelist()) {
                    net.minecraft.resources.ResourceLocation id = parseRl(raw);
                    if (id != null) {
                        this.entityWhitelist.add(id);
                    }
                }
            }
            if (this.entityBlacklist.isEmpty()) {
                for (String raw : com.fib.fib.miscellaneous.turret.TurretConfig
                        .defaultEntityBlacklist()) {
                    net.minecraft.resources.ResourceLocation id = parseRl(raw);
                    if (id != null) {
                        this.entityBlacklist.add(id);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 配置未加载 / 解析失败：保持空名单，不影响炮塔基本功能
        }
    }

    /** 按名字找玩家 UUID（只在服务端能查在线/缓存玩家）。 */
    private static java.util.UUID resolvePlayerUuidByName(String name) {
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return null;
            }
            // 先查在线玩家
            var online = server.getPlayerList().getPlayerByName(name);
            if (online != null) {
                return online.getUUID();
            }
            // 再查玩家数据缓存（离线玩家）
            var cache = server.getProfileCache();
            if (cache != null) {
                var profile = cache.get(name);
                if (profile.isPresent()) {
                    return profile.get().getId();
                }
            }
        } catch (Throwable ignored) {
            // 查询失败就当没这个玩家
        }
        return null;
    }

    /** 解析 {@code namespace:path}，失败返回 null。 */
    private static net.minecraft.resources.ResourceLocation parseRl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new net.minecraft.resources.ResourceLocation(raw);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 放置者（可能为 null，例如被 /summon 出来或放置者离线）。 */
    public net.minecraft.world.entity.player.Player getOwner() {
        if (this.owner != null && !this.owner.isRemoved()) {
            return this.owner;
        }
        if (this.ownerUUID != null && this.level() instanceof ServerLevel serverLevel) {
            Player resolved = serverLevel.getPlayerByUUID(this.ownerUUID);
            if (resolved != null) {
                this.owner = resolved;
            }
            return resolved;
        }
        return this.owner;
    }

    /** 放置者 UUID（即使玩家离线或刚重载存档也能稳定校验权限）。 */
    public java.util.UUID getOwnerUUID() {
        return this.ownerUUID != null ? this.ownerUUID
                : (this.owner != null ? this.owner.getUUID() : null);
    }

    public boolean hasWeaponInSlot() {
        return this.entityData.get(DATA_WEAPON) > 0;
    }

    /**
     * 电池（返回具体子类，外部需要直写时可用 {@code setEnergy/addEnergy}）。
     *
     * <p>约定：</p>
     * <ul>
     *   <li><b>给炮塔供电</b> → 用 {@code receiveEnergy}（受 maxReceive 节流，这是期望行为）</li>
     *   <li><b>设定电量</b>（读档 / 调试 / 初始供电）→ 用 {@code setEnergy/addEnergy}，
     *       否则会被 2000 的 maxReceive 截断</li>
     * </ul>
     */
    public TurretEnergyStorage getEnergyStorage() {
        return this.energy;
    }

    /** 直接设置热量并同步客户端（子类接管开火时用）。 */
    protected void setHeatDirect(float value) {
        this.heat = Mth.clamp(value, 0.0F, maxHeat());
        this.entityData.set(DATA_HEAT, this.heat);
    }

    /** 重置开火冷却（子类接管射速时用）。 */
    protected void resetFireCooldown() {
        this.fireCooldown = 0;
    }

    /**
     * 标记「本 tick 真的开过火」（子类接管开火链路时调用）。
     *
     * <p>存在的唯一目的：让父类的过热回落只在<b>未开火</b>的 tick 生效，
     * 消除「一边扫射一边降温」的数学倒挂。</p>
     */
    protected void noteFiredThisTick() {
        this.lastFireGameTick = this.level().getGameTime();
    }

    /** 当前是否处于过热锁定（默认只看热量是否到顶；子类可覆写更严格的门控）。 */
    public boolean isOverheatedLocked() {
        return isOverheated();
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

        // 【客户端】只推进平滑状态 —— 渲染层改为只读，见 getAimYawInterpolated。
        if (this.level().isClientSide) {
            tickClientSmoothing();
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        // ---------- 炮塔网络心跳（v3）----------
        //
        // 每 20 tick 向 TurretNetworkSavedData 上报一次状态，
        // 供战术电台显示「在线 / 故障 / 离线」。
        //
        // 为什么用 tickCount % 20：电台界面是 1 秒刷新一次，
        // 更频繁上报没有意义，反而浪费 SavedData 的写操作。
        if (this.tickCount % 20 == 0) {
            reportNetworkHeartbeat(level);
        }

        // ---------- 过热回落 ----------
        //
        // 【规则】过热值涨满后必须**降到 0** 才能再次开火，
        // 且下降速度是上升速度的 <b>1.5 倍</b>（作者指定）。
        //
        // 【为什么要按时间戳判断，而不是一个布尔 flag】
        // 之前用 `firedLastTick` 这个布尔量：
        //   tick() 开头 firedLastTick = firedThisTick; firedThisTick = false;
        //   …随后 tryFire 里 markFired() 把 firedThisTick 置 true
        // 问题出在「顺序」：父类 tick() **先**做冷却、**后**走 tickCombat→tryFire。
        // 所以第 N tick 冷却时读到的是第 N-1 tick 的结果，本身没错；
        // 但只要中间有一 tick 因为转向/重新对准而没进 tryFire（状态是 AIM/TRACK），
        // 那 tick 就会被当成「没开火」而冷却一次 —— 高速机炮在换目标的间歇
        // 被判定成「已停火」，热量就被反复啃掉，表现为「过热值上不去 / 掉得莫名其妙」。
        //
        // 现在改成比较**最近一次真正开火的游戏刻**：
        // 只有「距今超过 HEAT_COOL_DELAY_TICKS」才开始回落。
        // 这样换目标、短暂转向的那几 tick 不会误触发冷却。
        long nowTick = level.getGameTime();
        boolean cooledLongEnough = nowTick - this.lastFireGameTick >= HEAT_COOL_DELAY_TICKS;
        if (this.heat > 0.0F && cooledLongEnough) {
            this.heat = Math.max(0.0F, this.heat - heatCoolPerTickOf());
            this.entityData.set(DATA_HEAT, this.heat);
        }

        // 加特林自旋：只在 ENGAGE 且是加特林时累加
        if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.GATLING) {
            this.spinAngle = (this.spinAngle + SPIN_SPEED) % 360.0F;
            this.entityData.set(DATA_SPIN, this.spinAngle);
        }

        if (this.fireCooldown > 0) {
            this.fireCooldown--;
        }
        tickManualTimers();

        // 每 10 tick 尝试从周围的供能方块取电
        if (this.tickCount % 10 == 0) {
            drawPowerFromNeighbors(level);
        }

        // 每 20 tick 尝试「耗电回血」
        if (this.tickCount % 20 == 0) {
            tickSelfRepair();
        }

        // 【模块】自动供弹 / 维修纳米机
        tickAutoFeed(level);
        tickRepairNano(level);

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
        this.entityData.set(DATA_ENERGY, (float) this.energy.getEnergyStored() / energyCapacity());
        // 同步血量比例
        this.entityData.set(DATA_HEALTH, Mth.clamp(this.health / maxHealth(), 0.0F, 1.0F));
        // 同步弹药总数（客户端 HUD / 护目镜用；不必每 tick 刷，10 tick 一次足够）
        if (this.tickCount % 10 == 0) {
            pushAmmoToClient();
            // 过热上限一并同步：客户端算不出来（要读容器）
            this.entityData.set(DATA_MAX_HEAT, 100.0F * heatCapMultiplier());
            // 设置项同步（位打包）
            this.entityData.set(DATA_SETTINGS, this.settings.pack());
        }

        // v5.1 手动接管期间彻底关闭原本 AI 火控、索敌与随机扫视移动；
        // 若操作者离线、死亡、切维度或超出远程范围，自动解除接管防止永久锁死 AI
        if (isManualControlled() && this.level() instanceof ServerLevel sl) {
            var op = sl.getPlayerByUUID(this.manualOperatorUuid);
            if (!(op instanceof net.minecraft.server.level.ServerPlayer sp)
                    || !sp.isAlive()
                    || sp.level() != sl
                    || sp.distanceToSqr(this) > 512.0D * 512.0D) {
                setManualOperator(null);
            } else {
                this.target = null;
                resetTargetVelocityTracker();
                return;
            }
        }

        // 没有武器 / 没电 → OFFLINE，什么都不做
        if (!hasWeaponInSlot() || this.energy.getEnergyStored() <= 0) {
            this.target = null;
            resetTargetVelocityTracker();
            setState(TurretState.OFFLINE);
            return;
        }

        // 【必须走 getWeaponId()】内置武器的子类会覆写它；读字段会拿到默认 RIFLE，
        // 导致地狱火按步枪口径/射程/射速结算。
        TurretWeaponId weapon = getWeaponId();

        // ---------- 目标有效性 ----------
        if (this.target != null && !isTargetValid(this.target, weapon)) {
            // 目标失效（死亡 / 跑出范围 / 不再敌对）→ 释放火力租约，让别的塔接手
            TurretFireLease.release(this.getUUID(), this.target);
            this.target = null;
            // 换目标了，「打不了」计时归零（那是针对上一个目标的）
            this.unfireableTicks = 0;

            // 【提前标记】立刻从预标记表取下一个目标，
            // 而不是等到下个 tick 才重新扫描。
            // 这解决了「打完一个会愣一下才开始找下一个」的问题。
            long nowMark = level.getGameTime();
            LivingEntity next = TurretTargetMark.next(
                    this.getUUID(), nowMark,
                    id -> level.getEntity(id) instanceof LivingEntity le ? le : null,
                    e -> isTargetValid(e, weapon) && !isAbandonedRecently(e, nowMark) && canDirectlyEngage(level, weapon, e));
            if (next != null) {
                this.target = next;
            }
        }

        // ---------- 无目标：先取预标记，实在没有才扫视 ----------
        if (this.target == null && hasSmartModule()) {
            long nowMark = level.getGameTime();
            LivingEntity marked = TurretTargetMark.next(
                    this.getUUID(), nowMark,
                    id -> level.getEntity(id) instanceof LivingEntity le ? le : null,
                    e -> isTargetValid(e, weapon) && !isAbandonedRecently(e, nowMark) && canDirectlyEngage(level, weapon, e));
            if (marked != null) {
                this.target = marked;
            }
        }

        // ---------- 仍无目标：待机扫视（低频检测） ----------
        if (this.target == null) {
            resetTargetVelocityTracker();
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
    /** 回血消耗的电量（FE / HP）。 */
    protected int energyPerRepairPoint() {
        return 500;
    }

    /** 每次回血多少 HP。 */
    protected float repairPerTick() {
        return 1.0F;
    }

    /**
     * 消耗电量自我修复。
     *
     * <p>作者需求：<b>炮塔可以消耗电量回血</b>。</p>
     *
     * <ul>
     *   <li>每 20 tick 尝试一次（1 秒）</li>
     *   <li>每恢复 1 HP 消耗 {@link #energyPerRepairPoint()} FE</li>
     *   <li>电量不足时按比例少回，不会透支</li>
     *   <li>满血时不消耗电量</li>
     * </ul>
     */
    protected void tickSelfRepair() {
        if (this.health >= maxHealth() || this.health <= 0.0F) {
            return;
        }
        int perPoint = Math.max(1, energyPerRepairPoint());
        int stored = this.energy.getEnergyStored();
        if (stored < perPoint) {
            return;
        }
        float missing = maxHealth() - this.health;
        float want = Math.min(repairPerTick(), missing);
        int cost = Math.round(want * perPoint);
        int took = this.energy.extractEnergy(cost, false);
        if (took <= 0) {
            return;
        }
        float actual = Math.min(missing, took / (float) perPoint);
        this.health = Math.min(maxHealth(), this.health + actual);
        this.entityData.set(DATA_HEALTH, Mth.clamp(this.health / maxHealth(), 0.0F, 1.0F));
    }

    private void drawPowerFromNeighbors(ServerLevel level) {
        if (this.energy.getEnergyStored() >= energyCapacity()) {
            return;
        }
        BlockPos center = this.blockPosition();
        int r = POWER_SCAN_RADIUS;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (this.energy.getEnergyStored() >= energyCapacity()) {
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
                int want = Math.min(ENERGY_RECEIVE, energyCapacity() - this.energy.getEnergyStored());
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
     * 自动供弹模块（{@code AUTO_FEED}）。
     *
     * <h3>作者要求</h3>
     * <p>从相邻容器自动补弹，代价是<b>补弹时 1 秒硬直、不能开火</b>。</p>
     *
     * <h3>为什么用「硬直」而不是「慢慢补」</h3>
     * <p>如果把补给做成每 tick 搬一个，玩家永远感觉不到代价，
     * 这个模块就变成纯白嫖。所以做成<b>整批搬运 + 结算一次硬直</b>：
     * 补满一次停下来 20 tick，敌人正好能趁这个窗口冲上来。</p>
     *
     * <h3>补什么</h3>
     * <p>只补<b>当前武器口径</b>的弹药（{@link TurretItems#isAmmoFor}）。
     * 不补弹药盒 —— 盒子是「多格合一」的存储单位，
     * 从箱子里搬进炮塔没有意义，玩家自己放进去更直观。</p>
     */
    private void tickAutoFeed(ServerLevel level) {
        if (!hasModule(com.fib.fib.miscellaneous.turret.TurretModule.AUTO_FEED)) {
            return;
        }
        // 硬直中：不补弹、也不允许开火（开火门控见 isAutoFeedBusy）
        if (this.autoFeedCooldown > 0) {
            this.autoFeedCooldown--;
            return;
        }
        // 每 20 tick 才尝试一次，避免每 tick 扫一遍周围容器
        if (this.tickCount % 20 != 0) {
            return;
        }
        int moved = pullAmmoFromNeighbors(level);
        if (moved > 0) {
            // 补到了东西 → 进入 1 秒硬直
            this.autoFeedCooldown = AUTO_FEED_BUSY_TICKS;
        }
    }

    /** 补弹硬直剩余 tick。 */
    private int autoFeedCooldown;

    /** 补弹硬直时长（tick）。作者指定 1 秒。 */
    private static final int AUTO_FEED_BUSY_TICKS = 20;

    /** 是否因补弹而处于硬直（用于开火门控 / HUD）。 */
    public boolean isAutoFeedBusy() {
        return this.autoFeedCooldown > 0;
    }

    /**
     * 从周围容器搬运弹药到本炮塔弹药槽。
     *
     * @return 实际搬运的格数（0 = 没找到可用弹药）
     */
    private int pullAmmoFromNeighbors(ServerLevel level) {
        int movedCells = 0;
        BlockPos center = this.blockPosition();
        int r = POWER_SCAN_RADIUS;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                continue;
            }
            var cap = be.getCapability(
                    net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, null);
            if (cap.isPresent()) {
                movedCells += pullFromHandler(cap.orElse(null));
            }
            if (movedCells >= SLOT_AMMO_COUNT) {
                break;
            }
        }
        return movedCells;
    }

    /** 从某个物品处理器里搬弹药。 */
    private int pullFromHandler(net.minecraftforge.items.IItemHandler src) {
        if (src == null) {
            return 0;
        }
        int moved = 0;
        int slots = this.inventory.getSlots();
        for (int si = 0; si < src.getSlots(); si++) {
            var stack = src.getStackInSlot(si);
            if (stack.isEmpty() || !TurretItems.isAmmoFor(stack, getWeaponId())) {
                continue;
            }
            // 找一个能放的同种弹药槽（空的，或同物品且未满）
            for (int di = SLOT_AMMO_START; di < slots; di++) {
                var dst = this.inventory.getStackInSlot(di);
                if (!dst.isEmpty() && !net.minecraft.world.item.ItemStack.isSameItemSameTags(dst, stack)) {
                    continue;
                }
                int slotLimit = com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBox(stack)
                        ? stack.getMaxStackSize()
                        : AMMO_STACK_LIMIT;
                int room = dst.isEmpty() ? slotLimit : slotLimit - dst.getCount();
                if (room <= 0) {
                    continue;
                }
                int take = Math.min(room, stack.getCount());
                var extracted = src.extractItem(si, take, true);
                if (extracted.isEmpty()) {
                    continue;
                }
                var real = src.extractItem(si, extracted.getCount(), false);
                if (real.isEmpty()) {
                    continue;
                }
                if (dst.isEmpty()) {
                    this.inventory.setStackInSlot(di, real);
                } else {
                    var copy = dst.copy();
                    copy.grow(real.getCount());
                    this.inventory.setStackInSlot(di, copy);
                }
                moved++;
                break;
            }
        }
        return moved;
    }

    /**
     * 维修纳米机模块（{@code REPAIR_NANO}）。
     *
     * <h3>作者要求</h3>
     * <p>每 5 秒回 1 点结构值；<b>战斗中失效</b>；耗电大户。</p>
     *
     * <p>「战斗中失效」用 {@code engagedRecently} 判定：
     * 最近 5 秒内开过火就不修。这样玩家想修就得先停火，
     * 形成「打得爽 ↔ 修得快」的取舍。</p>
     */
    private void tickRepairNano(ServerLevel level) {
        if (!hasModule(com.fib.fib.miscellaneous.turret.TurretModule.REPAIR_NANO)) {
            return;
        }
        // 每 5 秒一次
        if (this.tickCount % REPAIR_NANO_INTERVAL != 0) {
            return;
        }
        // 战斗中失效：最近 5 秒内开过火
        if (this.level().getGameTime() - this.lastFireGameTick < REPAIR_NANO_INTERVAL) {
            return;
        }
        if (this.health >= maxHealth() || this.health <= 0.0F) {
            return;
        }
        // 耗电：比普通回血贵一倍
        int cost = REPAIR_NANO_ENERGY_PER_POINT;
        if (this.energy.extractEnergy(cost, true) < cost) {
            return;
        }
        this.energy.extractEnergy(cost, false);
        this.health = Math.min(maxHealth(), this.health + REPAIR_NANO_HP);
        this.entityData.set(DATA_HEALTH, Mth.clamp(this.health / maxHealth(), 0.0F, 1.0F));
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                this.getX(), this.getY() + 1.0D, this.getZ(), 4, 0.3D, 0.4D, 0.3D, 0.0D);
    }

    /** 维修纳米机的检查间隔（tick）。作者指定 5 秒。 */
    private static final int REPAIR_NANO_INTERVAL = 100;
    /** 每 5 秒回多少 HP。 */
    private static final float REPAIR_NANO_HP = 1.0F;
    /** 维修纳米机每点 HP 的耗电（普通回血是 500，这里翻倍）。 */
    private static final int REPAIR_NANO_ENERGY_PER_POINT = 1000;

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

    /** 清空目标速度追踪器（失去目标或离线时调用）。 */
    protected void resetTargetVelocityTracker() {
        this.trackedVelTargetId = null;
        this.trackedVelLastPos = null;
        this.trackedVelEma = Vec3.ZERO;
        this.trackedVelSamples = 0;
        this.trackedVelLastTick = -1;
    }

    /**
     * 每 tick 更新当前目标的真实位移速度（EMA 滤波）。
     *
     * <p>相比 {@code target.getDeltaMovement()}（受地面 0.546 摩擦和 -0.0784 伪重力畸变），
     * 用相邻 tick 位置差平滑得到的速度才能准确反映目标真实移动方向与速率。</p>
     */
    protected void updateTargetVelocityTracker(LivingEntity target) {
        if (target == null) {
            resetTargetVelocityTracker();
            return;
        }
        Vec3 curPos = target.position();
        java.util.UUID id = target.getUUID();
        if (!id.equals(this.trackedVelTargetId) || this.trackedVelLastPos == null
                || this.tickCount - this.trackedVelLastTick > 2) {
            this.trackedVelTargetId = id;
            this.trackedVelLastPos = curPos;
            this.trackedVelEma = TurretSmartChip.estimateTargetVelocity(target);
            this.trackedVelSamples = 1;
            this.trackedVelLastTick = this.tickCount;
            return;
        }
        int dt = this.tickCount - this.trackedVelLastTick;
        if (dt <= 0) {
            return;
        }
        Vec3 disp = curPos.subtract(this.trackedVelLastPos).scale(1.0D / dt);
        if (target.onGround()) {
            disp = new Vec3(disp.x, 0.0D, disp.z);
        }
        this.trackedVelLastPos = curPos;
        this.trackedVelLastTick = this.tickCount;
        // 瞬移或拉回导致的超大跳变不污染滤波器
        if (disp.lengthSqr() > 9.0D) {
            return;
        }
        double alpha = this.trackedVelSamples < 3 ? 0.6D : 0.35D;
        this.trackedVelEma = this.trackedVelEma.scale(1.0D - alpha).add(disp.scale(alpha));
        if (this.trackedVelEma.lengthSqr() < 1.0E-6D) {
            this.trackedVelEma = Vec3.ZERO;
        }
        this.trackedVelSamples++;
    }

    /** 获取当前目标滤波后的真实速度（格/tick）；未命中追踪缓存时回落到实时位移估算。 */
    protected Vec3 getTrackedTargetVelocity(LivingEntity target) {
        if (target == null) {
            return Vec3.ZERO;
        }
        if (target.getUUID().equals(this.trackedVelTargetId)
                && this.tickCount - this.trackedVelLastTick <= 2) {
            return this.trackedVelEma;
        }
        return TurretSmartChip.estimateTargetVelocity(target);
    }

    /**
     * 计算当前交战瞄准点（子类可覆写，如地狱火根据煤球弹 / 308 弹种分别解算）。
     */
    protected Vec3 computeCombatAimPoint(LivingEntity target, Vec3 muzzle, TurretWeaponId weapon) {
        if (!hasSmartModule()) {
            return target.getEyePosition();
        }
        Vec3 targetVel = getTrackedTargetVelocity(target);
        // 静止死区：0.015 格/tick（平方 0.000225），防止步行怪物（~0.10 格/tick）被旧 0.02 阈值误判为静止
        if (targetVel.lengthSqr() < 0.000225D) {
            return TurretSmartChip.weakPointOf(target);
        }
        double bulletSpeed = TurretSmartChip.bulletSpeedOf(weapon);
        return TurretSmartChip.predictAimPoint(target, targetVel, muzzle, bulletSpeed);
    }

    /** 跟踪 / 瞄准 / 开火。 */
    private void tickCombat(ServerLevel level, TurretWeaponId weapon, LivingEntity target) {
        updateTargetVelocityTracker(target);

        // 距离用「炮口 → 目标眼睛」，与真正的射击路径一致。
        // 之前用 position()（脚部）算距离，和眼睛位置差了 1 格多，
        // 近距离会出现「判定在射程内但射线其实打不到」的偏差。
        Vec3 muzzle = muzzlePosition();
        double dist = muzzle.distanceTo(target.getEyePosition());

        // 算瞄准点（由可覆写钩子统一计算，确保炮管指向与出膛弹道一致）
        Vec3 aimPoint = computeCombatAimPoint(target, muzzle, weapon);

        float wantYaw = yawTo(aimPoint);

        // 【预判转身】转向目标的**预计到达位置**，而不是当前位置。
        if (hasSmartModule() && this.target != null) {
            // 注意：这里原先又调了一次 yawTo(aimPoint)，与上面那行完全相同 ——
            // 属于冗余计算，直接用 wantYaw 即可。
            double leadDist = this.position().distanceTo(aimPoint);
            float diff = net.minecraft.util.Mth.wrapDegrees(wantYaw - this.aimYaw);
            // 预计转向耗时（tick）
            float turnTicks = Math.abs(diff) / Math.max(0.5F, effectiveYawSpeed());
            // 外推上限 10 tick，避免目标急转时预测到荒唐的位置
            turnTicks = net.minecraft.util.Mth.clamp(turnTicks, 0.0F, 10.0F);
            Vec3 vel = getTrackedTargetVelocity(this.target);
            if (vel.lengthSqr() > 0.000225D) {
                Vec3 predicted = aimPoint.add(vel.scale(turnTicks));
                // 外推后仍要保证距离合理（不能推到墙里）
                if (this.position().distanceTo(predicted) <= leadDist + 8.0D) {
                    wantYaw = yawTo(predicted);
                }
            }
        }

        // 【俯仰夹取】型号机械限位与武器安全限位取交集。
        //
        // 旧写法是 clampProfilePitch(weapon.clampPitchSafe(...))：
        // 先被武器限位夹到 [-42.5, +54]，再被型号限位夹到 [-90, +45]，
        // 交集只剩 [-42.5, +45] —— 防空炮**永远抬不到 90°**，
        // 打不到正头顶的飞行目标。
        //
        // 现在抽成可覆写钩子：默认仍取交集（模块化炮塔行为不变），
        // 地狱火覆写为直接用型号限位 [-90, +45]。
        float wantPitch = clampAimPitch(weapon, pitchTo(aimPoint));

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
        // 有效射程走可覆写钩子：地狱火的探测是 3 倍，射程也应同比放大，
        // 否则「看得见（144 格）但打不到（40 格）」，状态永远停在 TRACK。
        if (dist > effectiveDamageRange(weapon) || dist < effectiveMinRange(weapon)) {
            setState(TurretState.TRACK);
            if (!trySwitchToDirectTarget(level, weapon, target)) {
                noteUnfireable(level, true);
            }
            return;
        }
        if (!isReachablePitch(weapon, aimPoint)) {
            // 目标进入机械俯仰死区（如贴脚/正头顶超限位），立即尝试切换可射击目标并快速放弃
            setState(TurretState.TRACK);
            if (!trySwitchToDirectTarget(level, weapon, target)) {
                noteUnfireable(level, true);
            }
            return;
        }
        if (!aligned) {
            setState(TurretState.AIM);
            noteUnfireable(level, false);
            return;
        }
        // 【视线判定】炮口到目标之间有实心方块 → 只跟踪不开火，并每 5 tick 扫描射界内可直接开火的新目标立刻切换。
        if (!hasClearShotToEntity(level, target, aimPoint)) {
            setState(TurretState.TRACK);
            if (!trySwitchToDirectTarget(level, weapon, target)) {
                noteUnfireable(level, true);
            }
            return;
        }
        if (shouldHoldFireForHeat()) {
            setState(TurretState.COOLDOWN);
            noteUnfireable(level);
            return;
        }
        // 【没机炮弹药 ≠ 完全不能开火】
        //
        // 作者反馈：**没子弹时火箭弹也不能发射**。
        // 原因是这里 `return` 掉了整个 tickCombat，根本走不到 tryFire，
        // 而导弹是在 tryFire 里发射的。
        //
        // 现在：没机炮弹药也继续走流程（导弹仍然能打），
        // 由 `canFireCannon()` 单独决定机炮是否可用。
        // 只有「机炮弹药和火箭弹都没有」才算真正打不了、要交还租约。
        boolean hasCannonAmmo = hasAmmo();
        boolean hasRocketAmmo = hasRocketAmmoForFire();
        if (!hasCannonAmmo && !hasRocketAmmo) {
            setState(TurretState.COOLDOWN);
            noteUnfireable(level);
            return;
        }
        // 【自动供弹硬直】补弹期间不能开火（作者指定代价）
        if (isAutoFeedBusy()) {
            setState(TurretState.COOLDOWN);
            return;
        }

        // 【火力租约 —— 只降级，不禁止】
        //
        // 作者指定的语义：
        //   · 被别的塔租走的目标，本塔**仍然可以打**，只是优先级降低；
        //   · 「已满员就不打」是错的 —— 旧实现里这会让本塔一直锁着它、
        //     反复申请失败，表现为「锁着一个目标却永远不开火」。
        //
        // 既然只是优先级问题，这里就**不需要在开火前申请租约**，
        // 直接开火即可；真正开火成功后再 claimFired() 登记。
        // 目标选择的降级逻辑在 findTargetInSector() 里处理。
        setState(TurretState.ENGAGE);
        // 【自动开火开关】GUI 可关闭「自动开火」：只瞄准不射击。
        // 用途：布防时避免误伤/误拆，或省弹药。
        if (!this.settings.isAutoFire()) {
            return;
        }
        boolean fired = tryFire(level, weapon, target);
        if (fired) {
            // 开火成功 → 登记「我正在打它」，并清零「打不了」计时
            this.unfireableTicks = 0;
            if (this.settings.isNetworkShare()) {
                TurretFireLease.claimFired(level, this.getUUID(), target,
                        leaseTicksFor(weapon));
            }
        } else {
            // 本 tick 没打出去（没弹/没电/预热中）→ 累计，满 2 秒交还租约
            noteUnfireable(level);
        }
    }

    /**
     * 累计「打不了」的 tick 数，满 {@link TurretFireLease#RELEASE_AFTER_UNFIREABLE_TICKS}
     * 就主动释放租约。
     *
     * <p>作者指定：<b>没弹药、或被阻挡超过 2 秒，该炮塔废弃对这个目标的租约</b>。</p>
     *
     * <p>所有调用点都是「本 tick 打不了」，所以不需要 boolean 参数
     * （IDE 会提示「形参 counts 的值始终为 true」）。</p>
     */
    private void noteUnfireable(ServerLevel level) {
        noteUnfireable(level, false);
    }

    /**
     * @param fastAbandon 遮挡 / 超距 / 俯仰死区时设为 true，1 秒（20 tick）即放弃目标并进入冷却，避免死锁打不到的敌人
     */
    private void noteUnfireable(ServerLevel level, boolean fastAbandon) {
        this.unfireableTicks++;
        int limit = fastAbandon
                ? Math.min(20, TurretFireLease.RELEASE_AFTER_UNFIREABLE_TICKS)
                : TurretFireLease.RELEASE_AFTER_UNFIREABLE_TICKS;
        if (this.unfireableTicks >= limit) {
            LivingEntity tgt = this.target;
            if (tgt != null) {
                TurretFireLease.release(this.getUUID(), tgt);
                // 记住它，冷却期内不再选（多目标表，避免 2 个以上不可达敌人来回乒乓锁死）
                this.abandonedTargets.put(tgt.getUUID(), level.getGameTime() + ABANDONED_COOLDOWN_TICKS);
            }
            this.unfireableTicks = 0;
            this.target = null;
        }
    }

    /**
     * 当当前锁定目标被墙遮挡、移出射程或进入俯仰死区时，每 5 tick 尝试立刻切换到射界内可直接开火的新目标。
     */
    private boolean trySwitchToDirectTarget(ServerLevel level, TurretWeaponId weapon, LivingEntity currentTarget) {
        if (this.unfireableTicks % 5 != 0) {
            return false;
        }
        LivingEntity alt = findTargetInSector(level, weapon);
        if (alt != null && alt != currentTarget && canDirectlyEngage(level, weapon, alt)) {
            TurretFireLease.release(this.getUUID(), currentTarget);
            this.abandonedTargets.put(currentTarget.getUUID(), level.getGameTime() + ABANDONED_COOLDOWN_TICKS);
            this.target = alt;
            this.unfireableTicks = 0;
            resetTargetVelocityTracker();
            return true;
        }
        return false;
    }

    /** 目标点是否处于本炮塔机械俯仰角可达范围内（误差 <= 8°）。 */
    private boolean isReachablePitch(TurretWeaponId weapon, Vec3 aimPoint) {
        float rawPitch = pitchTo(aimPoint);
        float clamped = clampAimPitch(weapon, rawPitch);
        return Math.abs(rawPitch - clamped) <= 8.0F;
    }

    /** 判断目标此刻是否在有效射程内、俯仰可达且视线通畅（可直接开火命中）。 */
    private boolean canDirectlyEngage(ServerLevel level, TurretWeaponId weapon, LivingEntity e) {
        if (e == null || !e.isAlive()) return false;
        Vec3 muzzle = muzzlePosition();
        Vec3 eye = e.getEyePosition();
        double dist = muzzle.distanceTo(eye);
        if (dist > effectiveDamageRange(weapon) || dist < effectiveMinRange(weapon)) {
            return false;
        }
        if (!isReachablePitch(weapon, eye) && !isReachablePitch(weapon, e.getBoundingBox().getCenter())) {
            return false;
        }
        return hasClearShotToEntity(level, e, eye);
    }

    /**
     * 放弃目标后的冷却时长（tick）。
     *
     * <p>60 tick = 3 秒：给目标一个「走开或让我换个角度」的机会，
     * 也避免两台塔在同一个打不到的目标上反复争夺。</p>
     */
    private static final int ABANDONED_COOLDOWN_TICKS = 60;

    /** 该目标是否还在「刚被放弃」的冷却期内。 */
    private boolean isAbandonedRecently(LivingEntity e, long now) {
        if (this.abandonedTargets.isEmpty()) return false;
        Long until = this.abandonedTargets.get(e.getUUID());
        if (until == null) return false;
        if (now >= until) {
            this.abandonedTargets.remove(e.getUUID());
            return false;
        }
        return true;
    }

    /** 连续打不了的 tick 数。 */
    private int unfireableTicks;

    /**
     * 被放弃的目标 UUID + 冷却到期刻。
     *
     * <p>放弃之后如果立刻又被选回来，就会陷入
     * 「选中 → 打不了 2 秒 → 放弃 → 立刻重选」的死循环，
     * 表现为炮塔对着打不到的目标反复抽搐。冷却期内跳过它。</p>
     */
    private final java.util.Map<java.util.UUID, Long> abandonedTargets = new java.util.HashMap<>();

    /** 租约时长（tick）。 */
    private int leaseTicksFor(TurretWeaponId weapon) {
        return Math.max(20, shotsIntervalOf(weapon) * 3);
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
    /**
     * 炮口到瞄准点之间是否畅通。
     *
     * <h3>玻璃不算墙</h3>
     * <p>{@code ClipContext.Block.COLLIDER} 会把玻璃也算成"挡住"，
     * 于是隔着玻璃窗就无法开火——但玻璃本来就该被打碎，不该当掩体。</p>
     *
     * <h3>热成像可以「透视一层墙」</h3>
     * <p>作者要求：装了热成像后，<b>能探测并攻击一层墙壁后面</b>的目标。
     * 实现上分两步：</p>
     * <ol>
     *   <li>探测阶段（{@link #findTargetInSector}）已经靠
     *       {@code THERMAL} 的 ×1.25 加成与全向近感圈发现目标；</li>
     *   <li>开火阶段原本会被这里拦下 —— 所以装了热成像时，
     *       允许<b>穿透一层</b>非玻璃实心方块。</li>
     * </ol>
     * <p>限制「一层」而不是无限穿透：否则炮塔会隔着整座山对着地底打，
     * 既不合理也浪费弹药。热成像的语义是「看到墙后的人」，
     * 不是「雷达透视地形」。</p>
     */
    private boolean hasClearShot(ServerLevel level, Vec3 aimPoint) {
        return hasClearShot(level, aimPoint, 0);
    }

    /**
     * 对生物目标做宽容视线检查：先测瞄准点，若被树叶/屋檐等遮挡再测包围盒中心，
     * 避免大体型灾厄头部被轻微遮挡时误判为「完全打不到」。
     */
    private boolean hasClearShotToEntity(ServerLevel level, LivingEntity target, Vec3 aimPoint) {
        if (hasClearShot(level, aimPoint, 0)) {
            return true;
        }
        Vec3 center = target.getBoundingBox().getCenter();
        if (center.distanceToSqr(aimPoint) > 0.04D && hasClearShot(level, center, 0)) {
            return true;
        }
        return false;
    }

    /**
     * 带穿透层数的视线检测。
     *
     * <p><b>为什么用俯仰轴心而不是 {@code muzzlePosition()}</b>：
     * {@code muzzlePosition()} 会沿<b>当前 aimYaw/aimPitch</b> 伸出枪管，
     * 而这两个值是逐 tick 逼近的 —— 用它做视线判定会造成循环依赖：
     * 瞄准角还没转到位时，射线起点就偏了，判定结果随瞄准角抖动，
     * 表现为「明明看得见却偶尔不开火」。</p>
     *
     * <p>俯仰轴心是固定点，不依赖当前瞄准角，判定稳定。</p>
     *
     * @param piercedSoFar 已经穿透过的实心方块层数
     */
    private boolean hasClearShot(ServerLevel level, Vec3 aimPoint, int piercedSoFar) {
        Vec3 from = getPitchAxisPosition();
        return raycastLos(level, from, aimPoint, 0, piercedSoFar);
    }

    private boolean raycastLos(ServerLevel level, Vec3 cursor, Vec3 aimPoint,
                               int glassLayers, int piercedSoFar) {
        if (glassLayers > MAX_GLASS_LAYERS) {
            return false;
        }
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
        Vec3 dir = aimPoint.subtract(cursor).normalize();

        // 玻璃：不算阻挡，直接穿过去（不计入热成像的「一层」）
        if (com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state)) {
            return raycastLos(level, hit.getLocation().add(dir.scale(0.05D)),
                    aimPoint, glassLayers + 1, piercedSoFar);
        }

        // 实心墙：具备「炸墙」权限时允许穿透一层
        if (canFireThroughWall() && piercedSoFar < 1) {
            // 从墙后方继续测：偏移到命中面之后，避免同一个面被反复命中
            return raycastLos(level, hit.getLocation().add(dir.scale(0.05D)),
                    aimPoint, glassLayers + 1, piercedSoFar + 1);
        }
        return false;  // 撞到真正的墙（或穿透配额用完）
    }

    /**
     * 是否有可用的火箭弹（可覆写）。
     *
     * <p>父类默认 {@code false}（模块化炮塔没有导弹仓）。
     * 盖特地狱火覆写为「弹仓有弹 + 弹药槽里有火箭弹」。</p>
     *
     * <p>用途：让「没机炮弹药但还有火箭弹」的炮塔<b>不整体停火</b>，
     * 而是继续走开火流程去发导弹。</p>
     */
    protected boolean hasRocketAmmoForFire() {
        return false;
    }

    /**
     * 是否具备「透视一层墙」的能力（可覆写）。
     *
     * <p>默认看热成像模块。作者要求：<b>装热成像后可探测到一层墙壁后面的人</b>。</p>
     *
     * <p>但「能看到」不等于「能打穿」—— 是否允许对墙后目标开火，
     * 还要看 {@link com.fib.fib.miscellaneous.turret.TurretSettings#isRocketBreachWalls()}
     * 这类开关（作者要求默认不许炸墙攻击）。</p>
     */
    protected boolean canSeeThroughWalls() {
        return hasModule(com.fib.fib.miscellaneous.turret.TurretModule.THERMAL);
    }

    /**
     * 是否允许「隔着墙」实际开火。
     *
     * <p>作者的两条要求叠加后得到这个语义：</p>
     * <ul>
     *   <li>热成像 → 能<b>探测</b>到墙后的人（{@link #canSeeThroughWalls()}）；</li>
     *   <li>但真正<b>打穿</b>墙后目标，需要玩家在 GUI 里显式开启
     *       「火箭弹炸墙」（{@link com.fib.fib.miscellaneous.turret.TurretSettings#isRocketBreachWalls()}），
     *       默认关闭。</li>
     * </ul>
     * <p>也就是说：装热成像只是「看得见」，开开关才「打得穿」。
     * 这样既满足侦察价值，又不会让炮塔被动拆家。</p>
     */
    protected boolean canFireThroughWall() {
        return canSeeThroughWalls() && this.settings.isRocketBreachWalls();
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
    /**
     * 俯仰轴心位置（不含沿视线的枪管伸出）。
     *
     * <p>用来计算"先横向偏移、再沿视线伸出"的炮口位置，
     * 避免在已伸出的点上叠加横向偏移造成子弹斜飞。</p>
     */
    protected Vec3 getPitchAxisPosition() {
        return new Vec3(this.getX(), this.getY() + pitchAxisHeight(), this.getZ());
    }

    protected Vec3 muzzlePosition() {
        double axisY = this.getY() + pitchAxisHeight();
        Vec3 axis = new Vec3(this.getX(), axisY, this.getZ());
        // 沿当前瞄准方向伸出枪管长度，得到真正的枪口
        Vec3 dir = viewVector(this.aimPitch, this.aimYaw).normalize();
        return axis.add(dir.scale(muzzleArm()));
    }

    /**
     * 俯仰轴离地高度（格，可覆写）。
     *
     * <p>默认 {@code 18.25/16 = 1.14 格}（geo 实测 {@code 俯仰} pivot）。
     * 子类模型若枢轴不同可覆写。</p>
     */
    protected double pitchAxisHeight() {
        return PITCH_AXIS_HEIGHT;
    }

    /** 俯仰轴离地高度（格）：geo 实测 {@code 俯仰} pivot Y = 18.25 / 16。 */
    protected static final double PITCH_AXIS_HEIGHT = 18.25D / 16.0D;

    /**
     * 枪口沿瞄准方向伸出俯仰轴的力臂（格）。
     *
     * <p>按 geo 实测：{@code 俯仰} pivot z = 7.625，转管末端 z ≈ −13.5375，
     * 力臂 = (7.625 + 13.5375) / 16 ≈ <b>1.32 格</b>。
     * 旧值 1.0 让炮口比模型实际位置短 0.3 格，近距离会明显打偏。</p>
     */
    protected double muzzleArm() {
        return MUZZLE_ARM;
    }

    /** 枪口力臂缺省值（geo 实测）。 */
    private static final double MUZZLE_ARM = 1.32D;

    // ==================================================================
    // 开火
    // ==================================================================

    protected boolean tryFire(ServerLevel level, TurretWeaponId weapon, LivingEntity target) {
        if (this.fireCooldown > 0) {
            return false;
        }
        // 大威力枪：上一发动画没播完不开第二发（作者要求）
        if (heavyAnimBusy()) {
            return false;
        }
        // 白名单 P3 完全避免误伤：弹道（含爆炸半径）上有 P3 保护目标时立即停火并尝试换目标
        double blastR = (weapon == TurretWeaponId.ROCKET || getAmmoType().explosive) ? 3.0D : 0.0D;
        if (isLineOfFireBlockedByProtectedFriendly(level, muzzlePosition(), target.getBoundingBox().getCenter(), target, 3, blastR)) {
            trySwitchToDirectTarget(level, weapon, target);
            return false;
        }
        // 电量
        if (this.energy.extractEnergy(ENERGY_PER_SHOT, true) < ENERGY_PER_SHOT) {
            setState(TurretState.COOLDOWN);
            return false;
        }
        // 弹药
        if (!consumeAmmo(level)) {
            setState(TurretState.COOLDOWN);
            return false;
        }
        this.energy.extractEnergy(ENERGY_PER_SHOT, false);

        // 【钩子】子类可覆写为多发连射（如盖特地狱火每 tick 2/4/6 发曳光弹）。
        // 返回 true 表示「子类已自行结算伤害」，父类不再做瞬时命中，
        // 否则会出现「子类打了一发曳光弹 + 父类又结算一次」的双重伤害。
        boolean subclassHandled = onFireTick(level, target);
        TurretAmmoType ammo = getAmmoType();
        if (!subclassHandled) {
            if (weapon == TurretWeaponId.FLAME) {
                Vec3 from = muzzlePosition();
                Vec3 dir = target.getBoundingBox().getCenter().subtract(from);
                TurretBallistics.fireFlamethrower(level, this, from, dir, ammo, null);
            } else {
                // 父类的瞬时命中模型（模块化炮塔用这条）
                TurretBallistics.fire(level, this, weapon, target, ammo);
            }
        }

        // 施加仇恨：谁被我打中，谁就来打我（作者指定「谁打我我就打谁」）
        // 注意：原版 Mob#setTarget 只接受 LivingEntity，炮塔是 Entity，
        // 所以不能走 AI 目标那一层，见 TurretAggro 的类注释。
        TurretAggro.provoke(level, target, this.getUUID());

        // 过热与射速
        //
        // 【关键】父类只该为「一发」累加。地狱火是多发/tick 的，
        // 它自己在 onFireTick 里按**实际发射发数**结算（addHeatForHellfire），
        // 所以它把 heatPerShotOfForParent() 覆写为 0，避免同一发热量加两遍。
        this.heat = Math.min(maxHeat(), this.heat + heatPerShotOfForParent(weapon));
        this.entityData.set(DATA_HEAT, this.heat);
        int interval = shotsIntervalOf(weapon);
        // 高爆弹：TACZ 的 ammo_mod_he 有 rpm ×0.85，即间隔 ÷0.85
        if (ammo.explosive) {
            interval = Math.max(1, Math.round(interval / 0.85F));
        }
        this.fireCooldown = interval;

        // 大威力枪：记下动画起点，并强制从第 0 帧重播，保证「一枪一动画」
        if (weapon == TurretWeaponId.HEAVY) {
            noteHeavyAnimStarted();
            forcePlayHeavy();
        }

        // 【音效】喷火器由 fireFlamethrower 播放专属呼啸音效；其余武器走默认音效。
        if (weapon != TurretWeaponId.FLAME) {
            playFireSound(level, weapon);
        }

        // 标记本 tick 开过火 —— 过热冷却按「距上次开火的时间」门控
        noteFiredThisTick();
        return true;
    }

    /** 开火音效（子类可覆写）。 */
    protected void playFireSound(ServerLevel level, TurretWeaponId weapon) {
        level.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.NEUTRAL, 1.0F, 1.6F);
    }

    /**
     * 父类自身应累加的过热（可覆写）。
     *
     * <p>默认等于 {@link #heatPerShotOf}。地狱火覆写为 {@code 0}，
     * 因为它已经在 {@code onFireTick} 里按<b>实际发射发数</b>累加过了 ——
     * 两处都加会让过热涨速翻倍。</p>
     */
    protected float heatPerShotOfForParent(TurretWeaponId weapon) {
        return heatPerShotOf(weapon);
    }

    /** 两发之间的间隔（可覆写）。 */
    protected int shotsIntervalOf(TurretWeaponId weapon) {
        return shotsInterval(weapon);
    }

    /**
     * 开火钩子（子类覆写）。
     *
     * <p>默认什么都不做 —— 父类的 {@code TurretBallistics.fire} 是「瞬时命中」模型，
     * 一发结算一次。子类若要改成真实投射物（曳光弹）或每 tick 多发，
     * 就覆写这里并自行结算。</p>
     */
    protected boolean onFireTick(ServerLevel level, LivingEntity target) {
        return false;   // 默认不接管，交回父类的瞬时命中
    }

    /** 炮口位置（供子类生成投射物）。 */
    protected net.minecraft.world.phys.Vec3 getMuzzlePosition() {
        return muzzlePosition();
    }

    /** 消耗一发机炮弹药（供子类使用）。 */
    protected boolean consumeAmmoForHellfire(ServerLevel level) {
        return consumeAmmo(level);
    }

    /**
     * 地狱火专用扣弹（可指定是否优先煤球弹）。
     *
     * <p>{@code spawnTracer} 会先决定这一发打什么弹，再把结果传进来，
     * 保证「扣的弹」与「打出去的弹」一致 ——
     * 否则会出现「扣了 308、却打出一颗煤球」的错配。</p>
     */
    protected boolean consumeAmmoForHellfire(ServerLevel level, boolean preferCoalBall) {
        return consumeAmmo(level, preferCoalBall);
    }
    /**
     * 每发产生的过热（可覆写）。
     *
     * <p>默认走 {@link #heatPerShot}；盖特地狱火覆写它来实现
     * 「连续开火 30 秒才过热」（每次开火打 2~6 发，热量需按发数归一化）。</p>
     */
    protected float heatPerShotOf(TurretWeaponId weapon) {
        return heatPerShot(weapon);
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

    /**
     * 智能火控是否生效。
     *
     * <p>默认看智能槽是否装了芯片；盖特地狱火覆写为 {@code true}
     * （内置火控，不需要芯片 —— 作者指定）。</p>
     */
    public boolean hasSmartModule() {
        return builtinSmartFireControl()
                || com.fib.fib.miscellaneous.turret.TurretModule.of(
                        this.inventory.getStackInSlot(SLOT_SMART))
                        == com.fib.fib.miscellaneous.turret.TurretModule.SMART;
    }

    /**
     * 是否内置智能火控（不需要芯片）。
     *
     * <p>默认 {@code false}；盖特地狱火作为防空炮覆写为 {@code true}，
     * 因为它本体自带雷达与光电桅杆，火控是硬件能力。</p>
     */
    /** 是否是防空型号（会影响目标优先级：飞行目标优先）。 */
    protected boolean isAntiAirProfile() {
        return builtinSmartFireControl();
    }

    /**
     * 模块槽是否启用（地狱火等内置武器型号可关闭）。
     *
     * <h3>⚠ 这个开关以前是「死的」</h3>
     * <p>旧代码里 {@code isModuleSlotEnabled()} <b>没有任何调用点</b>：
     * 地狱火覆写它返回 {@code false} 声明「不接受模块」，
     * 但 {@link #hasModule} / {@link #hasArmorPlate} 照常读槽位，
     * 于是模块<b>效果全都在生效</b>，只是 GUI 上没人管。
     * 这是「声明与行为不一致」的典型。</p>
     *
     * <p>现在 {@link #hasModule} / {@link #hasArmorPlate} 都会先问这个开关，
     * 语义才自洽。</p>
     */
    public boolean isModuleSlotEnabled() {
        return true;
    }

    /** 该模块槽是否真的「装着且被承认」。 */
    private boolean moduleActive(com.fib.fib.miscellaneous.turret.TurretModule m) {
        if (!isModuleSlotEnabled()) {
            return false;
        }
        return com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_MODULE_A)) == m
                || com.fib.fib.miscellaneous.turret.TurretModule.of(
                        this.inventory.getStackInSlot(SLOT_MODULE_B)) == m;
    }

    /** 当前目标（供子类查询）。 */
    public LivingEntity getTargetEntity() {
        return this.target;
    }

    /** 是否处于扎堆态势（子类可覆写，用于连续扫射）。 */
    protected boolean isCrowdSituation() {
        return false;
    }

    protected boolean builtinSmartFireControl() {
        return false;
    }

    /**
     * 装甲槽是否装了装甲板。
     *
     * <p>受 {@link #isModuleSlotEnabled()} 约束：地狱火若声明「不接受模块」，
     * 这里就返回 false，{@code maxHealth()} 与减伤才不会偷偷生效。</p>
     */
    public boolean hasArmorPlate() {
        if (!isModuleSlotEnabled()) {
            return false;
        }
        return com.fib.fib.miscellaneous.turret.TurretModule.of(
                this.inventory.getStackInSlot(SLOT_ARMOR))
                == com.fib.fib.miscellaneous.turret.TurretModule.ARMOR_PLATE;
    }

    /**
     * 两个通用模块槽里是否有指定模块。
     *
     * <p>受 {@link #isModuleSlotEnabled()} 约束（见其注释：这个开关以前是死的）。</p>
     */
    public boolean hasModule(com.fib.fib.miscellaneous.turret.TurretModule m) {
        return moduleActive(m);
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
        // 型号倍率（地狱火 = 3 倍）× 模块修正
        double m = profileDetectMultiplier() * (hasSmartModule() ? 1.0D : 0.5D);
        if (hasModule(com.fib.fib.miscellaneous.turret.TurretModule.THERMAL)) {
            m *= 1.25D;
        }
        return m;
    }

    public double detectRadiusMultiplier() {
        double m = profileDetectMultiplier() * (hasSmartModule() ? 1.0D : 0.8D);
        if (hasModule(com.fib.fib.miscellaneous.turret.TurretModule.THERMAL)) {
            m *= 1.25D;
        }
        return m;
    }

    /**
     * 型号级探测半径倍率（可覆写）。
     *
     * <p>默认 1.0；盖特地狱火覆写为 3.0（作者指定：探测是炮塔的 3 倍）。
     * 放在这里而不是乘在武器参数上，是因为「探测能力」属于炮塔本体
     * （雷达/光电桅杆），不该随换枪而变。</p>
     */
    protected double profileDetectMultiplier() {
        return 1.0D;
    }

    /**
     * 型号级俯仰限位（可覆写）。
     *
     * <p>默认不限制；盖特地狱火覆写为 <b>-45°~+90°</b>（作者指定）。</p>
     *
     * <p>与武器限位的关系：<b>先型号、后武器</b>。型号限位是「机械结构允许的范围」
     * （由炮塔本体决定），武器限位是「这把枪在这个结构上的安全范围」
     * （由枪管长度与干涉决定），两者取交集才正确。</p>
     */
    protected float clampProfilePitch(float pitch) {
        return pitch;
    }

    /**
     * 瞄准俯仰的最终夹取（型号限位 × 武器限位）。
     *
     * <p>默认取<b>交集</b>：{@code clampProfilePitch(weapon.clampPitchSafe(pitch))}，
     * 也就是模块化炮塔原有的行为。</p>
     *
     * <p>子类若机械结构与武器无关（例如内置机炮的防空炮），
     * 可以覆写为<b>直接按型号限位</b>，否则武器限位会把型号的上限再夹回去。</p>
     */
    protected float clampAimPitch(TurretWeaponId weapon, float pitch) {
        return clampProfilePitch(weapon.clampPitchSafe(pitch));
    }

    /** 供客户端手动视角同步当前炮塔真实机械俯仰限位。 */
    public float clampManualPitch(float pitch) {
        return clampAimPitch(getWeaponId(), pitch);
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
    /**
     * 过热回落速度（每 tick）。
     *
     * <p>默认等于 {@link #HEAT_COOL_PER_TICK}；盖特地狱火覆写为
     * 「上升速度 × 1.5」（作者指定）。</p>
     */
    protected float heatCoolPerTickOf() {
        return HEAT_COOL_PER_TICK;
    }

    /** 过热是否已满（满了必须降到 0 才能再开火）。 */
    public boolean isOverheated() {
        return this.heat >= maxHeat();
    }

    /**
     * 过热上限。
     *
     * <h3>为什么必须同步，不能现算</h3>
     * <p>{@link #heatCapMultiplier()} 依赖 {@code hasModule(COOLING)}，
     * 而那个方法读的是 {@code ItemStackHandler} —— <b>客户端那份永远是空的</b>。
     * 于是客户端算出来的 {@code maxHeat()} 恒为 100，
     * 而服务端的真实上限可能是 180：</p>
     * <ul>
     *   <li>HUD 用 {@code heat / maxHeat()} 算百分比 → <b>百分比是错的</b>；</li>
     *   <li>{@code shouldHoldFireForHeat()} 在客户端读到的是过期的 heat 值 → 判定错乱。</li>
     * </ul>
     * <p>所以上限要在服务端算好后<b>同步下来</b>（{@link #DATA_MAX_HEAT}），
     * 客户端直接读同步值。</p>
     */
    public float maxHeat() {
        if (this.level().isClientSide) {
            float synced = this.entityData.get(DATA_MAX_HEAT);
            // 首帧同步还没到达时 synced 为 0，退回到 100 避免除零/满条
            return synced > 0.0F ? synced : 100.0F;
        }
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
        if (!t.isAllowedFor(getWeaponId())) {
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

        // 【垂直裁剪】地狱火的探测半径是 144 格，若用 inflate(r, r, r)
        // 就是一个 288³ 的立方体查询 —— 实体密集时会明显掉 tick。
        //
        // 垂直方向单独限制到 ±DETECT_VERTICAL_RANGE：
        // 地面目标不需要那么高的盒子，而防空目标（幻翼/恶魂/飞行怪）
        // 也很少悬在 128 格以上的正上方。这是一个「几乎不丢目标、但省很多」的折中。
        double vy = Math.min(r, DETECT_VERTICAL_RANGE);
        Vec3 selfPos = this.position();
        double maxXZ2 = r * r;
        List<LivingEntity> rawNearby = com.fib.fib.miscellaneous.turret.TurretSpatialCache.queryLiving(
                level, selfPos.x, selfPos.y, selfPos.z, r, vy);
        List<LivingEntity> candidates = new java.util.ArrayList<>();
        for (LivingEntity e : rawNearby) {
            if (!e.isAlive() || e.isSpectator()) continue;
            double dx = e.getX() - selfPos.x;
            double dz = e.getZ() - selfPos.z;
            if (dx * dx + dz * dz > maxXZ2) continue;
            if (Math.abs(e.getY() - selfPos.y) > vy) continue;
            if (isHostileToTurret(e)) {
                candidates.add(e);
            }
        }

        // 智能芯片启用「攻击玩家者优先 / 灾厄优先 / 残血补刀」的评分
        boolean smart = hasSmartModule();
        Player owner = getOwner();
        Vec3 pos = this.position();
        double minR = effectiveMinRange(weapon);
        double maxR = effectiveDamageRange(weapon);
        double minR2 = minR * minR;
        double maxR2 = maxR * maxR;

        java.util.List<ScoredTarget> scored = new java.util.ArrayList<>();
        long nowTickForAbandon = level.getGameTime();
        if (!this.abandonedTargets.isEmpty()) {
            this.abandonedTargets.entrySet().removeIf(en -> nowTickForAbandon >= en.getValue());
        }
        for (LivingEntity e : candidates) {
            double d2 = e.distanceToSqr(this);
            boolean near = d2 <= detectR * detectR;
            boolean sector = d2 <= sectorR * sectorR && inSectorFromBase(e, weapon);
            if (!near && !sector) {
                continue;
            }
            if (isAbandonedRecently(e, nowTickForAbandon)) {
                continue;
            }
            double score = smart
                    ? TurretSmartChip.targetScore(e, pos, owner, isAntiAirProfile())
                    : d2;
            int blPrio = getBlacklistPriority(e);
            if (blPrio > 0) {
                score -= blPrio * 10_000.0D;
            }
            if (isLineOfFireBlockedByProtectedFriendly(level, muzzlePosition(), e.getEyePosition(), e, 2, 0.0D)) {
                score += 50_000.0D;
            }
            if (smart && this.settings.isNetworkShare()
                    && TurretFireLease.shouldDeprioritize(level, this.getUUID(), e)) {
                score += LEASED_TARGET_PENALTY;
            }
            scored.add(new ScoredTarget(e, score));
        }

        if (scored.isEmpty()) {
            return null;
        }
        scored.sort(java.util.Comparator.comparingDouble(t -> t.score));

        // 优先挑选「在有效射程内、俯仰可达且视线通畅」的最高优先级目标（最多对前 32 个高优候选做校验）
        LivingEntity bestFireable = null;
        LivingEntity bestVisibleTrack = null;
        int losChecked = 0;
        for (ScoredTarget t : scored) {
            LivingEntity e = t.entity;
            if (losChecked >= 32) {
                break;
            }
            losChecked++;
            Vec3 eye = e.getEyePosition();
            if (!isReachablePitch(weapon, eye) && !isReachablePitch(weapon, e.getBoundingBox().getCenter())) {
                continue;
            }
            if (!hasClearShotToEntity(level, e, eye)) {
                continue;
            }
            double blastR = (weapon == TurretWeaponId.ROCKET || getAmmoType().explosive) ? 3.0D : 0.0D;
            if (isLineOfFireBlockedByProtectedFriendly(level, muzzlePosition(), eye, e, 3, blastR)) {
                continue;
            }
            double dist = muzzlePosition().distanceTo(eye);
            if (dist >= minR && dist <= maxR) {
                bestFireable = e;
                break;
            }
            if (bestVisibleTrack == null) {
                bestVisibleTrack = e;
            }
        }

        if (smart) {
            long now = level.getGameTime();
            java.util.List<TurretTargetMark.Mark> marks = new java.util.ArrayList<>(scored.size());
            for (ScoredTarget t : scored) {
                marks.add(new TurretTargetMark.Mark(t.entity.getUUID(), t.score, now));
            }
            TurretTargetMark.mark(this.getUUID(), marks);
        }

        // 彻底杜绝锁定被实心墙挡死或处于俯仰死区的不可达目标
        return bestFireable != null ? bestFireable : bestVisibleTrack;
    }

    /** 探测时允许的最大垂直高度差（格）。见 {@link #findTargetInSector} 的垂直裁剪说明。 */
    private static final double DETECT_VERTICAL_RANGE = 128.0D;

    /**
     * 被其他炮塔租走的目标的<b>评分惩罚</b>（等价于「看起来远了多少格」）。
     *
     * <p>取 32：足以让本塔在还有别的目标时优先选别人，
     * 又不会大到「宁可发呆也不打」—— 没有别的目标时它依然是候选。
     * 这就是「低优先级 ≠ 不能攻击」的落地方式。</p>
     */
    private static final double LEASED_TARGET_PENALTY = 32.0D;

    /** 带评分的候选目标（扫描中间产物）。 */
    private record ScoredTarget(LivingEntity entity, double score) {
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
        // 【必须乘倍率】findTargetInSector() 在探测时乘了 sectorRadiusMultiplier() /
        // detectRadiusMultiplier()（地狱火是 ×3），但旧校验这里漏乘 ——
        // 于是「放大后的范围内刚发现的目标，下一 tick 立刻超距失效」，
        // 表现为炮塔反复锁定又反复丢失、几乎不开火。
        //
        // 【有意与 AABB 不同】这里用**完整球距离**，不套用
        // findTargetInSector 里的垂直裁剪（DETECT_VERTICAL_RANGE）。
        // 原因：那个裁剪只是为了让 AABB 查询别太贵；
        // 而「已经锁定的高空目标」不该因为查询优化而被丢掉 ——
        // 防空炮追着正上方爬升的幻翼继续打，才是期望行为。
        double far = Math.max(
                weapon.sectorRadius * sectorRadiusMultiplier(),
                weapon.detectRadius * detectRadiusMultiplier());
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
    /**
     * 该生物是否正在攻击（或准备攻击）炮塔放置者。
     *
     * <p>判定两种状态：</p>
     * <ol>
     *   <li>{@code mob.getTarget()} 就是放置者 —— 正在追打</li>
     *   <li>放置者最近被它打过（{@code getLastHurtByMob()}）—— 刚交过手</li>
     * </ol>
     *
     * <p>覆盖范围包括中立生物（如被激怒的蜜蜂、狼、铁傀儡），
     * 它们不实现 {@code Enemy} 接口，但同样会威胁到主人。</p>
     */
    /**
     * 该生物是否正在攻击（或准备攻击）炮塔放置者。
     *
     * <h3>旧实现为什么漏判</h3>
     * <p>旧版只判断两件事：</p>
     * <ol>
     *   <li>{@code mob.getTarget()} 就是放置者 —— 正在追打</li>
     *   <li>{@code owner.getLastHurtByMob()} 是这个生物 —— 刚交过手</li>
     * </ol>
     * <p>这有两个盲区，正是作者反馈「炮塔不攻击攻击放置者的生物」的原因：</p>
     * <ul>
     *   <li><b>盲区 1：近距离但还没锁定。</b>生物刚贴近玩家、还在索敌中，
     *       {@code getTarget()} 可能仍是 null，{@code lastHurtByMob} 也还没更新 ——
     *       这两个条件都判不到，炮塔就当它无害。</li>
     *   <li><b>盲区 2：视野/寻路中断后 target 被清空。</b>
     *       原版 AI 在追丢目标时会 {@code setTarget(null)}，
     *       这时攻击意图还在（它就在玩家旁边），但判定失效。</li>
     * </ul>
     *
     * <h3>补充的第三条判据</h3>
     * <p>只要它<b>在放置者近旁且对炮塔敌对</b>，就视为威胁。
     * 这条覆盖了「已贴近但还没锁定」与「刚追丢」两种情况，
     * 而且不会误伤 —— 前面已经排除了玩家、驯服生物与 IFF 白名单。</p>
     *
     * @param e 候选目标
     */
    protected boolean isAttackingOwner(LivingEntity e) {
        Player owner = getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (!(e instanceof net.minecraft.world.entity.Mob mob)) {
            return false;
        }
        // 1) 当前目标就是放置者
        LivingEntity tgt = mob.getTarget();
        if (tgt != null && tgt.getUUID().equals(owner.getUUID())) {
            return true;
        }
        // 2) 放置者的「最后伤害来源」是这个生物
        LivingEntity attacker = owner.getLastHurtByMob();
        if (attacker != null && attacker.getUUID().equals(mob.getUUID())) {
            return true;
        }
        // 3) 【新增】贴近放置者 —— 覆盖「已靠近但还没锁定」与「追丢目标」两种盲区
        //
        // 距离取 6 格：比大多数近战攻击距离（3 格）宽一倍，
        // 足以在它真正咬到玩家之前就做出反应，又不会把远处路过
        // 的怪也算成"正在攻击"。
        if (mob.distanceToSqr(owner) <= ATTACKING_OWNER_RANGE * ATTACKING_OWNER_RANGE) {
            // 必须是真正的敌对生物，避免把凑近的动物/村民卷入
            return mob instanceof net.minecraft.world.entity.monster.Enemy
                    || mob instanceof net.minecraft.world.entity.monster.Monster;
        }
        return false;
    }

    /** 「贴近放置者」的判定半径（格）。6 格 ≈ 近战距离的两倍。 */
    private static final double ATTACKING_OWNER_RANGE = 6.0D;

    /**
     * 有效杀伤射程（可覆写）。
     *
     * <p><b>默认不设上限</b>（作者 2026-12-06 指定）：
     * 「攻击范围不限制，只要发现了且没有墙壁阻挡都可以攻击（还是受角度限制的）」。</p>
     *
     * <p>所以这里返回 {@link Double#MAX_VALUE}，让
     * {@code dist > effectiveDamageRange(...)} 这条距离门形同虚设。
     * 实际交战距离由<b>探测半径</b>决定（目标一旦超出探测范围，
     * {@code isTargetValid()} 就会让炮塔丢锁）。</p>
     *
     * <p><b>仍然保留的三道约束</b>：</p>
     * <ol>
     *   <li>{@code isAlignedTo()} —— 炮口必须已指向目标（角度 / 俯仰限位）；</li>
     *   <li>{@code hasClearShot()} —— 炮口到目标之间不能有实心方块
     *       （玻璃不算墙，但会被打碎）；</li>
     *   <li>{@code isTargetValid()} —— 目标必须仍在探测半径内。</li>
     * </ol>
     */
    protected double effectiveDamageRange(TurretWeaponId weapon) {
        return Double.MAX_VALUE;
    }

    /**
     * 最小射程（可覆写）。
     *
     * <p>默认保留武器自身的最小射程（火箭筒这类近身打不到）；
     * 只有明确要求「近距离也能打」时才覆写为 0。</p>
     */
    protected double effectiveMinRange(TurretWeaponId weapon) {
        return weapon.minRange;
    }

    /**
     * 炮塔的可配置项（炸墙开关 / 导弹开关 / 自动开火 / 网络成员）。
     *
     * <p>服务端权威；改动通过 {@code TurretSettingsPacket} 同步给 GUI。</p>
     */
    private final com.fib.fib.miscellaneous.turret.TurretSettings settings =
            new com.fib.fib.miscellaneous.turret.TurretSettings();

    public com.fib.fib.miscellaneous.turret.TurretSettings getSettings() {
        return this.settings;
    }

    /**
     * 设置变更后的通知（GUI 改配置时由网络包调用）。
     *
     * <p>实体不是 {@code BlockEntity}，没有 {@code setChanged()}；
     * 这里显式把同步值重新推一遍，让 GUI 立刻看到新状态。
     * 存档由 {@code addAdditionalSaveData} 负责，不需要额外标记脏。</p>
     */
    public void setChanged() {
        if (this.level() instanceof ServerLevel) {
            this.entityData.set(DATA_SETTINGS, this.settings.pack());
        }
    }

    /** 该生物对炮塔是否敌对。
     *
     * <p>由 {@code private} 提升为 {@code protected}：子类（地狱火的扎堆判定、
     * 导弹目标统计）必须复用它，否则会把玩家与驯服生物也算成敌人。</p>
     */
    protected boolean isHostileToTurret(Entity e) {
        // 【敌方投掷物】—— 作者指定：它们的优先级高，核弹最高。
        //
        // 必须排在最前面：肿瘤核弹 / 肉瘤榴弹都不是 Enemy 或 Monster，
        // 下面那套生物判定一个都命中不了。
        //
        // 也要排在「可击杀性检查」之前 —— 因为
        // TurretSmartChip.isKillableTarget 依赖 getMaxHealth()，
        // 而炮弹的"血量"没有意义（核弹免疫伤害、肉炸弹命中即消失）。
        if (e instanceof LivingEntity le
                && com.fib.fib.miscellaneous.turret.TurretSmartChip
                        .isHostileProjectile(le)) {
            return true;
        }

        // 【排除打不出伤害的目标】作者指定：
        // 「没有血量的生物排除，还有图片中的（2 个炮弹除外）」。
        //
        // 名单见 TurretSmartChip.UNKILLABLE_PART_IDS（Boss 脱落部位 + 技术类实体）。
        // 它们不削弱本体，炮塔对着打只是浪费弹药与火力窗口。
        // 两个炮弹已在上面放行，不受这里影响。
        if (e instanceof LivingEntity le0
                && !com.fib.fib.miscellaneous.turret.TurretSmartChip
                        .isKillableTarget(le0)) {
            return false;
        }

        // 0. 苦力怕 → **完全不攻击**（作者指定）。
        //
        // 理由：苦力怕只炸玩家、不炸炮塔，对塔本身零威胁。
        // 打它反而浪费弹药与火力窗口，还会把本该打真菌的炮口转走。
        // 这里在**目标筛选阶段**就排除掉，比在评分里降级更彻底
        // （降级仍会占用预标记表与转向时间）。
        if (e instanceof net.minecraft.world.entity.monster.Creeper) {
            return false;
        }

        // 0.5 【v4 电台总表 + 5 档名单策略仲裁】
        if (this.level() instanceof ServerLevel sl) {
            com.fib.fib.miscellaneous.turret.TurretRuleTree radioMaster = null;
            if (this.networkId != null && !this.networkId.isBlank()) {
                var net = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.get(sl).getNetwork(this.networkId);
                if (net != null) {
                    radioMaster = net.masterRuleTree;
                }
            }
            var decision = com.fib.fib.miscellaneous.turret.TurretRuleTree.evaluateWithPolicy(
                    e, this.listPolicy, radioMaster, this.ruleTree);
            if (decision == com.fib.fib.miscellaneous.turret.TurretRuleTree.PolicyDecision.FORCE_ATTACK) {
                return true;
            }
            if (decision == com.fib.fib.miscellaneous.turret.TurretRuleTree.PolicyDecision.FORCE_IGNORE) {
                return false;
            }
        }

        // 1. 黑名单玩家 → 攻击（设计稿 §1 判定表第 1 条，优先级最高）
        if (e instanceof Player p) {
            return isPlayerBlacklisted(p);
        }

        // 1.5 【实体类型白/黑名单】（作者要求可配置）
        //
        // 这两条必须排在「原版 Enemy 判定」之前：
        //   · 白名单 = 保护，即使它是僵尸也不打（例：把玩家养的宠物加进去）；
        //   · 黑名单 = 额外攻击，即使它中立也打（例：模组里的「中立但危险」生物）。
        // 顺序上黑名单优先于白名单 —— 「明确要打」比「明确不打」更需要被尊重。
        if (isEntityBlacklisted(e)) {
            return true;
        }
        if (isEntityWhitelisted(e)) {
            return false;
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


        // 2.5 【正在攻击放置者】→ 无条件攻击
        //
        // 作者需求：炮塔要攻击「准备攻击/正在攻击放置者」的生物。
        //
        // 为什么单独列一条：某些生物（中立怪、被激怒的动物）
        // 不实现 Enemy 接口，平时对炮塔"友好"，
        // 但一旦开始攻击放置者就必须立刻反击 ——
        // 否则炮塔会眼睁睁看着主人被咬。
        //
        // 注意它排在白名单**之后**：驯服的宠物即使误伤了玩家也不打。
        if (e instanceof LivingEntity le2 && isAttackingOwner(le2)) {
            return true;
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
    // 黑白名单（玩家 + 实体类型）
    // ==================================================================

    /**
     * 树形规则表（v3 新增）。
     *
     * <p>支持分组、优先级 P1~P5、冲突检测、剪贴板导入导出。
     * 它是「权威数据」，而 {@link #entityBlacklist} / {@link #entityWhitelist}
     * 是它的<b>扁平投影</b>——供热路径（每 tick 的目标筛选）快速查询用。</p>
     *
     * <p>改动树之后调用 {@code projectToFlatSets(...)} 重新投影，
     * 否则扁平集合不会更新。</p>
     */
    private final com.fib.fib.miscellaneous.turret.TurretRuleTree ruleTree =
            new com.fib.fib.miscellaneous.turret.TurretRuleTree();

    public com.fib.fib.miscellaneous.turret.TurretRuleTree getRuleTree() {
        return this.ruleTree;
    }

    /** 服务端接收客户端更新后的树形黑白名单，执行权威校验、投影回扁平集合并标脏存档。 */
    public void applyRuleTree(net.minecraft.nbt.CompoundTag tag) {
        this.ruleTree.load(tag);
        this.ruleTree.validateAll(true);
        this.ruleTree.projectToFlatSets(
                this.playerBlacklist,
                this.entityBlacklist,
                this.entityWhitelist,
                null, null, null, null, null);
        setChanged();
    }

    /** 炮塔所属网络 id（电台分组用）。 */
    private String networkId = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.DEFAULT_NETWORK_ID;

    public String getNetworkId() {
        return this.networkId;
    }

    public void setNetworkId(String id) {
        this.networkId = (id == null || id.isBlank()) ? "" : id.trim();
        setChanged();
    }

    /** v4：5 档黑白名单策略（默认混合：电台 > 炮塔）。 */
    private com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy listPolicy =
            com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy.HYBRID_RADIO_FIRST;

    public com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy getListPolicy() {
        return this.listPolicy;
    }

    public void setListPolicy(com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy policy) {
        if (policy != null) {
            this.listPolicy = policy;
            setChanged();
        }
    }

    // ==================================================================
    // v4：第一人称手动接管状态与物理限位控制
    // ==================================================================
    @javax.annotation.Nullable private java.util.UUID manualOperatorUuid = null;
    private int manualActiveWeapon = 0; // 0 = 机炮, 1 = 火箭弹
    private int manualLockedTargetId = -1;
    private com.fib.fib.miscellaneous.turret.TurretRocketKind manualRocketKind =
            com.fib.fib.miscellaneous.turret.TurretRocketKind.HELLFIRE;
    private boolean manualRocketTopAttack = false;
    private boolean manualUseCoalBall = false;

    public boolean isManualUseCoalBall() {
        return this.manualUseCoalBall;
    }

    public void setManualUseCoalBall(boolean useCoalBall) {
        this.manualUseCoalBall = useCoalBall;
    }

    /** 炮塔同时有煤球弹与普通子弹时，自动为当前目标选择更合适的弹种（近中程面杀用煤球，远程/高速用子弹）。 */
    public boolean shouldPreferCoalBallFor(@javax.annotation.Nullable LivingEntity target) {
        boolean hasCoal = TurretItems.hasCoalBall(this.inventory, SLOT_AMMO_START);
        if (!hasCoal) return false;
        if (target == null) return true;
        double dist = this.position().distanceTo(target.position());
        double speed = target.getDeltaMovement().horizontalDistance();
        return dist <= 36.0D && speed < 0.35D && target.onGround();
    }

    public com.fib.fib.miscellaneous.turret.TurretRocketKind getManualRocketKind() {
        return this.manualRocketKind;
    }

    public void setManualRocketKind(com.fib.fib.miscellaneous.turret.TurretRocketKind kind) {
        if (kind != null) this.manualRocketKind = kind;
    }

    public boolean isManualRocketTopAttack() {
        return this.manualRocketTopAttack;
    }

    public void setManualRocketTopAttack(boolean topAttack) {
        this.manualRocketTopAttack = topAttack;
    }
    private int manualRocketAmmo = 5;
    private int manualRocketReloadTicks = 0;
    private int manualWeaponSwitchTicks = 0;
    private int manualRocketFireCooldown = 0;

    public boolean isManualControlled() {
        return this.manualOperatorUuid != null;
    }

    @javax.annotation.Nullable
    public java.util.UUID getManualOperatorUuid() {
        return this.manualOperatorUuid;
    }

    private static final java.util.Set<java.util.UUID> ACTIVE_MANUAL_OPERATORS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean isPlayerOperatingTurret(@javax.annotation.Nullable java.util.UUID uuid) {
        return uuid != null && ACTIVE_MANUAL_OPERATORS.contains(uuid);
    }

    public static void clearManualOperatorRecord(@javax.annotation.Nullable java.util.UUID uuid) {
        if (uuid != null) {
            ACTIVE_MANUAL_OPERATORS.remove(uuid);
        }
    }

    public void setManualOperator(@javax.annotation.Nullable net.minecraft.server.level.ServerPlayer player) {
        if (this.manualOperatorUuid != null) {
            ACTIVE_MANUAL_OPERATORS.remove(this.manualOperatorUuid);
        }
        this.manualOperatorUuid = player == null ? null : player.getUUID();
        if (this.manualOperatorUuid != null) {
            ACTIVE_MANUAL_OPERATORS.add(this.manualOperatorUuid);
        } else {
            this.manualLockedTargetId = -1;
        }
    }

    /** 自动喷火器范围灼烧时校验目标是否允许受击（避免误伤友方/白名单实体）。 */
    public boolean isFlameAutoTargetAllowed(LivingEntity e) {
        if (e == null || !e.isAlive()) return false;
        return isHostileToTurret(e) && canAutoDamageEntity(e);
    }

    @javax.annotation.Nullable
    private com.fib.fib.miscellaneous.turret.TurretRuleTree resolveRadioMasterTree(ServerLevel sl) {
        if (this.networkId == null || this.networkId.isBlank()) return null;
        var net = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.get(sl).getNetwork(this.networkId);
        return net != null ? net.masterRuleTree : null;
    }

    /** 返回实体命中的黑名单攻击优先级（0 = 未命中，1..5 = P1~P5，5 最高）。 */
    public int getBlacklistPriority(Entity e) {
        if (e == null || !(this.level() instanceof ServerLevel sl)) return 0;
        var radioMaster = resolveRadioMasterTree(sl);
        return com.fib.fib.miscellaneous.turret.TurretRuleTree.evaluateBlacklistPriorityWithPolicy(
                e, this.listPolicy, radioMaster, this.ruleTree);
    }

    /**
     * 返回实体的友方保护等级：
     * 0 = 非保护（敌对或黑名单）；
     * 1 = 白名单 P1（不攻击但不避让）；
     * 2 = 白名单 P2 / 默认友方（不攻击且尽量避免误伤）；
     * 3 = 白名单 P3（完全避免误伤，弹道挡住即停火）。
     */
    public int getFriendlyProtectionLevel(Entity e) {
        if (e == null || e == this) return 0;
        if (this.level() instanceof ServerLevel sl) {
            var radioMaster = resolveRadioMasterTree(sl);
            var decision = com.fib.fib.miscellaneous.turret.TurretRuleTree.evaluateWithPolicy(
                    e, this.listPolicy, radioMaster, this.ruleTree);
            if (decision == com.fib.fib.miscellaneous.turret.TurretRuleTree.PolicyDecision.FORCE_ATTACK) {
                return 0;
            }
            if (decision == com.fib.fib.miscellaneous.turret.TurretRuleTree.PolicyDecision.FORCE_IGNORE) {
                int wl = com.fib.fib.miscellaneous.turret.TurretRuleTree.evaluateWhitelistLevelWithPolicy(
                        e, this.listPolicy, radioMaster, this.ruleTree);
                return wl > 0 ? wl : 2;
            }
        }
        if (e instanceof Player p && isPlayerBlacklisted(p)) return 0;
        if (isEntityBlacklisted(e)) return 0;
        if (isEntityWhitelisted(e)) return 2;
        if (e instanceof Player || e instanceof AbstractTurretEntity) return 2;
        if (e instanceof LivingEntity le && TurretSmartChip.isFriendly(le)) return 2;
        return 0;
    }

    /** 自动开火弹道/爆炸/火焰是否允许对该实体造成误伤（P2 及以上友方受保护）。 */
    public boolean canAutoDamageEntity(Entity e) {
        return getFriendlyProtectionLevel(e) < 2;
    }

    /** 检查从 from 到 to 的弹道（及落点爆炸半径）是否会误伤等级 >= minLevel 的保护友方。 */
    public boolean isLineOfFireBlockedByProtectedFriendly(
            ServerLevel level, Vec3 from, Vec3 to,
            @javax.annotation.Nullable LivingEntity target,
            int minLevel, double explosionRadius) {
        AABB box = new AABB(from, to).inflate(explosionRadius + 1.5D);
        var list = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && (net.minecraft.world.entity.Entity) e != this && e != target && getFriendlyProtectionLevel(e) >= minLevel);
        if (list.isEmpty()) return false;
        Vec3 ab = to.subtract(from);
        double len2 = ab.lengthSqr();
        for (LivingEntity e : list) {
            Vec3 center = e.getBoundingBox().getCenter();
            double segDist;
            if (len2 < 1.0E-9D) {
                segDist = center.distanceTo(from);
            } else {
                double t = Math.max(0.0D, Math.min(1.0D, center.subtract(from).dot(ab) / len2));
                segDist = center.distanceTo(from.add(ab.scale(t)));
            }
            if (segDist <= e.getBbWidth() * 0.5D + 0.45D) {
                return true;
            }
            if (explosionRadius > 0.0D && center.distanceTo(to) <= explosionRadius + e.getBbWidth() * 0.5D) {
                return true;
            }
        }
        return false;
    }

    /**
     * 手动接管期间按 E 打开界面：
     * - 炮塔近处本地操作（distance <= 8 格）：打开完整本地界面（默认物品栏页，且可切到设置页）；
     * - 超出近处范围：安全降级为远程只读设置界面。
     */
    public void openGuiFromManual(ServerPlayer serverPlayer) {
        if (!canAccess(serverPlayer)) return;
        boolean localAllowed = serverPlayer.distanceToSqr(this) <= 64.0D;
        boolean modSlots = localAllowed && isModuleSlotEnabled();
        boolean remoteOnly = !localAllowed;
        net.minecraftforge.network.NetworkHooks.openScreen(serverPlayer,
                new net.minecraft.world.SimpleMenuProvider(
                        (id, inv, p) -> new com.fib.fib.gui.container.menu.TurretMenu(
                                id, inv, new com.fib.fib.gui.container.menu.TurretContainerAdapter(this),
                                modSlots, remoteOnly, null),
                        net.minecraft.network.chat.Component.literal(turretDisplayName())),
                buf -> {
                    buf.writeVarInt(this.getId());
                    buf.writeBoolean(modSlots);
                    buf.writeBoolean(remoteOnly);
                    buf.writeBoolean(false);
                });
        com.fib.fib.network.ModMessages.sendToPlayer(buildSyncDetailPacket(serverPlayer), serverPlayer);
    }

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(
            modid = com.fib.fib.FIBMod.MOD_ID,
            bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ManualSafetyEvents {
        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onServerLeftClickBlock(
                net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
            if (!event.getLevel().isClientSide() && isPlayerOperatingTurret(event.getEntity().getUUID())) {
                event.setCanceled(true);
            }
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onServerBlockBreak(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
            if (event.getPlayer() != null && isPlayerOperatingTurret(event.getPlayer().getUUID())) {
                event.setCanceled(true);
            }
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onServerRightClickBlock(
                net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
            if (!event.getLevel().isClientSide() && isPlayerOperatingTurret(event.getEntity().getUUID())) {
                event.setCanceled(true);
            }
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onServerAttackEntity(
                net.minecraftforge.event.entity.player.AttackEntityEvent event) {
            if (!event.getEntity().level().isClientSide() && isPlayerOperatingTurret(event.getEntity().getUUID())) {
                event.setCanceled(true);
            }
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onPlayerLogout(
                net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
            clearManualOperatorRecord(event.getEntity().getUUID());
        }
    }

    public int getManualActiveWeapon() { return this.manualActiveWeapon; }
    public int getManualLockedTargetId() { return this.manualLockedTargetId; }
    public int getManualRocketAmmo() { return this.manualRocketAmmo; }
    public int getManualRocketReloadTicks() { return this.manualRocketReloadTicks; }
    public int getManualWeaponSwitchTicks() { return this.manualWeaponSwitchTicks; }

    public void setManualLockedTargetId(int entityId) {
        this.manualLockedTargetId = entityId;
    }

    public void switchManualWeapon(int weaponIndex) {
        int clamped = weaponIndex == 1 ? 1 : 0;
        if (clamped != this.manualActiveWeapon) {
            this.manualActiveWeapon = clamped;
            this.manualWeaponSwitchTicks = 20; // 1 秒切弹延迟
        }
    }

    public void triggerManualReload() {
        if (this.manualRocketAmmo < 5 && this.manualRocketReloadTicks <= 0) {
            this.manualRocketReloadTicks = 10; // 单发装填 0.5s
        }
    }

    /** 服务端每 tick 推进手动模式装填与冷却计时。 */
    public void tickManualTimers() {
        if (this.manualWeaponSwitchTicks > 0) this.manualWeaponSwitchTicks--;
        if (this.manualRocketFireCooldown > 0) this.manualRocketFireCooldown--;
        if (this.manualRocketReloadTicks > 0) {
            this.manualRocketReloadTicks--;
            if (this.manualRocketReloadTicks == 0 && this.manualRocketAmmo < 5) {
                this.manualRocketAmmo++;
                if (this.manualRocketAmmo < 5) {
                    this.manualRocketReloadTicks = 10;
                }
            }
        }
    }

    /**
     * 设置偏航角（手动控制用）。
     *
     * <p>v5 调用但未定义，补上。同时写 {@code DATA_AIM_YAW} 同步 ——
     * 否则客户端渲染层拿不到，炮塔在别人屏幕上是「不动」的。</p>
     */
    public void setAimYaw(float yaw) {
        this.aimYaw = net.minecraft.util.Mth.wrapDegrees(yaw);
        this.entityData.set(DATA_AIM_YAW, this.aimYaw);
    }

    /** 设置俯仰角（手动控制用）。 */
    public void setAimPitch(float pitch) {
        this.aimPitch = clampAimPitch(getWeaponId(), pitch);
        this.entityData.set(DATA_AIM_PITCH, this.aimPitch);
    }

    /** 物理角度限位与转速上限钳位（无屏幕限位框）。 */
    public void applyManualAimDelta(float deltaYaw, float deltaPitch) {
        float maxStep = 12.0F;
        float dy = net.minecraft.util.Mth.clamp(deltaYaw, -maxStep, maxStep);
        float dp = net.minecraft.util.Mth.clamp(deltaPitch, -maxStep, maxStep);
        float nextYaw = net.minecraft.util.Mth.wrapDegrees(this.aimYaw + dy);
        float nextPitch = clampAimPitch(getWeaponId(), this.aimPitch + dp);
        setAimYaw(nextYaw);
        setAimPitch(nextPitch);
    }

    /** 绝对角度同步（手动接管主路径）：彻底消除客户端与服务端因增量限速差导致的永久瞄准漂移。 */
    public void setManualAimAbsolute(float targetYaw, float targetPitch) {
        setAimYaw(targetYaw);
        setAimPitch(targetPitch);
    }

    /** 手动第一人称相机位置（与 TurretManualClientHandler#cameraPositionInterpolated 严格一致）。 */
    public Vec3 manualCameraPosition() {
        return this.position().add(0.0D, this.getEyeHeight() + 0.35D, 0.0D);
    }

    /** 手动开火：机炮按射速连发；火箭弹固定 0.5s (10 tick) 间隔并支持 F 锁定追踪。 */
    public void fireManualWeapon(net.minecraft.server.level.ServerPlayer operator) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        if (!this.isAlive() || this.isRemoved() || this.health <= 0.0F) return;
        if (this.manualWeaponSwitchTicks > 0 || isOverheatedLocked()) return;
        net.minecraft.world.phys.Vec3 from = this.muzzlePosition();
        net.minecraft.world.phys.Vec3 camPos = this.manualCameraPosition();
        float yawRad = (float) Math.toRadians(this.aimYaw);
        float pitchRad = (float) Math.toRadians(this.aimPitch);
        double cosP = Math.cos(pitchRad);
        net.minecraft.world.phys.Vec3 dir = new net.minecraft.world.phys.Vec3(
                -Math.sin(yawRad) * cosP,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosP);

        if (this.manualActiveWeapon == 1) {
            fireManualRocket(operator, false, this.manualRocketKind, this.manualRocketTopAttack, this.manualLockedTargetId, null);
        } else {
            if (!hasWeaponInSlot() || this.fireCooldown > 0) return;
            TurretWeaponId wid = getWeaponId();
            boolean wantCoal = this.manualUseCoalBall;
            if (wantCoal) {
                boolean hasCoal = TurretItems.hasCoalBall(this.inventory, SLOT_AMMO_START);
                boolean hasCreativeBox = hasAllTypeCreativeBox();
                if (!hasCoal && !hasCreativeBox) {
                    sl.playSound(null, this.blockPosition(), SoundEvents.DISPENSER_FAIL,
                            SoundSource.NEUTRAL, 0.7F, 1.2F);
                    return;
                }
                if (hasCoal && !consumeAmmo(sl, true)) {
                    sl.playSound(null, this.blockPosition(), SoundEvents.DISPENSER_FAIL,
                            SoundSource.NEUTRAL, 0.7F, 1.2F);
                    return;
                }
                // 煤球弹独立重武器射速（4 tick = 5 发/秒），区别于机炮 2 tick 连发
                this.fireCooldown = 4;
                this.lastFireGameTick = sl.getGameTime();
                setState(TurretState.ENGAGE);
                spawnManualCoalBall(sl, from, dir);
                return;
            }
            if (!consumeAmmo(sl, false)) {
                sl.playSound(null, this.blockPosition(), SoundEvents.DISPENSER_FAIL,
                        SoundSource.NEUTRAL, 0.7F, 1.2F);
                return;
            }
            this.fireCooldown = switch (wid) {
                case GATLING, FLAME -> 2;
                case RIFLE -> 4;
                case HEAVY, ROCKET -> 8;
            };
            this.lastFireGameTick = sl.getGameTime();
            setState(TurretState.ENGAGE);
            if (wid == TurretWeaponId.FLAME) {
                com.fib.fib.miscellaneous.turret.TurretBallistics.fireFlamethrower(
                        sl, this, camPos, dir, getAmmoType(), operator);
            } else {
                com.fib.fib.miscellaneous.turret.TurretBallistics.fireManualRay(
                        sl, this, wid, getAmmoType(), camPos, from, dir, 128.0D, operator);
                sl.playSound(null, this.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST,
                        SoundSource.NEUTRAL, 0.9F, wid == TurretWeaponId.HEAVY ? 0.65F : 1.35F);
                net.minecraft.world.phys.Vec3 muzzle = from.add(dir.scale(1.1D));
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                        muzzle.x, muzzle.y, muzzle.z, 3, 0.05, 0.05, 0.05, 0.02);
            }
        }
    }

    protected boolean hasAllTypeCreativeBox() {
        int slots = this.inventory.getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = this.inventory.getStackInSlot(i);
            if (!s.isEmpty() && com.fib.fib.miscellaneous.turret.TurretAmmoBox.isAllTypeCreative(s)) {
                return true;
            }
        }
        return false;
    }

    /** 手动模式发射煤球弹（向相机准星落点汇聚，消除枪口视差偏移）。 */
    protected void spawnManualCoalBall(ServerLevel sl, Vec3 defaultFrom, Vec3 dir) {
        Vec3 norm = dir.normalize();
        Vec3 camOrigin = manualCameraPosition();
        Vec3 rayEnd = camOrigin.add(norm.scale(96.0D));
        var blockHit = sl.clip(new net.minecraft.world.level.ClipContext(
                camOrigin, rayEnd,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                this));
        Vec3 aimPoint = blockHit.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                ? blockHit.getLocation()
                : rayEnd;
        Vec3 fireVec = aimPoint.subtract(defaultFrom);
        Vec3 fireDir = fireVec.lengthSqr() > 1.0E-4D ? fireVec.normalize() : norm;

        CoalBallEntity coal = new CoalBallEntity(sl, this);
        coal.setItem(new ItemStack(com.fib.fib.init.item.ModItems.COAL_BALL.get()));
        coal.setPos(defaultFrom.x, defaultFrom.y, defaultFrom.z);
        coal.setDeltaMovement(fireDir.scale(CoalBallEntity.TURRET_SPEED));
        coal.setOwner(this);
        sl.addFreshEntity(coal);
        sl.playSound(null, this.blockPosition(), SoundEvents.FIRECHARGE_USE,
                SoundSource.NEUTRAL, 0.95F, 0.72F + this.random.nextFloat() * 0.16F);
        Vec3 muzzle = defaultFrom.add(dir.normalize().scale(0.8D));
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                muzzle.x, muzzle.y, muzzle.z, 3, 0.08, 0.08, 0.08, 0.02);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                muzzle.x, muzzle.y, muzzle.z, 4, 0.06, 0.06, 0.06, 0.03);
    }

    /** v5 手动发射特种火箭弹（支持直飞/制导/顶攻与三种弹头）。 */
    public void fireManualRocket(@javax.annotation.Nullable net.minecraft.server.level.ServerPlayer operator,
                                 boolean guided,
                                 com.fib.fib.miscellaneous.turret.TurretRocketKind kind,
                                 boolean topAttack,
                                 int lockTargetId,
                                 @javax.annotation.Nullable net.minecraft.world.phys.Vec3 targetBlockPos) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        if (this.manualWeaponSwitchTicks > 0 || isOverheatedLocked()) return;
        if (this.manualRocketFireCooldown > 0) return;
        var resolvedKind = kind == null ? this.manualRocketKind : kind;
        boolean consumedFromBag = consumeRocketFromInventory(sl, resolvedKind, true);
        if (!consumedFromBag && resolvedKind != com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE) {
            // 若背包无对应专用特种弹，尝试消耗 1 发通用火箭弹（tacz:rpg_rocket 等）
            consumedFromBag = consumeRocketFromInventory(sl, com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE, false);
        }
        if (!consumedFromBag) {
            sl.playSound(null, this.blockPosition(), SoundEvents.DISPENSER_FAIL,
                    SoundSource.NEUTRAL, 0.8F, 1.1F);
            return;
        }
        pushAmmoToClient();
        this.manualRocketFireCooldown = 10;
        net.minecraft.world.phys.Vec3 from = this.getEyePosition();
        float yawRad = (float) Math.toRadians(this.aimYaw);
        float pitchRad = (float) Math.toRadians(this.aimPitch);
        double cosP = Math.cos(pitchRad);
        net.minecraft.world.phys.Vec3 dir = new net.minecraft.world.phys.Vec3(
                -Math.sin(yawRad) * cosP,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosP);
        LivingEntity targetEntity = null;
        if (lockTargetId != -1) {
            Entity e = sl.getEntity(lockTargetId);
            if (e instanceof LivingEntity le && le.isAlive()) {
                targetEntity = le;
            }
        }
        com.fib.fib.miscellaneous.turret.TurretRocketManager.spawnRocket(
                sl, this, kind == null ? this.manualRocketKind : kind,
                from, dir, guided, topAttack, targetEntity, targetBlockPos);
    }

    /** 构建供客户端 TurretScreen 使用的完整详情同步包。 */
    public com.fib.fib.network.packet.SyncTurretDetailPacket buildSyncDetailPacket(@javax.annotation.Nullable net.minecraft.server.level.ServerPlayer player) {
        this.ruleTree.validateAll(true);
        String netDisplayName = "";
        net.minecraft.nbt.CompoundTag availTag = new net.minecraft.nbt.CompoundTag();
        net.minecraft.nbt.CompoundTag masterTag = new net.minecraft.nbt.CompoundTag();
        if (this.level() instanceof ServerLevel sl) {
            var data = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.get(sl);
            var net = data.getNetwork(this.networkId);
            if (net != null) {
                netDisplayName = net.displayName;
                masterTag = net.masterRuleTree.save();
            }
            if (player != null) {
                net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
                for (var ne : data.listPlayerNetworks(player.getUUID())) {
                    net.minecraft.nbt.CompoundTag nt = new net.minecraft.nbt.CompoundTag();
                    nt.putString("Id", ne.networkId);
                    nt.putString("Name", ne.displayName);
                    nt.putInt("Count", ne.members.size());
                    list.add(nt);
                }
                availTag.put("Networks", list);
            }
        }
        return new com.fib.fib.network.packet.SyncTurretDetailPacket(
                this.getId(),
                this.turretAlias == null || this.turretAlias.isBlank() ? turretDisplayName() : this.turretAlias,
                this.networkId,
                netDisplayName,
                this.listPolicy.ordinal(),
                this.ruleTree.save(),
                availTag,
                masterTag);
    }

    /** 炮塔自定义名（电台列表显示用）。 */
    private String turretAlias = "";

    public String getTurretAlias() {
        return this.turretAlias;
    }

    public void setTurretAlias(String name) {
        this.turretAlias = name == null ? "" : name;
        setChanged();
    }

    /**
     * 向网络 SavedData 上报一次心跳（v3）。
     *
     * <p>状态判定：</p>
     * <ul>
     *   <li>没电 / 没弹 → {@code FAULT}（红三角）</li>
     *   <li>低电（&lt;20%）/ 低弹（&lt;15%）→ {@code ISSUE}（黄三角）</li>
     *   <li>其它 → {@code ONLINE}</li>
     * </ul>
     */
    private void reportNetworkHeartbeat(ServerLevel level) {
        try {
            if (!this.settings.isNetworkShare()) {
                return;
            }
            var data = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.get(level);
            var snap = new com.fib.fib.miscellaneous.turret.TurretNetworkSavedData
                    .MemberSnapshot(this.getUUID());
            snap.name = this.turretAlias == null || this.turretAlias.isBlank()
                    ? turretDisplayName() : this.turretAlias;
            snap.turretType = turretDisplayName();
            snap.pos = this.blockPosition();
            snap.enabled = true;
            snap.hp = getHealth();
            snap.maxHp = maxHealth();
            int e = this.getEnergyStorage().getEnergyStored();
            int eMax = Math.max(1, this.getEnergyStorage().getMaxEnergyStored());
            snap.energy = e;
            snap.maxEnergy = eMax;
            snap.ammoCount = ammoCount();
            snap.ammoSummary = syncedAmmoLabel() == null ? "" : syncedAmmoLabel();
            snap.range = effectiveDamageRange(getWeaponId());

            LivingEntity tgt = getTargetEntity();
            if (tgt != null) {
                snap.currentTargetUuid = tgt.getUUID();
                snap.currentTargetName = tgt.getName().getString();
            }

            // 状态码
            float energyRatio = (float) e / eMax;
            int ammo = snap.ammoCount;
            if (e <= 0 || ammo <= 0) {
                snap.status = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData
                        .StatusCode.FAULT;
                snap.statusReason = e <= 0 ? "无电力" : "无弹药";
            } else if (energyRatio < 0.2F || ammo < 15) {
                snap.status = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData
                        .StatusCode.ISSUE;
                snap.statusReason = energyRatio < 0.2F ? "电力不足" : "弹药不足";
            } else {
                snap.status = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData
                        .StatusCode.ONLINE;
                snap.statusReason = "在线";
            }

            data.reportHeartbeat(this.networkId, snap, level.getGameTime());
        } catch (Throwable ignored) {
            // 网络上报失败不影响炮塔作战
        }
    }

    /** 黑名单玩家 UUID。 */
    private final java.util.Set<java.util.UUID> playerBlacklist = new java.util.HashSet<>();

    /**
     * 实体类型白名单：<b>永不攻击</b>这些类型。
     *
     * <p>语义与玩家黑名单相反 —— 这里列出的实体被<b>保护</b>。
     * 典型用途：{@code minecraft:cow} 让炮塔无视动物，
     * 或者把玩家养的宠物加入避免误伤。</p>
     */
    private final java.util.Set<net.minecraft.resources.ResourceLocation> entityWhitelist =
            new java.util.HashSet<>();

    /**
     * 实体类型黑名单：<b>额外攻击</b>这些类型。
     *
     * <p>用于让炮塔攻击本会被忽略的目标（例如模组里的中立生物）。</p>
     */
    private final java.util.Set<net.minecraft.resources.ResourceLocation> entityBlacklist =
            new java.util.HashSet<>();

    public java.util.Set<java.util.UUID> getPlayerBlacklist() {
        return this.playerBlacklist;
    }

    public java.util.Set<net.minecraft.resources.ResourceLocation> getEntityWhitelist() {
        return this.entityWhitelist;
    }

    public java.util.Set<net.minecraft.resources.ResourceLocation> getEntityBlacklist() {
        return this.entityBlacklist;
    }

    public boolean isPlayerBlacklisted(Player player) {
        return this.playerBlacklist.contains(player.getUUID());
    }

    public void togglePlayerBlacklist(Player player) {
        if (!this.playerBlacklist.remove(player.getUUID())) {
            this.playerBlacklist.add(player.getUUID());
        }
    }

    /** 实体注册名（失败返回 null）。 */
    private static net.minecraft.resources.ResourceLocation entityTypeId(Entity e) {
        try {
            var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                    .getKey(e.getType());
            return key;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 该实体是否在<b>实体类型白名单</b>里（白名单 = 保护，不攻击）。
     */
    public boolean isEntityWhitelisted(Entity e) {
        var id = entityTypeId(e);
        return id != null && this.entityWhitelist.contains(id);
    }

    /**
     * 该实体是否在<b>实体类型黑名单</b>里（黑名单 = 额外攻击）。
     */
    public boolean isEntityBlacklisted(Entity e) {
        var id = entityTypeId(e);
        return id != null && this.entityBlacklist.contains(id);
    }

    /** 切换实体类型白名单（GUI 用）。 */
    public void toggleEntityWhitelist(net.minecraft.resources.ResourceLocation id) {
        if (id != null && !this.entityWhitelist.remove(id)) {
            this.entityWhitelist.add(id);
        }
    }

    /** 切换实体类型黑名单（GUI 用）。 */
    public void toggleEntityBlacklist(net.minecraft.resources.ResourceLocation id) {
        if (id != null && !this.entityBlacklist.remove(id)) {
            this.entityBlacklist.add(id);
        }
    }

    // ==================================================================
    // 数学工具
    // ==================================================================

    /** 与 {@code Entity.calculateViewVector} 同式，便于服务端算扇区。 */
    protected static Vec3 viewVector(float pitch, float yaw) {
        float p = pitch * Mth.DEG_TO_RAD;
        float y = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y) * Mth.cos(p), -Mth.sin(p), Mth.cos(y) * Mth.cos(p));
    }

    /**
     * 到某点的偏航角（MC 语义：0 = +Z，顺时针为正）。
     *
     * <h3>⚠ 必须用「俯仰轴心」而不是实体坐标</h3>
     * <p>作者反馈：「子弹应该按蓝线飞行（与炮塔朝向同一条线上），
     * 而不是现在这样」，并指出「炮塔朝向没有对准目标」。</p>
     *
     * <p><b>根因</b>：旧实现这里用 {@code this.getX()/getZ()}`（实体中心），
     * 而 {@link #pitchTo} 和 {@code muzzlePosition()} 用的是<b>俯仰轴心</b>。
     * 两者参考原点不一致 ——</p>
     * <ul>
     *   <li>子弹从<b>炮口</b>出膛（炮口距轴心横向 0.7~1.4 格）；</li>
     *   <li>但 yaw 是按<b>实体中心</b>算的，于是炮管指向与弹道方向存在固定夹角。</li>
     * </ul>
     * <p>这个夹角在近距离看不出来，40 格外就会放大成明显偏移，
     * 表现正是截图里那条「逐渐偏离蓝线」的弹道。</p>
     *
     * <p>现在改为与 {@link #pitchTo}、{@code muzzlePosition()} 统一用
     * {@link #getPitchAxisPosition()} 作为原点，三者共面。</p>
     */
    private float yawTo(Vec3 point) {
        Vec3 axis = getPitchAxisPosition();
        double dx = point.x - axis.x;
        double dz = point.z - axis.z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /**
     * 到某点的俯仰角（MC 语义：正 = 向下），以<b>俯仰轴心</b>为起点。
     *
     * <p>与 {@link #yawTo} 统一原点，保证「炮管指向」与「弹道方向」是同一个向量。</p>
     */
    private float pitchTo(Vec3 point) {
        Vec3 axis = getPitchAxisPosition();
        double dx = point.x - axis.x;
        double dy = point.y - axis.y;
        double dz = point.z - axis.z;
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
    protected boolean consumeAmmo(ServerLevel level) {
        return consumeAmmo(level, false);
    }

    /**
     * 消耗一发弹药。
     *
     * @param preferCoalBall true = <b>优先扣煤球弹</b>（煤球弹盒 / 煤球弹物品）；
     *                       false = 按武器常规口径扣
     *
     * <h3>为什么需要这个参数</h3>
     * <p>炮塔在开火前会先判断「这一发要打煤球弹还是曳光弹」，
     * 然后必须扣<b>同一种</b>弹。旧实现永远按武器口径扣，
     * 于是出现「扣了 308、却打出一颗煤球」或者反过来的错配。</p>
     */
    protected boolean consumeAmmo(ServerLevel level, boolean preferCoalBall) {
        // 用 handler 的实际槽数（getSlots）而不是常量 ——
        // 旧存档里的实体 handler 仍是旧尺寸（18），用常量会越界崩服。
        int slots = this.inventory.getSlots();

        if (preferCoalBall) {
            // ---------- 优先：煤球弹盒 ----------
            for (int i = SLOT_AMMO_START; i < slots; i++) {
                ItemStack stack = this.inventory.getStackInSlot(i);
                if (!stack.isEmpty()
                        && com.fib.fib.miscellaneous.turret.TurretAmmoBox.isCoalBallBox(stack)
                        && com.fib.fib.miscellaneous.turret.TurretAmmoBox
                                .consumeOne(level, stack)) {
                    return true;
                }
            }
            // ---------- 其次：散装的煤球弹物品 ----------
            for (int i = SLOT_AMMO_START; i < slots; i++) {
                ItemStack ammo = this.inventory.getStackInSlot(i);
                if (TurretItems.isCoalBall(ammo)) {
                    ItemStack copy = ammo.copy();
                    copy.shrink(1);
                    this.inventory.setStackInSlot(i, copy.isEmpty() ? ItemStack.EMPTY : copy);
                    return true;
                }
            }
            // 煤球弹用完了 → 继续往下走，回落到常规弹药
        }

        // 第一遍：优先弹药盒（一盒抵多格，节省空间）
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack stack = this.inventory.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBoxFor(stack, getWeaponId())
                    && com.fib.fib.miscellaneous.turret.TurretAmmoBox.consumeOne(level, stack)) {
                return true;
            }
        }
        // 第二遍：普通弹药（每发消耗 1 个物品）
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            // 只吃当前武器对应的 TACZ 弹药，避免把任意物品当子弹消耗
            if (!ammo.isEmpty() && TurretItems.isAmmoFor(ammo, getWeaponId())) {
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
        return getWeaponId().getTaczAmmoId();
    }

    /** 弹药槽里是否还有当前武器能用的弹药。 */
    public boolean hasAmmo() {
        int slots = this.inventory.getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            if (ammo.isEmpty()) {
                continue;
            }
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBoxFor(ammo, getWeaponId())
                    && com.fib.fib.miscellaneous.turret.TurretAmmoBox.hasUsableAmmo(ammo)) {
                return true;
            }
            if (TurretItems.isAmmoFor(ammo, getWeaponId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 弹药槽里当前武器可用弹药的总发数。
     *
     * <p>同时统计<b>弹药盒</b>：旧实现只数普通弹药物品，
     * 放进万能无限盒后仍然显示「弹药 0」并让玩家以为装填失败。</p>
     */
    public int ammoCount() {
        int n = 0;
        int slots = this.inventory.getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = this.inventory.getStackInSlot(i);
            if (ammo.isEmpty()) {
                continue;
            }
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBoxFor(ammo, getWeaponId())) {
                n += com.fib.fib.miscellaneous.turret.TurretAmmoBox.count(ammo);
                continue;
            }
            if (TurretItems.isAmmoFor(ammo, getWeaponId())) {
                n += ammo.getCount();
            }
        }
        return n;
    }

    /**
     * 客户端可见的弹药总数（同步值）。
     *
     * <p>护目镜与 HUD 都在客户端渲染，<b>拿不到服务端的容器</b> ——
     * 旧代码在那里直接调 {@link #ammoCount()}，客户端读到的是空 handler，
     * 于是永远显示 0。现在由服务端每 10 tick 同步一次。</p>
     */
    public int syncedAmmoCount() {
        return this.entityData.get(DATA_AMMO);
    }

    /** 把弹药总数、弹种改造与背包火箭弹种类同步给客户端。 */
    private void pushAmmoToClient() {
        this.entityData.set(DATA_AMMO, ammoCount());
        String label = ammoLabelOfSlots();
        this.entityData.set(DATA_AMMO_LABEL, label == null ? "" : label);
        this.entityData.set(DATA_AMMO_MOD, getAmmoType().ordinal());

        int[] rCounts = new int[4];
        String[] rIds = new String[]{"", "", "", ""};
        int slots = this.inventory.getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = this.inventory.getStackInSlot(i);
            if (s.isEmpty()) continue;
            var rk = classifyRocketItem(s);
            if (rk != null) {
                int idx = rk.ordinal();
                if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBox(s)) {
                    rCounts[idx] += com.fib.fib.miscellaneous.turret.TurretAmmoBox.isInfinite(s)
                            ? 999 : com.fib.fib.miscellaneous.turret.TurretAmmoBox.count(s);
                } else {
                    rCounts[idx] += s.getCount();
                }
                if (rIds[idx].isEmpty()) {
                    var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (key != null) rIds[idx] = key.toString();
                }
            }
        }
        String sync = rCounts[0] + "," + rCounts[1] + "," + rCounts[2] + "," + rCounts[3]
                + "|" + rIds[0] + "|" + rIds[1] + "|" + rIds[2] + "|" + rIds[3];
        this.entityData.set(DATA_ROCKET_SYNC, sync);
    }

    /** 从炮塔弹药槽消耗 1 发指定类型的火箭弹（支持 TACZ 散弹、TACZ 弹药盒与原版/模组火箭物品）。 */
    private boolean consumeRocketFromInventory(ServerLevel sl,
                                               com.fib.fib.miscellaneous.turret.TurretRocketKind targetKind,
                                               boolean exactOnly) {
        int slots = this.inventory.getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = this.inventory.getStackInSlot(i);
            if (s.isEmpty()) continue;
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBox(s)) {
                if (!com.fib.fib.miscellaneous.turret.TurretAmmoBox.hasUsableAmmo(s)) continue;
                boolean match = com.fib.fib.miscellaneous.turret.TurretAmmoBox.isAllTypeCreative(s)
                        || classifyRocketItem(s) == targetKind
                        || (!exactOnly && com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBoxFor(s, TurretWeaponId.ROCKET));
                if (match && com.fib.fib.miscellaneous.turret.TurretAmmoBox.consumeOne(sl, s)) {
                    this.inventory.setStackInSlot(i, s);
                    return true;
                }
                continue;
            }
            var rk = classifyRocketItem(s);
            if (rk == targetKind || (!exactOnly && TurretItems.isAmmoFor(s, TurretWeaponId.ROCKET))) {
                s.shrink(1);
                this.inventory.setStackInSlot(i, s);
                return true;
            }
        }
        return false;
    }

    @javax.annotation.Nullable
    public static com.fib.fib.miscellaneous.turret.TurretRocketKind classifyRocketItem(ItemStack s) {
        if (s.isEmpty()) return null;
        var directRocket = TurretItems.rocketKindOf(s);
        if (directRocket != null) return directRocket;
        // 1. 优先识别 TACZ 弹药盒 / TACZ 散装弹药的 NBT AmmoId
        String ammoId = null;
        if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBox(s)) {
            if (!com.fib.fib.miscellaneous.turret.TurretAmmoBox.hasUsableAmmo(s)) return null;
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isAllTypeCreative(s)) {
                return com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE;
            }
            ammoId = com.fib.fib.miscellaneous.turret.TurretAmmoBox.ammoIdOf(s);
        } else if (s.hasTag() && s.getTag().contains("AmmoId")) {
            ammoId = s.getTag().getString("AmmoId");
        }
        if (ammoId != null && !ammoId.isEmpty()) {
            String low = ammoId.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("flare")) return com.fib.fib.miscellaneous.turret.TurretRocketKind.FLARE;
            if (low.contains("cryo") || low.contains("freeze") || low.contains("ice")) return com.fib.fib.miscellaneous.turret.TurretRocketKind.CRYO;
            if (low.contains("hellfire") || low.contains("thermite")) return com.fib.fib.miscellaneous.turret.TurretRocketKind.HELLFIRE;
            String cfgRocket = com.fib.fib.miscellaneous.turret.TurretConfig.ammoIdString(TurretWeaponId.ROCKET)
                    .toLowerCase(java.util.Locale.ROOT);
            if (low.equals(cfgRocket) || low.contains("rpg") || low.contains("rocket")) {
                return com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE;
            }
        }
        if (TurretItems.isAmmoFor(s, TurretWeaponId.ROCKET)) {
            return com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE;
        }
        // 0. 优先精准识别本模组独立特种火箭弹物品
        var directKind = TurretItems.rocketKindOf(s);
        if (directKind != null) {
            return directKind;
        }
        // 2. 回落按物品注册 ID 分类（不再误把原版火把/萤石/火焰弹/雪球当作特种火箭弹）
        var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem());
        if (key == null) return null;
        String path = key.getPath().toLowerCase(java.util.Locale.ROOT);
        if (path.equals("flare_rocket")) {
            return com.fib.fib.miscellaneous.turret.TurretRocketKind.FLARE;
        }
        if (path.equals("cryo_rocket")) {
            return com.fib.fib.miscellaneous.turret.TurretRocketKind.CRYO;
        }
        if (path.equals("hellfire_rocket")) {
            return com.fib.fib.miscellaneous.turret.TurretRocketKind.HELLFIRE;
        }
        if (path.contains("rpg_rocket") || path.equals("rocket")) {
            return com.fib.fib.miscellaneous.turret.TurretRocketKind.STANDARD_HE;
        }
        return null;
    }

    /** 客户端读取同步后的子弹改造弹种。 */
    public TurretAmmoType syncedAmmoType() {
        TurretAmmoType[] vals = TurretAmmoType.values();
        int ord = this.entityData.get(DATA_AMMO_MOD);
        if (ord < 0 || ord >= vals.length) return TurretAmmoType.STANDARD;
        return vals[ord];
    }

    /** 客户端读取背包内对应火箭弹种类的余量（0 表示未装入背包，回落内置弹仓）。 */
    public int syncedRocketBagCount(com.fib.fib.miscellaneous.turret.TurretRocketKind kind) {
        String raw = this.entityData.get(DATA_ROCKET_SYNC);
        if (raw == null || raw.isEmpty()) return 0;
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 1) return 0;
        String[] counts = parts[0].split(",");
        int idx = kind.ordinal();
        if (idx < counts.length) {
            try { return Integer.parseInt(counts[idx]); } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    /** 客户端读取对应火箭弹种类的物品图标（优先背包内实际物品）。 */
    public ItemStack syncedRocketIconStack(com.fib.fib.miscellaneous.turret.TurretRocketKind kind) {
        String raw = this.entityData.get(DATA_ROCKET_SYNC);
        if (raw != null && !raw.isEmpty()) {
            String[] parts = raw.split("\\|", -1);
            int idIdx = 1 + kind.ordinal();
            if (idIdx < parts.length && !parts[idIdx].isEmpty()) {
                var rl = net.minecraft.resources.ResourceLocation.tryParse(parts[idIdx]);
                if (rl != null && net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(rl)) {
                    var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(rl);
                    if (item != null) return new ItemStack(item);
                }
            }
        }
        String fallbackId = switch (kind) {
            case STANDARD_HE -> "tacz:rpg_rocket";
            case HELLFIRE -> "fib_mod:hellfire_rocket";
            case FLARE -> "fib_mod:flare_rocket";
            case CRYO -> "fib_mod:cryo_rocket";
        };
        var rl = net.minecraft.resources.ResourceLocation.tryParse(fallbackId);
        if (rl != null && net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(rl)) {
            var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(rl);
            if (item != null) return new ItemStack(item);
        }
        return new ItemStack(switch (kind) {
            case STANDARD_HE -> net.minecraft.world.item.Items.TNT;
            case HELLFIRE -> net.minecraft.world.item.Items.FIRE_CHARGE;
            case FLARE -> net.minecraft.world.item.Items.FIREWORK_ROCKET;
            case CRYO -> net.minecraft.world.item.Items.BLUE_ICE;
        });
    }

    /**
     * 弹药槽里实际装着的弹种标签（客户端可见）。
     *
     * <p>作者反馈「煤球弹放进炮塔显示的是 308」—— 因为 HUD 读的是
     * 武器预设口径。现在改为读这里同步过来的真实标签。</p>
     *
     * <p>取值优先级：</p>
     * <ol>
     *   <li>槽里有煤球弹 → 显示「煤球弹」；</li>
     *   <li>否则取第一个非空弹药槽的实际物品名；</li>
     *   <li>都空 → 返回 null，由调用方回落到武器预设提示。</li>
     * </ol>
     */
    public String syncedAmmoLabel() {
        return this.entityData.get(DATA_AMMO_LABEL);
    }

    /** 计算弹药槽的实际弹种标签（服务端）。 */
    private String ammoLabelOfSlots() {
        int slots = this.inventory.getSlots();
        // 煤球弹优先 —— 它是特殊弹种，玩家最需要看到这个提示
        if (TurretItems.hasCoalBall(this.inventory, SLOT_AMMO_START)) {
            return "煤球弹";
        }
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = this.inventory.getStackInSlot(i);
            if (s.isEmpty()) {
                continue;
            }
            // 弹药盒：空盒跳过，非空盒显示它装的口径
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isBox(s)) {
                if (!com.fib.fib.miscellaneous.turret.TurretAmmoBox.hasUsableAmmo(s)) {
                    continue;
                }
                String id = com.fib.fib.miscellaneous.turret.TurretAmmoBox.ammoIdOf(s);
                return id == null ? "弹药盒" : id;
            }
            // 普通弹药：显示它的 TACZ 口径 id
            try {
                var ammo = com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(s);
                if (ammo != null) {
                    var id = ammo.getAmmoId(s);
                    if (id != null) {
                        return id.toString();
                    }
                }
            } catch (Throwable ignored) {
                // TACZ 异常：回落到物品名
            }
            return s.getHoverName().getString();
        }
        // SynchedEntityData 的 STRING 序列化器不允许 null（writeUtf 会直接 NPE），空槽返回空串
        return "";
    }

    // ==================================================================
    // 交互 / 生存
    // ==================================================================

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (this.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // ---------- 潜行右击：拆回物品 ----------
        //
        // 作者指定：「只有放置者才能打开界面」——拆塔同样只允许放置者，
        // 否则路人一潜行右键就能把别人的炮塔搬走，破坏性比改设置更大。
        if (player.isShiftKeyDown()) {
            if (!canAccess(player)) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal(
                                "§c只有放置者可以拆除这座炮塔"), true);
                return InteractionResult.CONSUME;
            }
            dropAllAndRemove();
            return InteractionResult.CONSUME;
        }

        // ---------- 普通右击：打开物品栏 ----------
        //
        // 作者指定：只有放置者能打开界面。
        // 创造模式玩家例外（便于调试 / 服务器管理），这一点与
        // TurretToggleSettingPacket 的权限校验保持一致。
        if (!canAccess(player)) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal(
                            "§c只有放置者可以操作这座炮塔"), true);
            return InteractionResult.CONSUME;
        }

        if (player instanceof ServerPlayer serverPlayer) {
            // 【写入顺序必须与 TurretMenu 客户端构造的读取顺序完全一致】
            //
            // 客户端 TurretMenu(FriendlyByteBuf) 读 4 项：
            //   1) resolveContainer → readVarInt(entityId)
            //   2) readBoolean()   → moduleSlotsEnabled
            //   3) readBoolean()   → remoteReadOnly
            //   4) readBoolean() ? readBlockPos() : null → returnRadioPos
            //
            // 旧实现只写了前 2 项 —— v3 的 TurretMenu 多了后 2 项，
            // 客户端读到空缓冲区，`readableBytes() > 0` 虽能兜底，
            // 但一旦有残留字节就会读到垃圾值，把 remoteReadOnly 判成 true，
            // 界面变成"远程只读"→ 表现为打不开 / 一闪而过。
            //
            // 现在 4 项全部显式写出，与服务端本地打开（非远程）的语义一致。
            net.minecraftforge.network.NetworkHooks.openScreen(serverPlayer,
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new com.fib.fib.gui.container.menu.TurretMenu(
                                    id, inv, new com.fib.fib.gui.container.menu.TurretContainerAdapter(this),
                                    isModuleSlotEnabled()),
                            net.minecraft.network.chat.Component.literal(turretDisplayName())),
                    buf -> {
                        buf.writeVarInt(this.getId());           // 1) entityId
                        buf.writeBoolean(isModuleSlotEnabled()); // 2) moduleSlotsEnabled
                        buf.writeBoolean(false);                 // 3) remoteReadOnly = false
                        buf.writeBoolean(false);                 // 4) 无返回电台坐标
                    });
            com.fib.fib.network.ModMessages.sendToPlayer(
                    buildSyncDetailPacket(serverPlayer),
                    serverPlayer);
        }
        return InteractionResult.CONSUME;
    }

    /**
     * 该玩家是否有权操作这座炮塔。
     *
     * <p>规则：</p>
     * <ul>
     *   <li><b>放置者</b> → 有权；</li>
     *   <li><b>创造模式玩家</b> → 有权（服务器管理 / 调试需要）；</li>
     *   <li>其他玩家 → 无权。</li>
     * </ul>
     *
     * <p><b>注意「没有放置者」的情况</b>：用 {@code /summon} 生成的炮塔
     * {@code owner} 是 null。那种情况下如果严格按「只有放置者」判定，
     * 所有人都打不开 —— 所以放开给创造模式，生存模式玩家仍然无权，
     * 避免被人用指令刷塔后抢占。</p>
     */
    public boolean canAccess(Player player) {
        if (player == null) {
            return false;
        }
        if (player.isCreative()) {
            return true;
        }
        java.util.UUID id = getOwnerUUID();
        return id != null && id.equals(player.getUUID());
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
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                || source.is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                || source.is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC)
                || source.is(net.minecraft.world.damagesource.DamageTypes.WITHER)) {
            return true;
        }
        return super.isInvulnerableTo(source);
    }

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
        // 自身造成的伤害（例如自己的爆炸、曳光弹、火箭弹）不生效
        if (source.getEntity() == this || source.getDirectEntity() == this) {
            return false;
        }
        if (source.getDirectEntity() instanceof TurretTracerEntity tt && tt.getShooter() == this) {
            return false;
        }
        // v5 炮塔免疫：火焰、窒息（inWall）、弹射物、药水/魔法持续伤害
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                || source.is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                || source.is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC)
                || source.is(net.minecraft.world.damagesource.DamageTypes.WITHER)) {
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

    /**
     * 受到伤害时的总倍率（越小越硬）。
     *
     * <p><b>两个来源叠乘</b>：</p>
     * <ol>
     *   <li><b>装甲槽</b>：装了装甲板 → {@code ÷1.6}（原有的机制）；</li>
     *   <li><b>型号固有减伤</b>：由 {@link #profileDamageTakenMultiplier()} 提供。
     *       盖特地狱火按作者要求 <b>减伤 30% → ×0.7</b>。</li>
     * </ol>
     *
     * <p>叠乘而不是相加，是为了让「装了装甲的地狱火」既比裸装地狱火硬、
     * 又不会因为叠加出现「伤害接近 0」的数值失控。</p>
     */
    private float healthDamageMultiplier() {
        boolean armored = !this.inventory.getStackInSlot(SLOT_ARMOR).isEmpty();
        float m = armored ? 1.0F / ARMOR_MULTIPLIER : 1.0F;
        return m * profileDamageTakenMultiplier();
    }

    /**
     * 型号固有的受伤倍率（可覆写）。
     *
     * <p>默认 {@code 1.0}（不额外减伤）。盖特地狱火覆写为 {@code 0.7}
     * （作者指定「加 30% 减伤」）。</p>
     *
     * <p><b>为什么单独抽一个钩子</b>：装甲槽是玩家可选装配，
     * 而这个减伤是型号自带的「重装甲车体」属性，
     * 两者语义不同，混在同一个字段里以后没法分别调。</p>
     */
    protected float profileDamageTakenMultiplier() {
        return 1.0F;
    }

    /**
     * 当前最大血量（装甲会加成上限）。
     *
     * <p>基础值必须走 {@link #baseMaxHealth()}（子类可覆写），
     * 否则地狱火的 300 血永远不会生效。</p>
     */
    public float maxHealth() {
        boolean armored = !this.inventory.getStackInSlot(SLOT_ARMOR).isEmpty();
        float base = baseMaxHealth();
        return armored ? base + ARMOR_BONUS_HEALTH : base;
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
    /** 炮塔被摧毁或移除时，立即释放手动操作者并通知客户端退出操作界面。 */
    private void forceReleaseManualOperator() {
        java.util.UUID opUuid = this.manualOperatorUuid;
        if (opUuid == null) return;
        setManualOperator(null);
        if (this.level() instanceof ServerLevel sl) {
            var player = sl.getPlayerByUUID(opUuid);
            if (player instanceof ServerPlayer sp) {
                if (sp.containerMenu instanceof com.fib.fib.gui.container.menu.TurretMenu) {
                    sp.closeContainer();
                }
                com.fib.fib.network.ModMessages.sendToPlayer(
                        new com.fib.fib.network.packet.TurretManualExitS2CPacket(this.getId()), sp);
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        forceReleaseManualOperator();
        super.remove(reason);
    }

    private void dropAllAndRemove() {
        forceReleaseManualOperator();
        spawnAtLocation(new ItemStack(turretDropItem()));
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

    /**
     * 拆除 / 打爆时掉落的物品（可覆写）。
     *
     * <p>旧实现硬编码 {@code TurretItems.MODULAR_TURRET}，
     * 于是地狱火被打爆或拆下来后会变成一座<b>模块化炮塔</b>（血亏）。</p>
     */
    protected net.minecraft.world.item.Item turretDropItem() {
        return TurretItems.MODULAR_TURRET.get();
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
        // 可配置项（炸墙开关等）
        tag.put("TurretSettings", this.settings.save());
        // 黑名单（设计稿 §10.2）
        net.minecraft.nbt.ListTag blacklist = new net.minecraft.nbt.ListTag();
        for (java.util.UUID id : this.playerBlacklist) {
            blacklist.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        }
        tag.put("Blacklist", blacklist);

        // 【实体类型白/黑名单】新增于 2026-12-07（作者要求可配置）
        //
        // 存成字符串列表而不是 NBT 复合结构，便于人工查看/编辑存档。
        net.minecraft.nbt.ListTag white = new net.minecraft.nbt.ListTag();
        for (var id : this.entityWhitelist) {
            white.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        }
        tag.put("EntityWhitelist", white);

        net.minecraft.nbt.ListTag black = new net.minecraft.nbt.ListTag();
        for (var id : this.entityBlacklist) {
            black.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        }
        tag.put("EntityBlacklist", black);

        // 【树形规则表】（v3 新增）—— 这是权威数据，
        // 上面的扁平集合是它的投影，两者都存以兼容旧版本读档。
        try {
            tag.put("RuleTree", this.ruleTree.save());
        } catch (Throwable ignored) {
            // 序列化失败不阻塞存档
        }
        // 网络身份与策略
        tag.putString("NetworkId", this.networkId == null ? "" : this.networkId);
        tag.putString("ListPolicy", this.listPolicy.name());
        if (this.turretAlias != null && !this.turretAlias.isEmpty()) {
            tag.putString("CustomName", this.turretAlias);
        }
        java.util.UUID oid = getOwnerUUID();
        if (oid != null) {
            tag.putUUID("OwnerUUID", oid);
        }
    }

    /**
     * 旧存档容器迁移。
     *
     * <h3>为什么需要</h3>
     * <p>{@code ItemStackHandler.deserializeNBT} <b>只搬运已有槽位的内容，
     * 不会改变 handler 的槽数</b>。所以把常量从 18 扩到 30 之后：</p>
     * <ul>
     *   <li>新放下的炮塔 → 30 槽，正常</li>
     *   <li><b>旧存档里的炮塔 → 读档后仍是 18 槽</b></li>
     * </ul>
     * <p>此时任何用常量 {@code SLOT_AMMO_COUNT} 的遍历都会访问
     * {@code slot 18~29}，直接抛
     * {@code Slot 18 not in valid range - [0,18)} 崩服。</p>
     *
     * <h3>解法</h3>
     * <p>读档后检查实际槽数，不足就用 {@code setSize} 扩容
     * （Forge 的 {@code ItemStackHandler#setSize} 会保留已有内容）。</p>
     */
    private void migrateInventoryIfNeeded() {
        int actual = this.inventory.getSlots();
        if (actual == INVENTORY_SIZE) {
            return;
        }
        // setSize 会保留前 actual 个槽的内容，新增的槽自动填充空栈
        this.inventory.setSize(INVENTORY_SIZE);
    }

    protected void readAdditionalSaveData(CompoundTag tag) {
        // 【容器迁移】必须在**任何** Inventory 读写之前执行。
        //
        // 之前的写法把迁移放在 if (contains("Inventory")) 里面，
        // 于是「存档里没有 Inventory 字段」时迁移被跳过 ——
        // 那种情况下 handler 保持旧尺寸，后续所有槽位操作都可能越界。
        // 更糟的是：卸载 → 重载 后实体的 handler 尺寸取决于
        // 「上次读档路径」，表现为「未加载后加载就会出问题」。
        //
        // 现在无条件先迁移，再做其他事。
        migrateInventoryIfNeeded();

        if (tag.contains("Inventory")) {
            this.inventory.deserializeNBT(tag.getCompound("Inventory"));
            // 反序列化后可能又被旧数据缩小，再迁移一次
            migrateInventoryIfNeeded();
        }
        if (tag.contains("Energy")) {
            this.energy.setEnergy(tag.getInt("Energy"));
        }
        this.aimYaw = tag.getFloat("AimYaw");
        this.aimPitch = tag.getFloat("AimPitch");
        this.heat = tag.getFloat("Heat");
        this.spinAngle = tag.getFloat("Spin");
        // 血量：没有该字段的旧存档按满血处理
        this.health = tag.contains("Health") ? tag.getFloat("Health") : baseMaxHealth();
        // 旧存档可能把血量存成了「按 60 算的满血」，读回来若超过本型号上限就夹住
        this.health = Mth.clamp(this.health, 0.0F, maxHealth());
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

        // 实体类型白/黑名单（2026-12-07 新增）
        this.entityWhitelist.clear();
        if (tag.contains("EntityWhitelist")) {
            for (net.minecraft.nbt.Tag t : tag.getList("EntityWhitelist", 8)) {
                net.minecraft.resources.ResourceLocation id = parseRl(t.getAsString());
                if (id != null) {
                    this.entityWhitelist.add(id);
                }
            }
        }
        this.entityBlacklist.clear();
        if (tag.contains("EntityBlacklist")) {
            for (net.minecraft.nbt.Tag t : tag.getList("EntityBlacklist", 8)) {
                net.minecraft.resources.ResourceLocation id = parseRl(t.getAsString());
                if (id != null) {
                    this.entityBlacklist.add(id);
                }
            }
        }

        // 【树形规则表】（v3）
        //
        // 读档顺序很重要：
        //   1) 先读 RuleTree（权威）
        //   2) 若为空，用旧版扁平集合迁移（migrateFromLegacyIfEmpty）
        //   3) 最后重新投影，保证扁平集合与树一致
        //
        // 这样老存档升级上来时名单不会丢。
        try {
            if (tag.contains("RuleTree")) {
                this.ruleTree.load(tag.getCompound("RuleTree"));
            }
            this.ruleTree.migrateFromLegacyIfEmpty(this.entityBlacklist, this.entityWhitelist);
            this.ruleTree.projectToFlatSets(
                    this.playerBlacklist, this.entityBlacklist, this.entityWhitelist,
                    null, null, null, null, null);
        } catch (Throwable ignored) {
            // 规则树损坏时保留扁平集合，不影响基本功能
        }

        // 网络身份与策略
        this.networkId = tag.contains("NetworkId") ? tag.getString("NetworkId") : "";
        if (tag.contains("ListPolicy")) {
            try {
                this.listPolicy = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy.valueOf(tag.getString("ListPolicy"));
            } catch (Exception ignored) {
                this.listPolicy = com.fib.fib.miscellaneous.turret.TurretNetworkSavedData.ListPolicy.HYBRID_RADIO_FIRST;
            }
        }
        this.turretAlias = tag.contains("CustomName") ? tag.getString("CustomName") : "";
        // 武器状态一律由容器内容重新推导，避免存档里出现「有武器但槽是空的」
        refreshWeaponFromSlot();
        // 放置者 UUID（区块重载后恢复权限与护主判定）
        if (tag.hasUUID("OwnerUUID")) {
            this.ownerUUID = tag.getUUID("OwnerUUID");
            this.owner = null;
        } else {
            this.ownerUUID = null;
            this.owner = null;
        }
        // 可配置项
        if (tag.contains("TurretSettings")) {
            this.settings.load(tag.getCompound("TurretSettings"));
        }
        pushAimToClient();
    }

    // ==================================================================
    // GeckoLib
    // ==================================================================

    /**
     * 大威力枪是否还在播后坐动画（开火门控）。
     *
     * <p>只有「带大威力枪动画的型号」（简易炮塔）需要这个门控，
     * 所以基类默认返回 {@code false}，由 {@link ModularTurretEntity} 覆写。</p>
     */
    protected boolean heavyAnimBusy() {
        return false;
    }

    /**
     * 记录「大威力枪刚开火」。
     *
     * <p>基类空实现 —— 只有带大威力枪动画的型号（简易炮塔）需要它，
     * 由 {@link ModularTurretEntity} 覆写为记录 {@code heavyAnimStartTick}。</p>
     */
    protected void noteHeavyAnimStarted() {
        // 基类无动画状态，空实现
    }

    /**
     * 强制把大威力枪动画重置到第 0 帧。
     *
     * <p>基类空实现；简易炮塔覆写为真正的控制器重置。</p>
     */
    protected void forcePlayHeavy() {
        // 基类无动画，空实现
    }

    /**
     * 注册 GeckoLib 动画控制器。
     *
     * <p><b>基类不再提供具体动画</b> —— 旧版这里写死了「加特林-旋转」与
     * 「大威力枪」两段动画，那是<b>简易炮塔</b>的模型才有的骨骼；
     * 防空炮（HellfireModel）用的是完全不同的 anim 文件。</p>
     *
     * <p>抽成基类后，动画属于各型号自己的事，由子类覆写。
     * 基类只保留 {@link #getAnimatableInstanceCache()} 这个公共实现。</p>
     */
    @Override
    public abstract void registerControllers(AnimatableManager.ControllerRegistrar controllers);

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
        tooltip.add(net.minecraft.network.chat.Component.literal(turretDisplayName())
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
        // 地狱火是内置双管机炮，标题需要显示「盖特地狱火 / 双管机炮」而不是
        // 「模块化炮塔 / RIFLE / 5.56」—— 由 weaponSummary() 钩子决定。
        tooltip.add(line("武器：", weaponSummary(w, hasWeapon),
                hasWeapon ? net.minecraft.ChatFormatting.WHITE
                          : net.minecraft.ChatFormatting.DARK_GRAY));

        // ---------- 电量 ----------
        // 注意：护目镜面板在**客户端**渲染，不能用服务端字段 this.energy ——
        // 客户端那个 EnergyStorage 永远是 0，会导致「左边 0% / 右边 100%」的矛盾。
        // 一律读同步值 DATA_ENERGY。
        int percent = (int) (getEnergyRatio() * 100.0F);
        int stored = (int) (getEnergyRatio() * energyCapacity());
        net.minecraft.ChatFormatting eColor = percent > 50
                ? net.minecraft.ChatFormatting.GREEN
                : (percent > 20 ? net.minecraft.ChatFormatting.YELLOW
                                : net.minecraft.ChatFormatting.RED);
        tooltip.add(line("电量：", percent + "% （" + stored + " / " + energyCapacity() + " FE）", eColor));

        // ---------- 弹药 ----------
        // 用**同步值**：护目镜在客户端渲染，直接调 ammoCount() 永远读到 0。
        int ammo = syncedAmmoCount();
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
        // 同样用同步值，客户端 this.heat 恒为 0；百分比要按型号上限换算
        // （地狱火装了冷却组件时上限是 180，不能除以写死的 100）。
        float heat = getHeat();
        if (heat > 0.5F) {
            float pct = heat / Math.max(1.0F, maxHeat()) * 100.0F;
            tooltip.add(line("过热：", String.format("%.0f%%", pct),
                    pct > 80 ? net.minecraft.ChatFormatting.RED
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

    /** 拆一条「标签 + 值」的护目镜行。 */
    private static net.minecraft.network.chat.MutableComponent line(
            String label, String value, net.minecraft.ChatFormatting color) {
        return net.minecraft.network.chat.Component.literal("  " + label)
                .withStyle(net.minecraft.ChatFormatting.GRAY)
                .append(net.minecraft.network.chat.Component.literal(value).withStyle(color));
    }

    /** 护目镜标题（子类可覆写）。 */
    protected String turretDisplayName() {
        return "模块化炮塔";
    }

    /** HUD 上显示的武器名（子类可覆写）。 */
    public String hudWeaponLabel() {
        return getWeaponId().name();
    }

    /** 供 GUI 读取显示名（{@code turretDisplayName} 是 protected）。 */
    public String turretDisplayNamePublic() {
        return turretDisplayName();
    }

    /**
     * 客户端可读的设置快照。
     *
     * <p>客户端不能直接读 {@link #settings}（那份是服务端的，
     * 客户端实例上永远是默认值），必须读同步值 {@code DATA_SETTINGS}。</p>
     */
    public com.fib.fib.miscellaneous.turret.TurretSettingsSnapshot getSettingsSnapshot() {
        var s = new com.fib.fib.miscellaneous.turret.TurretSettingsSnapshot();
        s.unpack(this.entityData.get(DATA_SETTINGS));
        return s;
    }

    /**
     * 护目镜里的武器描述（子类可覆写）。
     *
     * <p>地狱火是内置武器，槽位是空的，但实际在打 308 弹 ——
     * 直接显示 {@code RIFLE / 5.56} 会误导玩家。</p>
     */
    protected String weaponSummary(TurretWeaponId w, boolean hasWeapon) {
        return hasWeapon ? w.name() : "未安装武器";
    }
}
