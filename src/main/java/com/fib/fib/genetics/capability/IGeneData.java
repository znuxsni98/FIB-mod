package com.fib.fib.genetics.capability;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 挂载在 {@link net.minecraft.world.entity.LivingEntity} 上的基因工程 Capability 接口。
 */
public interface IGeneData {

    int MAX_SLOTS = 6;
    int BASE_METABOLISM_BUDGET = 10;

    List<GeneSlot> getSlots();

    boolean hasExpressedGene(ResourceLocation geneId);

    boolean hasAllele(ResourceLocation geneId);

    boolean isHomozygous(ResourceLocation geneId);

    /**
     * 尝试写入基因：若已存在同显性基因但非纯合，则升级为纯合 AA；否则占用一个新槽位。
     */
    boolean addOrUpgradeGene(ResourceLocation geneId);

    boolean addGeneSlot(ResourceLocation dominant, @Nullable ResourceLocation recessive);

    boolean removeGene(ResourceLocation geneId);

    @Nullable
    ResourceLocation removeRandomGene(net.minecraft.util.RandomSource random);

    void clearGenes();

    float getRejection();

    void setRejection(float rejection);

    void addRejection(float delta);

    int getBonusMetabolism();

    void setBonusMetabolism(int bonus);

    int getTotalMetabolismCost();

    int getMetabolismBudget();

    int getSkillCooldown();

    void setSkillCooldown(int ticks);

    Map<String, Integer> getDarwinAdaptations();

    int getDarwinHits(String damageKey);

    int recordDarwinHit(String damageKey);

    void clearDarwinAdaptations();

    CompoundTag serializeNBT();

    void deserializeNBT(CompoundTag tag);

    void copyFrom(IGeneData other);
}
