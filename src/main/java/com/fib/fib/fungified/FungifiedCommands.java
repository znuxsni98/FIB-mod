package com.fib.fib.fungified;

import com.fib.fib.FIBMod;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FungifiedCommands {

    private FungifiedCommands() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fungified_stage")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("set")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("value", IntegerArgumentType.integer(0, FungifiedStage.maxLevel()))
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            int val = IntegerArgumentType.getInteger(ctx, "value");
                                            FungifiedManager.setStage(target, val);
                                            target.displayClientMessage(Component.translatable("command.fungified.stage", target.getGameProfile().getName(), val), true);
                                            return 1;
                                        })))));

        event.getDispatcher().register(Commands.literal("fungified_biomass")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("set")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            int val = IntegerArgumentType.getInteger(ctx, "value");
                                            FungifiedManager.setBiomass(target, val);
                                            target.displayClientMessage(Component.translatable("command.fungified.biomass", target.getGameProfile().getName(), val), true);
                                            return 1;
                                        })))));

        event.getDispatcher().register(Commands.literal("fungified_evolution")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("set")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            int val = IntegerArgumentType.getInteger(ctx, "value");
                                            FungifiedManager.setEvolution(target, val);
                                            target.displayClientMessage(Component.translatable("command.fungified.evolution", target.getGameProfile().getName(), val), true);
                                            return 1;
                                        })))));

        event.getDispatcher().register(Commands.literal("fungified_stability")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("set")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0F, 100.0F))
                                        .executes(ctx -> {
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            float val = FloatArgumentType.getFloat(ctx, "value");
                                            FungifiedManager.setStability(target, val);
                                            return 1;
                                        })))));

        event.getDispatcher().register(Commands.literal("fungified_feral")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("target", EntityArgument.player())
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 600))
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                                    FungifiedManager.triggerFeral(target, ticks);
                                    return 1;
                                }))));
    }
}
