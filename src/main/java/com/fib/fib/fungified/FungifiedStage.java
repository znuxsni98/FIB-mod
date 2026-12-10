package com.fib.fib.fungified;

/**
 * 真菌化 0~5 阶属性与上限配置表（完全兼容原 KubeJS constdef.js 数值）
 */
public enum FungifiedStage {
    STAGE_0(0,   0.0,  0.0,  0.0, 0,     0,    0),
    STAGE_1(1,  40.0,  4.0,  4.0, 0,    10,   20),
    STAGE_2(2,  80.0,  9.0,  8.0, 1,    50,  100),
    STAGE_3(3, 180.0, 14.0,  8.0, 2,   200,  500),
    STAGE_4(4, 480.0, 19.0, 20.0, 3,  1000, 2000),
    STAGE_5(5, 480.0, 19.0, 20.0, 3, 10000,   -1);

    public final int level;
    public final double maxHealthBonus;
    public final double attackDamageBonus;
    public final double armorBonus;
    public final int organSlots;
    public final int maxBiomass;
    public final int maxEvolution; // -1 表示满阶无限

    FungifiedStage(int level, double maxHealthBonus, double attackDamageBonus,
                   double armorBonus, int organSlots, int maxBiomass, int maxEvolution) {
        this.level = level;
        this.maxHealthBonus = maxHealthBonus;
        this.attackDamageBonus = attackDamageBonus;
        this.armorBonus = armorBonus;
        this.organSlots = organSlots;
        this.maxBiomass = maxBiomass;
        this.maxEvolution = maxEvolution;
    }

    public static FungifiedStage byLevel(int level) {
        int clamped = Math.max(0, Math.min(values().length - 1, level));
        return values()[clamped];
    }

    public static int maxLevel() {
        return values().length - 1;
    }
}
