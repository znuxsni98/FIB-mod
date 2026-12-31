package com.fib.fib.init.item.custom.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import com.fib.fib.init.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 突变药剂 / 病毒反转药剂：
 * <ul>
 *   <li>无指定基因：饮用后触发随机突变（随机获得 1 条正面/共生基因 + 1 条纯负面基因，并增加 25% 排异）。</li>
 *   <li>携带指定基因（温控培养箱高温模式下反转生成）：右键向前方释放范围病毒气溶胶，强制向范围内生物植入该基因（可用于给敌人施加脆骨/畏光等负面基因）。</li>
 * </ul>
 */
public class MutagenPotionItem extends Item {

    public static final String TAG_VIRAL_GENE = "ViralGene";

    public MutagenPotionItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createViralAgent(ResourceLocation geneId) {
        ItemStack stack = new ItemStack(ModItems.MUTAGEN_POTION.get());
        stack.getOrCreateTag().putString(TAG_VIRAL_GENE, geneId.toString());
        return stack;
    }

    @Nullable
    public static ResourceLocation getViralGene(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_VIRAL_GENE)) {
            return null;
        }
        return ResourceLocation.tryParse(tag.getString(TAG_VIRAL_GENE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }

        ResourceLocation viral = getViralGene(stack);
        if (viral != null) {
            // 病毒反转气溶胶：向前方 4 格中心半径 3.5 格扩散感染
            GeneDefinition def = GeneRegistry.get(viral);
            Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(4.0D));
            AABB area = new AABB(center.x - 3.5, center.y - 2.5, center.z - 3.5,
                    center.x + 3.5, center.y + 2.5, center.z + 3.5);
            int affected = 0;
            if (def != null) {
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area)) {
                    if (target == player || !def.getHostFilter().allows(target)) {
                        continue;
                    }
                    IGeneData data = GeneDataProvider.get(target).orElse(null);
                    if (data != null && data.addOrUpgradeGene(viral)) {
                        data.addRejection(15.0F);
                        GeneRuntimeHandler.refreshAttributes(target);
                        GeneRuntimeHandler.syncToClient(target);
                        affected++;
                    }
                }
            }
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SNEEZE, center.x, center.y, center.z, 28, 1.5, 0.8, 1.5, 0.04);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.PLAYERS, 0.9F, 0.9F);
            player.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.viral_splash", affected)
                            .withStyle(ChatFormatting.DARK_GREEN), true);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack, false);
        }

        // 无指定基因：随机狂野突变
        IGeneData data = GeneDataProvider.get(player).orElse(null);
        if (data != null) {
            List<GeneDefinition> goodPool = new ArrayList<>();
            List<GeneDefinition> badPool = new ArrayList<>();
            for (GeneDefinition def : GeneRegistry.all()) {
                if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(def.getId())
                        || !def.getHostFilter().allows(player) || !def.getRequiresGenes().isEmpty()) {
                    continue;
                }
                if (def.getKind() == GeneKind.NEGATIVE) {
                    badPool.add(def);
                } else {
                    goodPool.add(def);
                }
            }
            int added = 0;
            if (!goodPool.isEmpty()) {
                GeneDefinition g = goodPool.get(level.random.nextInt(goodPool.size()));
                if (data.addOrUpgradeGene(g.getId())) added++;
            }
            if (!badPool.isEmpty()) {
                GeneDefinition b = badPool.get(level.random.nextInt(badPool.size()));
                if (data.addOrUpgradeGene(b.getId())) added++;
            }
            data.addRejection(25.0F);
            GeneRuntimeHandler.refreshAttributes(player);
            GeneRuntimeHandler.syncToClient(player);
            level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.9F, 0.7F);
            player.displayClientMessage(
                    Component.translatable("message.fib_mod.genetics.random_mutation", added)
                            .withStyle(ChatFormatting.LIGHT_PURPLE), false);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation viral = getViralGene(stack);
        if (viral != null) {
            GeneDefinition def = GeneRegistry.get(viral);
            Component name = def != null ? def.getDisplayName() : Component.literal(viral.toString());
            tooltip.add(Component.translatable("tooltip.fib_mod.mutagen_potion.viral", name)
                    .withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.fib_mod.mutagen_potion.viral_hint")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.fib_mod.mutagen_potion.random")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
