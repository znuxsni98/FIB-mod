package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneData;
import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.init.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 基因样本：承载待测序/已测序基因序列、纯度（0~100）与稳定度（0~100），
 * 亦支持作为玩家/生物血液检测样本放入科学家实验台（基因分析仪）查看体内完整基因强化数据。
 */
public class GeneSampleItem extends Item {

    public static final String TAG_GENES = "Genes";
    public static final String TAG_PURITY = "Purity";
    public static final String TAG_STABILITY = "Stability";
    public static final String TAG_IDENTIFIED = "Identified";
    public static final String TAG_SOURCE = "SourceEntity";

    public static final String TAG_BLOOD_SAMPLE = "BloodSample";
    public static final String TAG_BLOOD_OWNER = "BloodOwner";
    public static final String TAG_BLOOD_DATA = "BloodGeneData";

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

    /**
     * 抽取指定生物或玩家的血液检测样本，完整快照其当前基因槽位、排异值与达尔文适应进度。
     */
    public static ItemStack createBloodSample(LivingEntity entity) {
        ItemStack stack = new ItemStack(ModItems.GENE_SAMPLE.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putBoolean(TAG_BLOOD_SAMPLE, true);
        tag.putString(TAG_BLOOD_OWNER, entity.getDisplayName().getString());
        tag.putInt(TAG_PURITY, 100);
        tag.putInt(TAG_STABILITY, 100);
        tag.putBoolean(TAG_IDENTIFIED, true);

        List<ResourceLocation> expressed = new ArrayList<>();
        IGeneData data = GeneDataProvider.get(entity).orElse(null);
        if (data != null) {
            tag.put(TAG_BLOOD_DATA, data.serializeNBT());
            for (var slot : data.getSlots()) {
                if (slot.getDominant() != null) {
                    expressed.add(slot.getDominant());
                }
            }
        }
        setGenes(stack, expressed);
        return stack;
    }

    public static boolean isBloodSample(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(TAG_BLOOD_SAMPLE);
    }

    public static String getBloodOwnerName(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_BLOOD_OWNER)) {
            return tag.getString(TAG_BLOOD_OWNER);
        }
        return "Unknown";
    }

    @Nullable
    public static GeneData getBloodGeneData(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.getBoolean(TAG_BLOOD_SAMPLE) || !tag.contains(TAG_BLOOD_DATA, Tag.TAG_COMPOUND)) {
            return null;
        }
        GeneData data = new GeneData();
        data.deserializeNBT(tag.getCompound(TAG_BLOOD_DATA));
        return data;
    }

    public static List<ResourceLocation> getGenes(ItemStack stack) {
        List<ResourceLocation> out = new ArrayList<>();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_GENES, Tag.TAG_LIST)) {
            if (stack.getItem() instanceof ArchetypeDarwinSampleItem) {
                out.add(DarwinAdaptationHandler.DARWIN_GENE_ID);
            }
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
        if (tag != null && tag.contains(TAG_PURITY)) {
            return Mth.clamp(tag.getInt(TAG_PURITY), 0, 100);
        }
        return stack.getItem() instanceof ArchetypeDarwinSampleItem ? 100 : 30;
    }

    public static void setPurity(ItemStack stack, int purity) {
        stack.getOrCreateTag().putInt(TAG_PURITY, Mth.clamp(purity, 0, 100));
    }

    public static int getStability(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_STABILITY)) {
            return Mth.clamp(tag.getInt(TAG_STABILITY), 0, 100);
        }
        return stack.getItem() instanceof ArchetypeDarwinSampleItem ? 100 : 80;
    }

    public static void setStability(ItemStack stack, int stability) {
        stack.getOrCreateTag().putInt(TAG_STABILITY, Mth.clamp(stability, 0, 100));
    }

    public static boolean isIdentified(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_IDENTIFIED)) {
            return tag.getBoolean(TAG_IDENTIFIED);
        }
        return stack.getItem() instanceof ArchetypeDarwinSampleItem;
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
    public Component getName(ItemStack stack) {
        if (isBloodSample(stack)) {
            return Component.translatable("item.fib_mod.gene_sample.blood", getBloodOwnerName(stack));
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (isBloodSample(stack)) {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.blood_owner", getBloodOwnerName(stack))
                    .withStyle(ChatFormatting.RED));
            GeneData bloodData = getBloodGeneData(stack);
            if (bloodData != null) {
                tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.blood_summary",
                                bloodData.getSlots().size(),
                                IGeneData.MAX_SLOTS,
                                String.format("%.1f", bloodData.getRejection()))
                        .withStyle(ChatFormatting.AQUA));
            }
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_sample.blood_hint")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            if (getGenes(stack).contains(DarwinAdaptationHandler.DARWIN_GENE_ID)) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> com.fib.fib.genetics.client.DarwinClientBridge.appendDarwinTooltip(tooltip));
            }
            return;
        }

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
        boolean hasDarwin = false;
        for (ResourceLocation id : genes) {
            if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(id)) {
                hasDarwin = true;
            }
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

        if (hasDarwin) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.fib.fib.genetics.client.DarwinClientBridge.appendDarwinTooltip(tooltip));
        }
    }
}
