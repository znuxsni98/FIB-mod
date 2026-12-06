package com.fib.fib.miscellaneous.turret;

import net.minecraft.util.Mth;

/**
 * 搜索雷达旋转控制。
 *
 * <h2>为什么用代码而不是动画</h2>
 * <p>雷达需要满足两个动画做不到的需求：</p>
 * <ol>
 *   <li><b>断电停转</b>：没电时雷达必须静止。动画只要在播就会一直转，
 *       除非再写一套"停止"逻辑去压制它；</li>
 *   <li><b>角度持久化</b>：断电/重载后要从原来的角度继续，
 *       而不是每次都从头（0°）开始 —— 动画做不到这个。</li>
 * </ol>
 * <p>另外加特林动画驱动的是 {@code 旋转} / {@code 旋转2} 骨骼，
 * 雷达是 {@code 雷达天线} 骨骼，<b>两者互不干扰</b>，可以安全共存。</p>
 *
 * <h3>⚠ 骨骼名必须是「雷达天线」</h3>
 * <p>{@code 搜索雷达} 是父骨骼，其子节点含有 {@code 雷达基座环}（固定底座）。
 * 绑父骨骼会让<b>底座环连同固定桅杆一起转</b>，非常穿帮。
 * 真正该转的是子骨骼 {@code 雷达天线}（pivot = [-0.125, 28.6, 10.8]）。</p>
 *
 * <h2>参数</h2>
 * <p>作者指定：<b>有电时 3 秒旋转一圈</b>。20 tick/s × 3 = {@link #PERIOD_TICKS}。</p>
 */
public final class TurretRadar {

    /** 转一圈的时长（tick）。3 秒。 */
    public static final int PERIOD_TICKS = 60;

    /** 每 tick 转过的角度（度）。360 / 60 = 6°/tick。 */
    public static final float DEG_PER_TICK = 360.0F / PERIOD_TICKS;

    /** 当前角度（0~360）。 */
    private float angle;

    /** 上一 tick 的角度，供渲染插值。 */
    private float prevAngle;

    /**
     * 每 tick 推进。
     *
     * @param hasPower 是否有电（没电就停转，角度保持）
     */
    public void tick(boolean hasPower) {
        this.prevAngle = this.angle;
        if (hasPower) {
            this.angle = (this.angle + DEG_PER_TICK) % 360.0F;
        }
    }

    public float getAngle() {
        return this.angle;
    }

    /** 带插值的角度（渲染用）。 */
    public float getAngleInterpolated(float partialTick) {
        return Mth.rotLerp(partialTick, this.prevAngle, this.angle);
    }

    /** 存档。 */
    public float save() {
        return this.angle;
    }

    /** 读档：从上次停下的角度继续。 */
    public void load(float v) {
        this.angle = ((v % 360.0F) + 360.0F) % 360.0F;
        this.prevAngle = this.angle;
    }
}
