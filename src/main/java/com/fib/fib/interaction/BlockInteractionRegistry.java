package com.fib.fib.interaction;

import com.fib.fib.FIBMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 方块交互规则注册与热重载监听器。
 *
 * <p>服务端从 {@code data/<namespace>/block_interactions/*.json} 加载规则，
 * 并通过 {@code SyncBlockInteractionsS2CPacket} 同步到客户端缓存。</p>
 */
public class BlockInteractionRegistry extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final BlockInteractionRegistry INSTANCE = new BlockInteractionRegistry();

    private volatile Map<ResourceLocation, BlockInteractionRule> serverRules = Collections.emptyMap();
    private volatile List<BlockInteractionRule> serverSorted = Collections.emptyList();

    private volatile Map<ResourceLocation, BlockInteractionRule> clientRules = Collections.emptyMap();
    private volatile List<BlockInteractionRule> clientSorted = Collections.emptyList();

    private BlockInteractionRegistry() {
        super(GSON, "block_interactions");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> entries,
                         ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, BlockInteractionRule> loaded = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : entries.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement el = entry.getValue();
            if (!el.isJsonObject()) continue;
            try {
                BlockInteractionRule rule = BlockInteractionRule.fromJson(id, el.getAsJsonObject());
                if (!rule.blocks.isEmpty()) {
                    loaded.put(id, rule);
                }
            } catch (Exception e) {
                FIBMod.LOGGER.error("[BlockInteraction] 解析规则 {} 失败: {}", id, e.getMessage());
            }
        }
        List<BlockInteractionRule> sorted = new ArrayList<>(loaded.values());
        sorted.sort(Comparator.comparingInt((BlockInteractionRule r) -> r.priority).reversed()
                .thenComparing(r -> r.id.toString()));

        this.serverRules = Collections.unmodifiableMap(loaded);
        this.serverSorted = Collections.unmodifiableList(sorted);
        FIBMod.LOGGER.info("[BlockInteraction] 已加载 {} 条方块交互规则。", loaded.size());
    }

    public Collection<BlockInteractionRule> getServerRules() {
        return serverSorted;
    }

    public Collection<BlockInteractionRule> getClientRules() {
        return clientSorted;
    }

    public void setClientRules(List<BlockInteractionRule> rules) {
        Map<ResourceLocation, BlockInteractionRule> map = new LinkedHashMap<>();
        for (BlockInteractionRule rule : rules) {
            map.put(rule.id, rule);
        }
        List<BlockInteractionRule> sorted = new ArrayList<>(rules);
        sorted.sort(Comparator.comparingInt((BlockInteractionRule r) -> r.priority).reversed()
                .thenComparing(r -> r.id.toString()));
        this.clientRules = Collections.unmodifiableMap(map);
        this.clientSorted = Collections.unmodifiableList(sorted);
    }

    @Nullable
    public BlockInteractionRule getRule(boolean isClient, ResourceLocation id) {
        return (isClient ? clientRules : serverRules).get(id);
    }

    /**
     * 按优先级匹配当前方块与玩家状态对应的最佳规则。
     */
    @Nullable
    public BlockInteractionRule findMatchingRule(Level level, BlockPos pos, BlockState state,
                                                 Player player, ItemStack heldItem) {
        List<BlockInteractionRule> list = level.isClientSide ? clientSorted : serverSorted;
        for (BlockInteractionRule rule : list) {
            if (rule.requireSneak && !player.isShiftKeyDown()) continue;
            if (!rule.matchesBlock(state)) continue;
            if (!rule.matchesTool(heldItem)) continue;
            if (rule.onlyIfEmpty && !isContainerEmpty(level, pos)) continue;
            return rule;
        }
        return null;
    }

    /**
     * 校验容器方块（原版 {@link Container} 或 Forge {@code ITEM_HANDLER}）是否已完全掏空。
     * 客户端若没有同步容器内容，仅作宽松放行，由服务端最终裁决。
     */
    public static boolean isContainerEmpty(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return true;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return true;
        if (be instanceof Container container) {
            return container.isEmpty();
        }
        var cap = be.getCapability(ForgeCapabilities.ITEM_HANDLER);
        if (cap.isPresent()) {
            IItemHandler handler = cap.orElse(null);
            if (handler != null) {
                for (int i = 0; i < handler.getSlots(); i++) {
                    if (!handler.getStackInSlot(i).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
