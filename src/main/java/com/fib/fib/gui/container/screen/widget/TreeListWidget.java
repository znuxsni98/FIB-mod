package com.fib.fib.gui.container.screen.widget;

import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 5 层嵌套树形黑白名单交互组件（v4）：
 * <ul>
 *   <li>支持「组内建组」递归至 {@link TurretRuleTree#MAX_DEPTH} = 5 层，第 5 层自动禁用 [++]；</li>
 *   <li>全部文本按钮（匹配类型、优先级 P1~P5）严格几何居中；</li>
 *   <li>悬停延迟描述：普通按钮停留 {@code 400ms} 显示详细说明，故障/问题徽标 {@code 150ms} 快显；</li>
 *   <li>失焦 / 回车 / 关窗自动提交编辑内容，配合 {@code UpdateTurretRuleTreePacket} 彻底解决不保存问题。</li>
 * </ul>
 */
public final class TreeListWidget {

    public static final ResourceLocation TEX_ACTIONS =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_v3_actions.png");
    public static final ResourceLocation TEX_BADGES =
            new ResourceLocation("fib_mod", "textures/gui/turret_gui_v3_badges.png");

    public static final int ACT_LOCATE = 0;
    public static final int ACT_NEW_GROUP = 1;
    public static final int ACT_ADD = 2;
    public static final int ACT_COPY = 3;
    public static final int ACT_PASTE = 4;
    public static final int ACT_UNGROUP = 5;
    public static final int ACT_DELETE = 6;
    public static final int ACT_TOGGLE_ON = 7;
    public static final int ACT_TOGGLE_OFF = 8;

    private static final int ROW_H = 18;
    private static final long HOVER_DELAY_NORMAL_MS = 400L;
    private static final long HOVER_DELAY_ALERT_MS = 150L;

    private final List<HitRect> hits = new ArrayList<>();
    @Nullable private UUID editingItemId = null;
    private String editingBuffer = "";
    private int editingCursor = 0;
    private TurretRuleTree.MatchType editingMatchType = TurretRuleTree.MatchType.ID;

    // 仿原版指令的补全/候选弹窗状态
    private static final int MAX_VISIBLE_SUGGESTIONS = 7;
    private static final int SUG_ROW_H = 12;
    private record Suggestion(String value, String hint) {}
    private final List<Suggestion> suggestions = new ArrayList<>();
    private int suggestionIndex = 0;
    private int suggestionScroll = 0;
    private boolean suggestionExplicitlySelected = false;
    private boolean editingBoxRendered = false;
    private int editingBoxX = 0;
    private int editingBoxY = 0;
    private int editingBoxW = 0;
    private int sugPopupX = 0;
    private int sugPopupY = 0;
    private int sugPopupW = 0;
    private int sugPopupH = 0;
    private boolean sugPopupVisible = false;

    private String lastHoverKey = "";
    private long hoverStartMs = 0L;
    public List<Component> pendingTooltip = null;

    // ==================================================================
    // 电台兼容层（v5 再次被删除，第三/四次补）
    //
    // RadioScreen 依赖这些方法，但外包每次交付都把这一段丢掉。
    // 保留注释说明，避免下次又被当成「多余代码」删掉。
    // ==================================================================

    /** 规则树变更回调（电台编辑主名单后同步到服务端）。 */
    @Nullable private Runnable onRuleChanged;

    /** 绑定给简化重载用的树（电台的主名单）。 */
    @Nullable private TurretRuleTree boundTree;

    /** 列表滚动偏移（像素）。 */
    private int scrollOffset = 0;

    public void setOnRuleChanged(@Nullable Runnable cb) {
        this.onRuleChanged = cb;
    }

    private void fireRuleChanged() {
        if (this.onRuleChanged != null) {
            try {
                this.onRuleChanged.run();
            } catch (Throwable ignored) {
                // 回调失败不影响本地编辑
            }
        }
    }

    public void bindTree(TurretRuleTree tree) {
        this.boundTree = tree;
    }

    /** 本控件用 editingBuffer 行内编辑，这里只占位（满足 RadioScreen 的调用）。 */
    public void initInputBox(net.minecraft.client.gui.Font font,
                             java.util.function.Consumer<net.minecraft.client.gui.components.EditBox> adder) {
        // 不需要独立 EditBox
    }

    public boolean mouseScrolled(double delta, int viewport) {
        int step = (int) Math.round(-delta * 18.0D);
        int next = this.scrollOffset + step;
        this.scrollOffset = Math.max(0, Math.min(next, Math.max(0, viewport)));
        return true;
    }

    public int getScrollOffset() {
        return this.scrollOffset;
    }

    public void resetScroll() {
        this.scrollOffset = 0;
    }

    // ---------- 简化重载（电台用）----------

    private TurretRuleTree ensureBoundTree() {
        if (this.boundTree == null) {
            this.boundTree = new TurretRuleTree();
        }
        return this.boundTree;
    }

    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        final TurretRuleTree tree = ensureBoundTree();
        render(g, tree, TurretRuleTree.ListKind.BLACKLIST,
                x, y, w, mx, my, this::fireRuleChanged, Runnable::run);
    }

    /** 三参数重载 —— RadioScreen 直接用它。 */
    public boolean mouseClicked(double mx, double my, int button) {
        final TurretRuleTree tree = ensureBoundTree();
        return mouseClicked(mx, my, button, tree,
                TurretRuleTree.ListKind.BLACKLIST, this::fireRuleChanged);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        final TurretRuleTree tree = ensureBoundTree();
        return keyPressed(keyCode, tree,
                TurretRuleTree.ListKind.BLACKLIST, this::fireRuleChanged);
    }

    public boolean mouseClicked(double mx, double my, int button, int x, int y, int w, int h) {
        return mouseClicked(mx, my, button);
    }
    private record HitRect(int x, int y, int w, int h, String hoverKey, String tooltip, long delayMs, Runnable onClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public boolean isEditing() {
        return this.editingItemId != null;
    }

    public int measureHeight(TurretRuleTree tree, TurretRuleTree.ListKind kind) {
        return ROW_H + 4 + measureListHeight(tree.nodesOf(kind));
    }

    private static int measureListHeight(List<TurretRuleTree.RootNode> nodes) {
        int h = 0;
        for (TurretRuleTree.RootNode n : nodes) {
            h += ROW_H + 2;
            if (n.isGroup() && n.group != null && n.group.expanded) {
                h += measureListHeight(n.group.children);
            }
        }
        return h;
    }

    public void render(GuiGraphics g, TurretRuleTree tree, TurretRuleTree.ListKind kind,
                       int x, int y, int w, int mx, int my,
                       Runnable onMutated, Consumer<Runnable> confirmDelete) {
        this.hits.clear();
        this.pendingTooltip = null;
        this.editingBoxRendered = false;
        var font = Minecraft.getInstance().font;
        boolean isWhitelist = (kind == TurretRuleTree.ListKind.WHITELIST);

        int cy = y;
        // 1. 根行
        g.fill(x, cy, x + w, cy + ROW_H, 0xFF1F242D);
        g.renderOutline(x, cy, w, ROW_H, 0xFF334155);
        g.drawString(font, isWhitelist ? "白名单根目录" : "黑名单根目录", x + 6, cy + 5, 0xFFE2E8F0, false);

        int rx = x + w - 15;
        rx = addActionBtn(g, rx, cy + 3, tree.isRootEnabled(kind) ? ACT_TOGGLE_ON : ACT_TOGGLE_OFF,
                true, mx, my, "root_tog", "启用或禁用整份名单", HOVER_DELAY_NORMAL_MS, () -> {
                    tree.setRootEnabled(kind, !tree.isRootEnabled(kind));
                    onMutated.run();
                });
        rx = addActionBtn(g, rx, cy + 3, ACT_PASTE, true, mx, my, "root_paste", "从剪贴板导入规则到根目录", HOVER_DELAY_NORMAL_MS, () -> {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (tree.importFromClipboardJson(kind, null, 0, clip) >= 0) onMutated.run();
        });
        rx = addActionBtn(g, rx, cy + 3, ACT_COPY, true, mx, my, "root_copy", "复制整份名单到剪贴板", HOVER_DELAY_NORMAL_MS, () ->
                Minecraft.getInstance().keyboardHandler.setClipboard(tree.exportToClipboardJson(kind)));
        rx = addActionBtn(g, rx, cy + 3, ACT_ADD, true, mx, my, "root_add", "新增一条规则", HOVER_DELAY_NORMAL_MS, () -> {
            tree.nodesOf(kind).add(TurretRuleTree.RootNode.ofItem(
                    TurretRuleTree.RuleItem.create(TurretRuleTree.MatchType.ID, "minecraft:zombie", isWhitelist ? 2 : 3)));
            onMutated.run();
        });
        addActionBtn(g, rx, cy + 3, ACT_NEW_GROUP, true, mx, my, "root_grp", "新建 1 级分组", HOVER_DELAY_NORMAL_MS, () -> {
            tree.nodesOf(kind).add(TurretRuleTree.RootNode.ofGroup(TurretRuleTree.RuleGroup.create("新规则组")));
            onMutated.run();
        });

        cy += ROW_H + 2;
        cy = renderNodeList(g, tree, kind, tree.nodesOf(kind), 1, x + 4, cy, w - 4,
                isWhitelist, mx, my, onMutated, confirmDelete);

        // 统一计算 400ms / 150ms 悬停延迟 Tooltip
        updateDelayedTooltip(mx, my);
    }

    private int renderNodeList(GuiGraphics g, TurretRuleTree tree, TurretRuleTree.ListKind kind,
                               List<TurretRuleTree.RootNode> nodes, int depth,
                               int x, int y, int w, boolean isWhitelist,
                               int mx, int my, Runnable onMutated, Consumer<Runnable> confirmDelete) {
        var font = Minecraft.getInstance().font;
        int cy = y;
        for (int i = 0; i < nodes.size(); i++) {
            TurretRuleTree.RootNode node = nodes.get(i);
            if (node.isGroup() && node.group != null) {
                TurretRuleTree.RuleGroup grp = node.group;
                boolean canNestGroup = depth < TurretRuleTree.MAX_DEPTH;

                g.fill(x, cy, x + w, cy + ROW_H, 0xFF252B36);
                g.renderOutline(x, cy, w, ROW_H, 0xFF3E4756);
                g.blit(TEX_BADGES, x + 3, cy + 2, 45, 0, 15, 14, 60, 15);

                String arrow = grp.expanded ? "v" : ">";
                String grpTitle = arrow + " [" + depth + "级] " + grp.name;
                g.drawString(font, font.plainSubstrByWidth(grpTitle, Math.max(40, w - 138)),
                        x + 18, cy + 5, 0xFFFACC15, false);
                this.hits.add(new HitRect(x + 16, cy, Math.max(40, w - 138), ROW_H,
                        "grp_fold_" + grp.uuid, "点击折叠/展开分组", HOVER_DELAY_NORMAL_MS,
                        () -> grp.expanded = !grp.expanded));

                int bx = x + Math.min(115, Math.max(60, w - 122));
                if (grp.hasFault) {
                    g.blit(TEX_BADGES, bx, cy + 2, 0, 0, 15, 14, 60, 15);
                    bx += 16;
                }
                if (grp.hasIssue) {
                    g.blit(TEX_BADGES, bx, cy + 2, 15, 0, 15, 14, 60, 15);
                }

                // 组操作：[++ + 复 贴 ^ - 开关]
                int gx = x + w - 15;
                gx = addActionBtn(g, gx, cy + 3, grp.enabled ? ACT_TOGGLE_ON : ACT_TOGGLE_OFF,
                        true, mx, my, "gtog_" + grp.uuid, "启用/禁用整组", HOVER_DELAY_NORMAL_MS,
                        () -> { grp.enabled = !grp.enabled; onMutated.run(); });
                final int idx = i;
                gx = addActionBtn(g, gx, cy + 3, ACT_DELETE, true, mx, my, "gdel_" + grp.uuid,
                        "删除整组（含子项）", HOVER_DELAY_NORMAL_MS,
                        () -> confirmDelete.accept(() -> { nodes.remove(idx); onMutated.run(); }));
                gx = addActionBtn(g, gx, cy + 3, ACT_UNGROUP, true, mx, my, "gung_" + grp.uuid,
                        "仅解散组（保留所有子项并上移）", HOVER_DELAY_NORMAL_MS, () -> {
                            tree.dissolveGroup(kind, grp.uuid);
                            onMutated.run();
                        });
                gx = addActionBtn(g, gx, cy + 3, ACT_PASTE, true, mx, my, "gpst_" + grp.uuid,
                        "粘贴规则到该组", HOVER_DELAY_NORMAL_MS, () -> {
                            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                            if (tree.importFromClipboardJson(kind, grp, depth, clip) >= 0) onMutated.run();
                        });
                gx = addActionBtn(g, gx, cy + 3, ACT_COPY, true, mx, my, "gcpy_" + grp.uuid,
                        "复制整组到剪贴板", HOVER_DELAY_NORMAL_MS, () ->
                                Minecraft.getInstance().keyboardHandler.setClipboard(TurretRuleTree.exportGroupToJson(grp)));
                gx = addActionBtn(g, gx, cy + 3, ACT_ADD, true, mx, my, "gadd_" + grp.uuid,
                        "组内新增一条规则", HOVER_DELAY_NORMAL_MS, () -> {
                            grp.children.add(TurretRuleTree.RootNode.ofItem(
                                    TurretRuleTree.RuleItem.create(TurretRuleTree.MatchType.ID, "spore:proto", isWhitelist ? 2 : 3)));
                            grp.expanded = true;
                            onMutated.run();
                        });
                addActionBtn(g, gx, cy + 3, ACT_NEW_GROUP, canNestGroup, mx, my, "gsub_" + grp.uuid,
                        canNestGroup ? "组内新建子组（当前 " + depth + "/5 层）" : "已达最大分组深度（5 层）",
                        HOVER_DELAY_NORMAL_MS, () -> {
                            if (tree.addSubGroup(grp, depth, "子分组")) onMutated.run();
                        });

                cy += ROW_H + 2;
                if (grp.expanded && !grp.children.isEmpty()) {
                    int childStartY = cy;
                    cy = renderNodeList(g, tree, kind, grp.children, depth + 1,
                            x + 10, cy, Math.max(110, w - 10), isWhitelist, mx, my, onMutated, confirmDelete);
                    // 绘制 1px 层级导引竖线
                    g.fill(x + 5, childStartY - 2, x + 6, cy - 4, 0xFF284B5C);
                }
            } else if (node.item != null) {
                final int idx = i;
                renderItemRow(g, tree, kind, node.item, depth, x, cy, w, isWhitelist, mx, my,
                        onMutated, () -> confirmDelete.accept(() -> { nodes.remove(idx); onMutated.run(); }));
                cy += ROW_H + 2;
            }
        }
        return cy;
    }

    private void renderItemRow(GuiGraphics g, TurretRuleTree tree, TurretRuleTree.ListKind kind,
                               TurretRuleTree.RuleItem item, int depth, int x, int y, int w, boolean isWhitelist,
                               int mx, int my, Runnable onMutated, Runnable onDeleteClick) {
        var font = Minecraft.getInstance().font;
        boolean conflict = item.state == TurretRuleTree.ValidationState.CONFLICT;
        boolean notFound = item.state == TurretRuleTree.ValidationState.NOT_FOUND;

        int borderCol = conflict ? 0xFFEF4444 : (notFound ? 0xFFEAB308 : (item.enabled ? 0xFF334155 : 0xFF475569));
        g.fill(x, y, x + w, y + ROW_H, 0xFF1A1F28);
        g.renderOutline(x, y, w, ROW_H, borderCol);

        g.blit(TEX_BADGES, x + 3, y + 2, 45, 0, 15, 14, 60, 15);

        // 匹配类型按钮（文本几何居中）
        int tx = x + 18;
        g.fill(tx, y + 3, tx + 28, y + 15, 0xFF0E4A62);
        drawCentered(g, font, item.matchType.label, tx, y + 3, 28, 12, 0xFFE2E8F0);
        this.hits.add(new HitRect(tx, y + 3, 28, 12, "type_" + item.uuid,
                "点击切换匹配类型（玩家/模组/名字/ID）", HOVER_DELAY_NORMAL_MS, () -> {
            var vals = TurretRuleTree.MatchType.values();
            item.matchType = vals[(item.matchType.ordinal() + 1) % vals.length];
            onMutated.run();
        }));

        int px = tx + 31;
        int rightReserve = 116;
        int pw = Math.max(38, w - (px - x) - rightReserve);
        boolean isEditing = item.uuid.equals(this.editingItemId);
        g.fill(px, y + 3, px + pw, y + 15, 0xFF11151C);
        g.renderOutline(px, y + 3, pw, 12, isEditing ? 0xFF22D3EE : 0xFF2E3746);
        int availW = Math.max(16, pw - 16);
        if (isEditing) {
            this.editingBoxRendered = true;
            this.editingBoxX = px;
            this.editingBoxY = y + 3;
            this.editingBoxW = pw;
            if (this.editingMatchType != item.matchType) {
                this.editingMatchType = item.matchType;
                rebuildSuggestions();
            }
            String buf = this.editingBuffer;
            int cur = Math.max(0, Math.min(this.editingCursor, buf.length()));
            this.editingCursor = cur;
            int startIdx = 0;
            while (startIdx < cur && font.width(buf.substring(startIdx, cur)) > availW - 2) {
                startIdx++;
            }
            String visible = font.plainSubstrByWidth(buf.substring(startIdx), availW);
            g.drawString(font, visible, px + 3, y + 5, conflict ? 0xFF94A3B8 : 0xFFE2E8F0, false);
            // 仿原版指令行内灰色补全预览（仅光标在末尾且前缀命中时显示）
            if (cur == buf.length() && !this.suggestions.isEmpty()) {
                Suggestion top = this.suggestions.get(Math.max(0, Math.min(this.suggestionIndex, this.suggestions.size() - 1)));
                if (top.value().toLowerCase(Locale.ROOT).startsWith(buf.toLowerCase(Locale.ROOT))
                        && top.value().length() > buf.length()) {
                    String ghost = top.value().substring(buf.length());
                    int usedW = font.width(visible);
                    int remW = availW - usedW;
                    if (remW > 4) {
                        g.drawString(font, font.plainSubstrByWidth(ghost, remW),
                                px + 3 + usedW, y + 5, 0xFF64748B, false);
                    }
                }
            }
            if ((System.currentTimeMillis() / 500L) % 2L == 0L) {
                int caretX = px + 3 + font.width(buf.substring(startIdx, cur));
                if (caretX <= px + pw - 12) {
                    g.fill(caretX, y + 4, caretX + 1, y + 13, 0xFF22D3EE);
                }
            }
        } else {
            g.drawString(font, font.plainSubstrByWidth(item.pattern, availW), px + 3, y + 5,
                    conflict ? 0xFF94A3B8 : 0xFFE2E8F0, false);
        }
        boolean wrenchHover = mx >= px + pw - 11 && mx < px + pw - 1 && my >= y + 4 && my < y + 14;
        drawWrenchIcon(g, px + pw - 10, y + 4, isEditing || wrenchHover);
        this.hits.add(new HitRect(px, y + 3, pw, 12, "edit_" + item.uuid,
                "点击编辑（Tab 补全 / 上下键选候选项 / 左右键移光标 / 回车保存）", HOVER_DELAY_NORMAL_MS, () -> {
            if (!item.uuid.equals(this.editingItemId)) {
                commitPendingEdit(tree, kind, onMutated);
                this.editingItemId = item.uuid;
                this.editingBuffer = item.pattern;
                this.editingCursor = this.editingBuffer.length();
                this.editingMatchType = item.matchType;
                rebuildSuggestions();
            }
        }));

        int curX = px + pw + 3;
        int prio = TurretRuleTree.RuleItem.clampPriority(kind, item.priority);
        item.priority = prio;
        if (isWhitelist) {
            int bg = prio == 3 ? 0xFF14332A : (prio == 2 ? 0xFF1E293B : 0xFF332020);
            int fg = prio == 3 ? 0xFF34D399 : (prio == 2 ? 0xFF38BDF8 : 0xFFF87171);
            g.fill(curX, y + 3, curX + 20, y + 15, bg);
            drawCentered(g, font, "P" + prio, curX, y + 3, 20, 12, fg);
            this.hits.add(new HitRect(curX, y + 3, 20, 12, "prio_" + item.uuid,
                    "白名单防误伤: P1=不攻击但不避让 | P2=尽量避让 | P3=弹道挡住即停火", HOVER_DELAY_NORMAL_MS, () -> {
                item.priority = (prio % 3) + 1;
                onMutated.run();
            }));
        } else {
            g.fill(curX, y + 3, curX + 20, y + 15, 0xFF332D14);
            drawCentered(g, font, "P" + prio, curX, y + 3, 20, 12, 0xFFFACC15);
            this.hits.add(new HitRect(curX, y + 3, 20, 12, "prio_" + item.uuid,
                    "黑名单攻击优先级 (P1~P5，P5最高)", HOVER_DELAY_NORMAL_MS, () -> {
                item.priority = (prio % 5) + 1;
                onMutated.run();
            }));
        }
        curX += 22;

        if (conflict) {
            g.blit(TEX_BADGES, curX, y + 2, 0, 0, 15, 14, 60, 15);
            this.hits.add(new HitRect(curX, y + 2, 15, 14, "flt_" + item.uuid,
                    "故障: 规则冲突（后者自动禁用）", HOVER_DELAY_ALERT_MS, () -> {}));
        } else if (notFound) {
            g.blit(TEX_BADGES, curX, y + 2, 15, 0, 15, 14, 60, 15);
            this.hits.add(new HitRect(curX, y + 2, 15, 14, "iss_" + item.uuid,
                    "问题: 目标实体/模组/玩家不存在", HOVER_DELAY_ALERT_MS, () -> {}));
        } else {
            g.fill(curX + 5, y + 7, curX + 9, y + 11, item.enabled ? 0xFF22C55E : 0xFF64748B);
        }

        int ax = x + w - 15;
        ax = addActionBtn(g, ax, y + 3, item.enabled ? ACT_TOGGLE_ON : ACT_TOGGLE_OFF,
                !conflict, mx, my, "itog_" + item.uuid,
                conflict ? "冲突条目已自动禁用" : "启用/禁用此规则", HOVER_DELAY_NORMAL_MS,
                () -> { item.enabled = !item.enabled; onMutated.run(); });
        ax = addActionBtn(g, ax, y + 3, ACT_DELETE, true, mx, my, "idel_" + item.uuid,
                "删除此规则", HOVER_DELAY_NORMAL_MS, onDeleteClick);
        ax = addActionBtn(g, ax, y + 3, ACT_COPY, true, mx, my, "icpy_" + item.uuid,
                "复制此规则", HOVER_DELAY_NORMAL_MS, () ->
                        Minecraft.getInstance().keyboardHandler.setClipboard(TurretRuleTree.exportItemToJson(item)));
        boolean canWrap = depth <= TurretRuleTree.MAX_DEPTH;
        addActionBtn(g, ax, y + 3, ACT_NEW_GROUP, canWrap, mx, my, "iwrp_" + item.uuid,
                canWrap ? "新建分组并把此条目纳入其中" : "已达最大分组深度（5 层）",
                HOVER_DELAY_NORMAL_MS, () -> {
                    if (tree.wrapItemInNewGroup(kind, item.uuid, "新建规则组")) onMutated.run();
                });
    }

    private int addActionBtn(GuiGraphics g, int x, int y, int iconIdx, boolean enabled,
                             int mx, int my, String key, String tooltip, long delayMs, Runnable onClick) {
        boolean hover = mx >= x && mx < x + 12 && my >= y && my < y + 12;
        int row = !enabled ? 2 : (hover ? 1 : 0);
        g.blit(TEX_ACTIONS, x, y, iconIdx * 12, row * 12, 12, 12, 108, 36);
        this.hits.add(new HitRect(x, y, 12, 12, key, tooltip, delayMs, enabled ? onClick : () -> {}));
        return x - 14;
    }

    private void updateDelayedTooltip(int mx, int my) {
        HitRect hovered = null;
        for (int i = this.hits.size() - 1; i >= 0; i--) {
            HitRect h = this.hits.get(i);
            if (h.contains(mx, my)) {
                hovered = h;
                break;
            }
        }
        if (hovered == null) {
            this.lastHoverKey = "";
            this.hoverStartMs = 0L;
            return;
        }
        long now = System.currentTimeMillis();
        if (!hovered.hoverKey().equals(this.lastHoverKey)) {
            this.lastHoverKey = hovered.hoverKey();
            this.hoverStartMs = now;
            return;
        }
        if (now - this.hoverStartMs >= hovered.delayMs()) {
            this.pendingTooltip = List.of(Component.literal(hovered.tooltip()));
        }
    }

    public boolean mouseClicked(double mx, double my, int button,
                                TurretRuleTree tree, TurretRuleTree.ListKind kind, Runnable onMutated) {
        if (button != 0) return false;
        if (this.editingItemId != null && this.sugPopupVisible && !this.suggestions.isEmpty()
                && mx >= this.sugPopupX && mx < this.sugPopupX + this.sugPopupW
                && my >= this.sugPopupY && my < this.sugPopupY + this.sugPopupH) {
            int relRow = (int) ((my - (this.sugPopupY + 2)) / SUG_ROW_H);
            int idx = this.suggestionScroll + relRow;
            if (idx >= 0 && idx < this.suggestions.size()) {
                this.editingBuffer = this.suggestions.get(idx).value();
                this.editingCursor = this.editingBuffer.length();
                commitPendingEdit(tree, kind, onMutated);
                return true;
            }
            return true;
        }
        for (int i = this.hits.size() - 1; i >= 0; i--) {
            HitRect h = this.hits.get(i);
            if (h.contains(mx, my)) {
                if (this.editingItemId != null && !h.hoverKey().startsWith("edit_")) {
                    commitPendingEdit(tree, kind, onMutated);
                }
                h.onClick().run();
                return true;
            }
        }
        commitPendingEdit(tree, kind, onMutated);
        return false;
    }

    public boolean keyPressed(int keyCode, TurretRuleTree tree, TurretRuleTree.ListKind kind, Runnable onMutated) {
        if (this.editingItemId == null) return false;
        int len = this.editingBuffer.length();
        this.editingCursor = Math.max(0, Math.min(this.editingCursor, len));
        if (keyCode == 258) { // Tab -> 自动补全 / 循环候选
            if (!this.suggestions.isEmpty()) {
                int idx = Math.max(0, Math.min(this.suggestionIndex, this.suggestions.size() - 1));
                String chosen = this.suggestions.get(idx).value();
                if (chosen.equalsIgnoreCase(this.editingBuffer) && this.suggestions.size() > 1) {
                    idx = (idx + 1) % this.suggestions.size();
                    this.suggestionIndex = idx;
                    ensureSuggestionVisible();
                    chosen = this.suggestions.get(idx).value();
                }
                this.editingBuffer = chosen;
                this.editingCursor = this.editingBuffer.length();
                this.suggestionExplicitlySelected = false;
                rebuildSuggestions();
            }
            return true;
        }
        if (keyCode == 265) { // Up -> 上一个候选项
            if (!this.suggestions.isEmpty()) {
                this.suggestionIndex = (this.suggestionIndex - 1 + this.suggestions.size()) % this.suggestions.size();
                this.suggestionExplicitlySelected = true;
                ensureSuggestionVisible();
            }
            return true;
        }
        if (keyCode == 264) { // Down -> 下一个候选项
            if (!this.suggestions.isEmpty()) {
                this.suggestionIndex = (this.suggestionIndex + 1) % this.suggestions.size();
                this.suggestionExplicitlySelected = true;
                ensureSuggestionVisible();
            }
            return true;
        }
        if (keyCode == 257 || keyCode == 335) { // Enter
            if (this.suggestionExplicitlySelected && !this.suggestions.isEmpty()) {
                int idx = Math.max(0, Math.min(this.suggestionIndex, this.suggestions.size() - 1));
                this.editingBuffer = this.suggestions.get(idx).value();
                this.editingCursor = this.editingBuffer.length();
            }
            commitPendingEdit(tree, kind, onMutated);
            return true;
        }
        if (keyCode == 256) { // Esc -> 也自动提交当前输入防止丢失
            commitPendingEdit(tree, kind, onMutated);
            return true;
        }
        if (keyCode == 263) { // Left
            if (this.editingCursor > 0) this.editingCursor--;
            return true;
        }
        if (keyCode == 262) { // Right
            if (this.editingCursor < len) this.editingCursor++;
            return true;
        }
        if (keyCode == 268) { // Home
            this.editingCursor = 0;
            return true;
        }
        if (keyCode == 269) { // End
            this.editingCursor = len;
            return true;
        }
        if (keyCode == 259) { // Backspace
            if (this.editingCursor > 0) {
                this.editingBuffer = this.editingBuffer.substring(0, this.editingCursor - 1)
                        + this.editingBuffer.substring(this.editingCursor);
                this.editingCursor--;
                rebuildSuggestions();
            }
            return true;
        }
        if (keyCode == 261) { // Delete
            if (this.editingCursor < len) {
                this.editingBuffer = this.editingBuffer.substring(0, this.editingCursor)
                        + this.editingBuffer.substring(this.editingCursor + 1);
                rebuildSuggestions();
            }
            return true;
        }
        if (keyCode == 86 && Screen.hasControlDown()) { // Ctrl+V 粘贴
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                StringBuilder clean = new StringBuilder(clip.length());
                for (int i = 0; i < clip.length(); i++) {
                    char c = clip.charAt(i);
                    if (c >= 32 && c != 127) clean.append(c);
                }
                if (clean.length() > 0) {
                    String ins = clean.toString();
                    this.editingBuffer = this.editingBuffer.substring(0, this.editingCursor)
                            + ins + this.editingBuffer.substring(this.editingCursor);
                    this.editingCursor += ins.length();
                    rebuildSuggestions();
                }
            }
            return true;
        }
        return true;
    }

    public boolean charTyped(char codePoint) {
        if (this.editingItemId == null) return false;
        if (codePoint >= 32 && codePoint != 127) {
            int cur = Math.max(0, Math.min(this.editingCursor, this.editingBuffer.length()));
            this.editingBuffer = this.editingBuffer.substring(0, cur)
                    + codePoint + this.editingBuffer.substring(cur);
            this.editingCursor = cur + 1;
            rebuildSuggestions();
            return true;
        }
        return false;
    }

    public void commitPendingEdit(TurretRuleTree tree, TurretRuleTree.ListKind kind, Runnable onMutated) {
        if (this.editingItemId == null) return;
        UUID targetId = this.editingItemId;
        String newPattern = this.editingBuffer.trim();
        this.editingItemId = null;
        this.suggestions.clear();
        this.sugPopupVisible = false;
        this.suggestionExplicitlySelected = false;
        if (applyEditRecursive(tree.nodesOf(kind), targetId, newPattern)) {
            onMutated.run();
        }
    }

    // ==================================================================
    // 仿原版指令的补全/候选项弹窗
    // ==================================================================

    private void ensureSuggestionVisible() {
        int maxScroll = Math.max(0, this.suggestions.size() - MAX_VISIBLE_SUGGESTIONS);
        if (this.suggestionIndex < this.suggestionScroll) {
            this.suggestionScroll = this.suggestionIndex;
        } else if (this.suggestionIndex >= this.suggestionScroll + MAX_VISIBLE_SUGGESTIONS) {
            this.suggestionScroll = this.suggestionIndex - MAX_VISIBLE_SUGGESTIONS + 1;
        }
        this.suggestionScroll = Math.max(0, Math.min(this.suggestionScroll, maxScroll));
    }

    public boolean mouseScrolledSuggestions(double mx, double my, double delta) {
        if (this.editingItemId == null || !this.sugPopupVisible || this.suggestions.size() <= MAX_VISIBLE_SUGGESTIONS) {
            return false;
        }
        if (mx >= this.sugPopupX && mx < this.sugPopupX + this.sugPopupW
                && my >= this.sugPopupY && my < this.sugPopupY + this.sugPopupH) {
            int maxScroll = Math.max(0, this.suggestions.size() - MAX_VISIBLE_SUGGESTIONS);
            this.suggestionScroll = Math.max(0, Math.min(maxScroll, this.suggestionScroll + (delta > 0 ? -1 : 1)));
            return true;
        }
        return false;
    }

    /** 在外层 Screen 解除 scissor 裁剪后调用，确保补全弹窗不被列表滚动区域裁切。 */
    public void renderSuggestionsOverlay(GuiGraphics g, int mx, int my, int screenHeight) {
        this.sugPopupVisible = false;
        if (this.editingItemId == null || !this.editingBoxRendered || this.suggestions.isEmpty()) {
            return;
        }
        var font = Minecraft.getInstance().font;
        int visibleCount = Math.min(MAX_VISIBLE_SUGGESTIONS, this.suggestions.size());
        int popupH = visibleCount * SUG_ROW_H + 4;
        int popupW = Math.max(this.editingBoxW + 36, 148);
        int popupX = this.editingBoxX;
        int popupY = this.editingBoxY + 13;
        if (popupY + popupH > screenHeight - 6) {
            popupY = Math.max(4, this.editingBoxY - popupH - 1);
        }

        this.sugPopupX = popupX;
        this.sugPopupY = popupY;
        this.sugPopupW = popupW;
        this.sugPopupH = popupH;
        this.sugPopupVisible = true;

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 300.0F);

        g.fill(popupX, popupY, popupX + popupW, popupY + popupH, 0xF00B111A);
        g.renderOutline(popupX, popupY, popupW, popupH, 0xFF22D3EE);

        boolean hasScroll = this.suggestions.size() > MAX_VISIBLE_SUGGESTIONS;
        int contentW = popupW - (hasScroll ? 10 : 6);
        int maxScroll = Math.max(0, this.suggestions.size() - MAX_VISIBLE_SUGGESTIONS);
        this.suggestionScroll = Math.max(0, Math.min(this.suggestionScroll, maxScroll));

        for (int i = 0; i < visibleCount; i++) {
            int idx = this.suggestionScroll + i;
            Suggestion s = this.suggestions.get(idx);
            int ry = popupY + 2 + i * SUG_ROW_H;
            boolean hovered = mx >= popupX + 1 && mx < popupX + popupW - 1 && my >= ry && my < ry + SUG_ROW_H;
            boolean selected = (idx == this.suggestionIndex);
            if (hovered) {
                g.fill(popupX + 1, ry, popupX + popupW - 1, ry + SUG_ROW_H, 0xFF164E63);
            } else if (selected) {
                g.fill(popupX + 1, ry, popupX + popupW - 1, ry + SUG_ROW_H, 0xFF1E293B);
            }
            String valStr = s.value();
            String hintStr = s.hint();
            int valColor = (selected || hovered) ? 0xFFFACC15 : 0xFFE2E8F0;
            if (!hintStr.isEmpty() && !hintStr.equalsIgnoreCase(valStr)) {
                int hintMaxW = Math.max(24, contentW / 3);
                String trimHint = font.plainSubstrByWidth(hintStr, hintMaxW);
                int hintW = font.width(trimHint);
                int valMaxW = Math.max(30, contentW - hintW - 6);
                String trimVal = font.plainSubstrByWidth(valStr, valMaxW);
                g.drawString(font, trimVal, popupX + 3, ry + 2, valColor, false);
                g.drawString(font, trimHint, popupX + 3 + contentW - hintW, ry + 2, 0xFF94A3B8, false);
            } else {
                g.drawString(font, font.plainSubstrByWidth(valStr, contentW), popupX + 3, ry + 2, valColor, false);
            }
        }

        if (hasScroll) {
            int sbX = popupX + popupW - 4;
            int sbY = popupY + 2;
            int sbH = popupH - 4;
            g.fill(sbX, sbY, sbX + 2, sbY + sbH, 0xFF1E293B);
            int thumbH = Math.max(10, (int) ((visibleCount / (float) this.suggestions.size()) * sbH));
            int thumbY = sbY + (maxScroll > 0 ? (int) ((this.suggestionScroll / (float) maxScroll) * (sbH - thumbH)) : 0);
            g.fill(sbX, thumbY, sbX + 2, thumbY + thumbH, 0xFF22D3EE);
        }

        g.pose().popPose();
    }

    private void rebuildSuggestions() {
        this.suggestions.clear();
        this.suggestionIndex = 0;
        this.suggestionScroll = 0;
        this.suggestionExplicitlySelected = false;

        String q = this.editingBuffer == null ? "" : this.editingBuffer.trim().toLowerCase(Locale.ROOT);
        record ScoredSug(Suggestion sug, int rank) {}
        List<ScoredSug> matches = new ArrayList<>();

        switch (this.editingMatchType) {
            case ID -> {
                for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries()) {
                    String id = entry.getKey().location().toString();
                    String idLower = id.toLowerCase(Locale.ROOT);
                    String pathLower = entry.getKey().location().getPath().toLowerCase(Locale.ROOT);
                    String hint = "";
                    try {
                        hint = entry.getValue().getDescription().getString();
                    } catch (Throwable ignored) {}
                    String hintLower = hint.toLowerCase(Locale.ROOT);
                    int rank = rankQuery(q, idLower, pathLower, hintLower);
                    if (rank >= 0) {
                        matches.add(new ScoredSug(new Suggestion(id, hint), rank));
                    }
                }
            }
            case MOD -> {
                for (var info : ModList.get().getMods()) {
                    String modId = info.getModId();
                    String modLower = modId.toLowerCase(Locale.ROOT);
                    String disp = info.getDisplayName() != null ? info.getDisplayName() : "";
                    int rank = rankQuery(q, modLower, "", disp.toLowerCase(Locale.ROOT));
                    if (rank >= 0) {
                        matches.add(new ScoredSug(new Suggestion(modId, disp), rank));
                    }
                }
            }
            case PLAYER -> {
                Set<String> names = new LinkedHashSet<>();
                var mc = Minecraft.getInstance();
                if (mc.getConnection() != null) {
                    for (var pi : mc.getConnection().getOnlinePlayers()) {
                        if (pi.getProfile() != null && pi.getProfile().getName() != null) {
                            names.add(pi.getProfile().getName());
                        }
                    }
                }
                if (mc.player != null && mc.player.getGameProfile() != null && mc.player.getGameProfile().getName() != null) {
                    names.add(mc.player.getGameProfile().getName());
                }
                for (String name : names) {
                    int rank = rankQuery(q, name.toLowerCase(Locale.ROOT), "", "");
                    if (rank >= 0) {
                        matches.add(new ScoredSug(new Suggestion(name, "在线玩家"), rank));
                    }
                }
            }
            case NAME -> {
                Set<String> seen = new LinkedHashSet<>();
                var mc = Minecraft.getInstance();
                if (mc.level != null) {
                    for (var e : mc.level.entitiesForRendering()) {
                        String n = e.getName().getString();
                        if (n != null && !n.isBlank() && seen.add(n)) {
                            int rank = rankQuery(q, n.toLowerCase(Locale.ROOT), "", "");
                            if (rank >= 0) {
                                matches.add(new ScoredSug(new Suggestion(n, "附近实体"), rank));
                            }
                        }
                    }
                }
                for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries()) {
                    String n = "";
                    try {
                        n = entry.getValue().getDescription().getString();
                    } catch (Throwable ignored) {}
                    if (!n.isBlank() && seen.add(n)) {
                        String idStr = entry.getKey().location().toString();
                        int rank = rankQuery(q, n.toLowerCase(Locale.ROOT), "", idStr.toLowerCase(Locale.ROOT));
                        if (rank >= 0) {
                            matches.add(new ScoredSug(new Suggestion(n, idStr), rank + 1));
                        }
                    }
                }
            }
        }

        matches.sort(Comparator.comparingInt(ScoredSug::rank)
                .thenComparing(s -> s.sug().value(), String.CASE_INSENSITIVE_ORDER));

        int limit = Math.min(60, matches.size());
        for (int i = 0; i < limit; i++) {
            this.suggestions.add(matches.get(i).sug());
        }
    }

    private static int rankQuery(String q, String valueLower, String pathLower, String hintLower) {
        if (q.isEmpty()) return 5;
        if (valueLower.equals(q)) return 0;
        if (valueLower.startsWith(q)) return 1;
        if (!pathLower.isEmpty() && pathLower.startsWith(q)) return 2;
        if (!hintLower.isEmpty() && hintLower.startsWith(q)) return 3;
        if (valueLower.contains(q)) return 4;
        if (!hintLower.isEmpty() && hintLower.contains(q)) return 5;
        return -1;
    }

    private static boolean applyEditRecursive(List<TurretRuleTree.RootNode> nodes, UUID targetId, String newPattern) {
        for (TurretRuleTree.RootNode n : nodes) {
            if (n.isGroup() && n.group != null) {
                if (applyEditRecursive(n.group.children, targetId, newPattern)) return true;
            } else if (n.item != null && n.item.uuid.equals(targetId)) {
                n.item.pattern = newPattern;
                return true;
            }
        }
        return false;
    }

    public static void drawCentered(GuiGraphics g, Font font, String text, int x, int y, int w, int h, int color) {
        int tw = font.width(text);
        int tx = x + Math.max(0, (w - tw) / 2);
        int ty = y + Math.max(0, (h - font.lineHeight) / 2) + 1;
        g.drawString(font, text, tx, ty, color, false);
    }

    /** 在可编辑框右侧绘制 9x9 像素扳手图标（悬停亮青色，常态银灰）。 */
    public static void drawWrenchIcon(GuiGraphics g, int x, int y, boolean hovered) {
        int col = hovered ? 0xFF22D3EE : 0xFF94A3B8;
        g.fill(x + 5, y + 0, x + 8, y + 1, col);
        g.fill(x + 4, y + 1, x + 6, y + 2, col);
        g.fill(x + 7, y + 1, x + 9, y + 4, col);
        g.fill(x + 5, y + 3, x + 7, y + 5, col);
        g.fill(x + 4, y + 4, x + 6, y + 6, col);
        g.fill(x + 3, y + 5, x + 5, y + 7, col);
        g.fill(x + 2, y + 6, x + 4, y + 8, col);
        g.fill(x + 1, y + 7, x + 3, y + 9, col);
    }
}
