package com.fib.fib.gui.container.screen.widget;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 多选选择集 —— 雷达 / 网络 / 名单三个界面共用。
 *
 * <h2>交互约定（作者指定）</h2>
 * <table border="1">
 *   <caption>鼠标修饰键</caption>
 *   <tr><th>操作</th><th>行为</th></tr>
 *   <tr><td><b>单击</b></td><td>清空其它，只选这一个</td></tr>
 *   <tr><td><b>Ctrl + 单击</b></td><td>切换该项目的选中状态（加选/减选）</td></tr>
 *   <tr><td><b>Shift + 单击</b></td><td>从「上一次点击」到当前项做<b>范围选择</b></td></tr>
 *   <tr><td><b>Shift + 拖拽</b></td><td>框选：拖出的矩形覆盖到的项全部选中</td></tr>
 *   <tr><td><b>Ctrl + A</b></td><td>全选</td></tr>
 * </table>
 *
 * <h2>为什么单独抽一个类</h2>
 * <p>三个界面的选择逻辑完全一样（锚点、范围、增删），
 * 但它们的「项」类型不同（雷达是 UUID、名单是 RuleItem 的 UUID、网络是网络 id）。
 * 用泛型 + {@code keyExtractor} 就能复用同一套状态机，避免三份重复实现。</p>
 *
 * <h2>锚点（anchor）的作用</h2>
 * <p>Shift 范围选择需要一个「起点」。这个起点是<b>上一次单独点击的项</b>，
 * 而不是「当前选中的第一项」—— 后者在多次 Ctrl 加选后会变得难以预测。</p>
 *
 * @param <K> 用来标识一项的键类型（通常是 UUID 或 String）
 */
public final class MultiSelection<K> {

    /** 已选中的键（LinkedHashSet 保持插入顺序，便于状态栏显示"第几个"）。 */
    private final Set<K> selected = new LinkedHashSet<>();

    /** Shift 范围选择的锚点。 */
    private K anchor;

    /** 当前是否处于拖拽框选中。 */
    private boolean boxSelecting;

    /** 框选起点（屏幕坐标）。 */
    private double boxStartX, boxStartY;
    /** 框选当前点（屏幕坐标）。 */
    private double boxEndX, boxEndY;

    // ==================================================================
    // 查询
    // ==================================================================

    /** 别名：v5 的 RadarCanvasWidget 用的是 contains()。 */
    public boolean contains(K key) {
        return isSelected(key);
    }

    public boolean isSelected(K key) {
        return key != null && this.selected.contains(key);
    }

    public int size() {
        return this.selected.size();
    }

    public boolean isEmpty() {
        return this.selected.isEmpty();
    }

    public Set<K> keys() {
        return java.util.Collections.unmodifiableSet(this.selected);
    }

    public List<K> asList() {
        return new ArrayList<>(this.selected);
    }

    /** 只选中一个时的那个键，否则 {@code null}（供"选中详情"用）。 */
    public K singleOrNull() {
        return this.selected.size() == 1 ? this.selected.iterator().next() : null;
    }

    public void clear() {
        this.selected.clear();
        this.anchor = null;
    }

    // ==================================================================
    // 点击处理
    // ==================================================================

    /**
     * 处理一次点击。
     *
     * @param key       被点击项的键
     * @param ctrl      Ctrl 是否按下
     * @param shift     Shift 是否按下
     * @param ordered   当前界面上所有项的键（按显示顺序）——
     *                  Shift 范围选择需要它来算「锚点到当前项之间有哪些」
     * @return 选择集是否发生了变化
     */
    public boolean click(K key, boolean ctrl, boolean shift, List<K> ordered) {
        if (key == null) {
            // 点空白：无修饰键时清空
            if (!ctrl && !shift && !this.selected.isEmpty()) {
                clear();
                return true;
            }
            return false;
        }

        if (shift && this.anchor != null && ordered != null) {
            // ---------- 范围选择 ----------
            int a = ordered.indexOf(this.anchor);
            int b = ordered.indexOf(key);
            if (a >= 0 && b >= 0) {
                int from = Math.min(a, b);
                int to = Math.max(a, b);
                // Ctrl+Shift 时累加，否则替换
                if (!ctrl) {
                    this.selected.clear();
                }
                for (int i = from; i <= to; i++) {
                    this.selected.add(ordered.get(i));
                }
                return true;
            }
            // 锚点不在当前列表中（列表刷新过）：退化成普通点击
        }

        if (ctrl) {
            // ---------- 切换 ----------
            // toggle 的两种结果都算"变了"：原本选中则取消，原本未选则加入，
            // 因此这里无需分支，也不需要 changed 变量，恒返回 true。
            if (!this.selected.remove(key)) {
                this.selected.add(key);
            }
            this.anchor = key;
            return true;
        }

        // ---------- 普通单击：只选它 ----------
        boolean changed = !(this.selected.size() == 1 && this.selected.contains(key));
        this.selected.clear();
        this.selected.add(key);
        this.anchor = key;
        return changed;
    }

    // ==================================================================
    // 框选（Shift + 拖拽）
    // ==================================================================

    /** 开始框选（按下 Shift 并拖拽时调用）。 */
    public void beginBox(double x, double y) {
        this.boxSelecting = true;
        this.boxStartX = x;
        this.boxStartY = y;
        this.boxEndX = x;
        this.boxEndY = y;
    }

    public boolean isBoxSelecting() {
        return this.boxSelecting;
    }

    /** 更新框选终点。 */
    public void updateBox(double x, double y) {
        if (this.boxSelecting) {
            this.boxEndX = x;
            this.boxEndY = y;
        }
    }

    /** 框选矩形（屏幕坐标，已归一化为左上/右下）。 */
    public double[] box() {
        return new double[]{
                Math.min(this.boxStartX, this.boxEndX),
                Math.min(this.boxStartY, this.boxEndY),
                Math.max(this.boxStartX, this.boxEndX),
                Math.max(this.boxStartY, this.boxEndY)
        };
    }

    /** 当前点是否落在框内（供界面判断某一项要不要高亮）。 */
    public boolean inBox(double x, double y) {
        if (!this.boxSelecting) {
            return false;
        }
        double[] b = box();
        return x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3];
    }

    /**
     * 结束框选：把框内的项全部选中。
     *
     * @param candidates 所有候选（键 + 屏幕矩形）
     * @param add        是否累加到已有选择（Ctrl+Shift 拖拽时 true）
     */
    public void endBox(Collection<BoxItem<K>> candidates, boolean add) {
        if (!this.boxSelecting) {
            return;
        }
        if (!add) {
            this.selected.clear();
        }
        double[] b = box();
        for (BoxItem<K> it : candidates) {
            // 矩形相交判定（不是包含 —— 碰到就算选中，符合常见 GUI 习惯）
            if (it.x() < b[2] && it.x() + it.w() > b[0]
                    && it.y() < b[3] && it.y() + it.h() > b[1]) {
                this.selected.add(it.key());
            }
        }
        this.boxSelecting = false;
    }

    /** 取消框选（Esc 或松开时不满足条件）。 */
    public void cancelBox() {
        this.boxSelecting = false;
    }

    // ==================================================================
    // 其它
    // ==================================================================

    /** 全选。 */
    public void selectAll(List<K> ordered) {
        if (ordered != null) {
            this.selected.addAll(ordered);
        }
    }

    /** 删除已选中的项（供"批量删除"按钮用）。 */
    public List<K> drain() {
        List<K> out = new ArrayList<>(this.selected);
        this.selected.clear();
        this.anchor = null;
        return out;
    }

    /** 从选择集中移除（某项被删掉时同步）。 */
    public void remove(K key) {
        this.selected.remove(key);
        if (key != null && key.equals(this.anchor)) {
            this.anchor = null;
        }
    }

    /** 批量移除。 */
    public void removeAll(Collection<K> keys) {
        if (keys == null) {
            return;
        }
        for (K k : keys) {
            remove(k);
        }
    }

    /**
     * 框选候选：键 + 该项在屏幕上的矩形。
     *
     * <p>{@code record} 是因为三个界面的项类型不同，
     * 但框选需要的信息完全一致（键 + 矩形）。</p>
     */
    public record BoxItem<K>(K key, int x, int y, int w, int h) {
    }

    /** 便捷：从列表里提取键。 */
    public static <T, K> List<K> keysOf(List<T> items, Function<T, K> keyFn) {
        List<K> out = new ArrayList<>(items.size());
        for (T it : items) {
            out.add(keyFn.apply(it));
        }
        return out;
    }
}
