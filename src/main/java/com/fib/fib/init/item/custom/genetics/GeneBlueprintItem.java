package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 基因蓝图：在基因测序仪中刻录已测序样本的基因序列，供后续克隆舱与重组催化仪复刻使用。
 */
public class GeneBlueprintItem extends Item {

    public static final String TAG_GENES = "BlueprintGenes";
    public static final String TAG_SOURCE = "SourceEntity";

    public GeneBlueprintItem(Properties properties) {
        super(properties);
    }

    public static void writeProfile(ItemStack blueprint, List<ResourceLocation> genes, @Nullable String sourceEntity) {
        ListTag list = new ListTag();
        for (ResourceLocation id : genes) {
            list.add(StringTag.valueOf(id.toString()));
        }
        CompoundTag tag = blueprint.getOrCreateTag();
        tag.put(TAG_GENES, list);
        if (sourceEntity != null && !sourceEntity.isEmpty()) {
            tag.putString(TAG_SOURCE, sourceEntity);
        }
    }

    public static List<ResourceLocation> getGenes(ItemStack blueprint) {
        List<ResourceLocation> out = new ArrayList<>();
        CompoundTag tag = blueprint.getTag();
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

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        List<ResourceLocation> genes = getGenes(stack);
        if (genes.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_blueprint.empty")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable("tooltip.fib_mod.gene_blueprint.recorded", genes.size())
                .withStyle(ChatFormatting.AQUA));
        for (ResourceLocation id : genes) {
            GeneDefinition def = GeneRegistry.get(id);
            Component name = def != null ? def.getDisplayName() : Component.literal(id.toString());
            tooltip.add(Component.literal("  • ").append(name).withStyle(ChatFormatting.WHITE));
        }
    }
}
