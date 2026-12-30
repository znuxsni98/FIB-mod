package com.fib.fib.genetics.gene;

import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 确定性基因视觉哈希器：
 * <p>基于排序后的基因 ID 列表计算 64 位 FNV-1a 哈希，映射出固定的 DNA 骨架形态（0~3）
 * 与 3 层着色（左链色、右链互补色、碱基对节点色），保证<b>任意存档中同内容 DNA 贴图完全一致</b>，
 * 而不同基因组合呈现清晰可辨的差异化外观。</p>
 */
public final class GeneVisualHash {

    private GeneVisualHash() {}

    public static long computeCanonicalHash(List<ResourceLocation> genes) {
        if (genes == null || genes.isEmpty()) {
            return 0L;
        }
        List<String> sorted = new ArrayList<>(genes.size());
        for (ResourceLocation id : genes) {
            if (id != null) {
                sorted.add(id.toString());
            }
        }
        Collections.sort(sorted);

        long hash = 0xcbf29ce484222325L;
        for (String s : sorted) {
            byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
            for (byte b : bytes) {
                hash ^= (b & 0xFFL);
                hash *= 0x100000001b3L;
            }
            hash ^= 0x3BL;
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    /**
     * 返回 DNA 骨架拼接变体（0..3，用于 {@code fib_mod:dna_variant} 物品模型覆盖）。
     */
    public static int getBackboneVariant(ItemStack stack) {
        if (GeneSampleItem.isBloodSample(stack)) {
            return 3;
        }
        List<ResourceLocation> genes = GeneSampleItem.getGenes(stack);
        if (genes.isEmpty()) {
            return 0;
        }
        long h = computeCanonicalHash(genes);
        return (int) (Math.abs(h) & 3L);
    }

    /**
     * 返回指定贴图层的确定性 RGB 染色（tintIndex: 0=试管底, 1=左链, 2=右链, 3=碱基对节点）。
     */
    public static int getTintColor(ItemStack stack, int tintIndex) {
        if (tintIndex == 0) {
            return 0xFFFFFF;
        }
        // 血液检测样本：鲜明深红/绯红配色
        if (GeneSampleItem.isBloodSample(stack)) {
            return switch (tintIndex) {
                case 1 -> 0xD92B3A;
                case 2 -> 0x8F1622;
                case 3 -> 0xFF6B78;
                default -> 0xFFFFFF;
            };
        }

        List<ResourceLocation> genes = GeneSampleItem.getGenes(stack);
        if (genes.isEmpty()) {
            return switch (tintIndex) {
                case 1 -> 0x7BA7C2;
                case 2 -> 0x527A94;
                case 3 -> 0xB8E1F5;
                default -> 0xFFFFFF;
            };
        }

        // 含「原型基因·达尔文」时呈现标志性金青紫高阶色调
        if (genes.contains(DarwinAdaptationHandler.DARWIN_GENE_ID)) {
            return switch (tintIndex) {
                case 1 -> 0xF5C542;
                case 2 -> 0x45E6FF;
                case 3 -> 0xC86BFF;
                default -> 0xFFFFFF;
            };
        }

        // 未测序样本保留确定性但偏冷灰雾化，测序后鲜亮显色
        boolean identified = GeneSampleItem.isIdentified(stack);
        long h = computeCanonicalHash(genes);

        float hue1 = ((h & 0xFFFFL) / 65535.0F);
        float hue2 = (hue1 + 0.28F + (((h >>> 16) & 0xFFL) / 255.0F) * 0.34F) % 1.0F;
        float hue3 = (hue1 + 0.58F + (((h >>> 24) & 0xFFL) / 255.0F) * 0.24F) % 1.0F;

        float sat = identified ? 0.72F : 0.32F;
        float val = identified ? 0.96F : 0.72F;

        return switch (tintIndex) {
            case 1 -> hsvToRgb(hue1, sat, val);
            case 2 -> hsvToRgb(hue2, sat * 0.92F, val * 0.90F);
            case 3 -> hsvToRgb(hue3, Math.min(1.0F, sat + 0.12F), 1.0F);
            default -> 0xFFFFFF;
        };
    }

    private static int hsvToRgb(float h, float s, float v) {
        float h6 = (h - (float) Math.floor(h)) * 6.0F;
        int i = (int) Math.floor(h6);
        float f = h6 - i;
        float p = v * (1.0F - s);
        float q = v * (1.0F - f * s);
        float t = v * (1.0F - (1.0F - f) * s);
        float r, g, b;
        switch (i % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        int ri = Math.max(0, Math.min(255, Math.round(r * 255.0F)));
        int gi = Math.max(0, Math.min(255, Math.round(g * 255.0F)));
        int bi = Math.max(0, Math.min(255, Math.round(b * 255.0F)));
        return (ri << 16) | (gi << 8) | bi;
    }
}
