package com.fib.fib.miscellaneous.turret;

/**
 * 导弹仓控制（盖特地狱火的双侧独立弹仓）。
 *
 * <h2>机制（作者指定）</h2>
 * <ul>
 *   <li>左右各 {@code missilesPerPod} 发（默认 4），<b>与弹药槽独立</b>；
 *       也就是说导弹不消耗炮塔那 12 格（现为更大容量）的机炮弹药；</li>
 *   <li><b>耗尽或空闲</b>时才装弹，装弹 1 秒（20 tick）；</li>
 *   <li><b>左右独立</b>：左侧装弹时右侧仍可发射；</li>
 *   <li>发射条件：<b>敌人强大</b>，或 <b>扎堆且血量 &gt; 10</b>；</li>
 *   <li>目标消失后<b>自动切换目标</b>。</li>
 * </ul>
 *
 * <h2>为什么"耗尽或空闲才装弹"</h2>
 * <p>如果打一发装一发，导弹就变成了"无限连发"，失去"4 发打完要等"的节奏。
 * 现在的规则是：一个弹仓打空后，或长时间没用，才走装弹流程，
 * 让导弹真正成为"应对强敌的有限资源"。</p>
 */
public final class TurretMissilePod {

    /** 装弹时长（tick）。1 秒。 */
    public static final int RELOAD_TICKS = 20;

    /** 空闲多久后开始补弹（tick）。5 秒。 */
    public static final int IDLE_BEFORE_RELOAD = 100;

    /** 单侧弹仓。 */
    public static final class Pod {
        /** 剩余导弹数。 */
        int count;
        /** 装弹剩余 tick（0 = 未装弹）。 */
        int reloadTicks;
        /** 距离上次发射过了多久。 */
        int idleTicks;
        /** 容量。 */
        final int capacity;

        Pod(int capacity) {
            this.capacity = capacity;
            this.count = capacity;
            this.idleTicks = IDLE_BEFORE_RELOAD;
        }

        public int getCount() {
            return this.count;
        }

        public boolean isReloading() {
            return this.reloadTicks > 0;
        }

        public int getReloadTicks() {
            return this.reloadTicks;
        }

        public boolean canFire() {
            return this.count > 0 && this.reloadTicks <= 0;
        }
    }

    private final Pod left;
    private final Pod right;

    /**
     * 左右交替标记：{@code true} = 下次优先打左仓。
     *
     * <p>旧实现是 {@code left.canFire() ? left : right}，
     * 恒定先抽空左仓 4 发再打右仓 —— 与类注释里写的
     * 「<b>左右交替</b>」不符，视觉上导弹也永远只从左肩出来。</p>
     */
    private boolean preferLeft = true;

    public TurretMissilePod(int perPod) {
        this.left = new Pod(perPod);
        this.right = new Pod(perPod);
    }

    /** 最近一次发射是否来自左仓。 */
    public boolean lastFiredLeft() {
        return this.lastFiredLeft;
    }

    private boolean lastFiredLeft = true;

    public Pod left() {
        return this.left;
    }

    public Pod right() {
        return this.right;
    }

    /** 任一侧可发射。 */
    public boolean hasAnyReady() {
        return this.left.canFire() || this.right.canFire();
    }

    /** 总数。 */
    public int totalCount() {
        return this.left.getCount() + this.right.getCount();
    }

    /**
     * 发射一发（自动挑有弹的一侧，<b>左右交替</b>）。
     *
     * @return 是否成功发射
     */
    public boolean fireOne() {
        Pod first = this.preferLeft ? this.left : this.right;
        Pod second = this.preferLeft ? this.right : this.left;
        Pod p = first.canFire() ? first : (second.canFire() ? second : null);
        if (p == null) {
            return false;
        }
        p.count--;
        p.idleTicks = 0;
        this.lastFiredLeft = (p == this.left);
        // 下一次换另一边（若另一边没弹，下一次自然还是这边）
        this.preferLeft = !this.lastFiredLeft;
        return true;
    }

    /**
     * 每 tick 推进装弹与空闲计时。
     *
     * <p>「耗尽或空闲」才装弹：</p>
     * <ul>
     *   <li>打空了 → 立刻开始装弹</li>
     *   <li>没打空但已空闲超过 {@link #IDLE_BEFORE_RELOAD} → 补满</li>
     * </ul>
     */
    public void tick() {
        tickPod(this.left);
        tickPod(this.right);
    }

    private void tickPod(Pod p) {
        // 装弹进行中
        if (p.reloadTicks > 0) {
            p.reloadTicks--;
            if (p.reloadTicks == 0) {
                p.count = p.capacity;
            }
            return;
        }
        // 已满，不动
        if (p.count >= p.capacity) {
            p.idleTicks = 0;
            return;
        }
        // 不足但仍有余弹 → 累计空闲
        p.idleTicks++;
        boolean empty = p.count <= 0;
        if (empty || p.idleTicks >= IDLE_BEFORE_RELOAD) {
            p.reloadTicks = RELOAD_TICKS;
            p.idleTicks = 0;
        }
    }

    // ==================================================================
    // 发射判定（作者指定条件）
    // ==================================================================

    /**
     * 是否值得为这个目标发射导弹。
     *
     * <p>条件（作者指定）：</p>
     * <ol>
     *   <li><b>敌人强大</b> —— 血量 &gt; {@link #STRONG_HP}，或距离 &gt; {@link #STRONG_RANGE}；</li>
     *   <li><b>扎堆且血量 &gt; 10</b> —— {@link #CROWD_RADIUS} 格内敌人数 ≥ {@link #CROWD_MIN}，
     *       且该目标血量 &gt; {@link #CROWD_MIN_HP}。</li>
     * </ol>
     * <p>普通杂兵（如单只低血僵尸）不该吃导弹 —— 那是浪费。</p>
     */
    public static boolean shouldFireMissile(float targetHealth, float targetMaxHealth,
                                            double distance, int nearbyEnemies) {
        // 1) 强大：血量高 或 距离远
        if (targetHealth > STRONG_HP || distance > STRONG_RANGE) {
            return true;
        }
        // 2) 扎堆且血量 > 10
        if (nearbyEnemies >= CROWD_MIN && targetHealth > CROWD_MIN_HP) {
            return true;
        }
        // 3) 高血量比例目标（精英怪）
        if (targetMaxHealth > 0 && targetHealth / targetMaxHealth > 0.8F
                && targetMaxHealth > STRONG_HP) {
            return true;
        }
        return false;
    }

    /** 「强大」血量阈值。 */
    public static final float STRONG_HP = 40.0F;
    /** 「强大」距离阈值（格）。 */
    public static final double STRONG_RANGE = 40.0D;
    /** 「扎堆」判定半径（格）。 */
    public static final double CROWD_RADIUS = 6.0D;
    /** 「扎堆」最少数量。 */
    public static final int CROWD_MIN = 3;
    /** 「扎堆」血量门槛。 */
    public static final float CROWD_MIN_HP = 10.0F;

    // ==================================================================
    // 存档
    // ==================================================================

    public int[] save() {
        return new int[]{ this.left.count, this.right.count,
                this.left.reloadTicks, this.right.reloadTicks };
    }

    public void load(int[] v) {
        if (v == null || v.length < 4) {
            return;
        }
        this.left.count = Math.max(0, Math.min(this.left.capacity, v[0]));
        this.right.count = Math.max(0, Math.min(this.right.capacity, v[1]));
        this.left.reloadTicks = Math.max(0, v[2]);
        this.right.reloadTicks = Math.max(0, v[3]);
    }
}
