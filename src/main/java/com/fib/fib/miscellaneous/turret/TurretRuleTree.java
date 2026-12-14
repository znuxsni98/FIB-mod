package com.fib.fib.miscellaneous.turret;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 树形黑白名单核心数据模型、剪贴板序列化与双态校验引擎（v4 升级：支持最多 5 层组内建组）。
 *
 * <ul>
 *   <li>支持「根 → 1级组 → … → 5级组 → 个体」递归树形结构（最大深度 {@link #MAX_DEPTH} = 5）；</li>
 *   <li>支持黑名单/白名单紧贴档案标签页切换，黑名单条目带 {@code P1~P5} 优先级，白名单条目带 {@code P1~P3} 防误伤等级；</li>
 *   <li>校验规则：
 *     <ol>
 *       <li>{@link ValidationState#NOT_FOUND}：目标不存在（黄框 + 黑黄问题三角）；</li>
 *       <li>{@link ValidationState#CONFLICT}：同表重复或跨表冲突（红框 + 红白故障三角，后者自动禁用）；</li>
 *     </ol>
 *   </li>
 *   <li>每次修改后通过 {@link #projectToFlatSets} 同步到炮塔实体的扁平集合，保持战斗判定 O(1) 零 GC。</li>
 * </ul>
 */
public final class TurretRuleTree {

    public static final int MAX_DEPTH = 5;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public enum ListKind {
        BLACKLIST,
        WHITELIST
    }

    public enum MatchType {
        PLAYER("玩家"),
        MOD("模组"),
        NAME("名字"),
        ID("ID");

        public final String label;

        MatchType(String label) {
            this.label = label;
        }
    }

    public enum ValidationState {
        OK,
        NOT_FOUND,
        CONFLICT
    }

    public record RuleStats(int okCount, int conflictCount, int notFoundCount) {}

    public static final class RuleItem {
        public final UUID uuid;
        public MatchType matchType;
        public String pattern;
        /** 黑名单优先级 1..5（5 最高）；白名单防误伤等级 1..3（1=不攻击不避让, 2=尽量避让, 3=完全避让）。 */
        public int priority;
        public boolean enabled;
        public ValidationState state = ValidationState.OK;

        public RuleItem(UUID uuid, MatchType matchType, String pattern, int priority, boolean enabled) {
            this.uuid = uuid;
            this.matchType = matchType;
            this.pattern = pattern == null ? "" : pattern.trim();
            this.priority = Math.max(1, Math.min(5, priority));
            this.enabled = enabled;
        }

        public static RuleItem create(MatchType type, String pattern, int priority) {
            return new RuleItem(UUID.randomUUID(), type, pattern, priority, true);
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", this.uuid);
            t.putString("Type", this.matchType.name());
            t.putString("Pattern", this.pattern);
            t.putInt("Priority", this.priority);
            t.putBoolean("Enabled", this.enabled);
            t.putString("State", this.state.name());
            return t;
        }

        public static int clampPriority(ListKind kind, int p) {
            return kind == ListKind.WHITELIST
                    ? Math.max(1, Math.min(3, p))
                    : Math.max(1, Math.min(5, p));
        }

        public static RuleItem load(CompoundTag t) {
            return load(t, ListKind.BLACKLIST);
        }

        public static RuleItem load(CompoundTag t, ListKind kind) {
            UUID id = t.hasUUID("Id") ? t.getUUID("Id") : UUID.randomUUID();
            MatchType type = parseMatchType(t.getString("Type"));
            String pat = t.getString("Pattern");
            int defPrio = kind == ListKind.WHITELIST ? 2 : 3;
            int prio = t.contains("Priority") ? clampPriority(kind, t.getInt("Priority")) : defPrio;
            boolean en = !t.contains("Enabled") || t.getBoolean("Enabled");
            RuleItem item = new RuleItem(id, type, pat, prio, en);
            item.state = parseState(t.getString("State"));
            return item;
        }
    }

    public static final class RuleGroup {
        public final UUID uuid;
        public String name;
        public boolean expanded;
        public boolean enabled;
        /** v4：支持子项同时包含 RuleItem 与嵌套子 RuleGroup（最多 5 层）。 */
        public final List<RootNode> children = new ArrayList<>();
        public boolean hasFault;
        public boolean hasIssue;

        public RuleGroup(UUID uuid, String name, boolean expanded, boolean enabled) {
            this.uuid = uuid;
            this.name = (name == null || name.isBlank()) ? "新建分组" : name;
            this.expanded = expanded;
            this.enabled = enabled;
        }

        public static RuleGroup create(String name) {
            return new RuleGroup(UUID.randomUUID(), name, true, true);
        }

        public void recomputeBadges() {
            this.hasFault = false;
            this.hasIssue = false;
            for (RootNode child : this.children) {
                if (child.isGroup() && child.group != null) {
                    child.group.recomputeBadges();
                    this.hasFault |= child.group.hasFault;
                    this.hasIssue |= child.group.hasIssue;
                } else if (child.item != null) {
                    if (child.item.state == ValidationState.CONFLICT) {
                        this.hasFault = true;
                    } else if (child.item.state == ValidationState.NOT_FOUND) {
                        this.hasIssue = true;
                    }
                }
            }
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", this.uuid);
            t.putString("Name", this.name);
            t.putBoolean("Expanded", this.expanded);
            t.putBoolean("Enabled", this.enabled);
            t.put("ChildNodes", saveNodeList(this.children));
            return t;
        }

        public static RuleGroup load(CompoundTag t) {
            return load(t, ListKind.BLACKLIST);
        }

        public static RuleGroup load(CompoundTag t, ListKind kind) {
            UUID id = t.hasUUID("Id") ? t.getUUID("Id") : UUID.randomUUID();
            String name = t.getString("Name");
            boolean exp = !t.contains("Expanded") || t.getBoolean("Expanded");
            boolean en = !t.contains("Enabled") || t.getBoolean("Enabled");
            RuleGroup g = new RuleGroup(id, name, exp, en);
            if (t.contains("ChildNodes")) {
                loadNodeList(t.getList("ChildNodes", Tag.TAG_COMPOUND), g.children, kind);
            } else if (t.contains("Children")) {
                // 兼容 v3 旧格式
                ListTag oldList = t.getList("Children", Tag.TAG_COMPOUND);
                for (int i = 0; i < oldList.size(); i++) {
                    g.children.add(RootNode.ofItem(RuleItem.load(oldList.getCompound(i), kind)));
                }
            }
            g.recomputeBadges();
            return g;
        }
    }

    public static final class RootNode {
        @Nullable public RuleGroup group;
        @Nullable public RuleItem item;

        public static RootNode ofGroup(RuleGroup g) {
            RootNode n = new RootNode();
            n.group = g;
            return n;
        }

        public static RootNode ofItem(RuleItem i) {
            RootNode n = new RootNode();
            n.item = i;
            return n;
        }

        public boolean isGroup() {
            return this.group != null;
        }
    }

    public boolean blacklistRootEnabled = true;
    public boolean whitelistRootEnabled = true;
    public final List<RootNode> blacklistNodes = new ArrayList<>();
    public final List<RootNode> whitelistNodes = new ArrayList<>();

    public List<RootNode> nodesOf(ListKind kind) {
        return kind == ListKind.BLACKLIST ? this.blacklistNodes : this.whitelistNodes;
    }

    public boolean isRootEnabled(ListKind kind) {
        return kind == ListKind.BLACKLIST ? this.blacklistRootEnabled : this.whitelistRootEnabled;
    }

    public void setRootEnabled(ListKind kind, boolean v) {
        if (kind == ListKind.BLACKLIST) {
            this.blacklistRootEnabled = v;
        } else {
            this.whitelistRootEnabled = v;
        }
    }

    public RuleStats countStats(ListKind kind) {
        int[] counts = new int[3];
        countStatsRecursive(nodesOf(kind), counts);
        return new RuleStats(counts[0], counts[1], counts[2]);
    }

    private static void countStatsRecursive(List<RootNode> nodes, int[] counts) {
        for (RootNode n : nodes) {
            if (n.isGroup() && n.group != null) {
                countStatsRecursive(n.group.children, counts);
            } else if (n.item != null) {
                switch (n.item.state) {
                    case OK -> counts[0]++;
                    case CONFLICT -> counts[1]++;
                    case NOT_FOUND -> counts[2]++;
                }
            }
        }
    }

    // ==================================================================
    // 校验：目标不存在 (黄) + 规则冲突 (红, 后者禁用)
    // ==================================================================

    public void validateAll(boolean isServerSide) {
        Set<String> seenKeys = new HashSet<>();
        validateList(this.blacklistNodes, ListKind.BLACKLIST, seenKeys, isServerSide);
        validateList(this.whitelistNodes, ListKind.WHITELIST, seenKeys, isServerSide);
    }

    private static void validateList(List<RootNode> nodes, ListKind kind, Set<String> seenKeys, boolean isServerSide) {
        for (RootNode node : nodes) {
            if (node.isGroup() && node.group != null) {
                validateList(node.group.children, kind, seenKeys, isServerSide);
                node.group.recomputeBadges();
            } else if (node.item != null) {
                node.item.priority = RuleItem.clampPriority(kind, node.item.priority);
                validateSingle(node.item, seenKeys, isServerSide);
            }
        }
    }

    private static void validateSingle(RuleItem item, Set<String> seenKeys, boolean isServerSide) {
        String norm = item.pattern == null ? "" : item.pattern.trim().toLowerCase(Locale.ROOT);
        if (norm.isEmpty()) {
            item.state = ValidationState.NOT_FOUND;
            return;
        }
        String dedupKey = item.matchType.name() + "|" + norm;
        if (!seenKeys.add(dedupKey)) {
            item.state = ValidationState.CONFLICT;
            item.enabled = false;
            return;
        }
        if (!existsInGame(item.matchType, item.pattern.trim(), isServerSide)) {
            item.state = ValidationState.NOT_FOUND;
            return;
        }
        item.state = ValidationState.OK;
    }

    private static boolean existsInGame(MatchType type, String pattern, boolean isServerSide) {
        switch (type) {
            case ID -> {
                ResourceLocation rl = ResourceLocation.tryParse(pattern);
                return rl != null && ForgeRegistries.ENTITY_TYPES.containsKey(rl);
            }
            case MOD -> {
                return ModList.get().isLoaded(pattern.toLowerCase(Locale.ROOT));
            }
            case PLAYER -> {
                if (!isServerSide) return true;
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) return true;
                if (server.getPlayerList().getPlayerByName(pattern) != null) return true;
                GameProfileCache cache = server.getProfileCache();
                return cache != null && cache.get(pattern).isPresent();
            }
            case NAME -> {
                return !pattern.isBlank();
            }
        }
        return false;
    }

    // ==================================================================
    // 热路径投影
    // ==================================================================

    public void projectToFlatSets(
            Set<UUID> outPlayerBlacklist,
            Set<ResourceLocation> outEntityBlacklist,
            Set<ResourceLocation> outEntityWhitelist,
            @Nullable Map<ResourceLocation, Integer> outWhitelistPriority,
            @Nullable Set<String> outModBlacklist,
            @Nullable Set<String> outModWhitelist,
            @Nullable Set<String> outNameBlacklist,
            @Nullable Set<String> outNameWhitelist) {
        outPlayerBlacklist.clear();
        outEntityBlacklist.clear();
        outEntityWhitelist.clear();
        if (outWhitelistPriority != null) outWhitelistPriority.clear();
        if (outModBlacklist != null) outModBlacklist.clear();
        if (outModWhitelist != null) outModWhitelist.clear();
        if (outNameBlacklist != null) outNameBlacklist.clear();
        if (outNameWhitelist != null) outNameWhitelist.clear();

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();

        if (this.blacklistRootEnabled) {
            List<RuleItem> active = new ArrayList<>();
            collectActiveItems(this.blacklistNodes, active);
            for (RuleItem item : active) {
                applyProjectedItem(item, true, server,
                        outPlayerBlacklist, outEntityBlacklist, outEntityWhitelist,
                        outWhitelistPriority, outModBlacklist, outModWhitelist,
                        outNameBlacklist, outNameWhitelist);
            }
        }
        if (this.whitelistRootEnabled) {
            List<RuleItem> active = new ArrayList<>();
            collectActiveItems(this.whitelistNodes, active);
            for (RuleItem item : active) {
                applyProjectedItem(item, false, server,
                        outPlayerBlacklist, outEntityBlacklist, outEntityWhitelist,
                        outWhitelistPriority, outModBlacklist, outModWhitelist,
                        outNameBlacklist, outNameWhitelist);
            }
        }
    }

    private static void collectActiveItems(List<RootNode> nodes, List<RuleItem> out) {
        for (RootNode n : nodes) {
            if (n.isGroup() && n.group != null) {
                if (!n.group.enabled) continue;
                collectActiveItems(n.group.children, out);
            } else if (n.item != null && n.item.enabled && n.item.state == ValidationState.OK) {
                out.add(n.item);
            }
        }
    }

    private static void applyProjectedItem(
            RuleItem item, boolean isBlacklist, @Nullable MinecraftServer server,
            Set<UUID> playerBl, Set<ResourceLocation> entBl, Set<ResourceLocation> entWl,
            @Nullable Map<ResourceLocation, Integer> wlPrio,
            @Nullable Set<String> modBl, @Nullable Set<String> modWl,
            @Nullable Set<String> nameBl, @Nullable Set<String> nameWl) {
        switch (item.matchType) {
            case ID -> {
                ResourceLocation rl = ResourceLocation.tryParse(item.pattern);
                if (rl != null) {
                    if (isBlacklist) {
                        entBl.add(rl);
                    } else {
                        entWl.add(rl);
                        if (wlPrio != null) wlPrio.put(rl, item.priority);
                    }
                }
            }
            case MOD -> {
                String m = item.pattern.toLowerCase(Locale.ROOT);
                if (isBlacklist && modBl != null) modBl.add(m);
                if (!isBlacklist && modWl != null) modWl.add(m);
            }
            case NAME -> {
                if (isBlacklist && nameBl != null) nameBl.add(item.pattern);
                if (!isBlacklist && nameWl != null) nameWl.add(item.pattern);
            }
            case PLAYER -> {
                if (isBlacklist && server != null) {
                    var online = server.getPlayerList().getPlayerByName(item.pattern);
                    if (online != null) {
                        playerBl.add(online.getUUID());
                    } else if (server.getProfileCache() != null) {
                        server.getProfileCache().get(item.pattern)
                                .ifPresent(gp -> playerBl.add(gp.getId()));
                    }
                }
            }
        }
    }

    // ==================================================================
    // 5 层递归树操作：仅解散组 (^)、组内建组 (++)、剪贴板 JSON
    // ==================================================================

    public boolean dissolveGroup(ListKind kind, UUID groupId) {
        return dissolveGroupRecursive(nodesOf(kind), groupId);
    }

    private static boolean dissolveGroupRecursive(List<RootNode> nodes, UUID groupId) {
        for (int i = 0; i < nodes.size(); i++) {
            RootNode n = nodes.get(i);
            if (n.isGroup() && n.group != null) {
                if (n.group.uuid.equals(groupId)) {
                    List<RootNode> children = new ArrayList<>(n.group.children);
                    nodes.remove(i);
                    nodes.addAll(i, children);
                    return true;
                }
                if (dissolveGroupRecursive(n.group.children, groupId)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 在个体条目上点 (++)：若当前深度 < 5，则在原位新建组并纳入该个体。 */
    public boolean wrapItemInNewGroup(ListKind kind, UUID itemId, String groupName) {
        return wrapItemRecursive(nodesOf(kind), itemId, groupName, 0);
    }

    private static boolean wrapItemRecursive(List<RootNode> nodes, UUID itemId, String groupName, int currentDepth) {
        if (currentDepth >= MAX_DEPTH) return false;
        for (int i = 0; i < nodes.size(); i++) {
            RootNode n = nodes.get(i);
            if (n.isGroup() && n.group != null) {
                if (wrapItemRecursive(n.group.children, itemId, groupName, currentDepth + 1)) {
                    return true;
                }
            } else if (n.item != null && n.item.uuid.equals(itemId)) {
                RuleGroup g = RuleGroup.create(groupName);
                g.children.add(RootNode.ofItem(n.item));
                g.recomputeBadges();
                nodes.set(i, RootNode.ofGroup(g));
                return true;
            }
        }
        return false;
    }

    /** 在某一组内新建子组（不超过 MAX_DEPTH = 5）。 */
    public boolean addSubGroup(RuleGroup parentGroup, int parentDepth, String groupName) {
        if (parentDepth >= MAX_DEPTH) return false;
        parentGroup.children.add(RootNode.ofGroup(RuleGroup.create(groupName)));
        parentGroup.expanded = true;
        return true;
    }

    public String exportToClipboardJson(ListKind kind) {
        JsonObject root = new JsonObject();
        root.addProperty("format", "fib_turret_rules_v4");
        root.addProperty("kind", kind.name());
        JsonArray arr = new JsonArray();
        for (RootNode n : nodesOf(kind)) arr.add(serializeNode(n));
        root.add("nodes", arr);
        return GSON.toJson(root);
    }

    public static String exportGroupToJson(RuleGroup g) {
        JsonObject root = new JsonObject();
        root.addProperty("format", "fib_turret_rules_v4");
        JsonArray arr = new JsonArray();
        arr.add(serializeNode(RootNode.ofGroup(g)));
        root.add("nodes", arr);
        return GSON.toJson(root);
    }

    public static String exportItemToJson(RuleItem item) {
        JsonObject root = new JsonObject();
        root.addProperty("format", "fib_turret_rules_v4");
        JsonArray arr = new JsonArray();
        arr.add(serializeNode(RootNode.ofItem(item)));
        root.add("nodes", arr);
        return GSON.toJson(root);
    }

    public int importFromClipboardJson(ListKind kind, @Nullable RuleGroup targetGroup, int targetDepth, String json) {
        if (json == null || json.isBlank()) return -1;
        try {
            JsonElement el = JsonParser.parseString(json);
            if (!el.isJsonObject()) return -1;
            JsonObject obj = el.getAsJsonObject();
            String fmt = obj.has("format") ? obj.get("format").getAsString() : "";
            if (!"fib_turret_rules_v4".equals(fmt) && !"fib_turret_rules_v3".equals(fmt)) {
                return -1;
            }
            JsonArray arr = obj.getAsJsonArray("nodes");
            if (arr == null) return -1;

            List<RootNode> dest = targetGroup != null ? targetGroup.children : nodesOf(kind);
            return importNodesRecursive(arr, dest, targetDepth, kind);
        } catch (Exception e) {
            return -1;
        }
    }

    private static int importNodesRecursive(JsonArray arr, List<RootNode> dest, int currentDepth, ListKind kind) {
        int count = 0;
        for (JsonElement ne : arr) {
            JsonObject no = ne.getAsJsonObject();
            String kindStr = no.has("nodeType") ? no.get("nodeType").getAsString() : "ITEM";
            if ("GROUP".equals(kindStr) && currentDepth < MAX_DEPTH) {
                RuleGroup g = RuleGroup.create(no.get("name").getAsString());
                g.enabled = !no.has("enabled") || no.get("enabled").getAsBoolean();
                JsonArray ch = no.getAsJsonArray("children");
                if (ch != null) {
                    count += importNodesRecursive(ch, g.children, currentDepth + 1, kind);
                }
                dest.add(RootNode.ofGroup(g));
            } else if ("GROUP".equals(kindStr)) {
                // 超过 5 层时自动打平子条目
                JsonArray ch = no.getAsJsonArray("children");
                if (ch != null) {
                    count += importNodesRecursive(ch, dest, currentDepth, kind);
                }
            } else {
                dest.add(RootNode.ofItem(parseItemJson(no, kind)));
                count++;
            }
        }
        return count;
    }

    private static JsonObject serializeNode(RootNode n) {
        JsonObject o = new JsonObject();
        if (n.isGroup() && n.group != null) {
            o.addProperty("nodeType", "GROUP");
            o.addProperty("name", n.group.name);
            o.addProperty("enabled", n.group.enabled);
            JsonArray ch = new JsonArray();
            for (RootNode child : n.group.children) ch.add(serializeNode(child));
            o.add("children", ch);
        } else if (n.item != null) {
            return serializeItemJson(n.item);
        }
        return o;
    }

    private static JsonObject serializeItemJson(RuleItem it) {
        JsonObject o = new JsonObject();
        o.addProperty("nodeType", "ITEM");
        o.addProperty("matchType", it.matchType.name());
        o.addProperty("pattern", it.pattern);
        o.addProperty("priority", it.priority);
        o.addProperty("enabled", it.enabled);
        return o;
    }

    private static RuleItem parseItemJson(JsonObject o, ListKind kind) {
        MatchType mt = parseMatchType(o.has("matchType") ? o.get("matchType").getAsString() : "ID");
        String pat = o.has("pattern") ? o.get("pattern").getAsString() : "";
        int defPrio = kind == ListKind.WHITELIST ? 2 : 3;
        int prio = o.has("priority") ? RuleItem.clampPriority(kind, o.get("priority").getAsInt()) : defPrio;
        boolean en = !o.has("enabled") || o.get("enabled").getAsBoolean();
        return new RuleItem(UUID.randomUUID(), mt, pat, prio, en);
    }

    // ==================================================================
    // NBT 存档与旧版兼容
    // ==================================================================

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("BlacklistEnabled", this.blacklistRootEnabled);
        tag.putBoolean("WhitelistEnabled", this.whitelistRootEnabled);
        tag.put("BlacklistNodes", saveNodeList(this.blacklistNodes));
        tag.put("WhitelistNodes", saveNodeList(this.whitelistNodes));
        return tag;
    }

    public void load(@Nullable CompoundTag tag) {
        this.blacklistNodes.clear();
        this.whitelistNodes.clear();
        if (tag == null) return;
        this.blacklistRootEnabled = !tag.contains("BlacklistEnabled") || tag.getBoolean("BlacklistEnabled");
        this.whitelistRootEnabled = !tag.contains("WhitelistEnabled") || tag.getBoolean("WhitelistEnabled");
        loadNodeList(tag.getList("BlacklistNodes", Tag.TAG_COMPOUND), this.blacklistNodes, ListKind.BLACKLIST);
        loadNodeList(tag.getList("WhitelistNodes", Tag.TAG_COMPOUND), this.whitelistNodes, ListKind.WHITELIST);
    }

    public void migrateFromLegacyIfEmpty(
            Set<ResourceLocation> legacyEntityBlacklist,
            Set<ResourceLocation> legacyEntityWhitelist) {
        if (!this.blacklistNodes.isEmpty() || !this.whitelistNodes.isEmpty()) {
            return;
        }
        for (ResourceLocation rl : legacyEntityBlacklist) {
            this.blacklistNodes.add(RootNode.ofItem(RuleItem.create(MatchType.ID, rl.toString(), 3)));
        }
        for (ResourceLocation rl : legacyEntityWhitelist) {
            this.whitelistNodes.add(RootNode.ofItem(RuleItem.create(MatchType.ID, rl.toString(), 2)));
        }
    }

    private static ListTag saveNodeList(List<RootNode> nodes) {
        ListTag list = new ListTag();
        for (RootNode n : nodes) {
            CompoundTag t = new CompoundTag();
            if (n.isGroup() && n.group != null) {
                t.putBoolean("IsGroup", true);
                t.put("Data", n.group.save());
            } else if (n.item != null) {
                t.putBoolean("IsGroup", false);
                t.put("Data", n.item.save());
            }
            list.add(t);
        }
        return list;
    }

    private static void loadNodeList(ListTag list, List<RootNode> out, ListKind kind) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            if (t.getBoolean("IsGroup")) {
                out.add(RootNode.ofGroup(RuleGroup.load(t.getCompound("Data"), kind)));
            } else {
                out.add(RootNode.ofItem(RuleItem.load(t.getCompound("Data"), kind)));
            }
        }
    }

    private static MatchType parseMatchType(String s) {
        try {
            return MatchType.valueOf(s);
        } catch (Exception e) {
            return MatchType.ID;
        }
    }

    private static ValidationState parseState(String s) {
        try {
            return ValidationState.valueOf(s);
        } catch (Exception e) {
            return ValidationState.OK;
        }
    }

    // ==================================================================
    // v4：5 档名单策略与电台总黑白名单仲裁
    // ==================================================================

    public enum PolicyDecision {
        /** 明确击打（命中黑名单） */
        FORCE_ATTACK,
        /** 明确豁免（命中白名单） */
        FORCE_IGNORE,
        /** 未命中任何规则，交给默认敌对逻辑 */
        NEUTRAL
    }

    /** 根据 5 档策略在电台总名单与炮塔自身名单之间进行仲裁。 */
    public static PolicyDecision evaluateWithPolicy(
            net.minecraft.world.entity.Entity entity,
            TurretNetworkSavedData.ListPolicy policy,
            @Nullable TurretRuleTree radioMaster,
            @Nullable TurretRuleTree turretSelf) {
        if (entity == null || policy == TurretNetworkSavedData.ListPolicy.DISABLED) {
            return PolicyDecision.NEUTRAL;
        }
        return switch (policy) {
            case FOLLOW_RADIO -> radioMaster != null ? radioMaster.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
            case FOLLOW_TURRET -> turretSelf != null ? turretSelf.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
            case HYBRID_RADIO_FIRST -> {
                PolicyDecision r = radioMaster != null ? radioMaster.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
                if (r != PolicyDecision.NEUTRAL) yield r;
                yield turretSelf != null ? turretSelf.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
            }
            case HYBRID_TURRET_FIRST -> {
                PolicyDecision t = turretSelf != null ? turretSelf.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
                if (t != PolicyDecision.NEUTRAL) yield t;
                yield radioMaster != null ? radioMaster.evaluateEntity(entity) : PolicyDecision.NEUTRAL;
            }
            case DISABLED -> PolicyDecision.NEUTRAL;
        };
    }

    private static final java.util.Map<net.minecraft.world.entity.EntityType<?>, ResourceLocation> TYPE_KEY_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private record NameRule(String raw, int priority) {}

    private static final class CompiledList {
        final java.util.Map<String, Integer> playersPrio = new java.util.HashMap<>();
        final java.util.Map<String, Integer> modsPrio = new java.util.HashMap<>();
        final java.util.Map<String, Integer> idsPrio = new java.util.HashMap<>();
        final List<NameRule> namesRaw = new ArrayList<>();
        boolean empty = true;

        void clear() {
            playersPrio.clear();
            modsPrio.clear();
            idsPrio.clear();
            namesRaw.clear();
            empty = true;
        }

        int matchPriority(String playerLower, @Nullable String entityName, String modLower, String typeLower) {
            if (empty) return 0;
            int best = 0;
            if (!playerLower.isEmpty()) {
                Integer p = playersPrio.get(playerLower);
                if (p != null && p > best) best = p;
            }
            if (!typeLower.isEmpty()) {
                Integer p = idsPrio.get(typeLower);
                if (p != null && p > best) best = p;
            }
            if (!modLower.isEmpty()) {
                Integer p = modsPrio.get(modLower);
                if (p != null && p > best) best = p;
            }
            if (entityName != null && !namesRaw.isEmpty()) {
                for (int i = 0, n = namesRaw.size(); i < n; i++) {
                    NameRule rule = namesRaw.get(i);
                    if (entityName.equalsIgnoreCase(rule.raw()) || entityName.contains(rule.raw())) {
                        if (rule.priority() > best) best = rule.priority();
                    }
                }
            }
            return best;
        }

        boolean matches(String playerLower, @Nullable String entityName, String modLower, String typeLower) {
            return matchPriority(playerLower, entityName, modLower, typeLower) > 0;
        }
    }

    private transient final CompiledList compiledBlacklist = new CompiledList();
    private transient final CompiledList compiledWhitelist = new CompiledList();
    private transient long compiledSignature = Long.MIN_VALUE;

    private void ensureCompiled() {
        long sig = computeTreeSignature(this.blacklistNodes) * 31L + computeTreeSignature(this.whitelistNodes);
        if (sig == this.compiledSignature) return;
        this.compiledSignature = sig;
        this.compiledBlacklist.clear();
        this.compiledWhitelist.clear();
        compileNodes(this.blacklistNodes, ListKind.BLACKLIST, this.compiledBlacklist);
        compileNodes(this.whitelistNodes, ListKind.WHITELIST, this.compiledWhitelist);
    }

    private static long computeTreeSignature(List<RootNode> nodes) {
        long h = 17L + nodes.size();
        for (int i = 0, n = nodes.size(); i < n; i++) {
            RootNode node = nodes.get(i);
            if (node.isGroup() && node.group != null) {
                h = h * 31L + (node.group.enabled ? 1L : 2L);
                h = h * 31L + computeTreeSignature(node.group.children);
            } else if (node.item != null) {
                h = h * 31L + (node.item.enabled ? 3L : 4L);
                h = h * 31L + node.item.matchType.ordinal();
                h = h * 31L + node.item.priority;
                if (node.item.pattern != null) {
                    h = h * 31L + node.item.pattern.hashCode();
                }
            }
        }
        return h;
    }

    private static void compileNodes(List<RootNode> nodes, ListKind kind, CompiledList out) {
        for (int i = 0, n = nodes.size(); i < n; i++) {
            RootNode node = nodes.get(i);
            if (node.isGroup() && node.group != null) {
                if (!node.group.enabled) continue;
                compileNodes(node.group.children, kind, out);
            } else if (node.item != null && node.item.enabled) {
                String pat = node.item.pattern == null ? "" : node.item.pattern.trim();
                if (pat.isEmpty()) continue;
                out.empty = false;
                int prio = RuleItem.clampPriority(kind, node.item.priority);
                switch (node.item.matchType) {
                    case PLAYER -> out.playersPrio.merge(pat.toLowerCase(Locale.ROOT), prio, Math::max);
                    case MOD -> out.modsPrio.merge(pat.toLowerCase(Locale.ROOT), prio, Math::max);
                    case ID -> out.idsPrio.merge(pat.toLowerCase(Locale.ROOT), prio, Math::max);
                    case NAME -> out.namesRaw.add(new NameRule(pat, prio));
                }
            }
        }
    }

    /** 返回实体在黑名单中的攻击优先级（0 = 未命中，1..5 = P1~P5，5 最高）。 */
    public int evaluateBlacklistPriority(@Nullable net.minecraft.world.entity.Entity entity) {
        if (entity == null || !this.blacklistRootEnabled || this.blacklistNodes.isEmpty()) return 0;
        ensureCompiled();
        if (this.compiledBlacklist.empty) return 0;
        String playerLower = (entity instanceof net.minecraft.world.entity.player.Player p)
                ? p.getGameProfile().getName().toLowerCase(Locale.ROOT) : "";
        String entityName = !this.compiledBlacklist.namesRaw.isEmpty() ? entity.getName().getString() : null;
        ResourceLocation rl = TYPE_KEY_CACHE.computeIfAbsent(entity.getType(), ForgeRegistries.ENTITY_TYPES::getKey);
        String typeLower = rl == null ? "" : rl.toString().toLowerCase(Locale.ROOT);
        String modLower = rl == null ? "" : rl.getNamespace().toLowerCase(Locale.ROOT);
        return this.compiledBlacklist.matchPriority(playerLower, entityName, modLower, typeLower);
    }

    /** 返回实体在白名单中的防误伤等级（0 = 未命中，1..3 = P1~P3）。 */
    public int evaluateWhitelistLevel(@Nullable net.minecraft.world.entity.Entity entity) {
        if (entity == null || !this.whitelistRootEnabled || this.whitelistNodes.isEmpty()) return 0;
        ensureCompiled();
        if (this.compiledWhitelist.empty) return 0;
        String playerLower = (entity instanceof net.minecraft.world.entity.player.Player p)
                ? p.getGameProfile().getName().toLowerCase(Locale.ROOT) : "";
        String entityName = !this.compiledWhitelist.namesRaw.isEmpty() ? entity.getName().getString() : null;
        ResourceLocation rl = TYPE_KEY_CACHE.computeIfAbsent(entity.getType(), ForgeRegistries.ENTITY_TYPES::getKey);
        String typeLower = rl == null ? "" : rl.toString().toLowerCase(Locale.ROOT);
        String modLower = rl == null ? "" : rl.getNamespace().toLowerCase(Locale.ROOT);
        return this.compiledWhitelist.matchPriority(playerLower, entityName, modLower, typeLower);
    }

    /** 根据 5 档策略查询实体命中的黑名单优先级（0 = 未命中或被白名单豁免，1..5 = 攻击优先级）。 */
    public static int evaluateBlacklistPriorityWithPolicy(
            @Nullable net.minecraft.world.entity.Entity entity,
            TurretNetworkSavedData.ListPolicy policy,
            @Nullable TurretRuleTree radioMaster,
            @Nullable TurretRuleTree turretSelf) {
        if (entity == null || policy == TurretNetworkSavedData.ListPolicy.DISABLED) return 0;
        return switch (policy) {
            case FOLLOW_RADIO -> radioMaster != null && radioMaster.evaluateEntity(entity) == PolicyDecision.FORCE_ATTACK
                    ? radioMaster.evaluateBlacklistPriority(entity) : 0;
            case FOLLOW_TURRET -> turretSelf != null && turretSelf.evaluateEntity(entity) == PolicyDecision.FORCE_ATTACK
                    ? turretSelf.evaluateBlacklistPriority(entity) : 0;
            case HYBRID_RADIO_FIRST -> {
                if (radioMaster != null) {
                    PolicyDecision r = radioMaster.evaluateEntity(entity);
                    if (r == PolicyDecision.FORCE_ATTACK) yield radioMaster.evaluateBlacklistPriority(entity);
                    if (r == PolicyDecision.FORCE_IGNORE) yield 0;
                }
                yield (turretSelf != null && turretSelf.evaluateEntity(entity) == PolicyDecision.FORCE_ATTACK)
                        ? turretSelf.evaluateBlacklistPriority(entity) : 0;
            }
            case HYBRID_TURRET_FIRST -> {
                if (turretSelf != null) {
                    PolicyDecision t = turretSelf.evaluateEntity(entity);
                    if (t == PolicyDecision.FORCE_ATTACK) yield turretSelf.evaluateBlacklistPriority(entity);
                    if (t == PolicyDecision.FORCE_IGNORE) yield 0;
                }
                yield (radioMaster != null && radioMaster.evaluateEntity(entity) == PolicyDecision.FORCE_ATTACK)
                        ? radioMaster.evaluateBlacklistPriority(entity) : 0;
            }
            case DISABLED -> 0;
        };
    }

    /** 根据 5 档策略查询实体命中的白名单防误伤等级（0 = 未命中或被黑名单覆盖，1..3 = P1~P3）。 */
    public static int evaluateWhitelistLevelWithPolicy(
            @Nullable net.minecraft.world.entity.Entity entity,
            TurretNetworkSavedData.ListPolicy policy,
            @Nullable TurretRuleTree radioMaster,
            @Nullable TurretRuleTree turretSelf) {
        if (entity == null || policy == TurretNetworkSavedData.ListPolicy.DISABLED) return 0;
        return switch (policy) {
            case FOLLOW_RADIO -> radioMaster != null && radioMaster.evaluateEntity(entity) == PolicyDecision.FORCE_IGNORE
                    ? radioMaster.evaluateWhitelistLevel(entity) : 0;
            case FOLLOW_TURRET -> turretSelf != null && turretSelf.evaluateEntity(entity) == PolicyDecision.FORCE_IGNORE
                    ? turretSelf.evaluateWhitelistLevel(entity) : 0;
            case HYBRID_RADIO_FIRST -> {
                if (radioMaster != null) {
                    PolicyDecision r = radioMaster.evaluateEntity(entity);
                    if (r == PolicyDecision.FORCE_IGNORE) yield radioMaster.evaluateWhitelistLevel(entity);
                    if (r == PolicyDecision.FORCE_ATTACK) yield 0;
                }
                yield (turretSelf != null && turretSelf.evaluateEntity(entity) == PolicyDecision.FORCE_IGNORE)
                        ? turretSelf.evaluateWhitelistLevel(entity) : 0;
            }
            case HYBRID_TURRET_FIRST -> {
                if (turretSelf != null) {
                    PolicyDecision t = turretSelf.evaluateEntity(entity);
                    if (t == PolicyDecision.FORCE_IGNORE) yield turretSelf.evaluateWhitelistLevel(entity);
                    if (t == PolicyDecision.FORCE_ATTACK) yield 0;
                }
                yield (radioMaster != null && radioMaster.evaluateEntity(entity) == PolicyDecision.FORCE_IGNORE)
                        ? radioMaster.evaluateWhitelistLevel(entity) : 0;
            }
            case DISABLED -> 0;
        };
    }

    /** 评估单棵规则树对某实体的裁决（黑名单击打优先于白名单豁免；使用 O(1) 预编译索引零分配热路径）。 */
    public PolicyDecision evaluateEntity(net.minecraft.world.entity.Entity entity) {
        if (entity == null) return PolicyDecision.NEUTRAL;
        if (!this.blacklistRootEnabled && !this.whitelistRootEnabled) return PolicyDecision.NEUTRAL;
        if (this.blacklistNodes.isEmpty() && this.whitelistNodes.isEmpty()) return PolicyDecision.NEUTRAL;

        ensureCompiled();
        boolean checkBl = this.blacklistRootEnabled && !this.compiledBlacklist.empty;
        boolean checkWl = this.whitelistRootEnabled && !this.compiledWhitelist.empty;
        if (!checkBl && !checkWl) return PolicyDecision.NEUTRAL;

        String playerLower = (entity instanceof net.minecraft.world.entity.player.Player p)
                ? p.getGameProfile().getName().toLowerCase(Locale.ROOT) : "";
        boolean needName = (checkBl && !this.compiledBlacklist.namesRaw.isEmpty())
                || (checkWl && !this.compiledWhitelist.namesRaw.isEmpty());
        String entityName = needName ? entity.getName().getString() : null;

        ResourceLocation rl = TYPE_KEY_CACHE.computeIfAbsent(entity.getType(), ForgeRegistries.ENTITY_TYPES::getKey);
        String typeLower = rl == null ? "" : rl.toString().toLowerCase(Locale.ROOT);
        String modLower = rl == null ? "" : rl.getNamespace().toLowerCase(Locale.ROOT);

        if (checkBl && this.compiledBlacklist.matches(playerLower, entityName, modLower, typeLower)) {
            return PolicyDecision.FORCE_ATTACK;
        }
        if (checkWl && this.compiledWhitelist.matches(playerLower, entityName, modLower, typeLower)) {
            return PolicyDecision.FORCE_IGNORE;
        }
        return PolicyDecision.NEUTRAL;
    }

    private static boolean matchesAny(List<RootNode> nodes, String playerName, String entityName, String modId, String typeId) {
        for (RootNode n : nodes) {
            if (n.isGroup() && n.group != null) {
                if (!n.group.enabled) continue;
                if (matchesAny(n.group.children, playerName, entityName, modId, typeId)) return true;
            } else if (n.item != null && n.item.enabled) {
                String pat = n.item.pattern == null ? "" : n.item.pattern.trim();
                if (pat.isEmpty()) continue;
                boolean hit = switch (n.item.matchType) {
                    case PLAYER -> !playerName.isEmpty() && playerName.equalsIgnoreCase(pat);
                    case NAME -> entityName.equalsIgnoreCase(pat) || entityName.contains(pat);
                    case MOD -> modId.equalsIgnoreCase(pat);
                    case ID -> typeId.equalsIgnoreCase(pat);
                };
                if (hit) return true;
            }
        }
        return false;
    }
}
