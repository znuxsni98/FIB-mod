package com.fib.fib.miscellaneous.turret;

/**
 * 炮塔型号配置。
 *
 * <p>把「不同炮塔之间的差异」集中成数据，避免为每种炮塔复制一份实体类。</p>
 *
 * <h2>为什么需要它</h2>
 * <p>已有 {@code ModularTurretEntity}（模块化炮塔）与新加的
 * 「盖特地狱火防空机炮」。两者的<b>行为逻辑完全相同</b>
 * （云台转动 / 双层探测 / 目标选择 / 开火 / 过热 / 弹药 / 电力），
 * 只有<b>数值与外观</b>不同：</p>
 * <ul>
 *   <li>探测半径、血量、电量上限</li>
 *   <li>俯仰限位</li>
 *   <li>模型资源路径</li>
 *   <li>是否有多阶段转速、是否带导弹仓</li>
 * </ul>
 * <p>如果复制成两个实体类，以后改一处 bug 要改两遍 —— 这正是要避免的。</p>
 */
public final class TurretProfile {

    /** 型号 id（用于日志与调试）。 */
    public final String id;

    // ---------- 资源 ----------
    /** GeckoLib 模型路径。 */
    public final String modelPath;
    /** 贴图路径。 */
    public final String texturePath;
    /** 动画路径。 */
    public final String animationPath;

    // ---------- 骨骼名 ----------
    /** 水平旋转骨骼（偏航）。 */
    public final String boneYaw;
    /** 俯仰骨骼。 */
    public final String bonePitch;
    /** 雷达骨骼（可为 null 表示没有雷达）。 */
    public final String boneRadar;
    /** 多管自转骨骼（可为 null）。 */
    public final String[] bonesSpin;

    // ---------- 数值 ----------
    /** 血量上限。 */
    public final float maxHealth;
    /** 电量上限。 */
    public final int energyCapacity;
    /** 探测半径倍率（相对基准武器参数）。 */
    public final double detectMultiplier;
    /** 俯仰下限（pitch，负=仰视）。 */
    public final float pitchMin;
    /** 俯仰上限（pitch，正=俯视）。 */
    public final float pitchMax;
    /** 基础转向速度倍率。 */
    public final float yawSpeedMultiplier;

    // ---------- 特殊机制 ----------
    /** 是否有三阶段转速（加特林类）。 */
    public final boolean stagedSpin;
    /** 是否有独立导弹仓（左右各仓）。 */
    public final boolean hasMissilePods;
    /** 每侧导弹数。 */
    public final int missilesPerPod;
    /** 雷达旋转周期（tick），0 = 无雷达。 */
    public final int radarPeriodTicks;

    private TurretProfile(Builder b) {
        this.id = b.id;
        this.modelPath = b.modelPath;
        this.texturePath = b.texturePath;
        this.animationPath = b.animationPath;
        this.boneYaw = b.boneYaw;
        this.bonePitch = b.bonePitch;
        this.boneRadar = b.boneRadar;
        this.bonesSpin = b.bonesSpin;
        this.maxHealth = b.maxHealth;
        this.energyCapacity = b.energyCapacity;
        this.detectMultiplier = b.detectMultiplier;
        this.pitchMin = b.pitchMin;
        this.pitchMax = b.pitchMax;
        this.yawSpeedMultiplier = b.yawSpeedMultiplier;
        this.stagedSpin = b.stagedSpin;
        this.hasMissilePods = b.hasMissilePods;
        this.missilesPerPod = b.missilesPerPod;
        this.radarPeriodTicks = b.radarPeriodTicks;
    }

    /** 模块化炮塔（原版）。 */
    public static final TurretProfile MODULAR = new Builder("modular")
            .model("geo/entity/turret/turret.geo.json")
            .texture("textures/entity/turret/turret.png")
            .animation("animations/entity/turret.animation.json")
            .yawBone("旋转平台").pitchBone("炮塔")
            .spinBones("旋转")
            .health(60.0F)
            .energy(200_000)
            .detect(1.0D)
            .pitch(-42.5F, 57.5F)
            .build();

    /**
     * 盖特地狱火防空机炮。
     *
     * <p>相对模块化炮塔：</p>
     * <ul>
     *   <li>探测 = <b>3 倍</b></li>
     *   <li>血量 = <b>390</b>（作者 2026-12-06：原 300 × 1.3）</li>
     *   <li>减伤 = <b>30%</b>（受伤 ×0.7，见 {@code profileDamageTakenMultiplier}）</li>
     *   <li>电量 = <b>5 倍</b>（200,000 → 1,000,000）</li>
     *   <li>俯仰枢轴 {@code 俯仰}，范围 <b>-90°~+45°</b></li>
     *   <li>水平旋转枢轴 {@code 炮塔}</li>
     *   <li>双管自转：{@code 旋转} + {@code 旋转2}</li>
     *   <li>雷达：有电时 3 秒（60 tick）转一圈</li>
     *   <li>三阶段转速 + 独立导弹仓</li>
     * </ul>
     */
    public static final TurretProfile HELLFIRE = new Builder("hellfire")
            .model("geo/entity/hellfire/hellfire.geo.json")
            .texture("textures/entity/hellfire/hellfire.png")
            .animation("animations/entity/getter_hellfire.animation.json")
            .yawBone("炮塔").pitchBone("俯仰")
            .radarBone("雷达天线")
            .spinBones("旋转", "旋转2")
            .health(390.0F)
            .energy(1_000_000)
            .detect(3.0D)
            // 【pitch 语义：正 = 向下】作者要求「俯仰 -45~+90」，             // 其中 -45 是俯角（向下打），+90 是仰角（垂直向上打，防空需要）。
             .pitch(-90.0F, 45.0F)
            .stagedSpin(true)
            .missilePods(4)
            .radarPeriod(60)
            .build();

    /** 构建器。 */
    public static final class Builder {
        private final String id;
        private String modelPath = "", texturePath = "", animationPath = "";
        private String boneYaw = "炮塔", bonePitch = "俯仰", boneRadar;
        private String[] bonesSpin = new String[0];
        private float maxHealth = 60.0F;
        private int energyCapacity = 200_000;
        private double detectMultiplier = 1.0D;
        private float pitchMin = -45.0F, pitchMax = 90.0F;
        private float yawSpeedMultiplier = 1.0F;
        private boolean stagedSpin, hasMissilePods;
        private int missilesPerPod, radarPeriodTicks;

        Builder(String id) {
            this.id = id;
        }

        public Builder model(String v) {
            modelPath = v;
            return this;
        }

        public Builder texture(String v) {
            texturePath = v;
            return this;
        }

        public Builder animation(String v) {
            animationPath = v;
            return this;
        }

        public Builder yawBone(String v) {
            boneYaw = v;
            return this;
        }

        public Builder pitchBone(String v) {
            bonePitch = v;
            return this;
        }

        public Builder radarBone(String v) {
            boneRadar = v;
            return this;
        }

        public Builder spinBones(String... v) {
            bonesSpin = v;
            return this;
        }

        public Builder health(float v) {
            maxHealth = v;
            return this;
        }

        public Builder energy(int v) {
            energyCapacity = v;
            return this;
        }

        public Builder detect(double v) {
            detectMultiplier = v;
            return this;
        }

        public Builder pitch(float min, float max) {
            pitchMin = min;
            pitchMax = max;
            return this;
        }

        public Builder yawSpeed(float v) {
            yawSpeedMultiplier = v;
            return this;
        }

        public Builder stagedSpin(boolean v) {
            stagedSpin = v;
            return this;
        }

        public Builder missilePods(int perPod) {
            hasMissilePods = perPod > 0;
            missilesPerPod = perPod;
            return this;
        }

        public Builder radarPeriod(int ticks) {
            radarPeriodTicks = ticks;
            return this;
        }

        public TurretProfile build() {
            return new TurretProfile(this);
        }
    }
}
