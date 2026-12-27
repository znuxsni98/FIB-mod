package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.init.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 基因样本：承载待测序/已测序基因序列、纯度（0~100）与稳定度（0~100）。
 */
public class GeneSampleItem extends Item {

    public static final String TAG_GENES = "Genes";
    public static final String TAG_PURITY = "Purity";
    public static final String TAG_STABILITY = "Stability";
    public static final String TAG_IDENTIFIED = "Identified";
    public static final String TAG_SOURCE = "SourceEntity";

    public GeneSampleItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createSample(List<ResourceLocation> genes, int purity, int stability,
                                         boolean identified, @Nullable String sourceEntity) {
        ItemStack stack = new ItemStack(ModItems.GENE_SAMPLE.get());
        setGenes(stack, genes);
        setPurity(stack, purity);
        setStability(stack, stability);
        setIdentified(stack, identified);
        if (sourceEntity != null && !sourceEntity.isEmpty()) {
            stack.getOrCreateTag().putString(TAG_SOURCE, sourceEntity);
        }
        return stack;
    }

    public static List<ResourceLocation> getGenes(ItemStack stack) {
        List<ResourceLocation> out = new ArrayList<>();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_GENES, Tag.TAG_LIST)) {
            return out;
        }
        ListTag list = tag.getList(TAG_GENES, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }

    public static void setGenes(ItemStack stack, List<ResourceLocation> genes) {
        ListTag list = new ListTag();
        for (ResourceLocation id : genes) {
            list.add(StringTag.valueOf(id.toString()));
        }
        stack.getOrCreateTag().put(TAG_GENES, list);
    }

    public static int getPurity(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG_PURITY) ? Mth.clamp(tag.getInt(TAG_PURITY), 0, 100) : 30;
    }

    public static void setPurity(ItemStack stack, int purity) {
        stack.getOrCreateTag().putInt(TAG_PURITY, Mth.clamp(purity, 0, 100));
    }

    public static int getStability(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG_STABILITY) ? Mth.clamp(tag.getInt(TAG_STABILITY), 0, 100) : 80;
    }

    public static void setStability(ItemStack stack, int stability) {
        stack.getOrCreateTag().putInt(TAG_STABILITY, Mth.clamp(stability, 0, 100));
    }

    public static boolean isIdentified(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(TAG_IDENTIFIED);
    }

    public static void setIdentified(ItemStack stack, boolean identified) {
        stack.getOrCreateTag().putBoolean(TAG_IDENTIFIED, identified);
    }

    @Nullable
    public static String getSourceEntity(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_SOURCE)) {
            return tag.getString(TAG_SOURCE);
        }
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int purity = getPurity(stack);
        int stability = getStability(stack);
        boolean identified = isIdentified(stack);
        List<ResourceLocation> genes = getGenes(stack);

        ChatFormatting purityColor = purity >= 80 ? ChatFormatting.GREEN : (purity >= 50 ? ChatFormatting.YELLOW : ChatFormatting.RED);
        ChatFormatting stabColor = stability >= 60 ? ChatFormatting.AQUA : (stability >= 30 ? ChatFormatting.YELLOW : ChatFormatting.RED);

        tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.purity", purity).withStyle(purityColor));
        tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.stability", stability).withStyle(stabColor));

        if (!identified) {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.unidentified", genes.size())
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }

        if (genes.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.empty").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }

        tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.genes_header").withStyle(ChatFormatting.GRAY));
        for (ResourceLocation id : genes) {
            GeneDefinition def = GeneRegistry.get(id);
            if (def != null) {
                ChatFormatting color = switch (def.getKind()) {
                    case POSITIVE -> ChatFormatting.GREEN;
                    case SYMBIOTIC -> ChatFormatting.GOLD;
                    case NEGATIVE -> ChatFormatting.RED;
                };
                String tagStr = switch (def.getKind()) {
                    case POSITIVE -> "[+] ";
                    case SYMBIOTIC -> "[±] ";
                    case NEGATIVE -> "[-] ";
                };
                tooltip.add(Component.literal("  " + tagStr)
                        .append(def.getDisplayName())
                        .append(Component.literal(" (M:" + def.getMetabolism() + ")"))
                        .withStyle(color));
            } else {
                tooltip.add(Component.literal("  " + id).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
    }
}
