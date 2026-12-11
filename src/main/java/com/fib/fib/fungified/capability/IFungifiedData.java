package com.fib.fib.fungified.capability;

import net.minecraft.nbt.CompoundTag;

import java.util.Map;

public interface IFungifiedData {
    int getStage();
    void setStage(int stage);

    int getHighestStage();
    void setHighestStage(int stage);

    int getBiomass();
    void setBiomass(int biomass);

    int getEvolution();
    void setEvolution(int evolution);

    /**
     * 主体稳定度（0.0 ~ 100.0）
     * - 100.0：灵魂完全压制菌丝（双层覆盖稳态）
     * - <= 35.0：触发 Goety 灵魂能量应急抽取（含灵魂方舟大电池）
     * - 0.0：灵魂压制崩溃，触发短时失控自主行动（feralTicks > 0）
     */
    float getStability();
    void setStability(float stability);
    void addStability(float delta);

    /** 失控自主行动剩余刻数（>0 时客户端劫持输入、服务端锁定野生状态） */
    int getFeralTicks();
    void setFeralTicks(int ticks);

    /** 失控缓回后的保护冷却刻数（防止连续归零死循环） */
    int getFeralRecoveryCooldown();
    void setFeralRecoveryCooldown(int ticks);

    /** 3 阶主动回血技能（原 SkillFungifiedHealth）下次可用时的 world gameTime */
    long getHealthSkillReadyTick();
    void setHealthSkillReadyTick(long readyTick);

    /** 是否已从旧版 KubeJS persistentData 完成一次性无缝迁移 */
    boolean isMigratedFromKubeJS();
    void setMigratedFromKubeJS(boolean migrated);

    /** 灾厄合成特质权重积分表（7 项灾厄属性） */
    Map<String, Integer> getTraitPointsMap();
    void addTraitPoints(String traitKey, int delta);
    void clearTraitPoints();

    void copyFrom(IFungifiedData other);
    CompoundTag serializeNBT();
    void deserializeNBT(CompoundTag tag);
}
