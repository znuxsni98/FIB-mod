package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.init.block.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 分 tick 的方块改写队列。
 *
 * <p>160 格半径的完整球体约 1700 万方块，一次性遍历必然把服务器卡死。
 * 这里的做法是：</p>
 * <ul>
 *   <li>只处理「以爆心为中心、上下各 {@link NukeExplosion#VERTICAL_HALF_HEIGHT} 格」的薄饼状球壳；</li>
 *   <li>把待处理坐标按「由近到远」压入队列；</li>
 *   <li>每 tick 只弹出固定配额（默认 4000 个方块），直到清空。</li>
 * </ul>
 *
 * <p>队列按维度分桶，服务器关闭时由 {@link NukeExplosion#clearAll} 释放。</p>
 */
public final class BlockEditQueue {

    /** 每 tick 最多处理的方块数。 */
    public static final int BLOCKS_PER_TICK = 8000;

    /** 每 tick 最多扫描多少列（地表查询）。 */
    public static final int COLUMNS_PER_TICK = 1200;

    /** 热辐射只看「地表往下多少格」，见 submit()。 */
    public static final int SURFACE_DEPTH = 8;

    /** 流体最多向下清多少格（湖/海）。 */
    public static final int MAX_FLUID_DEPTH = 64;

    private static final Map<ServerLevel, BlockEditQueue> QUEUES = new ConcurrentHashMap<>();

    private final Deque<BlockPos> thermalEdits = new ArrayDeque<>();
    /** 待扫描的列（x,z 打包成 long[]），分 tick 消化。 */
    private final Deque<long[]> pendingColumns = new ArrayDeque<>();
    /** 扫描参数快照（每 tick 复用）。 */
    private int scanYLo;
    private int scanYTop;
    private double scanRSqr;
    private final Deque<BlockPos> glassEdits = new ArrayDeque<>();

    /** 当前队列所属爆心，用于热辐射的距离判定。 */
    private double centerX;
    private double centerY;
    private double centerZ;

    private BlockEditQueue() {
    }

    public static BlockEditQueue get(ServerLevel level) {
        return QUEUES.computeIfAbsent(level, k -> new BlockEditQueue());
    }

    /**
     * 提交热辐射（100 格）方块改写任务。
     *
     * <p><b>只处理「地表」</b>：热辐射在设定上只烧得到暴露在外的部分，
     * 地下的方块既烧不到、也不需要改。所以这里先为每一列求出
     * 「最上面那个非空气方块」（skyline），再把它下面若干格一并纳入，
     * 跳过其余全部空气与被掩埋的方块。</p>
     *
     * <p>这样每列最多处理 {@link #SURFACE_DEPTH} 格而不是 ±32 格的整柱，
     * 队列体积从几十万降到几万，加载速度自然上来，服务器压力也更小。</p>
     */
    public static void submit(ServerLevel level, BlockPos center) {
        BlockEditQueue queue = get(level);
        queue.thermalEdits.clear();
        queue.pendingColumns.clear();
        queue.centerX = center.getX() + 0.5D;
        queue.centerY = center.getY() + 0.5D;
        queue.centerZ = center.getZ() + 0.5D;

        int r = (int) Math.ceil(NukeExplosion.RADIUS_THERMAL);
        int yLo = Math.max(level.getMinBuildHeight(), center.getY() - NukeExplosion.VERTICAL_HALF_HEIGHT);
        // 搜索上界给到爆心上方 96 格：覆盖地表、树、常见建筑，又不至于每列白扫 384 格。
        int ySearchTop = Math.min(level.getMaxBuildHeight() - 1, center.getY() + 96);
        double rSqr = NukeExplosion.RADIUS_THERMAL * NukeExplosion.RADIUS_THERMAL;

        // 只登记需要扫描的列，真正的地表查询分摊到后续 tick。
        //
        // 一次性同步扫完 58081 列（峰值约 46 万次方块查询）会直接把主线程
        // 卡住 3~4 秒，日志里就是 `Can't keep up! Running 3837ms or 76 ticks behind`。
        for (int x = center.getX() - r; x <= center.getX() + r; x++) {
            for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                double dx = x + 0.5D - queue.centerX;
                double dz = z + 0.5D - queue.centerZ;
                if (dx * dx + dz * dz > rSqr) {
                    continue;
                }
                queue.pendingColumns.add(new long[]{x, z});
            }
        }
        queue.scanYLo = yLo;
        queue.scanYTop = ySearchTop;
        queue.scanRSqr = rSqr;
    }

    /**
     * 分 tick 处理待扫描的列。
     *
     * @param budget 本 tick 最多处理多少列
     */
    private void scanColumns(ServerLevel level, int budget) {
        if (pendingColumns.isEmpty()) {
            return;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        while (budget > 0 && !pendingColumns.isEmpty()) {
            long[] col = pendingColumns.poll();
            budget--;
            int x = (int) col[0];
            int z = (int) col[1];
            double dx = x + 0.5D - centerX;
            double dz = z + 0.5D - centerZ;
            int yLo = scanYLo;
            int ySearchTop = scanYTop;
            double rSqr = scanRSqr;
            {

                // 找这一列「真正的地表」——从世界顶部往下扫到的第一个非空气方块。
                //
                // 这里不能用 heightmap：
                // MOTION_BLOCKING_NO_LEAVES 只记录「能阻断移动」的方块，
                //  Skipped 掉草、花、雪层、火把、地毯这些无碰撞方块。
                // 更重要的是，玩家在地表上方盖了建筑时，heightmap 给出的是建筑顶部，
                // 那确实是"天空能看到的最上方"，但**热辐射应该烧到的是地面上那一层**，
                // 建筑顶棚不应该被当成地表。所以这里坚持逐格扫描。
                //
                // 性能对策：不再从爆心+96 开始扫（那是几百万次查询的来源），
                // 改为从「爆心所在高度 + 少量余量」与「该列 chunk 的最高已知高度」中
                // 较小者开始，绝大多数列几次就能命中。
                int skyline = -1;
                int searchTop = Math.min(ySearchTop,
                        level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) + 2);
                for (int y = searchTop; y >= yLo; y--) {
                    cursor.set(x, y, z);
                    if (!level.getBlockState(cursor).isAir()) {
                        skyline = y;
                        break;
                    }
                }
                if (skyline < yLo) {
                    continue; // 这一列没有方块，跳到下一列
                }

                // 从地表往下取 SURFACE_DEPTH 格
                int bottom = Math.max(yLo, skyline - SURFACE_DEPTH);
                for (int y = skyline; y >= bottom; y--) {
                    cursor.set(x, y, z);
                    BlockState st = level.getBlockState(cursor);
                    if (st.isAir()) {
                        continue;
                    }
                    double dy = y + 0.5D - this.centerY;
                    if (dx * dx + dy * dy + dz * dz > rSqr) {
                        continue;
                    }
                    this.thermalEdits.add(cursor.immutable());
                }

                // 流体额外处理：水/岩浆会继续往下延伸很深，
                // 只取 SURFACE_DEPTH 格根本清不干净（湖泊往往有好几格深）。
                // 这里从地表继续往下扫，直到遇到非流体为止。
                if (NukeBlockRules.isWater(level.getBlockState(
                        new BlockPos(x, skyline, z)))
                        || !level.getBlockState(new BlockPos(x, skyline, z))
                        .getFluidState().isEmpty()) {
                    int fluidBottom = Math.max(yLo, skyline - MAX_FLUID_DEPTH);
                    for (int y = skyline - 1; y >= fluidBottom; y--) {
                        cursor.set(x, y, z);
                        BlockState fs = level.getBlockState(cursor);
                        if (fs.getFluidState().isEmpty()
                                && !NukeBlockRules.isWater(fs)
                                && !NukeBlockRules.isIce(fs)) {
                            break;
                        }
                        double dy = y + 0.5D - this.centerY;
                        if (dx * dx + dy * dy + dz * dz > rSqr) {
                            continue;
                        }
                        this.thermalEdits.add(cursor.immutable());
                    }
                }
            }
        }
    }

    /**
     * 用 heightmap 得到的地表高度做少量校正。
     *
     * <p>{@code MOTION_BLOCKING_NO_LEAVES} 会跳过草、花、雪层这类无碰撞方块，
     * 而热辐射恰恰要处理它们。所以从 heightmap 结果往上探几格，找到真正的最顶方块。</p>
     */
    private static int correctSkyline(ServerLevel level, BlockPos.MutableBlockPos cursor,
                                      int x, int z, int guess, int maxY) {
        // 先往下探：heightmap 可能以为某格有方块但实际已被破坏
        int y = Math.min(guess, maxY);
        for (int i = 0; i < 4 && y > level.getMinBuildHeight(); i++) {
            cursor.set(x, y, z);
            if (!level.getBlockState(cursor).isAir()) {
                return y;
            }
            y--;
        }
        // 再往上探：补上被 heightmap 忽略的无碰撞方块
        y = Math.min(guess + 1, maxY);
        for (int i = 0; i < 4 && y <= maxY; i++) {
            cursor.set(x, y, z);
            if (!level.getBlockState(cursor).isAir()) {
                return y;
            }
            y++;
        }
        return guess;
    }

    /**
     * 提交第二冲击波（160 格）的玻璃震碎任务。
     *
     * <p><b>不再把整个球体都塞进队列</b>。旧实现会把 160 格球内约 170 万个坐标
     * 全部入队，队列要跑几十秒才清空（{@code /fibnuke queue} 长时间显示"仍有待处理"），
     * 而且其中 99% 以上都不是玻璃，纯属浪费。</p>
     *
     * <p>改为：只扫描「与爆心水平距离 ≤160」的<b>区块</b>，逐格判定，
     * 只有真的是玻璃类方块才入队。入队量从百万级降到几百。</p>
     */
    public static void submitFragileGlass(ServerLevel level, BlockPos center) {
        BlockEditQueue queue = get(level);
        queue.glassEdits.clear();

        int radius = (int) Math.ceil(NukeExplosion.RADIUS_SHOCKWAVE_2);
        int chunkRadius = (radius >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        int yLo = Math.max(level.getMinBuildHeight(), center.getY() - NukeExplosion.VERTICAL_HALF_HEIGHT);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, center.getY() + NukeExplosion.VERTICAL_HALF_HEIGHT);
        double outerSqr = (double) radius * radius;
        double cx = center.getX() + 0.5D;
        double cy = center.getY() + 0.5D;
        double cz = center.getZ() + 0.5D;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int cdx = -chunkRadius; cdx <= chunkRadius; cdx++) {
            for (int cdz = -chunkRadius; cdz <= chunkRadius; cdz++) {
                int baseX = (centerChunkX + cdx) << 4;
                int baseZ = (centerChunkZ + cdz) << 4;
                // 区块已加载才扫（未加载的区块既没玻璃也不需要碎）
                if (!level.hasChunkAt(new BlockPos(baseX + 8, center.getY(), baseZ + 8))) {
                    continue;
                }
                for (int y = yLo; y <= yHi; y++) {
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int x = baseX + lx;
                            int z = baseZ + lz;
                            double dx = x + 0.5D - cx;
                            double dy = y + 0.5D - cy;
                            double dz = z + 0.5D - cz;
                            if (dx * dx + dy * dy + dz * dz > outerSqr) {
                                continue;
                            }
                            cursor.set(x, y, z);
                            // 只有确实是玻璃才入队，避免生成百万级空任务
                            if (NukeBlockRules.isFragileGlass(level.getBlockState(cursor))) {
                                queue.glassEdits.add(cursor.immutable());
                            }
                        }
                    }
                }
            }
        }
    }

    /** 每 tick 推进一次（由服务端 tick 事件调用）。 */
    public static void tick(ServerLevel level) {
        BlockEditQueue queue = QUEUES.get(level);
        if (queue != null) {
            queue.process(level);
        }
    }

    private void process(ServerLevel level) {
        int budget = BLOCKS_PER_TICK;

        // 先把待扫描的列消化掉：每 tick 最多 COLUMNS_PER_TICK 列，
        // 这样地表查询就分摊到好几秒里，不再一次性卡死主线程。
        scanColumns(level, COLUMNS_PER_TICK);
        if (!pendingColumns.isEmpty()) {
            return;
        }

        // 玻璃优先：成本低，是「第二冲击波」最直观的表现
        while (budget > 0 && !glassEdits.isEmpty()) {
            BlockPos pos = glassEdits.poll();
            if (NukeBlockRules.isFragileGlass(level.getBlockState(pos))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
            budget--;
        }

        while (budget > 0 && !thermalEdits.isEmpty()) {
            applyThermal(level, thermalEdits.poll());
            budget--;
        }

        if (thermalEdits.isEmpty() && glassEdits.isEmpty() && pendingColumns.isEmpty()) {
            QUEUES.remove(level);
        }
    }

    /**
     * 热辐射对单个方块的效果：
     * <ul>
     *   <li>树叶、草等植被 → 空气</li>
     *   <li>木头 → 碳化变种（下界木在 85 格外保留原样）</li>
     *   <li>冰、雪、水 → 空气</li>
     *   <li>实心方块顶面随机点火</li>
     * </ul>
     */
    private void applyThermal(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return;
        }

        // 树叶 / 草：消失。
        // 用 flag=2 + setBlock 而不是 destroyBlock，避免掉落物满地都是
        // （尤其是草方块变污染土时，草会一次性弹出大量种子/小麦）。
        if (NukeBlockRules.isLeaves(state) || NukeBlockRules.isGroundVegetation(state)) {
            // flag=2：只同步客户端，不触发邻居更新。
            // 若用默认的 flag=3，原版树叶的 decay 逻辑会连锁把周围一圈叶子也判成"失去支撑"，
            // 每片叶子各掉一个木棍/树苗 → 一次核爆产生上万实体，服务器直接卡死。
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            return;
        }

        // 草方块 / 泥土 / 菌丝 / 灰化土：烧成枯萎土
        if (NukeBlockRules.isSurfaceSoil(state)) {
            // 先把正上方的花草清掉，否则土变成枯萎土后花草悬空掉落
            BlockPos above = pos.above();
            BlockState aboveState = level.getBlockState(above);
            if (NukeBlockRules.isGroundVegetation(aboveState)) {
                level.setBlock(above, Blocks.AIR.defaultBlockState(), 2);
            }
            level.setBlock(pos, ModBlocks.CONTAMINATED_SOIL.get()
                    .defaultBlockState(), 2);
            return;
        }

        // 木头：碳化
        if (NukeBlockRules.isWood(state) || NukeBlockRules.isOtherWood(state)) {
            double dist = Math.sqrt(pos.distToCenterSqr(centerX, pos.getY() + 0.5D, centerZ));
            if (NukeBlockRules.isNetherWood(state) && dist > 85.0D) {
                return; // 85 格外下界木不替换
            }
            BlockState carbonized = carbonize(state);
            if (carbonized != state) {
                level.setBlock(pos, carbonized, 2);
            }
            return;
        }

        // 冰 / 雪 / 水：气化
        if (NukeBlockRules.isIce(state) || NukeBlockRules.isWater(state)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            return;
        }

        // 地表点火：只在实心方块正上方是空气时，以极低概率引燃
        if (level.random.nextFloat() < 0.004F && NukeBlockRules.canHoldDust(state)) {
            BlockPos above = pos.above();
            BlockState aboveState = level.getBlockState(above);
            if (aboveState.isAir() && level.isEmptyBlock(above)) {
                level.setBlock(above, Blocks.FIRE.defaultBlockState(), 2);
            }
        }
    }

    /**
     * 木头 → 碳化变种。
     *
     * <p>按原方块类型分别替换，保留形状：</p>
     * <ul>
     *   <li>原木 → {@code carbonized_log}（保留 AXIS 轴向）</li>
     *   <li>木板 → {@code carbonized_planks}</li>
     *   <li>楼梯 → {@code carbonized_stairs}（保留朝向/半砖形态）</li>
     *   <li>半砖 → {@code carbonized_slab}（保留 TYPE）</li>
     *   <li>其它木质（栅栏、门、活板门、告示牌……）→ {@code charred_wood_pile} 残骸堆</li>
     * </ul>
     */
    private static BlockState carbonize(BlockState state) {
        // 楼梯
        if (state.getBlock() instanceof net.minecraft.world.level.block.StairBlock) {
            BlockState stairs = ModBlocks.CARBONIZED_STAIRS.get().defaultBlockState();
            stairs = copyProperty(state, stairs, net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            stairs = copyProperty(state, stairs, net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF);
            stairs = copyProperty(state, stairs, net.minecraft.world.level.block.state.properties.BlockStateProperties.STAIRS_SHAPE);
            stairs = copyProperty(state, stairs, net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED);
            return stairs;
        }

        // 半砖
        if (state.getBlock() instanceof SlabBlock) {
            BlockState slab = ModBlocks.CARBONIZED_SLAB.get().defaultBlockState();
            slab = copyProperty(state, slab, net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE);
            slab = copyProperty(state, slab, net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED);
            return slab;
        }

        // 木板
        if (NukeBlockRules.isPlanks(state)) {
            return ModBlocks.CARBONIZED_PLANKS.get().defaultBlockState();
        }

        // 原木
        if (NukeBlockRules.isLog(state)) {
            var axisOpt = state.getOptionalValue(BlockStateProperties.AXIS);
            BlockState carbonized = ModBlocks.CARBONIZED_LOG.get().defaultBlockState();
            if (axisOpt.isPresent()) {
                return carbonized.setValue(BlockStateProperties.AXIS, axisOpt.get());
            }
            return carbonized;
        }

        // 其它木质结构 → 残骸堆
        return ModBlocks.CHARRED_WOOD_PILE.get().defaultBlockState();
    }

    /**
     * 若目标方块有同名属性，就把值复制过去。
     *
     * <p>属性是泛型的（{@code Property<T>}），这里统一按 {@code Property} 原始类型处理，
     * 因此用 {@code getValue} + 强制转换，而不是 {@code getOptionalValue}
     * （后者在原始类型上会丢失类型推断）。</p>
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copyProperty(BlockState from, BlockState to,
                                           net.minecraft.world.level.block.state.properties.Property prop) {
        if (!to.hasProperty(prop) || !from.hasProperty(prop)) {
            return to;
        }
        Comparable value = (Comparable) from.getValue(prop);
        return to.setValue(prop, value);
    }

    public static void clear(ServerLevel level) {
        BlockEditQueue queue = QUEUES.remove(level);
        if (queue != null) {
            queue.thermalEdits.clear();
            queue.glassEdits.clear();
        }
    }

    public static boolean isEmpty(ServerLevel level) {
        BlockEditQueue queue = QUEUES.get(level);
        return queue == null || (queue.thermalEdits.isEmpty() && queue.glassEdits.isEmpty()
                && queue.pendingColumns.isEmpty());
    }
}
