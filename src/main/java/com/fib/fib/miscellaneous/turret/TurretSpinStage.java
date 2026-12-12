package com.fib.fib.miscellaneous.turret;

import net.minecraft.util.Mth;

/**
 * 三阶段转速控制器（盖特地狱火机炮的核心机制）。
 *
 * <h2>机制（作者指定）</h2>
 * <table border="1">
 *   <caption>阶段</caption>
 *   <tr><th>阶段</th><th>转速档</th><th>每 tick 配额</th><th>实际射速</th></tr>
 *   <tr><td>1（起势）</td><td>×1</td><td>1.0</td><td>20 发/秒</td></tr>
 *   <tr><td>2（压制）</td><td>×2</td><td>2.0</td><td>40 发/秒</td></tr>
 *   <tr><td>3（倾泻）</td><td>×3</td><td>3.0</td><td>60 发/秒</td></tr>
 * </table>
 */
public final class TurretSpinStage {

    /**
     * 进入 2 阶段所需的累计值（持续开火约 2.4 秒 = 48 tick）。
     *
     * <p>作者指定：<b>1 级到 3 级实际需要 6 秒</b>。</p>
     *
     * <p>按 {@code RISE_PER_TICK = 1.0}、20 tick/秒折算：</p>
     * <ul>
     *   <li>1→2：48 tick ≈ 2.4 秒</li>
     *   <li>2→3：再 72 tick ≈ 3.6 秒</li>
     *   <li>合计 120 tick = <b>6.0 秒</b> ✓</li>
     * </ul>
     */
    public static final float STAGE2_AT = 48.0F;
    /** 进入 3 阶段所需的累计值（1→3 合计 120 tick = 6.0 秒）。 */
    public static final float STAGE3_AT = 120.0F;
    /** 累计值上限（略高于 3 档阈值，留出走满的余量）。 */
    public static final float MAX_CHARGE = 132.0F;

    /** 攻击时累计值上升速度（每 tick）。 */
    public static final float RISE_PER_TICK = 1.0F;
    /** 停火时下降速度 = 上升 × 1.2（作者指定）。 */
    public static final float FALL_PER_TICK = RISE_PER_TICK * 1.2F;

    /**
     * 1 阶段每 tick 配额。0.6 = 12 发/秒。
     *
     * <p>作者要求：「增加挡位晋升需要的时间，1~3 挡位感觉差别不大，
     * 降低 1 挡位、增加 3 挡位攻速」。</p>
     *
     * <p>于是把三档拉开成 <b>12 / 30 / 60 发每秒</b>（原来 20/40/60）——
     * 1 档明显更慢、3 档不变，首尾差距从 3 倍拉到 <b>5 倍</b>，升档体感强烈。</p>
     *
     * <p>晋升时间同时拉长：2 档约 2 秒、3 档约 4.5 秒（原来 1.5 / 3.0 秒）。</p>
     */
    public static final float RATE_STAGE1 = 0.6F;
    /** 2 阶段每 tick 配额。1.5 = 30 发/秒。 */
    public static final float RATE_STAGE2 = 1.5F;
    /** 3 阶段每 tick 配额。3.0 = 60 发/秒。 */
    public static final float RATE_STAGE3 = 3.0F;

    /** 单 tick 允许发射的最大发数（与 1/2/3 档配额对齐）。 */
    public static final int MAX_SHOTS_PER_TICK = 3;

    /** 有目标但未开火时的回落速度（很慢，用于保持转速）。 */
    public static final float HOLD_DECAY_PER_TICK = 0.05F;

    private float charge;
    private int stage = 1;

    /** 分数配额累积器：满 1 发一发，余数留到下一 tick。 */
    private float shotBudget;

    public float getCharge() {
        return this.charge;
    }

    public int getStage() {
        return this.stage;
    }

    /** 按指定档位（1/2/3）换算每 tick 发射配额（客户端读同步档位时复用）。 */
    public static float rateForStage(int stage) {
        return switch (stage) {
            case 2 -> RATE_STAGE2;
            case 3 -> RATE_STAGE3;
            default -> RATE_STAGE1;
        };
    }

    /** 按指定档位（1/2/3）换算每 tick 实际发射发数。 */
    public static int shotsPerTickForStage(int stage) {
        return Math.min(MAX_SHOTS_PER_TICK, (int) rateForStage(stage));
    }

    /**
     * 客户端镜像同步：把服务端通过 {@code SynchedEntityData} 传来的档位与累计值写入本地实例。
     *
     * <p>这样即使外部 HUD / 渲染器直接调用 {@code turret.getSpinStage().getStage()}、
     * {@code getRatePerTick()} 或 {@code progressToNext()}，在客户端也能拿到实时同步值，
     * 不会因为客户端未运行 {@link #tick(boolean, boolean)} 而永远停在 1 档。</p>
     */
    public void syncFromServer(int syncedStage, float syncedCharge) {
        this.stage = Mth.clamp(syncedStage, 1, 3);
        this.charge = Mth.clamp(syncedCharge, 0.0F, MAX_CHARGE);
    }

    /** 当前阶段的攻速倍率（1 / 2 / 3），用于动画与 HUD。 */
    public int getSpeedMultiplier() {
        return switch (this.stage) {
            case 2 -> 2;
            case 3 -> 3;
            default -> 1;
        };
    }

    /** 本 tick 的发射配额（小数）。 */
    public float getRatePerTick() {
        return rateForStage(this.stage);
    }

    /** 当前理论射速（发/秒），HUD 显示用。 */
    public float getShotsPerSecond() {
        return getRatePerTick() * 20.0F;
    }

    /** 当前阶段实际每 tick 发射发数（取整后）。 */
    public int getShotsPerTickCurrent() {
        return shotsPerTickForStage(this.stage);
    }

    /**
     * 累积配额并返回本 tick 应发射的发数（0 ~ {@link #MAX_SHOTS_PER_TICK}）。
     */
    public int consumeShotBudget() {
        this.shotBudget += getRatePerTick();
        int shots = 0;
        while (this.shotBudget >= 1.0F && shots < MAX_SHOTS_PER_TICK) {
            this.shotBudget -= 1.0F;
            shots++;
        }
        if (this.shotBudget > 1.0F) {
            this.shotBudget = 1.0F;
        }
        return shots;
    }

    /** 清空配额（停火时调用，避免下次开火瞬间连喷）。 */
    public void resetBudget() {
        this.shotBudget = 0.0F;
    }

    /**
     * 每 tick 推进累计值。
     *
     * @param attacking 本 tick 是否正在持续开火
     * @param hasTarget 是否仍有可交战目标（换目标/转向间歇缓降保速）
     */
    public void tick(boolean attacking, boolean hasTarget) {
        if (attacking) {
            this.charge = Math.min(MAX_CHARGE, this.charge + RISE_PER_TICK);
        } else if (hasTarget) {
            this.charge = Math.max(0.0F, this.charge - HOLD_DECAY_PER_TICK);
        } else {
            this.charge = Math.max(0.0F, this.charge - FALL_PER_TICK);
            this.resetBudget();
        }
        this.stage = this.charge >= STAGE3_AT ? 3
                : (this.charge >= STAGE2_AT ? 2 : 1);
    }

    /**
     * 强制进入最高阶段（扎堆扫射用）。
     */
    public void forceMaxStage() {
        this.charge = MAX_CHARGE;
        this.stage = 3;
    }

    public float saveCharge() {
        return this.charge;
    }

    public void loadCharge(float v) {
        this.charge = Mth.clamp(v, 0.0F, MAX_CHARGE);
        this.stage = this.charge >= STAGE3_AT ? 3 : (this.charge >= STAGE2_AT ? 2 : 1);
        this.shotBudget = 0.0F;
    }

    /** 阶段动画名（渲染层用）。 */
    public String animationName() {
        return "机炮旋转" + this.stage;
    }

    /** 0~1 的升级进度（HUD 用）。 */
    public float progressToNext() {
        return switch (this.stage) {
            case 1 -> Mth.clamp(this.charge / STAGE2_AT, 0.0F, 1.0F);
            case 2 -> Mth.clamp((this.charge - STAGE2_AT) / (STAGE3_AT - STAGE2_AT), 0.0F, 1.0F);
            default -> 1.0F;
        };
    }
}
