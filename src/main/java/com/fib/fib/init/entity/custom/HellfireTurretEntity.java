package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.miscellaneous.turret.TurretExplosiveStats;
import com.fib.fib.miscellaneous.turret.TurretMissilePod;
import com.fib.fib.miscellaneous.turret.TurretProfile;
import com.fib.fib.miscellaneous.turret.TurretRadar;
import com.fib.fib.miscellaneous.turret.TurretSpinStage;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 盖特地狱火防空机炮。
 *
 * <h2>相对模块化炮塔的差异（作者指定）</h2>
 * <table border="1">
 *   <tr><th>项</th><th>模块化炮塔</th><th>盖特地狱火</th></tr>
 *   <tr><td>探测半径</td><td>×1</td><td><b>×3</b></td></tr>
 *   <tr><td>血量</td><td>60</td><td><b>300（×5）</b></td></tr>
 *   <tr><td>电量</td><td>200,000</td><td><b>1,000,000（×5）</b></td></tr>
 *   <tr><td>水平旋转枢轴</td><td>{@code 旋转平台}</td><td><b>{@code 炮塔}</b></td></tr>
 *   <tr><td>俯仰枢轴</td><td>{@code 炮塔}</td><td><b>{@code 俯仰}</b></td></tr>
 *   <tr><td>俯仰范围</td><td>−42.5~+57.5</td><td><b>−45~+90</b></td></tr>
 *   <tr><td>雷达</td><td>无</td><td><b>有电时 3 秒一圈</b></td></tr>
 *   <tr><td>转速</td><td>固定</td><td><b>三阶段（×1/×2/×3）</b></td></tr>
 *   <tr><td>导弹</td><td>无</td><td><b>左右各 4 发独立弹仓</b></td></tr>
 * </table>
 *
 * <h2>为什么继承 {@link ModularTurretEntity}</h2>
 * <p>两者的战法逻辑（云台转动 / 双层探测 / 目标选择 / 开火 / 过热 / 弹种）
 * <b>完全一样</b>，只有数值与外观不同。继承后：
 * 改一处 bug 两边同时受益，不会出现"修了新炮塔忘了旧炮塔"。</p>
 */
public class HellfireTurretEntity extends ModularTurretEntity {

    /** 本型号配置。 */
    public static final TurretProfile PROFILE = TurretProfile.HELLFIRE;

    /** 三阶段转速控制器。 */
    private final TurretSpinStage spinStage = new TurretSpinStage();

    /** 搜索雷达。 */
    private final TurretRadar radar = new TurretRadar();

    /** 导弹仓（左右各 4 发）。 */
    private final TurretMissilePod missilePod =
            new TurretMissilePod(PROFILE.missilesPerPod);

    /** 雷达角度（同步给客户端渲染）。 */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_RADAR =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    HellfireTurretEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.FLOAT);

    /** 当前阶段（同步给客户端选动画）。 */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> DATA_STAGE =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    HellfireTurretEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.INT);

    public HellfireTurretEntity(EntityType<? extends HellfireTurretEntity> type, Level level) {
        super(type, level);
    }

    public HellfireTurretEntity(Level level, BlockPos pos, float baseYaw) {
        super(ModEntities.HELLFIRE_TURRET.get(), level, pos, baseYaw);
    }

    // ==================================================================
    // 型号参数覆写
    // ==================================================================

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_RADAR, 0.0F);
        this.entityData.define(DATA_STAGE, 1);
    }

    /**
     * 地狱火是<b>内置双管机炮</b>，不依赖武器槽。
     *
     * <p>父类 {@code hasWeaponInSlot()} 会检查武器槽是否有物品，
     * 空槽时整个 tick 直接 {@code OFFLINE} —— 于是出现「有电却一直显示离线」。</p>
     */
    @Override
    public boolean hasWeaponInSlot() {
        return true;
    }

    /**
     * 内置武器口径 = <b>加特林档</b>（tacz:308）。
     *
     * <h3>这是一个 P0 级修复</h3>
     * <p>覆写 {@code hasWeaponInSlot()} 恒为 true 之后，父类字段
     * {@code this.weaponId} 仍保持默认值 {@link TurretWeaponId#RIFLE}，于是：</p>
     * <ul>
     *   <li>{@code tryFire()} 每轮都设 {@code fireCooldown = 8 tick}（步枪点射），
     *       <b>完全失去连射感</b>；</li>
     *   <li>{@code consumeAmmo()} 按 RIFLE 匹配口径，被迫吃 {@code tacz:556x45}
     *       而不是 {@code tacz:308}；</li>
     *   <li>有效射程与火控弹速都按 RIFLE 结算。</li>
     * </ul>
     * <p>所以这里把「内置武器」显式对齐到 GATLING。</p>
     */
    @Override
    public TurretWeaponId getWeaponId() {
        // 客户端与 HUD 都走这一个入口，保持一致
        return TurretWeaponId.GATLING;
    }

    @Override
    protected float baseMaxHealth() {
        return PROFILE.maxHealth;
    }

    /**
     * 型号固有减伤：<b>受伤 ×0.7（减伤 30%）</b>。
     *
     * <p>作者 2026-12-06 指定。与装甲槽的 {@code ÷1.6} <b>叠乘</b>：
     * 装了装甲板的地狱火实际受伤 = 基础伤害 × 0.7 ÷ 1.6 ≈ ×0.4375。</p>
     */
    @Override
    protected float profileDamageTakenMultiplier() {
        return 0.7F;
    }

    /** 拆除 / 打爆时掉回「盖特地狱火」本体，而不是模块化炮塔。 */
    @Override
    protected net.minecraft.world.item.Item turretDropItem() {
        return com.fib.fib.miscellaneous.turret.TurretItems.HELLFIRE_TURRET.get();
    }

    /** 护目镜 / GUI 标题。 */
    @Override
    protected String turretDisplayName() {
        return "盖特地狱火防空机炮";
    }

    /** HUD 上的武器名：显示档位与射速，而不是「RIFLE」。 */
    @Override
    public String hudWeaponLabel() {
        return String.format("双管机炮 %d 档(%.0f/s)",
                this.spinStage.getStage(), this.spinStage.getRatePerTick() * 20.0F);
    }

    /**
     * 护目镜里的武器描述。
     *
     * <p>地狱火槽位是空的，但实际打的是 {@code tacz:308} 双管机炮 ——
     * 旧实现显示「模块化炮塔 / RIFLE / 5.56」，完全是错的。</p>
     */
    @Override
    protected String weaponSummary(TurretWeaponId w, boolean hasWeapon) {
        return String.format("双管机炮 · %d 档 · %.0f 发/秒 · %s",
                this.spinStage.getStage(),
                this.spinStage.getRatePerTick() * 20.0F,
                TurretWeaponId.GATLING.getAmmoHint());
    }

    @Override
    protected int energyCapacity() {
        return PROFILE.energyCapacity;
    }

    /**
     * 型号级探测倍率：<b>×3</b>（作者指定，地狱火是模块化炮塔的 3 倍）。
     *
     * <p>具体到武器参数（{@link TurretWeaponId#GATLING}）：</p>
     * <ul>
     *   <li>近感圈 30 → <b>90 格</b>（全向）</li>
     *   <li>远视锥 48 → <b>144 格</b>（±30° 扇区）</li>
     * </ul>
     */
    @Override
    protected double profileDetectMultiplier() {
        return PROFILE.detectMultiplier;
    }

    // 攻击距离：不覆写 —— 父类 effectiveDamageRange() 已统一返回 MAX_VALUE
    // （作者指定「攻击范围不限制」）。实际交战距离由探测半径决定。

    /**
     * 防空炮的俯仰直接用<b>型号机械限位</b>（-90 ~ +45）。
     *
     * <p>父类默认是「型号 × 武器」取交集，会被武器限位
     * [-42.5, +54] 夹成 [-42.5, +45] —— 于是仰角只有 42.5°，
     * <b>打不到正头顶的飞行目标</b>。这里绕开武器限位。</p>
     */
    @Override
    protected float clampAimPitch(TurretWeaponId weapon, float pitch) {
        return clampProfilePitch(pitch);
    }

    /**
     * 内置智能火控：**防空炮不需要装芯片**（作者指定）。
     *
     * <p>理由：本机炮自带搜索雷达 + 光电观瞄桅杆，火控是硬件能力，
     * 不该再要求玩家塞一个芯片才"变聪明"。</p>
     */
    @Override
    protected boolean builtinSmartFireControl() {
        return true;
    }

    /**
     * 防空炮<b>接受</b>模块（作者 2026-12-06 明确要求）。
     *
     * <h3>策略变更说明</h3>
     * <p>旧实现返回 {@code false}「不接受模块」，但那个开关<b>没有任何调用点</b>，
     * 模块效果其实一直在偷偷生效 —— 声明与行为互相矛盾。</p>
     *
     * <p>作者后来要求「兼容简易炮塔除智能以外的模块升级」，
     * 所以这里改为 {@code true}：装甲板、冷却、稳定器、自动供弹、
     * 热成像、维修纳米机全部对它生效。<b>智能槽仍然无意义</b>
     * （它内置火控，见 {@link #builtinSmartFireControl()}），
     * 但那个槽不再被禁用，放进去也只是没有额外收益。</p>
     */
    @Override
    public boolean isModuleSlotEnabled() {
        return true;
    }

    /**
     * 扎堆目标连续扫射。
     *
     * <p>作者需求：<b>敌人扎堆时连续扫射</b>。</p>
     *
     * <p>单点精准射击适合打单个强敌；但一堆敌人挤在一起时，
     * 应该保持火力持续压制，而不是打一枪停一下。</p>
     *
     * <h3>实现</h3>
     * <p>当目标周围 {@code CROWD_RADIUS} 内敌人数量 ≥ {@code CROWD_MIN} 时，
     * 转速阶段**直接提升到 3 阶段**（最高射速），形成扫射压制。</p>
     */
    /** 扎堆判定的友军过滤：统计「对炮塔敌对」的活体，排除目标自身。 */
    @Override
    protected boolean isCrowdSituation() {
        if (!(this.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return false;
        }
        var tgt = getTargetEntity();
        if (tgt == null) {
            return false;
        }
        int count = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                tgt.getBoundingBox().inflate(TurretMissilePod.CROWD_RADIUS),
                // 【必须过滤友军】旧实现只判 isAlive && != tgt，
                // 玩家、动物、驯服宠物都会被算成「扎堆」，
                // 于是炮塔一看到玩家站在怪堆旁边就直接拉到 3 阶段扫射。
                e -> e.isAlive() && e != tgt && isHostileToTurret(e)).size();
        return count >= TurretMissilePod.CROWD_MIN;
    }

    /**
     * 俯仰限位（可覆写）。
     *
     * <p><b>注意 pitch 语义：正 = 向下，负 = 向上。</b>
     * 这是 MC 的 {@code Entity#getViewVector} 约定，
     * {@code pitchTo()} 里也按 {@code -atan2(dy, horiz)} 计算。</p>
     *
     * <p>作者的「俯仰 -45~+90」指的是：<b>俯角 45°、仰角 90°</b>。</p>
     * <ul>
     *   <li><b>仰角 90°</b>（垂直向上打）→ pitch = <b>-90</b></li>
     *   <li><b>俯角 45°</b>（向下打）→ pitch = <b>+45</b></li>
     * </ul>
     *
     <p>之前写成 {@code pitch(-45, 90)} 就变成了「只能仰 45°、却能把炮管压到 90° 朝地面」
     * —— 方向完全反了，防空炮打不到头顶的飞行目标。</p>
     */
    @Override
    protected float clampProfilePitch(float pitch) {
        // PROFILE.pitchMin = -90（仰角上限），PROFILE.pitchMax = +45（俯角上限）
        return net.minecraft.util.Mth.clamp(pitch, PROFILE.pitchMin, PROFILE.pitchMax);
    }

    // ==================================================================
    // 主循环
    // ==================================================================

    @Override
    public void tick() {
        super.tick();

        // ---------- 客户端：平滑 / 转速 / 后坐全部在这里推进 ----------
        //
        // 【关键】这些状态**不能在渲染回调里推进**。旧实现写在
        // HellfireModel.setCustomAnimations 里，而那个方法每帧都会调用
        // （60/144/240 FPS，开光影一帧还可能多次），导致：
        //   · 高刷收敛更快 —— 行为随帧率漂移；
        //   · 渲染层与 tick 解耦后反复外推 —— 产生过冲抖动。
        if (this.level().isClientSide) {
            tickClientVisualState();
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        boolean hasPower = this.getEnergyStorage().getEnergyStored() > 0;

        // 雷达：有电就转，没电停（角度保持，见 TurretRadar 注释）
        this.radar.tick(hasPower);
        this.entityData.set(DATA_RADAR, this.radar.getAngle());

        // 三阶段转速：由「本 tick 是否在开火」驱动
        boolean attacking = getState() == com.fib.fib.miscellaneous.turret.TurretState.ENGAGE;
        // 只要锁定了目标（TRACK/AIM/ENGAGE/COOLDOWN）就算"在作战"，累计值不会快速掉
        var ts = getState();
        boolean hasTarget = ts == com.fib.fib.miscellaneous.turret.TurretState.TRACK
                || ts == com.fib.fib.miscellaneous.turret.TurretState.AIM
                || ts == com.fib.fib.miscellaneous.turret.TurretState.ENGAGE
                || ts == com.fib.fib.miscellaneous.turret.TurretState.COOLDOWN;
        // 扎堆态势 → 强制最高转速（连续扫射压制）
        if (isCrowdSituation()) {
            // 直接把累计值顶到 3 阶段阈值，配合高速射速形成扫射
            this.spinStage.forceMaxStage();
        } else {
            // 传入「是否有目标」：有目标时累计值只缓慢回落，保持转速
            this.spinStage.tick(attacking, hasTarget);
        }
        // 起转预热闸门（服务端权威：预热没走完就不开火）
        tickSpinUpGate(hasTarget);
        this.entityData.set(DATA_STAGE, this.spinStage.getStage());

        // 过热锁定 → 每 2 tick 双侧炮口冒散热蒸汽
        if (this.overheatedLocked) {
            playOverheatSound(level);
            if (this.tickCount % 2 == 0) {
                spawnOverheatSteam(level);
            }
        }

        // 导弹仓装弹推进
        this.missilePod.tick();
    }

    // ==================================================================
    // 客户端视觉状态（每 tick 推进一次，渲染层只读）
    // ==================================================================

    /** 雷达平滑角（当前 / 上一 tick）。 */
    private float radarSmooth;
    private float radarPrevSmooth;
    private boolean radarSmoothInit;

    /** 枪管当前角速度（度/tick）与累计转过的角度。 */
    private float spinVelocity;
    /** 累计自转角度（0~360 循环），渲染层直接读。 */
    private float barrelRoll;
    private float barrelRollPrev;

    /**
     * 起转预热时长（tick）。约 0.35~0.4 秒 ——
     * 这段期间枪管从静止加速到 1 档转速，<b>不吐子弹</b>，
     * 拉出重型加特林「呜——」的启动仪式感。
     */
    public static final int SPIN_UP_TICKS = 8;

    /** 1 / 2 / 3 档的目标角速度（度/tick）。 */
    private static final float SPIN_VEL_STAGE1 = 20.0F;
    private static final float SPIN_VEL_STAGE2 = 38.0F;
    private static final float SPIN_VEL_STAGE3 = 56.0F;

    /** 角速度加速率（度/tick²）：约 8 tick 从 0 到 20。 */
    private static final float SPIN_ACCEL = 2.6F;
    /** 停火后的阻尼（每 tick 保留比例）：0.90 → 约 1~1.5 秒滑停。 */
    private static final float SPIN_DAMPING = 0.90F;

    private void tickClientVisualState() {
        // ---------- 1. 雷达平滑 ----------
        float radarTarget = this.entityData.get(DATA_RADAR);
        this.radarPrevSmooth = this.radarSmooth;
        if (!this.radarSmoothInit) {
            this.radarSmooth = radarTarget;
            this.radarPrevSmooth = radarTarget;
            this.radarSmoothInit = true;
        } else {
            // 走最短弧：雷达会绕 360 循环，直接 lerp 会看到倒转
            this.radarSmooth += net.minecraft.util.Mth
                    .wrapDegrees(radarTarget - this.radarSmooth) * 0.5F;
        }

        // ---------- 2. 代码驱动的枪管转速 ----------
        boolean hasEnemy = this.getState() == com.fib.fib.miscellaneous.turret.TurretState.TRACK
                || this.getState() == com.fib.fib.miscellaneous.turret.TurretState.AIM
                || this.getState() == com.fib.fib.miscellaneous.turret.TurretState.ENGAGE
                || this.getState() == com.fib.fib.miscellaneous.turret.TurretState.COOLDOWN;
        int stage = getSpinStageValue();

        this.barrelRollPrev = this.barrelRoll;

        if (hasEnemy) {
            // 目标角速度随档位抬升
            float targetVel = switch (stage) {
                case 3 -> SPIN_VEL_STAGE3;
                case 2 -> SPIN_VEL_STAGE2;
                default -> SPIN_VEL_STAGE1;
            };
            // 起转预热：刚锁定目标时先爬升，不立刻满速
            if (this.spinVelocity < targetVel) {
                this.spinVelocity = Math.min(targetVel, this.spinVelocity + SPIN_ACCEL);
            } else {
                // 降档：缓慢逼近（无级变速），不跳变
                this.spinVelocity = Math.max(targetVel, this.spinVelocity - SPIN_ACCEL);
            }
        } else {
            // 停火：阻尼滑行，永不瞬间归零
            this.spinVelocity *= SPIN_DAMPING;
            if (this.spinVelocity < 0.05F) {
                this.spinVelocity = 0.0F;
            }
        }
        this.barrelRoll = (this.barrelRoll + this.spinVelocity) % 360.0F;

        // ---------- 3. 后坐衰减 ----------
        if (this.recoilLeft > 0.0F) {
            this.recoilLeft = Math.max(0.0F, this.recoilLeft - 1.0F);
        }
        if (this.recoilRight > 0.0F) {
            this.recoilRight = Math.max(0.0F, this.recoilRight - 1.0F);
        }
    }

    /** 枪管累计自转角度（度），渲染层用（带插值）。 */
    public float getBarrelRoll(float partialTick) {
        return this.barrelRollPrev
                + net.minecraft.util.Mth.wrapDegrees(this.barrelRoll - this.barrelRollPrev) * partialTick;
    }

    /** 当前角速度（度/tick），用于音效音高调制。 */
    public float getSpinVelocity() {
        return this.spinVelocity;
    }

    /** 是否已经完成起转（可以吐子弹）。 */
    public boolean isSpunUp() {
        return this.spunUp;
    }

    // ==================================================================
    // 读取（渲染层 / HUD / 调试用）
    // ==================================================================

    /**
     * 雷达角度（渲染用，<b>只读</b>）。
     *
     * <p>平滑状态在客户端 {@code tick()} 里推进，这里只做两帧之间的插值。</p>
     */
    public float getRadarAngle(float partialTick) {
        return this.radarSmooth
                + net.minecraft.util.Mth.wrapDegrees(this.radarSmooth - this.radarPrevSmooth) * partialTick;
    }

    public float getRadarAngle() {
        return this.entityData.get(DATA_RADAR);
    }

    /** 当前转速阶段 1/2/3。 */
    public int getSpinStageValue() {
        return this.entityData.get(DATA_STAGE);
    }

    /** 当前每 tick 发射发数（1 阶段 1 发、2 阶段 2 发、3 阶段 3 发）。 */
    public int getShotsPerTickCurrent() {
        return this.spinStage.getShotsPerTickCurrent();
    }

    public TurretMissilePod getMissilePod() {
        return this.missilePod;
    }

    public TurretSpinStage getSpinStage() {
        return this.spinStage;
    }

    public TurretRadar getRadar() {
        return this.radar;
    }

    // ==================================================================
    // 存档
    // ==================================================================

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("RadarAngle", this.radar.save());
        tag.putFloat("SpinCharge", this.spinStage.saveCharge());
        int[] pod = this.missilePod.save();
        tag.putIntArray("Missiles", pod);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("RadarAngle")) {
            this.radar.load(tag.getFloat("RadarAngle"));
        }
        if (tag.contains("SpinCharge")) {
            this.spinStage.loadCharge(tag.getFloat("SpinCharge"));
        }
        if (tag.contains("Missiles")) {
            this.missilePod.load(tag.getIntArray("Missiles"));
        }
    }

    // ==================================================================
    // 开火：曳光弹 + 三阶段射速 + 导弹
    // ==================================================================

    /**
     * <b>完整接管机炮开火链路</b>（不再走父类那一套）。
     *
     * <h3>为什么必须覆写 tryFire</h3>
     * <p>父类 {@code tryFire()} 是「步枪模型」：</p>
     * <ul>
     *   <li>先扣 1 发弹药 + 20 FE，然后才调 {@code onFireTick()}；</li>
     *   <li>结束时不看实际打出几发，一律把 {@code fireCooldown} 设成
     *       {@code shotsInterval(weapon)}（旧代码里是 RIFLE 的 <b>8 tick</b>）；</li>
     *   <li>还会播一声 {@code GENERIC_EXPLODE}。</li>
     * </ul>
     * <p>结果就是：机炮变成「每 0.4 秒点射一次」，而且
     * {@code spawnTracer()} 里每发又扣一次弹药与电量 —— <b>双扣</b>。</p>
     *
     * <p>现在这里自己接管：不设 8 tick 冷却（每 tick 都允许开火），
     * 弹药/电量按<b>实际成功发射的发数</b>扣，音效走三段式机炮音。</p>
     */
    @Override
    protected boolean tryFire(ServerLevel level, TurretWeaponId weapon, LivingEntity target) {
        // 【必须在 tryFire 里清，不能只在 tick 开头清】
        // 见 tick() 里关于 lastFireTick 的说明。这里保持显式清零，
        // 避免任何「直接调用 tryFire 的路径」留下脏值。
        this.firedCountThisTick = 0;

        // ---------- 【煤球弹是「替换弹种」，不是「优先弹种」】----------
        //
        // 作者要求：只放煤球弹时，<b>只能打煤球弹</b> —— 不能夹带火箭弹或 308。
        //
        // 旧实现的问题：
        //   · tryFireMissile() 无条件先跑 → 会额外打导弹；
        //   · spawnTracer() 里只有 slot == 0 走煤球分支，
        //     slot 1/2 仍然生成曳光弹（即 308）。
        //
        // 现在：只要弹药槽里有煤球弹，就<b>全程只打煤球弹</b>，
        // 导弹与曳光弹都不参与，直到煤球弹耗尽。
        boolean coalBallOnly = com.fib.fib.miscellaneous.turret.TurretItems
                .hasCoalBall(getInventory(), SLOT_AMMO_START);

        // 导弹优先：满足条件时先打一发（导弹是应对强敌 / 扎堆的手段）
        // 【煤球弹专用模式下跳过】—— 否则会打出一发火箭弹，不符合「只放煤球弹就只打煤球弹」
        if (!coalBallOnly) {
            tryFireMissile(level, target);
        }

        // 【起转预热闸门】转管还没起转到工作转速就不吐子弹。
        //
        // 这是「重型加特林」的核心仪式感：锁定目标后枪管先空转 0.35~0.4 秒，
        // 然后才开始倾泻火力。计时器由 {@link #tickSpinUpGate(boolean)} 维护，
        // 这里是<b>只读</b>判断（早期版本两处都递减，预热被砍成一半）。
        //
        // 注意预热**不算**「打不了」：它只是还没转起来，不该因此丢租约。
        if (!this.spunUp) {
            // 预热期间清空配额，避免预热一结束就囤积一堆配额连喷
            this.spinStage.resetBudget();
            return false;
        }

        // 机炮：由分数配额决定本 tick 发 0~3 发，左右枪管交替出膛。
        //
        // 【没机炮弹药就跳过机炮】但仍可能已经打了导弹（上面 tryFireMissile）。
        // 这样「只有火箭弹、没有 308 弹药」时炮塔依然能作战 ——
        // 作者反馈的「没子弹火箭弹不能发射」就是被父类的整段 return 挡住的。
        if (!hasAmmo()) {
            this.spinStage.resetBudget();
            return this.firedCountThisTick > 0;   // 导弹打出去了也算开火
        }
        int shotBudget = this.spinStage.consumeShotBudget();
        for (int i = 0; i < shotBudget; i++) {
            boolean left = (this.barrelToggle & 1) == 0;
            // 同 tick 的第 2、3 发沿弹道做轻微前推，避免「一颗子弹拖着一串影子」
            int slot = i;
            if (spawnTracer(level, target, left, slot)) {
                this.barrelToggle++;
                this.firedCountThisTick++;
            } else {
                // 断弹 / 断电：本 tick 剩下的配额作废，避免下一 tick 囤积连喷
                this.spinStage.resetBudget();
                break;
            }
        }

        if (this.firedCountThisTick > 0) {
            // 【过热】按**实际发射发数**累加（不是配额）
            addHeatForHellfire(this.firedCountThisTick);
            // 一段式机炮音：按当前档位调制音高
            playFireSound(level, weapon);
            markFired();
            return true;
        }
        if (this.spinStage.getStage() > 1) {
            // 空转：有转速但没打出弹，播低沉的电机声
            playIdleSpinSound(level);
        }
        // 没打出去（断弹 / 断电）—— 调用方会累计「打不了」计时
        return false;
    }

    /** 起转预热已完成的 tick 计数（服务端权威）。 */
    private int spinUpCounter;

    /** 是否已完成起转（可以开火）。 */
    private boolean spunUp;

    /**
     * 每 tick 维护起转预热闸门。
     *
     * <ul>
     *   <li>失去目标 → 复位（下次交战重新起转）；</li>
     *   <li>有目标且未完成 → 每 tick +1，满 {@link #SPIN_UP_TICKS} 后置位。</li>
     * </ul>
     * <p>注意这里只负责<b>推进与置位</b>，开火判定只读 {@link #spunUp}，
     * 不会重复递减。</p>
     */
    private void tickSpinUpGate(boolean hasTarget) {
        if (!hasTarget) {
            this.spinUpCounter = 0;
            this.spunUp = false;
            return;
        }
        if (this.spunUp) {
            return;
        }
        this.spinUpCounter++;
        if (this.spinUpCounter >= SPIN_UP_TICKS) {
            this.spunUp = true;
        }
    }

    /** 是否正在预热（HUD / 调试用）。 */
    public boolean isSpinningUp() {
        return !this.spunUp;
    }

    /** 通知父类「本 tick 开过火」（用于过热回落门控）。 */
    private void markFired() {
        // 通过父类公开的钩子设置；见 ModularTurretEntity#noteFiredThisTick
        noteFiredThisTick();
    }

    // ==================================================================
    // 音效：三段式加特林声场（原生音源的过渡版）
    // ==================================================================
    //
    // 【为什么不用 GENERIC_EXPLODE】
    // 父类每 0.4 秒播一声爆炸声，听感是「炮仗」，与「双联加特林」完全不搭。
    //
    // 【过渡版（零新资源）】
    // 用低音量、高 pitch、节流到每 2 tick 一次的机械击发音组合，
    // 且 pitch 随 1/2/3 档线性抬升（0.95 → 1.15 → 1.35）。
    //
    // 【长期版（需要资源）】
    // 建议后续补 3 个 SoundEvent（hellfire_spin_up / fire_loop / spin_down），
    // 用 AbstractTickableSoundInstance 按 currentSpinVel 调制循环音。

    /** 上一次开火音的 tick（节流用）。 */
    private int lastFireSoundTick = -100;

    /** 音高按档位抬升：1 → 0.95、2 → 1.15、3 → 1.35。 */
    private float firePitch() {
        return switch (this.spinStage.getStage()) {
            case 3 -> 1.35F;
            case 2 -> 1.15F;
            default -> 0.95F;
        };
    }

    /**
     * 开火音（每 2 tick 节流一次）。
     *
     * <p>60 发/秒时每 tick 都播会变成一团噪音，而且音源叠加会爆音。
     * 节流到每 2 tick 一次，听感是「密集连射」而不是「白噪音」。</p>
     */
    @Override
    protected void playFireSound(ServerLevel level, TurretWeaponId weapon) {
        if (this.tickCount - this.lastFireSoundTick < 2) {
            return;
        }
        this.lastFireSoundTick = this.tickCount;
        float pitch = firePitch();
        Vec3 at = barrelMuzzle((this.barrelToggle & 1) == 0);
        level.playSound(null, net.minecraft.core.BlockPos.containing(at),
                net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_BLAST,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.35F, pitch);
        level.playSound(null, net.minecraft.core.BlockPos.containing(at),
                net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.22F, pitch * 1.4F);
    }

    /** 空转电机声（有转速但没打出弹时，每 4 tick 一次）。 */
    private void playIdleSpinSound(ServerLevel level) {
        if (this.tickCount % 4 != 0) {
            return;
        }
        level.playSound(null, this.blockPosition(),
                net.minecraft.sounds.SoundEvents.MINECART_RIDING,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.12F,
                0.6F + this.spinStage.getStage() * 0.15F);
    }

    /** 过热锁定泄压声（进入锁定时播一次）。 */
    private int lastOverheatSoundTick = -100;

    private void playOverheatSound(ServerLevel level) {
        if (this.tickCount - this.lastOverheatSoundTick < 40) {
            return;
        }
        this.lastOverheatSoundTick = this.tickCount;
        level.playSound(null, this.blockPosition(),
                net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH,
                net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 0.8F);
    }

    /** 本 tick 实际发射发数。 */
    private int firedCountThisTick;

    /** 双管交替的相位（0 = 下次从左侧开始，1 = 从右侧开始）。 */
    private int barrelToggle;

    // ==================================================================
    // 过热：连续开火 30 秒才过热 + 主动避免过热
    // ==================================================================

    /** 连续开火多久才过热（tick）。30 秒。 */
    private static final int OVERHEAT_AFTER_TICKS = 30 * 20;

    /** 满档（3 阶段）每 tick 3 发，是最快的情况，按它归一化热量。 */
    private static final int MAX_SHOTS_PER_TICK = TurretSpinStage.MAX_SHOTS_PER_TICK;

    /**
     * 每发产生的过热。
     *
     * <p>作者指定「连续开火 30 秒才过热」。</p>
     *
     * <h3>标定方式（按真实射速重算）</h3>
     * <p>满档 3 发/tick × 20 tick = <b>60 发/秒</b>，30 秒共 1800 发。
     * 由于现在<b>只有未开火的 tick 才冷却</b>，满档连续扫射期间完全不冷却，
     * 所以产热总量只需正好等于上限：</p>
     * <pre>
     *   每发热量 = maxHeat / 1800 = 100 / 1800 ≈ 0.0556
     * </pre>
     * <p>旧写法按 6 发/tick（120 发/秒）计算，且额外乘了 2.5 倍的冷却补偿 ——
     * 在「只冷却不开火」的新规则下会立刻过热（约 12 秒），反而更糟。</p>
     */
    @Override
    protected float heatPerShotOf(TurretWeaponId weapon) {
        float totalShots = (float) MAX_SHOTS_PER_TICK * OVERHEAT_AFTER_TICKS;
        return maxHeat() / Math.max(1.0F, totalShots);
    }

    /**
     * 父类不许再额外加一次热 —— 地狱火在 {@code tryFire} 里已经按
     * <b>实际发射发数</b>结算过了。两处都加会让过热涨速翻倍。
     */
    @Override
    protected float heatPerShotOfForParent(TurretWeaponId weapon) {
        return 0.0F;
    }

    /**
     * 过热回落速度 = 上升速度 × <b>1.5</b>（作者指定）。
     *
     * <p>上升速度按「满射速下 30 秒过热」折算成每 tick 增量：
     * {@code maxHeat / 600}。×1.5 后约 0.25/tick，
     * 也就是从满热回到 0 约 <b>8 秒</b>。</p>
     */
    @Override
    protected float heatCoolPerTickOf() {
        float risePerTick = maxHeat() / (float) OVERHEAT_AFTER_TICKS;
        return risePerTick * 1.5F;
    }

    /**
     * 过热累积（地狱火专用）。
     *
     * <p>传入的必须是<b>实际成功发射的发数</b>，不是配额 ——
     * 旧代码传 {@code shots}（配额），中途断弹 / 断电也会错误累加。</p>
     */
    private void addHeatForHellfire(int fired) {
        if (fired <= 0) {
            return;
        }
        float perShot = heatPerShotOf(TurretWeaponId.GATLING);
        setHeatDirect(Math.min(maxHeat(), getHeat() + perShot * fired));
    }

    /**
     * 过热锁定状态。
     *
     * <p>作者指定：<b>过热值满了之后必须降到 0 才能再次开火</b>。</p>
     *
     * <p>所以不能用「热量低于 85% 就继续打」那种渐进策略，
     * 而是：一旦触顶 → 置 {@code overheatedLocked=true} →
     * 完全停火直到热量归零 → 解锁。</p>
     */
    private boolean overheatedLocked;

    @Override
    protected boolean shouldHoldFireForHeat() {
        float heat = getHeat();
        float max = maxHeat();

        // 触顶 → 锁定
        if (heat >= max - 0.01F) {
            this.overheatedLocked = true;
        }
        // 归零 → 解锁（必须真正到 0）
        if (heat <= 0.01F) {
            this.overheatedLocked = false;
        }
        return this.overheatedLocked;
    }

    /** 过热锁定中（供 HUD / 调试用）。 */
    @Override
    public boolean isOverheatedLocked() {
        return this.overheatedLocked;
    }


    // 动画（GeckoLib）
    // ==================================================================

    /**
     * 注册动画控制器。
     *
     * <h3>为什么这里<b>不再</b>播放「机炮旋转1/2/3」</h3>
     * <p>那三段动画的问题在于：</p>
     * <ul>
     *   <li>切档必须 {@code forceAnimationReset()}，转管会<b>瞬间归零</b>再重来（可见跳帧）；</li>
     *   <li>停火时动画一停就<b>秒刹车</b>，没有惯性；</li>
     *   <li>无法做「0.35 秒预热起转」这种连续变化。</li>
     * </ul>
     * <p>所以自转改为<b>代码驱动的角速度模型</b>：
     * 见 {@code tickClientVisualState()} 与 {@link #getBarrelRoll(float)}，
     * 由 {@code HellfireModel.setCustomAnimations} 直接写骨骼 {@code 旋转} / {@code 旋转2}。
     * 这里保留一个空控制器，仅用于让 GeckoLib 建立 AnimatableManager。</p>
     *
     * <p><b>控制器属于实体，不属于渲染器</b>（GeckoLib 4.x 的
     * {@code Animatable#registerControllers}），这一点没变。</p>
     */
    @Override
    public void registerControllers(
            software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new software.bernie.geckolib.core.animation.AnimationController<>(
                this, "idle", 20, state ->
                software.bernie.geckolib.core.object.PlayState.STOP));
    }

    /**
     * 生成一发曳光弹。
     *
     * @param slot 本 tick 内的第几发（0 起）。用于给同 tick 的多发子弹做
     *             <b>沿弹道的前推错位</b>，避免它们从同一坐标重叠出膛 ——
     *             旧实现每 tick 3 发时第 1、3 发会回到同一根枪管，
     *             50 格外只偏零点几格，肉眼就是「一颗子弹拖着一串影子」。
     */
    private boolean spawnTracer(ServerLevel level, LivingEntity target, boolean leftBarrel, int slot) {
        if (this.getEnergyStorage().getEnergyStored() < ENERGY_PER_SHOT) {
            return false;
        }

        // ---------- 【先决定弹种，再扣对应弹药】----------
        //
        // 作者反馈过两个问题，本质是同一个：**扣的弹和打出去的弹不是一回事**。
        //   1. 「煤球弹放进炮塔显示 308 且没有煤球效果」
        //      —— 扣了煤球弹，却生成曳光弹；
        //   2. 「只放煤球弹却夹带 308 / 火箭弹」
        //      —— 旧实现只有 slot 0 走煤球分支，slot 1/2 仍是曳光弹。
        //
        // 现在：只要槽里有煤球弹，**本 tick 的每一发都打煤球弹**。
        boolean wantCoalBall = com.fib.fib.miscellaneous.turret.TurretItems
                .hasCoalBall(getInventory(), SLOT_AMMO_START);

        // 扣<b>同一种</b>弹：要打煤球就优先扣煤球（盒或散装），否则按常规口径扣
        if (!consumeAmmoForHellfire(level, wantCoalBall)) {
            return false;
        }
        this.getEnergyStorage().extractEnergy(ENERGY_PER_SHOT, false);

        // 【双加特林】左右枪管组各自有独立炮口位置。
        // 模型里 bone2 在 x=-7.5、bone3 在 x=+7.25，
        // 对应「旋转」(x=-11.3) 与「旋转2」(x=+11.05) 两组转管。
        Vec3 from = barrelMuzzle(leftBarrel);

        // 【弹道提前量】复用火控算出的瞄准点，而不是直接瞄眼睛 ——
        // 旧实现直接瞄 target.getEyePosition()，把父类
        // TurretSmartChip.predictAimPoint() 的提前量整个浪费掉，
        // 打高速飞行目标时永远落后一个身位。
        Vec3 aim = smartAimPoint(target);
        Vec3 dir = aim.subtract(from).normalize();

        // 【散布】随档位放大：1 档 0.025 → 3 档 0.045。
        // 机枪本来就该有明显散布（不是狙击枪），档位越高压制散布越大。
        double spread = spreadForStage();
        dir = dir.add(
                (this.random.nextDouble() - 0.5D) * spread,
                (this.random.nextDouble() - 0.5D) * spread,
                (this.random.nextDouble() - 0.5D) * spread).normalize();

        // 【同 tick 错位】第 2、3 发沿弹道往前推 0.35 / 0.70 格，
        // 视觉上是一条连贯火链，而不是三颗黏在一起的子弹。
        Vec3 spawnAt = slot == 0 ? from : from.add(dir.scale(slot * 0.35D));

        // ---------- 【煤球弹】发射真正的煤球弹实体 ----------
        //
        // 它和曳光弹是两种完全不同的实体：命中后 2×2 烟雾 + 范围伤害，
        // 这些逻辑都在 CoalBallEntity 里，不能走曳光弹通道。
        if (wantCoalBall) {
            if (spawnCoalBall(level, spawnAt, dir)) {
                return true;
            }
            // 生成失败（实体注册缺失等）→ 回落到曳光弹，保证还能打
        }

        TurretTracerEntity tracer = TurretTracerEntity.create(level, this, spawnAt, dir, false);
        // 每 3 发混入 1 发高亮曳光弹：把亮度写进实体，客户端渲染时读
        this.tracerAccentCounter = (this.tracerAccentCounter + 1) % 3;
        tracer.setAccent(this.tracerAccentCounter == 0);
        level.addFreshEntity(tracer);

        // 枪口特效（参考 TACZ 的 MuzzleParticleManager）：
        // 每发都有枪口焰，烟与火花抽稀，避免 60 发/秒时粒子爆量。
        spawnMuzzleEffects(level, from, dir);

        // 双管交替微后坐（渲染层读取）
        if (leftBarrel) {
            this.recoilLeft = RECOIL_TICKS;
        } else {
            this.recoilRight = RECOIL_TICKS;
        }
        return true;
    }

    /** 曳光弹高亮计数（每 3 发 1 发更亮）。 */
    private int tracerAccentCounter;

    /**
     * 当前档位的散布（单位向量上的随机偏移幅度）。
     *
     * <p>1 档 0.025（精准起势）→ 2 档 0.035 → 3 档 0.045（扫射压制）。</p>
     */
    private double spreadForStage() {
        return switch (this.spinStage.getStage()) {
            case 3 -> 0.045D;
            case 2 -> 0.035D;
            default -> 0.025D;
        };
    }

    /**
     * 火控瞄准点（复用父类的提前量计算）。
     *
     * <p>与父类 {@code tickCombat} 里的逻辑保持一致：
     * 有火控 → 两轮迭代提前量；静止目标 → 瞄弱点。</p>
     */
    private Vec3 smartAimPoint(LivingEntity target) {
        Vec3 muzzle = barrelMuzzle(true);
        if (!hasSmartModule()) {
            return target.getEyePosition();
        }
        double bulletSpeed = com.fib.fib.miscellaneous.turret.TurretSmartChip
                .bulletSpeedOf(TurretWeaponId.GATLING);
        Vec3 aim = com.fib.fib.miscellaneous.turret.TurretSmartChip
                .predictAimPoint(target, muzzle, bulletSpeed);
        if (target.getDeltaMovement().lengthSqr() < 0.02D) {
            aim = com.fib.fib.miscellaneous.turret.TurretSmartChip.weakPointOf(target);
        }
        return aim;
    }

    // ==================================================================
    // 双管交替微后坐（渲染层只读）
    // ==================================================================

    /** 后坐持续 tick 数。 */
    private static final float RECOIL_TICKS = 2.0F;

    private float recoilLeft;
    private float recoilRight;

    /** 左 / 右枪管的当前后坐量 0~1（渲染层读）。 */
    public float getRecoilLeft(float partialTick) {
        return net.minecraft.util.Mth.clamp(this.recoilLeft, 0.0F, RECOIL_TICKS) / RECOIL_TICKS;
    }

    public float getRecoilRight(float partialTick) {
        return net.minecraft.util.Mth.clamp(this.recoilRight, 0.0F, RECOIL_TICKS) / RECOIL_TICKS;
    }
    /**
     * 单侧枪管组的炮口位置。
     *
     * <p>两组枪管的横向偏移取自 geo 实测：</p>
     * <ul>
     *   <li>左：{@code 旋转} pivot x = −11.30438 → −0.7065 格</li>
     *   <li>右：{@code 旋转2} pivot x = +11.05438 → +0.6909 格</li>
     * </ul>
     * <p>这些偏移要沿<b>当前瞄准朝向</b>的垂直方向施加，
     * 否则炮塔一转，左右就会变成前后。</p>
     */
    private Vec3 barrelMuzzle(boolean leftBarrel) {
        // 【关键】不能拿 getMuzzlePosition() 再叠加横向偏移。
        //
        // getMuzzlePosition() 返回的是「俯仰轴心 + 沿瞄准方向伸出枪管长度」，
        // 已经是沿视线偏移过的点。在它之上再加"水平右向量"偏移，
        // 当俯仰角较大时（如仰射 +60°），该偏移会落到视线的侧后方，
        // 子弹就从一根"斜挂在空中"的虚拟枪口射出 —— 这就是「子弹是斜的」。
        //
        // 正确做法：从俯仰轴心开始，先横向偏移得到该侧枪管轴心，
        // 再沿瞄准方向伸出枪管长度。
        Vec3 axis = getPitchAxisPosition();

        // 水平右向量（只用于左右分开，与俯仰无关）
        double yawRad = Math.toRadians(this.getAimYaw());
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        double rx = fz;
        double rz = -fx;

        double offset = leftBarrel ? LEFT_BARREL_OFFSET : RIGHT_BARREL_OFFSET;
        Vec3 barrelAxis = axis.add(rx * offset, 0.0D, rz * offset);

        // 再沿实际瞄准方向（含俯仰）伸出枪管长度
        Vec3 dir = viewVector(this.getAimPitch(), this.getAimYaw()).normalize();
        return barrelAxis.add(dir.scale(BARREL_ARM));
    }

    /** 枪管长度（格）：从俯仰轴心到炮口。geo 实测 (7.625 + 13.5375)/16 ≈ 1.32。 */
    private static final double BARREL_ARM = 1.32D;

    /** 左枪管组横向偏移（格）：geo pivot x = −11.30438 / 16。 */
    private static final double LEFT_BARREL_OFFSET = -11.30438D / 16.0D;
    /** 右枪管组横向偏移（格）：geo pivot x = +11.05438 / 16。 */
    private static final double RIGHT_BARREL_OFFSET = 11.05438D / 16.0D;

    /**
     * 导弹发射。
     *
     * <p>作者指定的条件见 {@link TurretMissilePod#shouldFireMissile}：
     * 「敌人强大」或「扎堆且血量 &gt; 10」才打导弹。
     * 目标消失后由父类的目标选择自动切换。</p>
     */
    private void tryFireMissile(ServerLevel level, LivingEntity target) {
        if (!this.missilePod.hasAnyReady()) {
            return;
        }
        // 【弹种门槛】必须装了火箭弹弹药才发射。
        //
        // 之前导弹仓完全独立于弹药槽，所以「没放 RPG 弹药也能发导弹」。
        // 现在要求弹药槽里**至少有火箭弹**（tacz:rpg_rocket），
        // 且从弹药槽实际消耗 —— 导弹不再是免费资源。
        if (!hasRocketAmmoInSlots()) {
            return;
        }

        // ---------- 【火力配给】单次齐射上限 + 命中反馈 ----------
        //
        // 作者指定（2026-12-06 修正版）：
        //   1) 一次「齐射」最多发射 MISSILE_BURST_MAX 发；
        //   2) 齐射打完后**不再自动续发**，等导弹命中；
        //   3) 命中回调里再按目标威胁等级决定「要不要补、补几发」。
        //
        // 为什么这样设计：
        //   旧实现只要目标还符合「强敌/扎堆」就每 tick 发一发，
        //   8 发弹仓 0.4 秒打空，等于把重武器当机枪用 —— 火力全浪费在
        //   一个还没死的目标上，真正的 Boss 出现时已经没弹。
        //
        //   现在改成「打一批 → 看战果 → 再决定」，如果一发就把目标打残/打死，
        //   剩下的弹药就留给下一个目标。这才是"节约火力"的本意。
        //
        // 换目标时重置齐射状态。
        if (this.missileTargetId == null
                || !this.missileTargetId.equals(target.getUUID())) {
            this.missileTargetId = target.getUUID();
            this.missilesInCurrentBurst = 0;
            this.missilesTotalOnTarget = 0;
            this.burstAwaitingImpact = false;
        }

        // ---------- 状态机（按顺序判断）----------
        //
        // 两个计数器要分清，这正是最初写错的地方：
        //   · missilesInCurrentBurst = 本批已发（每批上限 MISSILE_BURST_MAX）
        //   · missilesTotalOnTarget  = 对当前目标累计已发（上限 missileQuotaFor）
        //
        // 1) 还在等上一批命中 → 不发（超时兜底解除等待）
        if (this.burstAwaitingImpact) {
            if (this.tickCount - this.burstWaitStartTick < MISSILE_BURST_TIMEOUT) {
                return;
            }
            // 超时：导弹可能撞墙了，回调不会来。解除等待，允许下一批
            this.burstAwaitingImpact = false;
            this.missilesInCurrentBurst = 0;
        }
        // 2) 对当前目标的累计配额已用完 → 停火，等换目标
        if (this.missilesTotalOnTarget >= missileQuotaFor(target)) {
            return;
        }
        // 3) 本批已满 → 转入等待命中，命中回调（或超时）后才会开下一批
        if (this.missilesInCurrentBurst >= MISSILE_BURST_MAX) {
            this.burstAwaitingImpact = true;
            this.burstWaitStartTick = this.tickCount;
            return;
        }

        // ---------- 【安全条件一】敌人距离炮塔 < 6 格 → 不发射 ----------
        //
        // 作者指定：太近不开火。理由很实际：
        // 导弹一出生就带 3 格爆炸，敌人在 6 格内时，导弹刚到就可能引爆，
        // 爆炸半径会扫到炮塔自身与脚下的方块。
        // 近距离本来就该交给机炮处理，导弹是「打远处硬目标」的手段。
        double dist = this.position().distanceTo(target.position());
        if (dist < MISSILE_MIN_RANGE) {
            return;
        }

        // ---------- 【安全条件二】弹巢前方 6 格有阻挡 → 不发射 ----------
        //
        // 导弹是「先直线飞出去」的，如果弹巢正前方被墙/方块堵住，
        // 它一出膛就会撞墙自爆，等于白扔一发弹药 + 炸自己脚下。
        //
        // 注意：这里检查的是**弹巢出膛方向**，不是指向目标的方向 ——
        // 抛物线模式会先斜向上飞，所以用「上仰后的出膛方向」来判断。
        boolean leftPod = this.missilePod.lastFiredLeft();
        Vec3 podMuzzle = missilePodMuzzle(leftPod);
        Vec3 aimPoint = smartAimPoint(target);
        Vec3 toTarget = aimPoint.subtract(podMuzzle);
        if (toTarget.lengthSqr() < 1.0E-6D) {
            return;
        }
        toTarget = toTarget.normalize();

        // 先判断直线是否有阻挡，决定用直飞还是抛物线
        boolean blocked = !hasMissileClearPath(level, podMuzzle, aimPoint);
        Vec3 launchDir = blocked ? ballisticLaunchDir(level, podMuzzle, aimPoint) : toTarget;
        if (launchDir == null) {
            // 连抛物线都找不到出路：放弃发射（不打总比炸自己强）
            return;
        }

        // 弹巢正前方 6 格仍有硬阻挡 → 不发射
        if (missileMuzzleBlocked(level, podMuzzle, launchDir)) {
            return;
        }

        // 扎堆判定（只统计对炮塔敌对的生物，见 isCrowdSituation）
        int nearby = level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(TurretMissilePod.CROWD_RADIUS),
                e -> e.isAlive() && e != target && isHostileToTurret(e)).size();

        if (!TurretMissilePod.shouldFireMissile(target.getHealth(), target.getMaxHealth(),
                dist, nearby)) {
            return;
        }
        // 【顺序修正】先扣弹药槽，再扣弹仓。
        //
        // 旧实现先 missilePod.fireOne() 再 consumeOneRocketAmmo()，
        // 一旦背包扣除失败（比如最后一发刚被拿空），弹仓已经白扣了一发。
        if (!consumeOneRocketAmmo(level)) {
            return;
        }
        if (!this.missilePod.fireOne()) {
            return;
        }
        // 计数（成功扣弹仓后才算一发）
        this.missilesInCurrentBurst++;
        this.missilesTotalOnTarget++;

        // 前推 3 格，确保爆炸（半径 3）擦不到炮塔本体
        Vec3 spawnAt = podMuzzle.add(launchDir.scale(MISSILE_SPAWN_OFFSET));

        TurretTracerEntity rocket = TurretTracerEntity.create(
                level, this, spawnAt, launchDir, true);
        rocket.setOwner(this);
        // 【弹道模式】抛物线模式下，先按发射方向爬升，越过遮挡后转向目标。
        // 直飞模式传 null，走原始的「一直朝发射方向飞」。
        if (blocked) {
            rocket.setBallisticTarget(aimPoint);
        }
        level.addFreshEntity(rocket);
        level.playSound(null, this.blockPosition(),
                net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH,
                net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 0.8F);
    }

    /**
     * 导弹巢出膛口的世界坐标。
     *
     * <p>geo 实测：{@code bone6} x = −10.24143、{@code bone10} x = +11.75857，
     * 两者 y = 25.50092，都挂在 {@code 导弹} 骨骼下（随云台偏航旋转）。
     * 这里按当前瞄准偏航旋转到世界坐标，并加上俯仰轴高度。</p>
     */
    private Vec3 missilePodMuzzle(boolean leftPod) {
        double localX = (leftPod ? -10.24143D : 11.75857D) / 16.0D;
        double localY = 25.50092D / 16.0D;
        // 偏航旋转（与模型坐标同向：模型 −Z 为前）
        double yawRad = Math.toRadians(this.getAimYaw());
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);
        double worldX = this.getX() + localX * cos;
        double worldZ = this.getZ() + localX * sin;
        return new Vec3(worldX, this.getY() + localY, worldZ);
    }

    /**
     * 生成一枚煤球弹（炮塔专用弹种）。
     *
     * <h3>为什么单独一个方法</h3>
     * <p>煤球弹不是"曳光弹的变体"，而是<b>完全不同的实体</b>：
     * 命中后要 2×2 小片烟雾 + 范围伤害（撞击 6 / 范围 3），
     * 这些逻辑都在 {@link CoalBallEntity} 里，不能再走曳光弹通道。</p>
     *
     * <h3>参数</h3>
     * <p>方向直接复用调用方算好的 {@code dir}（已含火控提前量与散布），
     * 这样煤球弹的弹道表现和机炮一致，玩家不会觉得"换弹后手感变了"。</p>
     *
     * @return 是否成功生成
     */
    private boolean spawnCoalBall(ServerLevel level, Vec3 from, Vec3 dir) {
        try {
            CoalBallEntity ball = new CoalBallEntity(level, this);
            // 【必须显式 setItem】ThrowableItemProjectile 的内部字段
            // ENTITY_DATA_ITEM_STACK 需要初始化，否则 getItemRaw() 返回 null，
            // 客户端渲染与 breakParticle() 都会 NPE。
            //
            // 玩家投掷时是 CoalBallItem#use 里调的 ball.setItem(stack)；
            // 炮塔没有那份 stack，这里用物品本身造一个。
            ball.setItem(new net.minecraft.world.item.ItemStack(
                    com.fib.fib.init.item.ModItems.COAL_BALL.get()));
            ball.setPos(from.x, from.y, from.z);
            // 速度按煤球弹自己的设定走（雪球量级，比机炮慢很多，看得见飞行）
            ball.setDeltaMovement(dir.normalize().scale(CoalBallEntity.SHOOT_SPEED));
            ball.setOwner(this);
            level.addFreshEntity(ball);
            return true;
        } catch (Throwable t) {
            // 实体注册缺失 / 类加载失败：静默回落，不让炮塔整体停火
            return false;
        }
    }

    /** 导弹出膛前推距离（格）。必须大于炮塔半对角线 + 安全余量。 */
    private static final double MISSILE_SPAWN_OFFSET = 3.0D;

    /**
     * 导弹最小发射距离（格）。作者指定 <b>6</b>。
     *
     * <p>比这更近就不发导弹：爆炸半径 3 会擦到炮塔自身与脚下方块，
     * 近距离交给机炮更合理。</p>
     */
    private static final double MISSILE_MIN_RANGE = 6.0D;

    /** 弹巢前方安全检测距离（格）。作者指定 <b>6</b>。 */
    private static final double MISSILE_MUZZLE_CLEARANCE = 6.0D;

    /**
     * 弹巢出膛方向前方是否被挡住（6 格内）。
     *
     * <p>导弹是实体弹，一出生就带着爆炸。如果出膛口正前方 6 格里有实心方块，
     * 它会在极短时间内撞墙自爆 —— 既浪费弹药，又可能把炮塔脚下的地形炸塌。</p>
     *
     * <p>玻璃不算阻挡（它会被直接撞碎，不会挡住导弹）。</p>
     */
    private boolean missileMuzzleBlocked(ServerLevel level, Vec3 muzzle, Vec3 dir) {
        Vec3 probeEnd = muzzle.add(dir.normalize().scale(MISSILE_MUZZLE_CLEARANCE));
        var hit = level.clip(new net.minecraft.world.level.ClipContext(
                muzzle, probeEnd,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                this));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
            return false;
        }
        var state = level.getBlockState(hit.getBlockPos());
        // 玻璃不算阻挡
        return !com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state);
    }

    /**
     * 到目标的直线弹道是否畅通（用于决定「直飞」还是「抛物线」）。
     *
     * <p>与 {@link #missileMuzzleBlocked} 不同，这里检查的是<b>整条路径</b>：
     * 只要中途有任何实心方块挡着，就只能走抛物线绕过去。</p>
     */
    private boolean hasMissileClearPath(ServerLevel level, Vec3 from, Vec3 target) {
        var hit = level.clip(new net.minecraft.world.level.ClipContext(
                from, target,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                this));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
            return true;
        }
        var state = level.getBlockState(hit.getBlockPos());
        return com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state);
    }

    /**
     * 求一个「先斜向上飞、越过遮挡」的发射方向（抛物线模式）。
     *
     * <h3>算法</h3>
     * <p>不是真的解弹道方程，而是<b>由低到高试探几个仰角</b>，
     * 选出第一个「出膛后一段距离内无阻挡」的方向：</p>
     * <pre>
     *   仰角候选：15° → 30° → 45° → 60° → 75°
     *   对每个候选：检查沿该方向飞 8 格是否有方块
     *                  再检查从 8 格高点回到目标是否畅通
     * </pre>
     * <p>取第一个通过的。全部失败才返回 {@code null}（放弃发射）。</p>
     *
     * <h3>为什么用试探而不是解析解</h3>
     * <p>MC 的世界是体素化的，解析抛物线几乎必然擦到某个方块角。
     * 逐级抬仰角 + 实际射线检测，能保证「选出来的路径是真的通」，
     * 这比数学上更优雅的解析解实用得多。</p>
     */
    private Vec3 ballisticLaunchDir(ServerLevel level, Vec3 muzzle, Vec3 target) {
        Vec3 flat = target.subtract(muzzle);
        Vec3 flatDir = new Vec3(flat.x, 0.0D, flat.z);
        if (flatDir.lengthSqr() < 1.0E-6D) {
            return null;   // 目标正上/正下方，无法定义水平朝向
        }
        flatDir = flatDir.normalize();

        // 逐级抬高仰角试探
        for (float upDeg : BALLISTIC_CANDIDATE_DEGREES) {
            double rad = Math.toRadians(upDeg);
            Vec3 dir = new Vec3(
                    flatDir.x * Math.cos(rad),
                    Math.sin(rad),
                    flatDir.z * Math.cos(rad)).normalize();

            // 1) 出膛方向前面一段必须没墙（否则一起飞就撞）
            Vec3 climbEnd = muzzle.add(dir.scale(BALLISTIC_CLIMB_DISTANCE));
            if (missileMuzzleBlocked(level, muzzle, dir)) {
                continue;
            }
            // 2) 从爬升终点到目标要畅通（否则绕过头还是撞墙）
            if (!hasMissileClearPath(level, climbEnd, target)) {
                continue;
            }
            return dir;
        }
        return null;
    }

    /** 抛物线模式的候选仰角（度），由低到高。 */
    private static final float[] BALLISTIC_CANDIDATE_DEGREES = {15.0F, 30.0F, 45.0F, 60.0F, 75.0F};

    /** 抛物线模式「先斜向上飞」的距离（格）。 */
    private static final double BALLISTIC_CLIMB_DISTANCE = 8.0D;

    /**
     * 是否有可发射的火箭弹。
     *
     * <p>供父类的 {@code tickCombat} 判断「没机炮弹药时还要不要继续开火流程」——
     * 作者的反馈是「没有子弹的情况下火箭弹不能发射」，
     * 根因就是父类在没机炮弹药时直接 return，导弹根本没机会发。</p>
     */
    @Override
    protected boolean hasRocketAmmoForFire() {
        return this.missilePod.hasAnyReady() && hasRocketAmmoInSlots();
    }

    /**
     * 单次齐射的最大发数（作者指定）。
     *
     * <p>一次最多打 2 发，然后停下等命中结果 —— 不把弹仓当作连发武器。
     * 命中后在 {@link #onMissileImpact(LivingEntity)} 里按威胁再决定要不要补。</p>
     */
    private static final int MISSILE_BURST_MAX = 2;

    /**
     * 一次齐射完成后，每多等这么久就再放一批（防止导弹丢失导致永久卡住）。
     *
     * <p>导弹可能撞墙 / 被方块挡住没命中目标，那回调永远不会来。
     * 用超时兜底：超过 40 tick（2 秒）没收到命中，就认为这批"哑火"，允许续发。</p>
     */
    private static final int MISSILE_BURST_TIMEOUT = 40;

    /** 当前导弹配额针对的目标 UUID。 */
    private java.util.UUID missileTargetId;

    /** 本批齐射已发射的发数（每批上限 MISSILE_BURST_MAX）。 */
    private int missilesInCurrentBurst;

    /** 对当前目标累计已发射的发数（上限 missileQuotaFor）。 */
    private int missilesTotalOnTarget;

    /** 本批是否在等命中回调（true 时不再续发）。 */
    private boolean burstAwaitingImpact;

    /** 本批开始等待命中的 tick（超时兜底用）。 */
    private int burstWaitStartTick;

    /**
     * <b>导弹命中回调</b> —— 由 {@code TurretTracerEntity} 在引爆后调用。
     *
     * <h3>作者指定的决策逻辑</h3>
     * <p>命中之后才判断「要不要继续打」：</p>
     * <ol>
     *   <li>目标已经死了 → 停，剩余弹药留给下一个目标；</li>
     *   <li>目标还活着 → <b>本批清零</b>，允许开始下一批（下一批仍受
     *       {@link #missileQuotaFor} 的总配额约束）；</li>
     * </ol>
     *
     * <p>这样「打一批 → 看战果 → 再补」就形成闭环：
     * Boss 血量厚、配额高，会被连续压制；杂兵打一发就死，
     * 配额只用掉 1，剩余弹药自然留给下一个目标。</p>
     */
    public void onMissileImpact(LivingEntity target) {
        this.burstAwaitingImpact = false;
        this.burstWaitStartTick = 0;

        if (target == null || !target.isAlive()) {
            // 目标已死：本批结束、累计清零（下一个目标重新开始）
            this.missilesInCurrentBurst = 0;
            this.missilesTotalOnTarget = 0;
            this.missileTargetId = null;
            return;
        }
        // 目标还活着 → 本批清零，允许开始下一批。
        // 总配额仍由 missilesTotalOnTarget 卡住，不会无限打。
        this.missilesInCurrentBurst = 0;
    }

    /**
     * 按威胁等级计算「这个目标总共允许吃几发导弹」。
     *
     * <table border="1">
     *   <tr><th>目标</th><th>配额</th><th>说明</th></tr>
     *   <tr><td><b>真菌心智（雏型蜂巢思维）</b></td><td><b>8</b></td>
     *       <td>{@code spore:proto}，Boss 级</td></tr>
     *   <tr><td><b>灾厄（灾厄重构体）</b></td><td><b>8</b></td>
     *       <td>{@code spore:reconstructor}，Boss 级</td></tr>
     *   <tr><td>威胁 4~5（精英）</td><td>4</td><td>穿甲怪、真菌巨兽</td></tr>
     *   <tr><td>威胁 2~3（高血/扎堆）</td><td>2</td><td>铁傀儡、成群怪</td></tr>
     *   <tr><td>威胁 0~1（普通）</td><td>1</td><td>远距离杂兵</td></tr>
     * </table>
     *
     * <p>前两个是作者点名的 Boss，配额直接给满 —— 这类目标血厚、
     * 威胁大，值得把弹仓里的存量全部投送上去。</p>
     */
    private int missileQuotaFor(LivingEntity target) {
        // 作者指定：真菌心智 / 灾厄 → 8 发
        if (isBossTarget(target)) {
            return 8;
        }
        int threat = com.fib.fib.miscellaneous.turret.TurretSmartChip.threatLevel(target);
        if (threat >= 4) {
            return 4;
        }
        if (threat >= 2) {
            return 2;
        }
        return 1;
    }

    /**
     * 是否是「值得倾泻弹药」的 Boss 级目标。
     *
     * <p>识别用实体注册名而不是硬编码类引用 —— 这样即使孢子模组更新
     * 改了类结构，只要注册名不变就仍然生效，也不会因为缺少类而崩服。</p>
     *
     * <ul>
     *   <li><b>真菌心智</b> → {@code spore:proto}（雏型蜂巢思维）</li>
     *   <li><b>灾厄</b> → {@code spore:reconstructor}（灾厄重构体）</li>
     * </ul>
     */
    private boolean isBossTarget(LivingEntity target) {
        var id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                .getKey(target.getType());
        if (id == null) {
            return false;
        }
        String s = id.toString();
        return BOSS_TARGET_IDS.contains(s);
    }

    /**
     * 作者的 Boss 名单（注册名）—— 8 发导弹配额。
     *
     * <h3>真菌心智</h3>
     * <ul>
     *   <li>{@code spore:proto} —— 雏型蜂巢思维</li>
     * </ul>
     *
     * <h3>灾厄（灾厄生物，9 种）</h3>
     * <p>这是孢子模组里的「灾厄生物」顶级类别，见游戏内图鉴：</p>
     * <table border="1">
     *   <tr><th>中文名</th><th>注册名</th></tr>
     *   <tr><td>强袭魔</td><td>{@code spore:sieger}</td></tr>
     *   <tr><td>凝袭魔</td><td>{@code spore:gazenbreacher}</td></tr>
     *   <tr><td>菌械空堡</td><td>{@code spore:hindenburg}</td></tr>
     *   <tr><td>菌械重炮</td><td>{@code spore:howitzer}</td></tr>
     *   <tr><td>噬袭魔</td><td>{@code spore:hohlfresser}</td></tr>
     *   <tr><td>沉渊魔</td><td>{@code spore:kraken}</td></tr>
     *   <tr><td>蚀刃魔</td><td>{@code spore:stahl}</td></tr>
     *   <tr><td>破舰魔</td><td>{@code spore:leviathan}</td></tr>
     *   <tr><td>朽翼魔</td><td>{@code spore:verfall}</td></tr>
     * </table>
     * <p>另加 {@code spore:reconstructor}（灾厄重构体）—— 它名字里带「灾厄」，
     * 同属这条线，一并给满配额。</p>
     */
    /**
     * ⚠️ <b>这里不能用 {@code Set.of(...)}</b>。
     *
     * <p>Java 的 {@code Set.of(E...)} 有重载实现，但<b>超过 10 个元素</b>时会走
     * 变长参数版本，是允许的；然而 {@code Set.of} 家族在部分 JDK 实现对
     * 重复元素会抛 {@code IllegalArgumentException}，且元素超过 10 个时
     * 会退化为无优化的实现。</p>
     *
     * <p>为稳妥起见改用 {@code Set.copyOf(List.of(...))}：
     * 无元素数量限制，且能容忍重复（去重）。</p>
     */
    private static final java.util.Set<String> BOSS_TARGET_IDS =
            java.util.Set.copyOf(java.util.List.of(
                    // 真菌心智
                    "spore:proto",
                    // 灾厄生物（图鉴「灾厄生物」分类下的 9 种）
                    "spore:sieger",          // 强袭魔
                    "spore:gazenbreacher",   // 凝袭魔
                    "spore:hindenburg",      // 菌械空堡
                    "spore:howitzer",        // 菌械重炮
                    "spore:hohlfresser",     // 噬袭魔
                    "spore:kraken",          // 沉渊魔
                    "spore:stahl",           // 蚀刃魔
                    "spore:leviathan",       // 破舰魔
                    "spore:verfall",         // 朽翼魔
                    // 灾厄重构体
                    "spore:reconstructor"
            ));

    /**
     * 弹药槽里是否有火箭弹（含弹药盒）。
     *
     * <p>旧实现只认普通弹药物品，<b>不认 {@code TurretAmmoBox}</b> ——
     * 玩家放进万能无限盒也发不出导弹。而且循环上限写死
     * {@code SLOT_AMMO_COUNT}，旧存档（槽位布局变过好几次）会越界。</p>
     */
    private boolean hasRocketAmmoInSlots() {
        int slots = getInventory().getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            var st = getInventory().getStackInSlot(i);
            if (st.isEmpty()) {
                continue;
            }
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox
                    .isBoxFor(st, TurretWeaponId.ROCKET)) {
                return true;
            }
            if (com.fib.fib.miscellaneous.turret.TurretItems
                    .isAmmoFor(st, TurretWeaponId.ROCKET)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从弹药槽消耗一发火箭弹，返回是否成功。
     *
     * <p>支持弹药盒（无限盒不减少），并对扣减后的栈做 copy 回写 ——
     * 直接改原 {@code ItemStack} 不保证触发 handler 的变更通知。</p>
     */
    private boolean consumeOneRocketAmmo(ServerLevel level) {
        int slots = getInventory().getSlots();
        for (int i = SLOT_AMMO_START; i < slots; i++) {
            var st = getInventory().getStackInSlot(i);
            if (st.isEmpty()) {
                continue;
            }
            // 弹药盒优先
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox
                    .isBoxFor(st, TurretWeaponId.ROCKET)) {
                if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.consumeOne(level, st)) {
                    return true;
                }
                continue;
            }
            if (com.fib.fib.miscellaneous.turret.TurretItems
                    .isAmmoFor(st, TurretWeaponId.ROCKET)) {
                var copy = st.copy();
                copy.shrink(1);
                getInventory().setStackInSlot(i,
                        copy.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : copy);
                return true;
            }
        }
        return false;
    }

    /**
     * 枪口特效 —— 参考 TACZ 的 {@code MuzzleParticleManager}。
     *
     * <p>TACZ 开火时在枪口生成三层效果：</p>
     * <ol>
     *   <li><b>枪口焰</b>（flame）—— 最亮，持续极短</li>
     *   <li><b>硝烟</b>（smoke）—— 沿枪管方向飘散</li>
     *   <li><b>火花</b>（crit）—— 少量</li>
     * </ol>
     *
     * <p>高速连发时（20~60 发/秒）如果每发都喷三大把粒子，
     * 粒子数量会爆炸式增长导致掉帧。所以这里<b>按概率抽稀</b>：
     * 枪口焰每发都出（1 个），烟和火花只有 1/3 概率出。</p>
     */
    private void spawnMuzzleEffects(ServerLevel level, Vec3 at, Vec3 dir) {
        // 参数参照 TACZ minigun 的 muzzle_flash：
        //   scale 1.5 / initial_speed_scale 1.7 / smoke_scale 1.65 / smoke_count 18
        //
        // 但 20~60 发/秒时每发喷 18 个烟粒子 = 每秒上千个粒子，
        // 必然掉帧。所以做**分层抽稀**：
        //   · 枪口焰：每发都有（最亮、最必要）
        //   · 硝烟：1/4 概率，且数量减到 3
        //   · 抛壳火花：1/4 概率，朝机炮外侧弹出
        //
        // 【去魔法化】旧实现混了 SOUL_FIRE_FLAME（灵魂火，蓝色），
        // 在加特林枪口出现蓝色火焰非常出戏。现在只用暖色 FLAME。

        Vec3 fwd = dir.normalize();
        Vec3 flame = at.add(fwd.scale(0.15D));

        // ---------- 1. 枪口焰（每发，暖橘黄）----------
        level.sendParticles(ParticleTypes.FLAME,
                flame.x, flame.y, flame.z,
                1,
                0.02D * TurretExplosiveStats.MUZZLE_SCALE,
                0.02D * TurretExplosiveStats.MUZZLE_SCALE,
                0.02D * TurretExplosiveStats.MUZZLE_SCALE,
                0.02D);
        // 小概率补一颗更亮的火心，做出「白心」层次
        if (this.random.nextInt(3) == 0) {
            level.sendParticles(ParticleTypes.FLAME,
                    flame.x, flame.y, flame.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }

        // ---------- 2. 硝烟（抽稀到 1/4，向上飘）----------
        if (this.random.nextInt(4) == 0) {
            Vec3 smoke = at.add(fwd.scale(0.35D)).add(0.0D, 0.12D, 0.0D);
            level.sendParticles(ParticleTypes.SMOKE,
                    smoke.x, smoke.y, smoke.z,
                    3,
                    0.05D * TurretExplosiveStats.MUZZLE_SMOKE_SCALE,
                    0.03D,
                    0.05D * TurretExplosiveStats.MUZZLE_SMOKE_SCALE,
                    0.02D * TurretExplosiveStats.MUZZLE_SPEED_SCALE);
        }

        // ---------- 3. 抛壳火花（抽稀到 1/4，朝外侧弹）----------
        if (this.random.nextInt(4) == 1) {
            // 水平右向量，让火花朝机炮外侧甩出去（更像真实抛壳）
            double yawRad = Math.toRadians(this.getAimYaw());
            double rx = Math.cos(yawRad);
            double rz = -Math.sin(yawRad);
            level.sendParticles(ParticleTypes.CRIT,
                    at.x, at.y, at.z, 1,
                    rx * 0.12D, 0.10D, rz * 0.12D, 0.10D);
        }
    }

    /**
     * 过热锁定时的散热蒸汽（每 2 tick 双侧炮口各冒一股白汽）。
     *
     * <p>给玩家「正在强制散热」的明确视觉反馈 ——
     * 光靠 HUD 上的条不够，实战中根本顾不上看。</p>
     */
    private void spawnOverheatSteam(ServerLevel level) {
        for (boolean left : new boolean[]{true, false}) {
            Vec3 at = barrelMuzzle(left);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    at.x, at.y, at.z,
                    2, 0.08D, 0.10D, 0.08D, 0.012D);
        }
    }

    /** 导弹出生点相对炮口的前推距离（格）。要大于炮塔半宽 + 爆炸半径安全余量。 */
}
