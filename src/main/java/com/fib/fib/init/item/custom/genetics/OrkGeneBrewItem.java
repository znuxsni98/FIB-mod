package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 绿皮黑科技基因乱炖（Create 机械动力搅拌器快捷路线产物）：
 * <ul>
 *   <li>无需测序仪与注射器，开盖即饮；</li>
 *   <li>直接从常规基因池（严格排除达尔文原型基因）随机塞入 1~2 条正面/共生基因；</li>
 *   <li>绿皮代价：立即增加 18~24 点排异值，并有 35% 概率混入 1 条随机负面缺陷基因；</li>
 *   <li>狂暴版（{@code rampage=true}）额外触发 15 秒力量 II + 抗性 I + 反胃的「俺寻思这能行」上头状态。</li>
 * </ul>
 */
public class OrkGeneBrewItem extends Item {

    private final boolean rampage;

    public OrkGeneBrewItem(Properties properties, boolean rampage) {
        super(properties);
        this.rampage = rampage;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 24;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide) {
            RandomSource rand = entity.getRandom();
            List<ResourceLocation> positivePool = new ArrayList<>();
            List<ResourceLocation> negativePool = new ArrayList<>();

            for (GeneDefinition def : GeneRegistry.all()) {
                ResourceLocation id = def.getId();
                if ("archetype_darwin".equals(id.getPath())) {
                    continue;
                }
                if (def.getKind() == GeneKind.NEGATIVE) {
                    negativePool.add(id);
                } else {
                    positivePool.add(id);
                }
            }

            GeneDataProvider.get(entity).ifPresent(data -> {
                int grants = rampage ? (1 + rand.nextInt(2)) : 1;
                List<Component> gainedNames = new ArrayList<>();

                for (int i = 0; i < grants && !positivePool.isEmpty(); i++) {
                    ResourceLocation chosen = positivePool.get(rand.nextInt(positivePool.size()));
                    data.addOrUpgradeGene(chosen);
                    gainedNames.add(Component.translatable("gene." + chosen.getNamespace() + "." + chosen.getPath()));
                }

                // 35% 概率混入 1 条随机负面缺陷基因
                boolean gotDefect = false;
                if (!negativePool.isEmpty() && rand.nextFloat() < 0.35F) {
                    ResourceLocation defect = negativePool.get(rand.nextInt(negativePool.size()));
                    data.addOrUpgradeGene(defect);
                    gotDefect = true;
                }

                data.addRejection(rampage ? 24.0F : 18.0F);
                GeneRuntimeHandler.refreshAttributes(entity);
                GeneRuntimeHandler.syncToClient(entity);

                if (rampage) {
                    entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 300, 1));
                    entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 300, 0));
                    entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0));
                }

                level.playSound(null, entity.blockPosition(), SoundEvents.GENERIC_DRINK,
                        SoundSource.PLAYERS, 1.0F, rampage ? 0.72F : 0.9F);

                if (entity instanceof ServerPlayer sp && !gainedNames.isEmpty()) {
                    String msgKey = rampage
                            ? "message.fib_mod.genetics.ork_waaagh_drink"
                            : (gotDefect ? "message.fib_mod.genetics.ork_slurry_defect" : "message.fib_mod.genetics.ork_slurry_drink");
                    sp.displayClientMessage(
                            Component.translatable(msgKey, gainedNames.get(0))
                                    .withStyle(rampage ? ChatFormatting.RED : (gotDefect ? ChatFormatting.YELLOW : ChatFormatting.GREEN)),
                            false);
                }
            });
        }

        if (!(entity instanceof Player p) || !p.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(
                rampage ? "tooltip.fib_mod.ork_waaagh_mutagen" : "tooltip.fib_mod.ork_gene_slurry")
                .withStyle(rampage ? ChatFormatting.RED : ChatFormatting.GREEN));
        tooltip.add(Component.translatable("tooltip.fib_mod.ork_gene.warning")
                .withStyle(ChatFormatting.YELLOW));
    }
}
