package com.fib.fib.interaction;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 单条数据驱动方块交互规则（对应 {@code data/<ns>/block_interactions/*.json}）。
 *
 * <p>服务端加载后通过 {@code SyncBlockInteractionsS2CPacket} 同步给客户端，
 * 供客户端按住交互预测、准星进度环、playerAnimator 动画及 JEI 配方页共用。</p>
 */
public class BlockInteractionRule {

    public enum BlockAction {
        DESTROY,
        REPLACE,
        KEEP;

        public static BlockAction fromString(String s, BlockAction fallback) {
            if (s == null) return fallback;
            return switch (s.toLowerCase()) {
                case "destroy" -> DESTROY;
                case "replace" -> REPLACE;
                case "keep", "none" -> KEEP;
                default -> fallback;
            };
        }
    }

    public enum ParticleStyle {
        BLOCK,
        SPARK,
        BLOOD,
        SPORE,
        FROST,
        SMOKE;

        public static ParticleStyle fromString(String s) {
            if (s == null) return BLOCK;
            return switch (s.toLowerCase()) {
                case "spark" -> SPARK;
                case "blood" -> BLOOD;
                case "spore" -> SPORE;
                case "frost" -> FROST;
                case "smoke" -> SMOKE;
                default -> BLOCK;
            };
        }
    }

    public record EffectEntry(ResourceLocation effectId, int duration, int amplifier, float chance) {
        public void toNetwork(FriendlyByteBuf buf) {
            buf.writeResourceLocation(effectId);
            buf.writeVarInt(duration);
            buf.writeVarInt(amplifier);
            buf.writeFloat(chance);
        }

        public static EffectEntry fromNetwork(FriendlyByteBuf buf) {
            return new EffectEntry(
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readFloat()
            );
        }

        @Nullable
        public MobEffect resolveEffect() {
            return ForgeRegistries.MOB_EFFECTS.getValue(effectId);
        }
    }

    public final ResourceLocation id;
    /** 支持精确方块 ID（如 {@code spore:remains}）或 {@code #tag}（如 {@code #fib_mod:corpses}）。 */
    public final List<String> blocks;
    @Nullable
    public final ResourceLocation toolTag;
    public final List<ResourceLocation> toolItems;
    /** 为 true 时允许徒手或任意未匹配更高优先级规则的手持物品触发（如翻找/摸索）。 */
    public final boolean matchAnyItem;
    public final boolean requireEmptyHand;
    public final int priority;
    public final int durationTicks;
    public final int cooldownTicks;
    public final boolean requireSneak;
    public final boolean onlyIfEmpty;
    public final float successChance;
    public final int durabilityCost;
    public final boolean consumeItem;
    public final double slownessFactor;

    public final BlockAction resultAction;
    @Nullable
    public final ResourceLocation replaceWith;
    public final BlockAction failAction;
    @Nullable
    public final ResourceLocation failReplaceWith;

    @Nullable
    public final ResourceLocation lootTable;
    @Nullable
    public final ResourceLocation failLootTable;
    public final float failDamage;
    public final List<EffectEntry> failEffects;

    @Nullable
    public final ResourceLocation animation;
    public final String actionLabel;
    public final int ringColor;
    public final ParticleStyle particle;

    @Nullable
    public final ResourceLocation progressSound;
    public final int progressSoundInterval;
    @Nullable
    public final ResourceLocation completeSound;
    @Nullable
    public final ResourceLocation failSound;

    public final List<ResourceLocation> jeiPreviewItems;

    public BlockInteractionRule(
            ResourceLocation id,
            List<String> blocks,
            @Nullable ResourceLocation toolTag,
            List<ResourceLocation> toolItems,
            boolean matchAnyItem,
            boolean requireEmptyHand,
            int priority,
            int durationTicks,
            int cooldownTicks,
            boolean requireSneak,
            boolean onlyIfEmpty,
            float successChance,
            int durabilityCost,
            boolean consumeItem,
            double slownessFactor,
            BlockAction resultAction,
            @Nullable ResourceLocation replaceWith,
            BlockAction failAction,
            @Nullable ResourceLocation failReplaceWith,
            @Nullable ResourceLocation lootTable,
            @Nullable ResourceLocation failLootTable,
            float failDamage,
            List<EffectEntry> failEffects,
            @Nullable ResourceLocation animation,
            String actionLabel,
            int ringColor,
            ParticleStyle particle,
            @Nullable ResourceLocation progressSound,
            int progressSoundInterval,
            @Nullable ResourceLocation completeSound,
            @Nullable ResourceLocation failSound,
            List<ResourceLocation> jeiPreviewItems
    ) {
        this.id = id;
        this.blocks = blocks;
        this.toolTag = toolTag;
        this.toolItems = toolItems;
        this.matchAnyItem = matchAnyItem;
        this.requireEmptyHand = requireEmptyHand;
        this.priority = priority;
        this.durationTicks = Math.max(5, durationTicks);
        this.cooldownTicks = Math.max(0, cooldownTicks);
        this.requireSneak = requireSneak;
        this.onlyIfEmpty = onlyIfEmpty;
        this.successChance = Math.max(0.0F, Math.min(1.0F, successChance));
        this.durabilityCost = Math.max(0, durabilityCost);
        this.consumeItem = consumeItem;
        this.slownessFactor = slownessFactor;
        this.resultAction = resultAction;
        this.replaceWith = replaceWith;
        this.failAction = failAction;
        this.failReplaceWith = failReplaceWith;
        this.lootTable = lootTable;
        this.failLootTable = failLootTable;
        this.failDamage = Math.max(0.0F, failDamage);
        this.failEffects = failEffects;
        this.animation = animation;
        this.actionLabel = actionLabel;
        this.ringColor = ringColor;
        this.particle = particle;
        this.progressSound = progressSound;
        this.progressSoundInterval = Math.max(4, progressSoundInterval);
        this.completeSound = completeSound;
        this.failSound = failSound;
        this.jeiPreviewItems = jeiPreviewItems;
    }

    public boolean matchesBlock(BlockState state) {
        ResourceLocation blockKey = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (blockKey == null) return false;
        String keyStr = blockKey.toString();
        for (String entry : blocks) {
            if (entry.startsWith("#")) {
                ResourceLocation tagLoc = ResourceLocation.tryParse(entry.substring(1));
                if (tagLoc != null) {
                    TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagLoc);
                    if (state.is(tagKey)) return true;
                }
            } else if (entry.equals(keyStr)) {
                return true;
            }
        }
        return false;
    }

    public boolean matchesTool(ItemStack stack) {
        if (requireEmptyHand) {
            return stack.isEmpty();
        }
        if (toolTag != null) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, toolTag);
            if (!stack.isEmpty() && stack.is(tagKey)) {
                return true;
            }
        }
        if (!toolItems.isEmpty() && !stack.isEmpty()) {
            ResourceLocation itemKey = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemKey != null && toolItems.contains(itemKey)) {
                return true;
            }
        }
        return matchAnyItem;
    }

    /** 返回当前游戏中真实存在的目标方块列表（供 JEI 使用）。 */
    public List<Block> resolveTargetBlocks() {
        List<Block> resolved = new ArrayList<>();
        for (String entry : blocks) {
            if (entry.startsWith("#")) {
                ResourceLocation tagLoc = ResourceLocation.tryParse(entry.substring(1));
                if (tagLoc != null) {
                    TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagLoc);
                    var manager = ForgeRegistries.BLOCKS.tags();
                    if (manager != null) {
                        for (Block b : manager.getTag(tagKey)) {
                            if (!resolved.contains(b)) resolved.add(b);
                        }
                    }
                }
            } else {
                ResourceLocation loc = ResourceLocation.tryParse(entry);
                if (loc != null && ForgeRegistries.BLOCKS.containsKey(loc)) {
                    Block b = ForgeRegistries.BLOCKS.getValue(loc);
                    if (b != null && !resolved.contains(b)) resolved.add(b);
                }
            }
        }
        return resolved;
    }

    /** 返回当前游戏中真实存在的工具物品列表（供 JEI 使用）。 */
    public List<ItemStack> resolveToolStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        if (toolTag != null) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, toolTag);
            var manager = ForgeRegistries.ITEMS.tags();
            if (manager != null) {
                for (Item item : manager.getTag(tagKey)) {
                    stacks.add(new ItemStack(item));
                }
            }
        }
        for (ResourceLocation loc : toolItems) {
            if (ForgeRegistries.ITEMS.containsKey(loc)) {
                Item item = ForgeRegistries.ITEMS.getValue(loc);
                if (item != null) stacks.add(new ItemStack(item));
            }
        }
        return stacks;
    }

    public static BlockInteractionRule fromJson(ResourceLocation id, JsonObject json) {
        List<String> blocks = new ArrayList<>();
        if (json.has("blocks") && json.get("blocks").isJsonArray()) {
            for (JsonElement el : json.getAsJsonArray("blocks")) {
                if (el.isJsonPrimitive()) blocks.add(el.getAsString());
            }
        } else if (json.has("block")) {
            blocks.add(GsonHelper.getAsString(json, "block"));
        }

        ResourceLocation toolTag = optLoc(json, "tool_tag");
        List<ResourceLocation> toolItems = new ArrayList<>();
        if (json.has("tool_items") && json.get("tool_items").isJsonArray()) {
            for (JsonElement el : json.getAsJsonArray("tool_items")) {
                ResourceLocation loc = ResourceLocation.tryParse(el.getAsString());
                if (loc != null) toolItems.add(loc);
            }
        }

        boolean matchAnyItem = GsonHelper.getAsBoolean(json, "match_any_item", false);
        boolean requireEmptyHand = GsonHelper.getAsBoolean(json, "require_empty_hand", false);
        int priority = GsonHelper.getAsInt(json, "priority", toolTag != null || !toolItems.isEmpty() ? 10 : 0);
        int durationTicks = GsonHelper.getAsInt(json, "duration_ticks", 40);
        int cooldownTicks = GsonHelper.getAsInt(json, "cooldown_ticks", 10);
        boolean requireSneak = GsonHelper.getAsBoolean(json, "require_sneak", false);
        boolean onlyIfEmpty = GsonHelper.getAsBoolean(json, "only_if_empty", false);
        float successChance = GsonHelper.getAsFloat(json, "success_chance", 1.0F);
        int durabilityCost = GsonHelper.getAsInt(json, "durability_cost", 1);
        boolean consumeItem = GsonHelper.getAsBoolean(json, "consume_item", false);
        double slownessFactor = json.has("slowness_factor") ? json.get("slowness_factor").getAsDouble() : -0.45D;

        BlockAction resultAction = BlockAction.fromString(GsonHelper.getAsString(json, "result_action", "destroy"), BlockAction.DESTROY);
        ResourceLocation replaceWith = optLoc(json, "replace_with");
        BlockAction failAction = BlockAction.fromString(GsonHelper.getAsString(json, "fail_action", "keep"), BlockAction.KEEP);
        ResourceLocation failReplaceWith = optLoc(json, "fail_replace_with");

        ResourceLocation lootTable = optLoc(json, "loot_table");
        ResourceLocation failLootTable = optLoc(json, "fail_loot_table");
        float failDamage = GsonHelper.getAsFloat(json, "fail_damage", 0.0F);

        List<EffectEntry> failEffects = new ArrayList<>();
        if (json.has("fail_effects") && json.get("fail_effects").isJsonArray()) {
            JsonArray arr = json.getAsJsonArray("fail_effects");
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                ResourceLocation effLoc = optLoc(obj, "effect");
                if (effLoc == null) continue;
                int dur = GsonHelper.getAsInt(obj, "duration", 100);
                int amp = GsonHelper.getAsInt(obj, "amplifier", 0);
                float ch = GsonHelper.getAsFloat(obj, "chance", 1.0F);
                failEffects.add(new EffectEntry(effLoc, dur, amp, ch));
            }
        }

        ResourceLocation animation = optLoc(json, "animation");
        String actionLabel = GsonHelper.getAsString(json, "action_label", "fib_mod.interaction.action.default");
        int ringColor = parseColor(json, "ring_color", 0xFF55FF55);
        ParticleStyle particle = ParticleStyle.fromString(GsonHelper.getAsString(json, "particle", "block"));

        ResourceLocation progressSound = optLoc(json, "progress_sound");
        int progressSoundInterval = GsonHelper.getAsInt(json, "progress_sound_interval", 12);
        ResourceLocation completeSound = optLoc(json, "complete_sound");
        ResourceLocation failSound = optLoc(json, "fail_sound");

        List<ResourceLocation> jeiPreviewItems = new ArrayList<>();
        if (json.has("jei_preview_items") && json.get("jei_preview_items").isJsonArray()) {
            for (JsonElement el : json.getAsJsonArray("jei_preview_items")) {
                ResourceLocation loc = ResourceLocation.tryParse(el.getAsString());
                if (loc != null) jeiPreviewItems.add(loc);
            }
        }

        return new BlockInteractionRule(
                id, blocks, toolTag, toolItems, matchAnyItem, requireEmptyHand,
                priority, durationTicks, cooldownTicks, requireSneak, onlyIfEmpty,
                successChance, durabilityCost, consumeItem, slownessFactor,
                resultAction, replaceWith, failAction, failReplaceWith,
                lootTable, failLootTable, failDamage, failEffects,
                animation, actionLabel, ringColor, particle,
                progressSound, progressSoundInterval, completeSound, failSound,
                jeiPreviewItems
        );
    }

    public void toNetwork(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeVarInt(blocks.size());
        for (String b : blocks) buf.writeUtf(b);
        writeOptLoc(buf, toolTag);
        buf.writeVarInt(toolItems.size());
        for (ResourceLocation loc : toolItems) buf.writeResourceLocation(loc);
        buf.writeBoolean(matchAnyItem);
        buf.writeBoolean(requireEmptyHand);
        buf.writeVarInt(priority);
        buf.writeVarInt(durationTicks);
        buf.writeVarInt(cooldownTicks);
        buf.writeBoolean(requireSneak);
        buf.writeBoolean(onlyIfEmpty);
        buf.writeFloat(successChance);
        buf.writeVarInt(durabilityCost);
        buf.writeBoolean(consumeItem);
        buf.writeDouble(slownessFactor);
        buf.writeEnum(resultAction);
        writeOptLoc(buf, replaceWith);
        buf.writeEnum(failAction);
        writeOptLoc(buf, failReplaceWith);
        writeOptLoc(buf, lootTable);
        writeOptLoc(buf, failLootTable);
        buf.writeFloat(failDamage);
        buf.writeVarInt(failEffects.size());
        for (EffectEntry e : failEffects) e.toNetwork(buf);
        writeOptLoc(buf, animation);
        buf.writeUtf(actionLabel);
        buf.writeInt(ringColor);
        buf.writeEnum(particle);
        writeOptLoc(buf, progressSound);
        buf.writeVarInt(progressSoundInterval);
        writeOptLoc(buf, completeSound);
        writeOptLoc(buf, failSound);
        buf.writeVarInt(jeiPreviewItems.size());
        for (ResourceLocation loc : jeiPreviewItems) buf.writeResourceLocation(loc);
    }

    public static BlockInteractionRule fromNetwork(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        int blockCount = buf.readVarInt();
        List<String> blocks = new ArrayList<>(blockCount);
        for (int i = 0; i < blockCount; i++) blocks.add(buf.readUtf());
        ResourceLocation toolTag = readOptLoc(buf);
        int toolItemCount = buf.readVarInt();
        List<ResourceLocation> toolItems = new ArrayList<>(toolItemCount);
        for (int i = 0; i < toolItemCount; i++) toolItems.add(buf.readResourceLocation());
        boolean matchAnyItem = buf.readBoolean();
        boolean requireEmptyHand = buf.readBoolean();
        int priority = buf.readVarInt();
        int durationTicks = buf.readVarInt();
        int cooldownTicks = buf.readVarInt();
        boolean requireSneak = buf.readBoolean();
        boolean onlyIfEmpty = buf.readBoolean();
        float successChance = buf.readFloat();
        int durabilityCost = buf.readVarInt();
        boolean consumeItem = buf.readBoolean();
        double slownessFactor = buf.readDouble();
        BlockAction resultAction = buf.readEnum(BlockAction.class);
        ResourceLocation replaceWith = readOptLoc(buf);
        BlockAction failAction = buf.readEnum(BlockAction.class);
        ResourceLocation failReplaceWith = readOptLoc(buf);
        ResourceLocation lootTable = readOptLoc(buf);
        ResourceLocation failLootTable = readOptLoc(buf);
        float failDamage = buf.readFloat();
        int effectCount = buf.readVarInt();
        List<EffectEntry> failEffects = new ArrayList<>(effectCount);
        for (int i = 0; i < effectCount; i++) failEffects.add(EffectEntry.fromNetwork(buf));
        ResourceLocation animation = readOptLoc(buf);
        String actionLabel = buf.readUtf();
        int ringColor = buf.readInt();
        ParticleStyle particle = buf.readEnum(ParticleStyle.class);
        ResourceLocation progressSound = readOptLoc(buf);
        int progressSoundInterval = buf.readVarInt();
        ResourceLocation completeSound = readOptLoc(buf);
        ResourceLocation failSound = readOptLoc(buf);
        int previewCount = buf.readVarInt();
        List<ResourceLocation> jeiPreviewItems = new ArrayList<>(previewCount);
        for (int i = 0; i < previewCount; i++) jeiPreviewItems.add(buf.readResourceLocation());

        return new BlockInteractionRule(
                id, blocks, toolTag, toolItems, matchAnyItem, requireEmptyHand,
                priority, durationTicks, cooldownTicks, requireSneak, onlyIfEmpty,
                successChance, durabilityCost, consumeItem, slownessFactor,
                resultAction, replaceWith, failAction, failReplaceWith,
                lootTable, failLootTable, failDamage, failEffects,
                animation, actionLabel, ringColor, particle,
                progressSound, progressSoundInterval, completeSound, failSound,
                jeiPreviewItems
        );
    }

    @Nullable
    private static ResourceLocation optLoc(JsonObject json, String key) {
        if (!json.has(key) || json.get(key).isJsonNull()) return null;
        String s = json.get(key).getAsString();
        if (s.isEmpty()) return null;
        return ResourceLocation.tryParse(s);
    }

    private static int parseColor(JsonObject json, String key, int fallback) {
        if (!json.has(key)) return fallback;
        JsonElement el = json.get(key);
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return el.getAsInt();
        }
        String s = el.getAsString().trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        try {
            long val = Long.parseLong(s, 16);
            if (s.length() <= 6) val |= 0xFF000000L;
            return (int) val;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void writeOptLoc(FriendlyByteBuf buf, @Nullable ResourceLocation loc) {
        buf.writeBoolean(loc != null);
        if (loc != null) buf.writeResourceLocation(loc);
    }

    @Nullable
    private static ResourceLocation readOptLoc(FriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readResourceLocation() : null;
    }
}
