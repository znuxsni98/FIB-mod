package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 基因注射器：
 * <ul>
 *   <li>副手持基因样本、主手持空注射器右键即可装填样本。</li>
 *   <li>空注射器潜行右键可抽取自身血液样本（对生物潜行右键可抽取目标血液样本），放入科学家实验台即可检测基因强化数据。</li>
 *   <li>装填后右键给自己注射，或对生物右键给目标生物注射。</li>
 *   <li>注射后会变为“已污染”状态；未消毒重复注射将触发中毒与额外排异，对着水源或装水炼药锅右键可清洗消毒。</li>
 * </ul>
 */
public class GeneSyringeItem extends Item {

    public static final String TAG_LOADED_SAMPLE = "LoadedSample";
    public static final String TAG_CONTAMINATED = "Contaminated";

    public GeneSyringeItem(Properties properties) {
        super(properties);
    }

    public static boolean hasLoadedSample(ItemStack syringe) {
        CompoundTag tag = syringe.getTag();
        return tag != null && tag.contains(TAG_LOADED_SAMPLE, CompoundTag.TAG_COMPOUND);
    }

    public static boolean isContaminated(ItemStack syringe) {
        CompoundTag tag = syringe.getTag();
        return tag != null && tag.getBoolean(TAG_CONTAMINATED);
    }

    public static void setContaminated(ItemStack syringe, boolean contaminated) {
        syringe.getOrCreateTag().putBoolean(TAG_CONTAMINATED, contaminated);
    }

    public static ItemStack getLoadedSampleStack(ItemStack syringe) {
        if (!hasLoadedSample(syringe)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.of(syringe.getTag().getCompound(TAG_LOADED_SAMPLE));
    }

    public static void loadSample(ItemStack syringe, ItemStack sample) {
        ItemStack single = sample.copy();
        single.setCount(1);
        syringe.getOrCreateTag().put(TAG_LOADED_SAMPLE, single.save(new CompoundTag()));
    }

    public static void clearSample(ItemStack syringe) {
        CompoundTag tag = syringe.getTag();
        if (tag != null) {
            tag.remove(TAG_LOADED_SAMPLE);
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack syringe = player.getItemInHand(hand);

        // 1. 空注射器对水源/装水炼药锅右键清洗消毒
        if (!hasLoadedSample(syringe) && isContaminated(syringe)) {
            BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = hit.getBlockPos();
                BlockState state = level.getBlockState(pos);
                if (level.getFluidState(pos).is(FluidTags.WATER) || state.is(Blocks.WATER_CAULDRON)) {
                    if (!level.isClientSide) {
                        setContaminated(syringe, false);
                        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8F, 1.3F);
                        player.displayClientMessage(
                                Component.translatable("message.fib_mod.genetics.syringe_cleaned")
                                        .withStyle(ChatFormatting.AQUA), true);
                    }
                    return InteractionResultHolder.sidedSuccess(syringe, level.isClientSide);
                }
            }
        }

        // 2. 空注射器潜行右键：抽取玩家自身血液检测样本
        if (!hasLoadedSample(syringe) && player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                drawBloodSample(player, player, syringe);
            }
            return InteractionResultHolder.sidedSuccess(syringe, level.isClientSide);
        }

        // 3. 若未装填且另一只手持基因样本，则装填样本（血液样本不可直接当强化剂注射）
        if (!hasLoadedSample(syringe)) {
            InteractionHand otherHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack other = player.getItemInHand(otherHand);
            if (other.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(other)) {
                if (!level.isClientSide) {
                    loadSample(syringe, other);
                    if (!player.getAbilities().instabuild) {
                        other.shrink(1);
                    }
                    level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.8F, 1.2F);
                    player.displayClientMessage(
                            Component.translatable("message.fib_mod.genetics.syringe_loaded")
                                    .withStyle(ChatFormatting.GREEN), true);
                }
                return InteractionResultHolder.sidedSuccess(syringe, level.isClientSide);
            }
            return InteractionResultHolder.pass(syringe);
        }

        // 4. 已装填：给自己注射
        if (!level.isClientSide) {
            injectInto(player, player, syringe);
        }
        return InteractionResultHolder.sidedSuccess(syringe, level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!hasLoadedSample(stack)) {
            // 空注射器潜行右键生物：抽取目标血液检测样本
            if (player.isShiftKeyDown()) {
                if (!player.level().isClientSide) {
                    ItemStack realStack = player.getItemInHand(hand);
                    drawBloodSample(player, target, realStack);
                }
                return InteractionResult.sidedSuccess(player.level().isClientSide);
            }
            return InteractionResult.PASS;
        }
        if (!player.level().isClientSide) {
            ItemStack realStack = player.getItemInHand(hand);
            injectInto(player, target, realStack);
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static void drawBloodSample(Player operator, LivingEntity target, ItemStack syringe) {
        if (!operator.getAbilities().instabuild) {
            target.hurt(operator.damageSources().generic(), target == operator ? 2.0F : 1.0F);
        }
        ItemStack bloodSample = GeneSampleItem.createBloodSample(target);
        if (!operator.getInventory().add(bloodSample)) {
            operator.drop(bloodSample, false);
        }
        setContaminated(syringe, true);
        operator.level().playSound(null, target.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.8F, 0.9F);
        operator.displayClientMessage(
                Component.translatable("message.fib_mod.genetics.blood_drawn", target.getDisplayName())
                        .withStyle(ChatFormatting.RED), true);
    }

    private static void injectInto(Player operator, LivingEntity target, ItemStack syringe) {
        ItemStack sample = getLoadedSampleStack(syringe);
        if (sample.isEmpty()) {
            return;
        }

        IGeneData data = GeneDataProvider.get(target).orElse(null);
        if (data == null) {
            return;
        }

        List<ResourceLocation> genes = GeneSampleItem.getGenes(sample);
        int purity = GeneSampleItem.getPurity(sample);
        boolean contaminated = isContaminated(syringe);

        int applied = 0;
        int upgraded = 0;
        int skippedPrereq = 0;
        int skippedHost = 0;
        float addedRejection = 0.0F;

        for (ResourceLocation geneId : genes) {
            GeneDefinition def = GeneRegistry.get(geneId);
            if (def == null) {
                continue;
            }
            if (!def.getHostFilter().allows(target)) {
                skippedHost++;
                continue;
            }
            boolean prereqOk = true;
            for (ResourceLocation req : def.getRequiresGenes()) {
                if (!data.hasExpressedGene(req)) {
                    prereqOk = false;
                    break;
                }
            }
            if (!prereqOk) {
                skippedPrereq++;
                continue;
            }

            boolean alreadyHas = data.hasExpressedGene(geneId);
            if (data.addOrUpgradeGene(geneId)) {
                if (alreadyHas) {
                    upgraded++;
                } else {
                    applied++;
                }
                float perGeneRej = ((100 - purity) * 0.28F + 6.0F) * (alreadyHas ? 0.5F : 1.0F);
                addedRejection += perGeneRej;
            }
        }

        if (contaminated) {
            addedRejection += 18.0F;
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 1));
            operator.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.syringe_contaminated_warn")
                            .withStyle(ChatFormatting.RED), false);
        }

        data.addRejection(addedRejection);
        clearSample(syringe);
        setContaminated(syringe, true);

        GeneRuntimeHandler.refreshAttributes(target);
        GeneRuntimeHandler.syncToClient(target);

        target.level().playSound(null, target.blockPosition(), SoundEvents.HONEY_DRINK, SoundSource.PLAYERS, 0.7F, 1.4F);
        operator.displayClientMessage(
                Component.translatable("message.fib_mod.genetics.inject_result",
                        applied, upgraded, String.format("%.1f", addedRejection))
                        .withStyle(applied + upgraded > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);

        if (skippedPrereq > 0) {
            operator.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.inject_missing_prereq", skippedPrereq)
                            .withStyle(ChatFormatting.GOLD), false);
        }
        if (skippedHost > 0) {
            operator.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.inject_host_mismatch", skippedHost)
                            .withStyle(ChatFormatting.GOLD), false);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (isContaminated(stack)) {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_syringe.contaminated")
                    .withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_syringe.sterile")
                    .withStyle(ChatFormatting.AQUA));
        }

        if (hasLoadedSample(stack)) {
            ItemStack sample = getLoadedSampleStack(stack);
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_syringe.loaded",
                    GeneSampleItem.getPurity(sample)).withStyle(ChatFormatting.GREEN));
            sample.getItem().appendHoverText(sample, level, tooltip, flag);
        } else {
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_syringe.empty")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.fib_mod.gene_syringe.draw_blood_hint")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        }
    }
}
