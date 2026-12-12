package com.fib.fib.fungified;

/**
 * 真菌化 0~5 阶属性与上限配置表（感染重做 v1）：
 * - 满阶总生命值压回 300（原版基础 20 + 280）
 * - 攻击力加成改为乘区（MULTIPLY_TOTAL），每阶 +10%（1~5 阶分别为 +10% ~ +50%）
 * - 玩家生态位等级（1~5）与 Spore 生物 5 档（感染体/进化体/超进化=未知=类器官/灾厄/心智）一一对齐
 */
public enum FungifiedStage {
    STAGE_0(0,   0.0, 0.00,  0.0, 0,     0,    0),
    STAGE_1(1,  30.0, 0.10,  4.0, 0,    10,   20),
    STAGE_2(2,  60.0, 0.20,  8.0, 1,    50,  100),
    STAGE_3(3, 120.0, 0.30, 12.0, 2,   200,  500),
    STAGE_4(4, 200.0, 0.40, 16.0, 3,  1000, 2000),
    STAGE_5(5, 280.0, 0.50, 20.0, 3, 10000,   -1);

    public final int level;
    public final double maxHealthBonus;
    /** 攻击力乘区加成（AttributeModifier.Operation.MULTIPLY_TOTAL），每阶 +0.10 */
    public final double attackDamageMultiplier;
    public final double armorBonus;
    public final int organSlots;
    public final int maxBiomass;
    public final int maxEvolution; // -1 表示满阶无限

    FungifiedStage(int level, double maxHealthBonus, double attackDamageMultiplier,
                   double armorBonus, int organSlots, int maxBiomass, int maxEvolution) {
        this.level = level;
        this.maxHealthBonus = maxHealthBonus;
        this.attackDamageMultiplier = attackDamageMultiplier;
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
