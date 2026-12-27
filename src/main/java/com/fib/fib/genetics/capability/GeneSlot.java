package com.fib.fib.genetics.capability;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * 单个二倍体基因槽位：包含一条显性等位基因 {@code dominant} 与可选的隐性等位基因 {@code recessive}。
 * <p>当 {@code dominant.equals(recessive)} 时构成纯合子（AA），属性增幅提升至 1.35× 且排异减半。</p>
 */
public final class GeneSlot {

    private final ResourceLocation dominant;
    @Nullable
    private final ResourceLocation recessive;

    public GeneSlot(ResourceLocation dominant, @Nullable ResourceLocation recessive) {
        this.dominant = Objects.requireNonNull(dominant, "dominant gene id");
        this.recessive = recessive;
    }

    public ResourceLocation getDominant() {
        return dominant;
    }

    @Nullable
    public ResourceLocation getRecessive() {
        return recessive;
    }

    public boolean isHomozygous() {
        return dominant.equals(recessive);
    }

    public double getAttributeMultiplier() {
        return isHomozygous() ? 1.35D : 1.0D;
    }

    public float getRejectionMultiplier() {
        return isHomozygous() ? 0.5F : 1.0F;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("D", dominant.toString());
        if (recessive != null) {
            tag.putString("R", recessive.toString());
        }
        return tag;
    }

    @Nullable
    public static GeneSlot fromTag(CompoundTag tag) {
        if (!tag.contains("D")) {
            return null;
        }
        ResourceLocation d = ResourceLocation.tryParse(tag.getString("D"));
        if (d == null) {
            return null;
        }
        ResourceLocation r = tag.contains("R") ? ResourceLocation.tryParse(tag.getString("R")) : null;
        return new GeneSlot(d, r);
    }
}
