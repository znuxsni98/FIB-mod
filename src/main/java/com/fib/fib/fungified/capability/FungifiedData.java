package com.fib.fib.fungified.capability;

import com.fib.fib.fungified.FungifiedStage;
import net.minecraft.nbt.CompoundTag;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class FungifiedData implements IFungifiedData {
    private int stage = 0;
    private int highestStage = 0;
    private int biomass = 0;
    private int evolution = 0;
    private float stability = 100.0F;
    private int feralTicks = 0;
    private int feralRecoveryCooldown = 0;
    private long healthSkillReadyTick = 0L;
    private boolean migratedFromKubeJS = false;
    private final Map<String, Integer> traitPoints = new HashMap<>();

    @Override
    public int getStage() {
        return stage;
    }

    @Override
    public void setStage(int stage) {
        this.stage = Math.max(0, Math.min(FungifiedStage.maxLevel(), stage));
        if (this.stage > this.highestStage) {
            this.highestStage = this.stage;
        }
        int maxBio = FungifiedStage.byLevel(this.stage).maxBiomass;
        if (this.biomass > maxBio) {
            this.biomass = maxBio;
        }
        if (this.stage == 0) {
            this.biomass = 0;
            this.evolution = 0;
            this.stability = 100.0F;
            this.feralTicks = 0;
            this.feralRecoveryCooldown = 0;
            this.healthSkillReadyTick = 0L;
            this.traitPoints.clear();
        }
    }

    @Override
    public int getHighestStage() {
        return highestStage;
    }

    @Override
    public void setHighestStage(int stage) {
        this.highestStage = Math.max(0, Math.min(FungifiedStage.maxLevel(), stage));
    }

    @Override
    public int getBiomass() {
        return biomass;
    }

    @Override
    public void setBiomass(int biomass) {
        int maxBio = FungifiedStage.byLevel(this.stage).maxBiomass;
        this.biomass = Math.max(0, Math.min(maxBio, biomass));
    }

    @Override
    public int getEvolution() {
        return evolution;
    }

    @Override
    public void setEvolution(int evolution) {
        this.evolution = Math.max(0, evolution);
    }

    @Override
    public float getStability() {
        return stability;
    }

    @Override
    public void setStability(float stability) {
        this.stability = Math.max(0.0F, Math.min(100.0F, stability));
    }

    @Override
    public void addStability(float delta) {
        setStability(this.stability + delta);
    }

    @Override
    public int getFeralTicks() {
        return feralTicks;
    }

    @Override
    public void setFeralTicks(int ticks) {
        this.feralTicks = Math.max(0, ticks);
    }

    @Override
    public int getFeralRecoveryCooldown() {
        return feralRecoveryCooldown;
    }

    @Override
    public void setFeralRecoveryCooldown(int ticks) {
        this.feralRecoveryCooldown = Math.max(0, ticks);
    }

    @Override
    public long getHealthSkillReadyTick() {
        return healthSkillReadyTick;
    }

    @Override
    public void setHealthSkillReadyTick(long readyTick) {
        this.healthSkillReadyTick = Math.max(0L, readyTick);
    }

    @Override
    public boolean isMigratedFromKubeJS() {
        return migratedFromKubeJS;
    }

    @Override
    public void setMigratedFromKubeJS(boolean migrated) {
        this.migratedFromKubeJS = migrated;
    }

    @Override
    public Map<String, Integer> getTraitPointsMap() {
        return Collections.unmodifiableMap(traitPoints);
    }

    @Override
    public void addTraitPoints(String traitKey, int delta) {
        if (traitKey == null || traitKey.isEmpty() || delta == 0) return;
        int next = Math.max(0, traitPoints.getOrDefault(traitKey, 0) + delta);
        if (next == 0) {
            traitPoints.remove(traitKey);
        } else {
            traitPoints.put(traitKey, next);
        }
    }

    @Override
    public void clearTraitPoints() {
        traitPoints.clear();
    }

    @Override
    public void copyFrom(IFungifiedData other) {
        this.stage = other.getStage();
        this.highestStage = other.getHighestStage();
        this.biomass = other.getBiomass();
        this.evolution = other.getEvolution();
        this.stability = other.getStability();
        this.feralTicks = other.getFeralTicks();
        this.feralRecoveryCooldown = other.getFeralRecoveryCooldown();
        this.healthSkillReadyTick = other.getHealthSkillReadyTick();
        this.migratedFromKubeJS = other.isMigratedFromKubeJS();
        this.traitPoints.clear();
        this.traitPoints.putAll(other.getTraitPointsMap());
    }

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Stage", stage);
        tag.putInt("HighestStage", highestStage);
        tag.putInt("Biomass", biomass);
        tag.putInt("Evolution", evolution);
        tag.putFloat("Stability", stability);
        tag.putInt("FeralTicks", feralTicks);
        tag.putInt("FeralCooldown", feralRecoveryCooldown);
        tag.putLong("HealthSkillReadyTick", healthSkillReadyTick);
        tag.putBoolean("MigratedKjs", migratedFromKubeJS);
        CompoundTag traitsTag = new CompoundTag();
        for (Map.Entry<String, Integer> e : traitPoints.entrySet()) {
            traitsTag.putInt(e.getKey(), e.getValue());
        }
        tag.put("CalamityTraits", traitsTag);
        return tag;
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        this.stage = tag.getInt("Stage");
        this.highestStage = tag.getInt("HighestStage");
        this.biomass = tag.getInt("Biomass");
        this.evolution = tag.getInt("Evolution");
        this.stability = tag.contains("Stability") ? tag.getFloat("Stability") : 100.0F;
        this.feralTicks = tag.getInt("FeralTicks");
        this.feralRecoveryCooldown = tag.getInt("FeralCooldown");
        this.healthSkillReadyTick = tag.getLong("HealthSkillReadyTick");
        this.migratedFromKubeJS = tag.getBoolean("MigratedKjs");
        this.traitPoints.clear();
        if (tag.contains("CalamityTraits")) {
            CompoundTag traitsTag = tag.getCompound("CalamityTraits");
            for (String key : traitsTag.getAllKeys()) {
                int v = traitsTag.getInt(key);
                if (v > 0) this.traitPoints.put(key, v);
            }
        }
    }
}
