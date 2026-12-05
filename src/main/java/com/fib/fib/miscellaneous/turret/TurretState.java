package com.fib.fib.miscellaneous.turret;

/**
 * 炮塔状态机。
 *
 * <p>只描述「行为阶段」，不存任何计时数据 —— 计时放在实体字段里，
 * 状态本身只用于同步与渲染分支。</p>
 */
public enum TurretState {

    /** 无武器 / 无电 / 无弹药：完全不动。 */
    OFFLINE,

    /** 待机随机扫视。 */
    IDLE,

    /** 看见目标但超出有效射程：只跟不开火。 */
    TRACK,

    /** 目标在射程内，正在转塔对准。 */
    AIM,

    /** 开火中。 */
    ENGAGE,

    /** 过热或打空：冷却/等待补给，不转向。 */
    COOLDOWN;

    public static TurretState byOrdinal(int ordinal) {
        TurretState[] all = values();
        if (ordinal < 0 || ordinal >= all.length) {
            return OFFLINE;
        }
        return all[ordinal];
    }

    /** 是否需要持续跟踪目标（每 tick 更新瞄准）。 */
    public boolean tracksTarget() {
        return this == TRACK || this == AIM || this == ENGAGE;
    }
}
