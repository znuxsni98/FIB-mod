package com.fib.fib.miscellaneous.turret;

/**
 * 导弹仓控制（盖特地狱火的双侧独立弹仓）。
 *
 * <h2>机制（作者指定）</h2>
 * <ul>
 *   <li>左右各 {@code missilesPerPod} 发（默认 4），与弹药槽独立装弹周期；</li>
 *   <li>耗尽或空闲时才装弹，装弹 1 秒（20 tick）；</li>
 *   <li>左右独立：左侧装弹时右侧仍可发射；</li>
 *   <li>发射条件：敌人强大，或扎堆且血量 &gt; 10；</li>
 *   <li>目标消失后自动切换目标。</li>
 * </ul>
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

    /** 左右交替标记：{@code true} = 下次优先打左仓。 */
    private boolean preferLeft = true;

    /** 最近一次发射是否来自左仓。 */
    private boolean lastFiredLeft = true;

    public TurretMissilePod(int perPod) {
        this.left = new Pod(perPod);
        this.right = new Pod(perPod);
    }

    /** 最近一次发射是否来自左仓。 */
    public boolean lastFiredLeft() {
        return this.lastFiredLeft;
    }

    /**
     * 预判下一次 {@link #fireOne()} 将使用哪一侧弹仓（{@code true} = 左仓，{@code false} = 右仓）。
     *
     * <p>供 {@code HellfireTurretEntity#tryFireMissile} 在实际扣仓前计算正确的出膛口坐标与遮挡检测，
     * 避免读取 {@link #lastFiredLeft()} 导致用成上一发的相反侧弹巢。</p>
     */
    public boolean peekNextIsLeft() {
        Pod first = this.preferLeft ? this.left : this.right;
        Pod second = this.preferLeft ? this.right : this.left;
        if (first.canFire()) {
            return first == this.left;
        }
        if (second.canFire()) {
            return second == this.left;
        }
        return this.preferLeft;
    }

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
     * 发射一发（自动挑有弹的一侧，左右交替）。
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
        this.preferLeft = !this.lastFiredLeft;
        return true;
    }

    /** 每 tick 推进装弹与空闲计时。 */
    public void tick() {
        tickPod(this.left);
        tickPod(this.right);
    }

    private void tickPod(Pod p) {
        if (p.reloadTicks > 0) {
            p.reloadTicks--;
            if (p.reloadTicks == 0) {
                p.count = p.capacity;
            }
            return;
        }
        if (p.count >= p.capacity) {
            p.idleTicks = 0;
            return;
        }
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

    public static boolean shouldFireMissile(float targetHealth, float targetMaxHealth,
                                            double distance, int nearbyEnemies) {
        if (targetHealth > STRONG_HP || distance > STRONG_RANGE) {
            return true;
        }
        if (nearbyEnemies >= CROWD_MIN && targetHealth > CROWD_MIN_HP) {
            return true;
        }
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
