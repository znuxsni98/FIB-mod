package com.fib.fib.genetics.capability;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link IGeneData} 的默认实现，负责二倍体基因槽位、排异值与代谢预算的存储与序列化。
 */
public class GeneData implements IGeneData {

    private final List<GeneSlot> slots = new ArrayList<>();
    private float rejection = 0.0F;
    private int bonusMetabolism = 0;
    private int skillCooldown = 0;
    private final Map<String, Integer> darwinAdaptations = new LinkedHashMap<>();

    @Override
    public List<GeneSlot> getSlots() {
        return Collections.unmodifiableList(slots);
    }

    @Override
    public boolean hasExpressedGene(ResourceLocation geneId) {
        for (GeneSlot slot : slots) {
            if (slot.getDominant().equals(geneId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean hasAllele(ResourceLocation geneId) {
        for (GeneSlot slot : slots) {
            if (slot.getDominant().equals(geneId) || geneId.equals(slot.getRecessive())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isHomozygous(ResourceLocation geneId) {
        for (GeneSlot slot : slots) {
            if (slot.getDominant().equals(geneId) && slot.isHomozygous()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean addOrUpgradeGene(ResourceLocation geneId) {
        for (int i = 0; i < slots.size(); i++) {
            GeneSlot existing = slots.get(i);
            if (existing.getDominant().equals(geneId)) {
                if (!existing.isHomozygous()) {
                    slots.set(i, new GeneSlot(geneId, geneId));
                    return true;
                }
                return false;
            }
        }
        if (slots.size() >= MAX_SLOTS) {
            return false;
        }
        slots.add(new GeneSlot(geneId, null));
        return true;
    }

    @Override
    public boolean addGeneSlot(ResourceLocation dominant, @Nullable ResourceLocation recessive) {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).getDominant().equals(dominant)) {
                slots.set(i, new GeneSlot(dominant, recessive));
                return true;
            }
        }
        if (slots.size() >= MAX_SLOTS) {
            return false;
        }
        slots.add(new GeneSlot(dominant, recessive));
        return true;
    }

    @Override
    public boolean removeGene(ResourceLocation geneId) {
        if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(geneId)) {
            return false;
        }
        return slots.removeIf(s -> s.getDominant().equals(geneId));
    }

    @Override
    @Nullable
    public ResourceLocation removeRandomGene(RandomSource random) {
        List<Integer> removable = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            if (!DarwinAdaptationHandler.DARWIN_GENE_ID.equals(slots.get(i).getDominant())) {
                removable.add(i);
            }
        }
        if (removable.isEmpty()) {
            return null;
        }
        int idx = removable.get(random.nextInt(removable.size()));
        return slots.remove(idx).getDominant();
    }

    @Override
    public void clearGenes() {
        slots.removeIf(s -> !DarwinAdaptationHandler.DARWIN_GENE_ID.equals(s.getDominant()));
    }

    @Override
    public float getRejection() {
        return rejection;
    }

    @Override
    public void setRejection(float rejection) {
        this.rejection = Mth.clamp(rejection, 0.0F, 100.0F);
    }

    @Override
    public void addRejection(float delta) {
        setRejection(this.rejection + delta);
    }

    @Override
    public int getBonusMetabolism() {
        return bonusMetabolism;
    }

    @Override
    public void setBonusMetabolism(int bonus) {
        this.bonusMetabolism = Math.max(0, bonus);
    }

    @Override
    public int getTotalMetabolismCost() {
        int sum = 0;
        for (GeneSlot slot : slots) {
            GeneDefinition def = GeneRegistry.get(slot.getDominant());
            if (def != null) {
                sum += def.getMetabolism();
            }
        }
        return sum;
    }

    @Override
    public int getMetabolismBudget() {
        return BASE_METABOLISM_BUDGET + bonusMetabolism;
    }

    @Override
    public int getSkillCooldown() {
        return skillCooldown;
    }

    @Override
    public void setSkillCooldown(int ticks) {
        this.skillCooldown = Math.max(0, ticks);
    }

    @Override
    public Map<String, Integer> getDarwinAdaptations() {
        return Collections.unmodifiableMap(darwinAdaptations);
    }

    @Override
    public int getDarwinHits(String damageKey) {
        return darwinAdaptations.getOrDefault(damageKey, 0);
    }

    @Override
    public int recordDarwinHit(String damageKey) {
        int next = darwinAdaptations.getOrDefault(damageKey, 0) + 1;
        darwinAdaptations.put(damageKey, next);
        return next;
    }

    @Override
    public void clearDarwinAdaptations() {
        darwinAdaptations.clear();
    }

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (GeneSlot slot : slots) {
            list.add(slot.toTag());
        }
        tag.put("Slots", list);
        tag.putFloat("Rejection", rejection);
        tag.putInt("BonusMetabolism", bonusMetabolism);
        tag.putInt("SkillCooldown", skillCooldown);
        if (!darwinAdaptations.isEmpty()) {
            CompoundTag adaptTag = new CompoundTag();
            for (Map.Entry<String, Integer> e : darwinAdaptations.entrySet()) {
                adaptTag.putInt(e.getKey(), e.getValue());
            }
            tag.put("DarwinAdapt", adaptTag);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        slots.clear();
        ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && slots.size() < MAX_SLOTS; i++) {
            GeneSlot slot = GeneSlot.fromTag(list.getCompound(i));
            if (slot != null) {
                slots.add(slot);
            }
        }
        this.rejection = Mth.clamp(tag.getFloat("Rejection"), 0.0F, 100.0F);
        this.bonusMetabolism = Math.max(0, tag.getInt("BonusMetabolism"));
        this.skillCooldown = Math.max(0, tag.getInt("SkillCooldown"));
        this.darwinAdaptations.clear();
        if (tag.contains("DarwinAdapt", Tag.TAG_COMPOUND)) {
            CompoundTag adaptTag = tag.getCompound("DarwinAdapt");
            for (String key : adaptTag.getAllKeys()) {
                int hits = adaptTag.getInt(key);
                if (hits > 0) {
                    this.darwinAdaptations.put(key, hits);
                }
            }
        }
    }

    @Override
    public void copyFrom(IGeneData other) {
        this.deserializeNBT(other.serializeNBT());
    }
}
