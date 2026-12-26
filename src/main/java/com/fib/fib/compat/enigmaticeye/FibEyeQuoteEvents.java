package com.fib.fib.compat.enigmaticeye;

import com.fib.fib.FIBMod;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.Map;

/**
 * 莫测之眼语音触发事件与测试指令（全部在服务端判定并发送 EnigmaticLegacy {@code PacketPlayQuote}）。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FibEyeQuoteEvents {

    private static final Map<ResourceLocation, String> ADVANCEMENT_QUOTES = Map.ofEntries(
            Map.entry(new ResourceLocation("majruszsdifficulty", "bleeding"), "eye_03_bleeding"),
            Map.entry(new ResourceLocation("legendarysurvivaloverhaul", "main/get_a_thermometer"), "eye_04_temp"),
            Map.entry(new ResourceLocation("spore", "inf_mobs"), "eye_07_inf_mobs"),
            Map.entry(new ResourceLocation("create", "brass_casing"), "eye_10_brass"),
            Map.entry(new ResourceLocation("biomancy", "biomancy/cradle"), "eye_11_cradle"),
            Map.entry(new ResourceLocation("fib", "lost_in_flesh_abyss"), "eye_15_flesh_hijack"),
            Map.entry(new ResourceLocation("spore", "matriarch"), "eye_19b_matriarch"),
            Map.entry(new ResourceLocation("goety_revelation", "kill_apollyon"), "eye_21_apollyon_pre")
    );

    private static final Map<ResourceLocation, String> DIMENSION_QUOTES = Map.of(
            new ResourceLocation("fib_dimensions", "frozen_land_dimension"), "eye_14_frozen_city",
            new ResourceLocation("fib_dimensions", "flesh_wasteland_deep"), "eye_16_deep_flesh",
            new ResourceLocation("fib_dimensions", "end_threshold"), "eye_19_end_threshold"
    );

    private static final Map<ResourceLocation, String> INVENTORY_ITEM_QUOTES = Map.of(
            new ResourceLocation("legendarysurvivaloverhaul", "medkit"), "eye_05_medkit",
            new ResourceLocation("fib", "soul_research_scroll"), "eye_12_soul_scroll",
            new ResourceLocation("lsobodymod", "bionic_interface_node"), "eye_13_bionic",
            new ResourceLocation("fib", "fungified_potion"), "eye_17_fungified",
            new ResourceLocation("fib", "consciousness_takeover_scroll"), "eye_18_takeover"
    );

    private static final ResourceLocation GAS_MASK_ID = new ResourceLocation("spore", "gas_mask");

    private FibEyeQuoteEvents() {
    }

    @SubscribeEvent
    public static void onAdvancementEarn(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        String quoteId = ADVANCEMENT_QUOTES.get(event.getAdvancement().getId());
        if (quoteId != null) {
            FibEyeQuotes.play(player, quoteId);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        String quoteId = DIMENSION_QUOTES.get(event.getTo().location());
        if (quoteId != null) {
            FibEyeQuotes.play(player, quoteId);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        FibEyeQuotes.play(player, "eye_06_first_death", 40, true);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) return;
        if (!(event.player instanceof ServerPlayer player)) return;
        if (player.tickCount % 20 != 0) return;
        if (!FibEyeQuotes.isWearingEye(player)) return;

        // 1. 检测背包内关键道具首次获得
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id == null) continue;
            String quoteId = INVENTORY_ITEM_QUOTES.get(id);
            if (quoteId != null && !FibEyeQuotes.hasPlayed(player, quoteId)) {
                FibEyeQuotes.play(player, quoteId, 0, false);
            }
        }

        // 2. 检测首次佩戴防毒面具（头盔槽或 Curios 槽）
        if (!FibEyeQuotes.hasPlayed(player, "eye_08_gas_mask") && isWearingGasMask(player)) {
            FibEyeQuotes.play(player, "eye_08_gas_mask", 0, false);
        }
    }

    private static boolean isWearingGasMask(ServerPlayer player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && GAS_MASK_ID.equals(ForgeRegistries.ITEMS.getKey(head.getItem()))) {
            return true;
        }
        try {
            return CuriosApi.getCuriosInventory(player)
                    .map(curios -> !curios.findCurios(stack ->
                            GAS_MASK_ID.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))).isEmpty())
                    .orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fib_eye_quote")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("play")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FibEyeQuotes.getQuoteIds(), builder))
                                        .executes(ctx -> executePlay(
                                                EntityArgument.getPlayer(ctx, "target"),
                                                StringArgumentType.getString(ctx, "id"),
                                                0,
                                                false))
                                        .then(Commands.argument("delay", IntegerArgumentType.integer(0, 6000))
                                                .executes(ctx -> executePlay(
                                                        EntityArgument.getPlayer(ctx, "target"),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        IntegerArgumentType.getInteger(ctx, "delay"),
                                                        false))))))
                .then(Commands.literal("force")
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FibEyeQuotes.getQuoteIds(), builder))
                                        .executes(ctx -> executePlay(
                                                EntityArgument.getPlayer(ctx, "target"),
                                                StringArgumentType.getString(ctx, "id"),
                                                0,
                                                true))
                                        .then(Commands.argument("delay", IntegerArgumentType.integer(0, 6000))
                                                .executes(ctx -> executePlay(
                                                        EntityArgument.getPlayer(ctx, "target"),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        IntegerArgumentType.getInteger(ctx, "delay"),
                                                        true))))))
                .then(Commands.literal("reset")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                    FibEyeQuotes.resetPlayed(target);
                                    ctx.getSource().sendSuccess(() -> Component.literal("Reset eye quotes for " + target.getGameProfile().getName()), false);
                                    return 1;
                                }))));
    }

    private static int executePlay(ServerPlayer target, String id, int delay, boolean force) {
        if (!FibEyeQuotes.isValidQuoteId(id)) return 0;
        boolean ok = force
                ? FibEyeQuotes.playForce(target, id, delay)
                : FibEyeQuotes.play(target, id, delay, false);
        return ok ? 1 : 0;
    }
}
