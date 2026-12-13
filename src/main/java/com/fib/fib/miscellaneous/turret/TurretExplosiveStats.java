package com.fib.fib.miscellaneous.turret;

/**
 * 炮塔弹种与爆炸参数。
 *
 * <h2>曳光弹（机炮）—— 全部照抄 TACZ minigun 的 {@code minigun_data.json}</h2>
 * <table border="1">
 *   <caption>TACZ 实测值 vs 本实现</caption>
 *   <tr><th>参数</th><th>TACZ minigun</th><th>本实现</th><th>说明</th></tr>
 *   <tr><td>rpm</td><td>1200</td><td>1200（20 发/秒，1 档）</td><td>2/3 档为 40/60 发/秒</td></tr>
 *   <tr><td>bullet.damage</td><td>8</td><td>8</td><td>作者指定 8</td></tr>
 *   <tr><td>bullet.speed</td><td>340 格/秒</td><td><b>6 格/tick</b>（120 格/秒）</td><td>见下方「为什么降速」</td></tr>
 *   <tr><td>bullet.gravity</td><td>0.15</td><td>0.004</td><td>机枪近乎直线</td></tr>
 *   <tr><td>bullet.pierce</td><td>2</td><td>2</td><td>可穿 2 个（已真正实现）</td></tr>
 *   <tr><td>bullet.knockback</td><td>0.1</td><td>0.1</td><td>一致</td></tr>
 *   <tr><td>damage_adjust</td><td>50格=8 / 95格=7 / ∞=6</td><td>同</td><td>距离衰减</td></tr>
 * </table>
 *
 * <p><b>为什么速度是关键</b>：17 格/tick 时 15 格内的目标<b>一个 tick 就被命中</b>，
 * 实体只活 1 tick，客户端根本来不及渲染曳光条 —— 玩家看到的是
 * 「枪口一闪、对面掉血」，完全没有火链。降到 6 格/tick 后
 * 15 格内至少存活 2~3 tick，肉眼能看清两道金色火链扫向目标。</p>
 *
 * <h2>火箭弹爆炸（参考 TACZ rpg7_data.json）</h2>
 * <pre>
 *   explosion: { radius: 3, damage: 120, destroy_block: true }
 *   bullet:    { damage: 20, speed: 80 }
 * </pre>
 */
public final class TurretExplosiveStats {

    private TurretExplosiveStats() {
    }

    // ==================================================================
    // 曳光弹（机炮子弹）
    // ==================================================================

    /** 曳光弹单发伤害（作者指定 8 点，与 TACZ minigun 一致）。 */
    public static final float TRACER_DAMAGE = 10.0F;

    /**
     * 曳光弹速度（格/tick）。
     *
     * <h3>为什么从 17.0 降到 6.0</h3>
     * <p>17 格/tick = 340 格/秒（照抄 TACZ minigun 的数值）在纯数值上没错，
     * 但用<b>实体弹</b>实现时有一个致命副作用：</p>
     * <ul>
     *   <li>每题走 17 格，15 格内的目标<b>在一个 tick 内就被命中</b>；</li>
     *   <li>实体只存在 1 tick，客户端根本来不及渲染曳光条 ——
     *       玩家看到的是「枪口一闪，对面就掉血」，<b>没有火链</b>；</li>
     *   <li>近中距离完全没有子弹飞行的观感，这正是「没有加特林感觉」的一条。</li>
     * </ul>
     *
     * <p>改成 6.0 格/tick（<b>120 格/秒</b>）后：15 格内至少存活 2~3 tick，
     * 肉眼能清晰看到两道金色火链扫向目标；对防空（目标距离 20~60 格）
     * 依然只需 3~10 tick，命中判定没有实质变慢。</p>
     *
     * <p>如果后续要做「服务端瞬时结算 + 客户端纯视觉弹」的极致方案，
     * 可以再把它调回去并改用网络包驱动的视觉曳光，见方案 B。</p>
     */
    public static final double TRACER_SPEED = 6.0D;

    /**
     * 曳光弹最大存活 tick。
     *
     * <p>6 格/tick × 40 = 240 格，覆盖地狱火 144 格的探测半径还有充足余量。</p>
     */
    public static final int TRACER_LIFE_TICKS = 40;

    /** 曳光弹判定半径（格）。 */
    public static final float TRACER_HITBOX = 0.25F;

    /** 曳光弹重力（格/tick²）。TACZ 为 0.15，机枪弹取极小值保持直线。 */
    public static final double TRACER_GRAVITY = 0.004D;

    /** 穿透数（TACZ minigun 的 {@code bullet.pierce = 2}）。 */
    public static final int TRACER_PIERCE = 2;

    /** 击退强度（TACZ minigun 的 {@code bullet.knockback = 0.1}）。 */
    public static final double TRACER_KNOCKBACK = 0.1D;

    /**
     * 距离伤害衰减，照抄 TACZ minigun 的
     * {@code bullet.extra_damage.damage_adjust}：
     * {@code 50 格内 8 点、95 格内 7 点、更远 6 点}。
     */
    public static float tracerDamageAt(double distance) {
        if (distance <= 50.0D) {
            return 10.0F;
        }
        if (distance <= 95.0D) {
            return 9.0F;
        }
        return 8.0F;
    }

    // ==================================================================
    // 枪口火焰（照抄 TACZ minigun 的 muzzle_flash 配置）
    // ==================================================================

    /**
     * TACZ {@code minigun_display.json} 实测：
     * <pre>
     *   "muzzle_flash": {
     *     "type": "renew",
     *     "scale": 1.5,
     *     "initial_speed_scale": 1.7,
     *     "smoke_scale": 1.65,
     *     "smoke_particle_count": 18
     *   }
     * </pre>
     */
    /** 枪口焰基础缩放。 */
    public static final float MUZZLE_SCALE = 1.5F;
    /** 初速缩放（决定火焰喷射距离）。 */
    public static final float MUZZLE_SPEED_SCALE = 1.7F;
    /** 硝烟缩放。 */
    public static final float MUZZLE_SMOKE_SCALE = 1.65F;
    /** 硝烟粒子数（TACZ 是 18，我们抽稀避免连发爆量）。 */
    public static final int MUZZLE_SMOKE_COUNT = 18;

    // ==================================================================
    // 火箭弹爆炸（参考 TACZ rpg7）
    // ==================================================================

    /** 爆炸伤害（TACZ 是 120，炮塔连发射击取 100）。 */
    public static final float ROCKET_EXPLOSION_DAMAGE = 100.0F;
    /** 爆炸半径（格）。TACZ 为 3。 */
    public static final float ROCKET_EXPLOSION_RADIUS = 3.0F;

    /**
     * 方块破坏的「威力系数」。
     *
     * <h3>作者要求：削弱方块破坏</h3>
     * <p>原来的判断是 {@code resistance > (1 - d/r) * 8} 才保留方块，
     * 也就是抗性 8 以下的方块在近爆点全被拆掉 —— 一次火箭弹能挖穿一片石头，
     * 对建筑和地形的破坏过强。</p>
     *
     * <p>改成 <b>×3.2</b>（原 8 的 40%）：同样位置能炸穿的抗性上限降到 40%。
     * 直观效果：</p>
     * <table border="1">
     *   <tr><th>方块</th><th>抗性</th><th>旧（×8）</th><th>新（×3.2）</th></tr>
     *   <tr><td>泥土 / 沙子</td><td>0.5</td><td>炸穿</td><td>炸穿</td></tr>
     *   <tr><td>石头</td><td>6</td><td>炸穿</td><td>仅近爆点炸穿</td></tr>
     *   <tr><td>原木</td><td>2</td><td>炸穿</td><td>炸穿</td></tr>
     *   <tr><td>铁块</td><td>6</td><td>近爆点炸穿</td><td>几乎不穿</td></tr>
     *   <tr><td>黑曜石</td><td>1200</td><td>不穿</td><td>不穿</td></tr>
     * </table>
     */
    public static final float ROCKET_BLOCK_POWER_FACTOR = 3.2F;
    /** 弹体撞击伤害（TACZ {@code bullet.damage} 为 20）。 */
    public static final float ROCKET_IMPACT_DAMAGE = 20.0F;
    /** 是否破坏方块（TACZ 为 true）。 */
    public static final boolean ROCKET_DESTROY_BLOCKS = true;
    /** 延迟引爆 tick（TACZ {@code delay=30} 即 1.5 秒；炮塔命中即刻引爆更合理）。 */
    public static final int ROCKET_FUSE_TICKS = 0;
    /** 爆炸是否点燃（TACZ rpg 不点燃）。 */
    public static final boolean ROCKET_IGNITES = false;
    /** 爆炸击退强度。 */
    public static final double ROCKET_KNOCKBACK = 1.2D;
}