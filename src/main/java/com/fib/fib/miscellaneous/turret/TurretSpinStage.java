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
 *
 * <h2>⚠ 攻速不能实现为「每 tick 多发」</h2>
 * <p>最初我把 2 阶段做成「每 tick 4 发」、3 阶段「每 tick 6 发」，
 * 结果是<b>同一 tick 里多颗子弹从完全相同的点飞出</b> ——
 * 它们位置重合、速度方向几乎一致，50 格外横向只偏零点几格，
 * 肉眼看来就是「一颗子弹拖着一串影子」，非常怪。</p>
 *
 * <p><b>TACZ 的 minigun 是 1200 rpm = 每秒 20 发 = 每 tick 恰好 1 发</b>，
 * 所以它天然不会重叠。真正的「射速提升」应当体现为
 * <b>更多发落在不同 tick 上</b>，而不是同一 tick 挤多颗。</p>
 *
 * <h3>现在的做法：分数配额累积</h3>
 * <p>把阶段倍率折算成一个<b>每 tick 的发射配额</b>（可以是小数），
 * 用累加器累积，满 1 才发一发，余数留到下一 tick：</p>
 * <ul>
 *   <li>1 阶段：配额 1.0/tick → 每 tick 1 发（20 发/秒，等同 TACZ minigun）</li>
 *   <li>2 阶段：配额 1.5/tick → 每 tick 1 发，隔一 tick 补 1 发（30 发/秒）</li>
 *   <li>3 阶段：配额 2.0/tick → 交替 1 发 / 2 发（40 发/秒）</li>
 * </ul>
 * <p>关键：<b>每次调用最多返回 1 发</b>，多出的配额留到下一 tick，
 * 所以任何阶段都不会出现同 tick 多颗重叠。</p>
 */
public final class TurretSpinStage {

    /** 进入 2 阶段所需的累计值。 */
    public static final float STAGE2_AT = 30.0F;
    /** 进入 3 阶段所需的累计值。 */
    public static final float STAGE3_AT = 60.0F;
    /** 累计值上限。 */
    public static final float MAX_CHARGE = 90.0F;

    /** 攻击时累计值上升速度（每 tick）。 */
    public static final float RISE_PER_TICK = 1.0F;
    /** 停火时下降速度 = 上升 × 1.2（作者指定）。 */
    public static final float FALL_PER_TICK = RISE_PER_TICK * 1.2F;

    /** 1 阶段每 tick 配额。1.0 = 20 发/秒，等同 TACZ minigun 的 1200 rpm。 */
    public static final float RATE_STAGE1 = 1.0F;
    /** 2 阶段每 tick 配额。2.0 = 40 发/秒（每 tick 左右各一发）。 */
    public static final float RATE_STAGE2 = 2.0F;
    /** 3 阶段每 tick 配额。3.0 = 60 发/秒（左右交替并发 + 第 3 发前推错位）。 */
    public static final float RATE_STAGE3 = 3.0F;

    /**
     * 单 tick 允许发射的最大发数。
     *
     * <p><b>这里曾经写死 {@code shots < 3}，但配额常量是 2/4/6</b>，
     * 于是 2 阶段与 3 阶段都被卡在 3 发/tick，升档完全没有体感 ——
     * 这是「三阶段转速形同虚设」的根因。</p>
     *
     * <p>现在配额与上限重新对齐：1/2/3 发每 tick，正好对应 20/40/60 发每秒。
     * 双管结构下同 tick 最多 3 发，第 1、3 发会回到同一根枪管，
     * 由调用方沿弹道做轻微前推错位来避免坐标重叠。</p>
     */
    public static final int MAX_SHOTS_PER_TICK = 3;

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
        return switch (this.stage) {
            case 2 -> RATE_STAGE2;
            case 3 -> RATE_STAGE3;
            default -> RATE_STAGE1;
        };
    }

    /** 当前理论射速（发/秒），HUD 显示用。 */
    public float getShotsPerSecond() {
        return getRatePerTick() * 20.0F;
    }

    /**
     * 当前阶段<b>实际</b>每 tick 发射发数（取整后）。
     *
     * <p>HUD / 调试指令用。注意它和 {@link #getRatePerTick()} 不是一回事：
     * 后者是分数配额（含跨 tick 累积），前者是本 tick 真正会打出的发数。</p>
     */
    public int getShotsPerTickCurrent() {
        return Math.min(MAX_SHOTS_PER_TICK, (int) getRatePerTick());
    }

    /**
     * 累积配额并返回本 tick 应发射的发数（0 ~ {@link #MAX_SHOTS_PER_TICK}）。
     *
     * <h3>为什么允许同 tick 多发</h3>
     * <p>「每 tick 最多 1 发」会把射速硬性锁死在 20 发/秒，
     * 无法实现 2 阶段 40 / 3 阶段 60。</p>
     *
     * <p>正确解法是：<b>允许同 tick 发多颗，但让它们从不同枪管出膛</b>。
     * 本机炮是<b>双管</b>（左右各一挺），所以同 tick 的两发分别从左/右管射出，
     * 横向相距约 1.4 格 —— 视觉上就是「两挺一起突突」。</p>
     *
     * <h3>旧实现的两个错误</h3>
     * <ol>
     *   <li>循环条件写死 {@code shots < 3}，把 2 阶段（配额 4）与 3 阶段（配额 6）
     *       一起截断成 3 发，<b>升档完全没有射速变化</b>；</li>
     *   <li>循环结束后把余量强行压回 {@code 1.0}，配额被静默丢弃。</li>
     * </ol>
     * <p>现在上限取 {@link #MAX_SHOTS_PER_TICK}，且余量照常留到下一 tick。</p>
     */
    public int consumeShotBudget() {
        this.shotBudget += getRatePerTick();
        int shots = 0;
        while (this.shotBudget >= 1.0F && shots < MAX_SHOTS_PER_TICK) {
            this.shotBudget -= 1.0F;
            shots++;
        }
        // 上限保护：断火后不会囤积到能连喷（正常情况余量本就 < 1）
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
     * @param attacking 本 tick 是否在开火
     */
    public void tick(boolean attacking, boolean hasTarget) {
        if (attacking) {
            this.charge = Math.min(MAX_CHARGE, this.charge + RISE_PER_TICK);
        } else if (hasTarget) {
            // 【关键】有目标但暂时没开火（转向 / 瞄准 / 等冷却）时，
            // 累计值**缓慢回落**，而不是按 1.2 倍速掉。
            //
            // 原因：实战中击杀很快，目标一死就换下一个。
            // 若换目标期间累计值一路下降，就永远攒不到 3 阶段 ——
            // 这正是「现在很难到 3 阶段」的根本原因。
            // 现在只有真正「失去所有目标」才快速回落，
            // 连续作战（哪怕打的是不同目标）能保持转速。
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
     *
     * <p>扎堆时不需要"慢慢预热"，应立刻以最高射速压制。</p>
     */
    public void forceMaxStage() {
        this.charge = MAX_CHARGE;
        this.stage = 3;
    }

    /** 有目标但未开火时的回落速度（很慢，用于保持转速）。 */
    public static final float HOLD_DECAY_PER_TICK = 0.05F;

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
