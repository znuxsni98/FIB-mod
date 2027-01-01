package com.fib.fib.genetics;

import com.fib.fib.Config;
import com.fib.fib.FIBMod;
import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.GeneSlot;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;
import java.util.List;

/**
 * 基因工程调试与管理命令：
 * <ul>
 *   <li>{@code /fibgene list|add|remove|clear|rejection|sample|skill|darwinkill}</li>
 *   <li>{@code /darwinkill <targets>}（受 {@code config/fib_mod-common.toml} 中 {@code enableForceKillCommand} 开关控制）</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GeneDebugCommands {

    private GeneDebugCommands() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        // 顶层快捷指令：/darwinkill <targets>
        event.getDispatcher().register(Commands.literal("darwinkill")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("targets", EntityArgument.entities())
                        .executes(ctx -> executeDarwinKill(ctx.getSource(), EntityArgument.getEntities(ctx, "targets")))));

        event.getDispatcher().register(Commands.literal("fibgene")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("darwinkill")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .executes(ctx -> executeDarwinKill(ctx.getSource(), EntityArgument.getEntities(ctx, "targets")))))
                .then(Commands.literal("list")
                        .executes(ctx -> listGenes(ctx.getSource().getPlayerOrException(), ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> listGenes(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "target")))))
                .then(Commands.literal("add")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("gene", ResourceLocationArgument.id())
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            ResourceLocation geneId = ResourceLocationArgument.getId(ctx, "gene");
                                            GeneDefinition def = GeneRegistry.get(geneId);
                                            if (def == null) {
                                                ctx.getSource().sendFailure(Component.literal("Unknown gene: " + geneId));
                                                return 0;
                                            }
                                            GeneDataProvider.get(target).ifPresent(data -> {
                                                data.addOrUpgradeGene(geneId);
                                                GeneRuntimeHandler.refreshAttributes(target);
                                                GeneRuntimeHandler.syncToClient(target);
                                            });
                                            ctx.getSource().sendSuccess(() -> Component.literal("Added/upgraded gene " + geneId + " on " + target.getName().getString()), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("gene", ResourceLocationArgument.id())
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            ResourceLocation geneId = ResourceLocationArgument.getId(ctx, "gene");
                                            GeneDataProvider.get(target).ifPresent(data -> {
                                                data.removeGene(geneId);
                                                GeneRuntimeHandler.refreshAttributes(target);
                                                GeneRuntimeHandler.syncToClient(target);
                                            });
                                            ctx.getSource().sendSuccess(() -> Component.literal("Removed gene " + geneId + " from " + target.getName().getString()), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    GeneDataProvider.get(target).ifPresent(data -> {
                                        data.clearGenes();
                                        data.setRejection(0.0F);
                                        GeneRuntimeHandler.refreshAttributes(target);
                                        GeneRuntimeHandler.syncToClient(target);
                                    });
                                    ctx.getSource().sendSuccess(() -> Component.literal("Cleared all genes on " + target.getName().getString()), true);
                                    return 1;
                                })))
                .then(Commands.literal("rejection")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0F, 100.0F))
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            float val = FloatArgumentType.getFloat(ctx, "value");
                                            GeneDataProvider.get(target).ifPresent(data -> {
                                                data.setRejection(val);
                                                GeneRuntimeHandler.syncToClient(target);
                                            });
                                            ctx.getSource().sendSuccess(() -> Component.literal("Set rejection=" + val + " on " + target.getName().getString()), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("sample")
                        .then(Commands.argument("gene", ResourceLocationArgument.id())
                                .executes(ctx -> giveSample(ctx.getSource().getPlayerOrException(), ResourceLocationArgument.getId(ctx, "gene"), 100))
                                .then(Commands.argument("purity", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> giveSample(ctx.getSource().getPlayerOrException(),
                                                ResourceLocationArgument.getId(ctx, "gene"),
                                                IntegerArgumentType.getInteger(ctx, "purity"))))))
                .then(Commands.literal("skill")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return GeneRuntimeHandler.triggerActiveSkill(player) ? 1 : 0;
                        })));
    }

    private static int executeDarwinKill(CommandSourceStack source, Collection<? extends Entity> targets) {
        if (!Config.DARWIN_ENABLE_FORCE_KILL_COMMAND.get()) {
            source.sendFailure(Component.literal("达尔文强制处决指令已在配置中关闭（config/fib_mod-common.toml -> enableForceKillCommand = false）。"));
            return 0;
        }
        int killed = 0;
        for (Entity entity : targets) {
            if (entity instanceof LivingEntity living && DarwinAdaptationHandler.forceKillDarwinEntity(living)) {
                killed++;
            }
        }
        if (killed <= 0) {
            source.sendFailure(Component.literal("选中的目标中没有携带达尔文基因的存活生物。"));
            return 0;
        }
        final int finalKilled = killed;
        source.sendSuccess(() -> Component.literal("已穿透达尔文免疫并处决 " + finalKilled + " 个携带达尔文基因的生物。")
                .withStyle(ChatFormatting.GOLD), true);
        return finalKilled;
    }

    private static int listGenes(ServerPlayer viewer, ServerPlayer target) {
        GeneDataProvider.get(target).ifPresent(data -> {
            viewer.sendSystemMessage(Component.literal(
                    "[FIBGene] " + target.getName().getString()
                            + " | 槽位: " + data.getSlots().size() + "/6"
                            + " | 代谢: " + data.getTotalMetabolismCost() + "/" + data.getMetabolismBudget()
                            + " | 排异: " + String.format("%.1f", data.getRejection()) + "%")
                    .withStyle(ChatFormatting.AQUA));
            for (GeneSlot slot : data.getSlots()) {
                String zygosity = slot.isHomozygous() ? " [AA 纯合 1.35×]" : " [Aa 杂合]";
                viewer.sendSystemMessage(Component.literal("  - " + slot.getDominant() + zygosity)
                        .withStyle(slot.isHomozygous() ? ChatFormatting.GOLD : ChatFormatting.GREEN));
            }
        });
        return 1;
    }

    private static int giveSample(ServerPlayer player, ResourceLocation geneId, int purity) {
        if (GeneRegistry.get(geneId) == null) {
            player.sendSystemMessage(Component.literal("Unknown gene: " + geneId).withStyle(ChatFormatting.RED));
            return 0;
        }
        ItemStack stack = GeneSampleItem.createSample(List.of(geneId), purity, 100, true, null);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        return 1;
    }
}
