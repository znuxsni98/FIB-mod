package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.init.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 基因碎片：由基因剪辑台拆解高纯度样本获得，供后续重组催化合成高阶嵌合基因。
 */
public class GeneFragmentItem extends Item {

    public static final String TAG_GENE_ID = "GeneId";
    public static final String TAG_FRAGMENT_TAG = "FragmentTag";

    public GeneFragmentItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createFragment(ResourceLocation geneId, String fragmentTag) {
        ItemStack stack = new ItemStack(ModItems.GENE_FRAGMENT.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(TAG_GENE_ID, geneId.toString());
        tag.putString(TAG_FRAGMENT_TAG, fragmentTag == null ? "vital" : fragmentTag);
        return stack;
    }

    @Nullable
    public static ResourceLocation getGeneId(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_GENE_ID)) {
            return null;
        }
        return ResourceLocation.tryParse(tag.getString(TAG_GENE_ID));
    }

    public static String getFragmentTag(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG_FRAGMENT_TAG) ? tag.getString(TAG_FRAGMENT_TAG) : "vital";
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation geneId = getGeneId(stack);
        if (geneId != null) {
            GeneDefinition def = GeneRegistry.get(geneId);
            Component name = def != null ? def.getDisplayName() : Component.literal(geneId.toString());
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_fragment.source", name)
                    .withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("tooltip.fib_mod.gene_fragment.tag", getFragmentTag(stack))
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("tooltip.fib_mod.gene_fragment.hint")
                .withStyle(ChatFormatting.GRAY));
    }
}
