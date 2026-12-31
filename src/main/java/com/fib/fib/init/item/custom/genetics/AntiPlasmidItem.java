package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import com.fib.fib.init.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 反质粒药剂（由温控培养箱在低温模式下培育）：定点切除宿主身上指定的某条基因并降低 15% 排异。
 */
public class AntiPlasmidItem extends Item {

    public static final String TAG_TARGET_GENE = "TargetGene";

    public AntiPlasmidItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createForGene(ResourceLocation geneId) {
        ItemStack stack = new ItemStack(ModItems.ANTI_PLASMID.get());
        stack.getOrCreateTag().putString(TAG_TARGET_GENE, geneId.toString());
        return stack;
    }

    @Nullable
    public static ResourceLocation getTargetGene(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_TARGET_GENE)) {
            return null;
        }
        return ResourceLocation.tryParse(tag.getString(TAG_TARGET_GENE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && applyTo(player, player, stack)) {
            return InteractionResultHolder.sidedSuccess(stack, false);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!player.level().isClientSide) {
            applyTo(player, target, player.getItemInHand(hand));
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static boolean applyTo(Player operator, LivingEntity target, ItemStack stack) {
        ResourceLocation targetGene = getTargetGene(stack);
        if (targetGene == null) {
            return false;
        }
        if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(targetGene)) {
            operator.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.darwin_immutable")
                            .withStyle(ChatFormatting.GOLD), true);
            return false;
        }
        IGeneData data = GeneDataProvider.get(target).orElse(null);
        if (data == null || !data.hasExpressedGene(targetGene)) {
            operator.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.anti_plasmid_none")
                            .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        data.removeGene(targetGene);
        data.addRejection(-15.0F);
        GeneRuntimeHandler.refreshAttributes(target);
        GeneRuntimeHandler.syncToClient(target);

        if (!operator.getAbilities().instabuild) {
            stack.shrink(1);
        }
        target.level().playSound(null, target.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.7F, 1.5F);
        GeneDefinition def = GeneRegistry.get(targetGene);
        Component geneName = def != null ? def.getDisplayName() : Component.literal(targetGene.toString());
        operator.displayClientMessage(
                Component.translatable("message.fib_mod.genetics.anti_plasmid_removed", geneName)
                        .withStyle(ChatFormatting.AQUA), false);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation target = getTargetGene(stack);
        if (target != null) {
            GeneDefinition def = GeneRegistry.get(target);
            Component name = def != null ? def.getDisplayName() : Component.literal(target.toString());
            tooltip.add(Component.translatable("tooltip.fib_mod.anti_plasmid.target", name)
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.fib_mod.anti_plasmid.blank")
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.fib_mod.anti_plasmid.hint")
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
