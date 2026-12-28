package com.fib.fib.miscellaneous.turret.module;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * 炮塔热量与冷却状态控制器（组件化拆分，完全保持原有 NBT 键名 {@code Heat} 兼容）。
 */
public final class TurretHeatController {

    private float heat = 0.0F;
    private long lastFireGameTick = Long.MIN_VALUE / 2;

    public float getHeat() {
        return this.heat;
    }

    public float setHeat(float value, float maxHeat) {
        this.heat = Mth.clamp(value, 0.0F, Math.max(0.0F, maxHeat));
        return this.heat;
    }

    public float addHeat(float delta, float maxHeat) {
        this.heat = Math.min(Math.max(0.0F, maxHeat), Math.max(0.0F, this.heat + delta));
        return this.heat;
    }

    public void reset() {
        this.heat = 0.0F;
    }

    public boolean isOverheated(float maxHeat) {
        return this.heat >= maxHeat;
    }

    public void markFired(long gameTime) {
        this.lastFireGameTick = gameTime;
    }

    public long getLastFireGameTick() {
        return this.lastFireGameTick;
    }

    public long ticksSinceLastFire(long nowTick) {
        return nowTick - this.lastFireGameTick;
    }

    /**
     * 每 tick 推进过热回落；仅在距最近一次开火超过 {@code coolDelayTicks} 后才开始降温。
     *
     * @return 若热量发生变化则返回 {@code true}（供外部同步 {@code DATA_HEAT}）
     */
    public boolean tickCooling(long nowTick, int coolDelayTicks, float coolPerTick) {
        if (this.heat > 0.0F && (nowTick - this.lastFireGameTick) >= coolDelayTicks) {
            this.heat = Math.max(0.0F, this.heat - coolPerTick);
            return true;
        }
        return false;
    }

    public void save(CompoundTag tag) {
        tag.putFloat("Heat", this.heat);
    }

    public void load(CompoundTag tag) {
        this.heat = tag.getFloat("Heat");
    }
}
