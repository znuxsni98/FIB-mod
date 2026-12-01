package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.init.block.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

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

    /** 每 tick 最多处理的方块数（控制光照重算与客户端区块网格重建压力）。 */
    public static final int BLOCKS_PER_TICK = 2500;

    /** 每 tick 最多扫描多少列（地表查询）。 */
    public static final int COLUMNS_PER_TICK = 600;

    /** 每 tick 最多扫描多少个区块（玻璃与松散方块）。 */
    public static final int CHUNKS_PER_TICK = 24;

    /** 单 tick 队列处理时间预算（8 毫秒），避免低配机掉 TPS。 */
    private static final long MAX_PROCESS_NANOS = 8_000_000L;

    /** 热辐射只看「地表往下多少格」，见 submit()。 */
    public static final int SURFACE_DEPTH = 8;

    /** 流体最多向下清多少格（湖/海）。 */
    public static final int MAX_FLUID_DEPTH = 64;

    private static final Map<ServerLevel, BlockEditQueue> QUEUES = new ConcurrentHashMap<>();

    /** 单次核爆的热辐射参数快照，保证多颗核弹并发时互不串扰。 */
    private record ThermalOrigin(double centerX, double centerY, double centerZ,
                                 int yLo, int ySearchTop, double rSqr) {
    }

    /** 待扫描列及其所属核爆参数。 */
    private record PendingColumn(int x, int z, ThermalOrigin origin) {
    }

    /** 待改写方块及其所属核爆参数。 */
    private record ThermalEdit(BlockPos pos, ThermalOrigin origin) {
    }

    /** 待扫描玻璃的区块任务。 */
    private record PendingGlassChunk(int chunkX, int chunkZ, double cx, double cy, double cz,
                                     int yLo, int yHi, double outerSqr) {
    }

    /** 一次核爆的松散方块共享掉落物预算（跨区块递减）。 */
    private static final class LooseDropBudget {
        int remaining;

        LooseDropBudget(int remaining) {
            this.remaining = remaining;
        }
    }

    /** 待扫描松散方块的区块任务。 */
    private record PendingLooseChunk(int chunkX, int chunkZ, double cx, double cy, double cz,
                                     int yLo, int yHi, double rSqr, double radius,
                                     LooseDropBudget budget) {
    }

    private final Deque<ThermalEdit> thermalEdits = new ArrayDeque<>();
    /** 待扫描的列，分 tick 消化。 */
    private final Deque<PendingColumn> pendingColumns = new ArrayDeque<>();
    private final Deque<PendingGlassChunk> pendingGlassChunks = new ArrayDeque<>();
    private final Deque<PendingLooseChunk> pendingLooseChunks = new ArrayDeque<>();
    private final Deque<BlockPos> glassEdits = new ArrayDeque<>();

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
        // 不清空已有队列：多颗核弹同时引爆时各自追加，互不覆盖
        double cx = center.getX() + 0.5D;
        double cy = center.getY() + 0.5D;
        double cz = center.getZ() + 0.5D;

        int r = (int) Math.ceil(NukeExplosion.RADIUS_THERMAL);
        int yLo = Math.max(level.getMinBuildHeight(), center.getY() - NukeExplosion.VERTICAL_HALF_HEIGHT);
        // 搜索上界给到爆心上方 96 格：覆盖地表、树、常见建筑，又不至于每列白扫 384 格。
        int ySearchTop = Math.min(level.getMaxBuildHeight() - 1, center.getY() + 96);
        double rSqr = NukeExplosion.RADIUS_THERMAL * NukeExplosion.RADIUS_THERMAL;
        ThermalOrigin origin = new ThermalOrigin(cx, cy, cz, yLo, ySearchTop, rSqr);

        // 只登记需要扫描的列，真正的地表查询分摊到后续 tick。
        //
        // 一次性同步扫完 58081 列（峰值约 46 万次方块查询）会直接把主线程
        // 卡住 3~4 秒，日志里就是 `Can't keep up! Running 3837ms or 76 ticks behind`。
        for (int x = center.getX() - r; x <= center.getX() + r; x++) {
            for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                double dx = x + 0.5D - cx;
                double dz = z + 0.5D - cz;
                if (dx * dx + dz * dz > rSqr) {
                    continue;
                }
                queue.pendingColumns.add(new PendingColumn(x, z, origin));
            }
        }
    }

    /**
     * 分 tick 处理待扫描的列。
     *
     * @param budget 本 tick 最多处理多少列
     */
    private void scanColumns(ServerLevel level, int budget, long deadlineNanos) {
        if (pendingColumns.isEmpty()) {
            return;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        while (budget > 0 && !pendingColumns.isEmpty()) {
            if ((budget & 63) == 0 && System.nanoTime() >= deadlineNanos) {
                break;
            }
            PendingColumn col = pendingColumns.poll();
            budget--;
            int x = col.x();
            int z = col.z();
            ThermalOrigin origin = col.origin();
            double dx = x + 0.5D - origin.centerX();
            double dz = z + 0.5D - origin.centerZ();
            int yLo = origin.yLo();
            int ySearchTop = origin.ySearchTop();
            double rSqr = origin.rSqr();

            // 找这一列「真正的地表」——从世界顶部往下扫到的第一个非空气方块。
            int skyline = -1;
            BlockState skylineState = null;
            int searchTop = Math.min(ySearchTop,
                    level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) + 2);
            for (int y = searchTop; y >= yLo; y--) {
                cursor.set(x, y, z);
                BlockState st = level.getBlockState(cursor);
                if (!st.isAir()) {
                    skyline = y;
                    skylineState = st;
                    break;
                }
            }
            if (skyline < yLo || skylineState == null) {
                continue; // 这一列没有方块，跳到下一列
            }

            // 从地表往下取 SURFACE_DEPTH 格
            int bottom = Math.max(yLo, skyline - SURFACE_DEPTH);
            for (int y = skyline; y >= bottom; y--) {
                cursor.set(x, y, z);
                BlockState st = (y == skyline) ? skylineState : level.getBlockState(cursor);
                if (st.isAir()) {
                    continue;
                }
                double dy = y + 0.5D - origin.centerY();
                if (dx * dx + dy * dy + dz * dz > rSqr) {
                    continue;
                }
                this.thermalEdits.add(new ThermalEdit(cursor.immutable(), origin));
            }

            // 流体额外处理：水/岩浆会继续往下延伸很深
            if (NukeBlockRules.isWater(skylineState) || !skylineState.getFluidState().isEmpty()) {
                int fluidBottom = Math.max(yLo, skyline - MAX_FLUID_DEPTH);
                for (int y = skyline - 1; y >= fluidBottom; y--) {
                    cursor.set(x, y, z);
                    BlockState fs = level.getBlockState(cursor);
                    if (fs.getFluidState().isEmpty()
                            && !NukeBlockRules.isWater(fs)
                            && !NukeBlockRules.isIce(fs)) {
                        break;
                    }
                    double dy = y + 0.5D - origin.centerY();
                    if (dx * dx + dy * dy + dz * dz > rSqr) {
                        continue;
                    }
                    this.thermalEdits.add(new ThermalEdit(cursor.immutable(), origin));
                }
            }
        }
    }

    /**
     * 提交第二冲击波（160 格）的玻璃震碎任务（仅登记已加载区块，实际扫描分 tick 进行）。
     */
    public static void submitFragileGlass(ServerLevel level, BlockPos center) {
        BlockEditQueue queue = get(level);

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

        for (int cdx = -chunkRadius; cdx <= chunkRadius; cdx++) {
            for (int cdz = -chunkRadius; cdz <= chunkRadius; cdz++) {
                int chunkX = centerChunkX + cdx;
                int chunkZ = centerChunkZ + cdz;
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) != null) {
                    queue.pendingGlassChunks.add(new PendingGlassChunk(
                            chunkX, chunkZ, cx, cy, cz, yLo, yHi, outerSqr));
                }
            }
        }
    }

    /**
     * 提交第一冲击波（80 格）的松散方块吹飞任务（仅登记已加载区块，实际扫描分 tick 进行）。
     */
    public static void submitLooseBlocks(ServerLevel level, BlockPos center, int maxDrops) {
        BlockEditQueue queue = get(level);

        double radius = NukeExplosion.RADIUS_SHOCKWAVE;
        int r = (int) Math.ceil(radius);
        int chunkRadius = (r >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        int yLo = Math.max(level.getMinBuildHeight(), center.getY() - 24);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, center.getY() + 24);
        double rSqr = radius * radius;
        double cx = center.getX() + 0.5D;
        double cy = center.getY() + 0.5D;
        double cz = center.getZ() + 0.5D;
        LooseDropBudget budget = new LooseDropBudget(maxDrops);

        for (int cdx = -chunkRadius; cdx <= chunkRadius; cdx++) {
            for (int cdz = -chunkRadius; cdz <= chunkRadius; cdz++) {
                int chunkX = centerChunkX + cdx;
                int chunkZ = centerChunkZ + cdz;
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) != null) {
                    queue.pendingLooseChunks.add(new PendingLooseChunk(
                            chunkX, chunkZ, cx, cy, cz, yLo, yHi, rSqr, radius, budget));
                }
            }
        }
    }

    /** 利用 LevelChunkSection 跳过全空气段，快速扫描玻璃方块。 */
    private void scanGlassChunks(ServerLevel level, int chunkBudget, long deadlineNanos) {
        while (chunkBudget > 0 && !pendingGlassChunks.isEmpty()) {
            if (System.nanoTime() >= deadlineNanos) {
                break;
            }
            PendingGlassChunk task = pendingGlassChunks.poll();
            chunkBudget--;
            LevelChunk chunk = level.getChunkSource().getChunkNow(task.chunkX(), task.chunkZ());
            if (chunk == null) {
                continue;
            }

            int baseX = task.chunkX() << 4;
            int baseZ = task.chunkZ() << 4;
            LevelChunkSection[] sections = chunk.getSections();
            int minSecIdx = chunk.getSectionIndex(task.yLo());
            int maxSecIdx = chunk.getSectionIndex(task.yHi());

            for (int secIdx = Math.max(0, minSecIdx); secIdx <= Math.min(sections.length - 1, maxSecIdx); secIdx++) {
                LevelChunkSection section = sections[secIdx];
                if (section == null || section.hasOnlyAir()) {
                    continue; // 直接跳过 4096 格全空气段
                }
                int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
                int localYStart = Math.max(0, task.yLo() - secBaseY);
                int localYEnd = Math.min(15, task.yHi() - secBaseY);
                for (int ly = localYStart; ly <= localYEnd; ly++) {
                    int y = secBaseY + ly;
                    double dy = y + 0.5D - task.cy();
                    double dySqr = dy * dy;
                    for (int lx = 0; lx < 16; lx++) {
                        int x = baseX + lx;
                        double dx = x + 0.5D - task.cx();
                        double dxSqr = dx * dx + dySqr;
                        if (dxSqr > task.outerSqr()) {
                            continue;
                        }
                        for (int lz = 0; lz < 16; lz++) {
                            int z = baseZ + lz;
                            double dz = z + 0.5D - task.cz();
                            if (dxSqr + dz * dz > task.outerSqr()) {
                                continue;
                            }
                            if (NukeBlockRules.isFragileGlass(section.getBlockState(lx, ly, lz))) {
                                glassEdits.add(new BlockPos(x, y, z));
                            }
                        }
                    }
                }
            }
        }
    }

    /** 利用 LevelChunkSection 跳过全空气段，分 tick 吹飞松散方块。 */
    private void scanLooseChunks(ServerLevel level, int chunkBudget, long deadlineNanos) {
        while (chunkBudget > 0 && !pendingLooseChunks.isEmpty()) {
            if (System.nanoTime() >= deadlineNanos) {
                break;
            }
            PendingLooseChunk task = pendingLooseChunks.poll();
            chunkBudget--;
            LevelChunk chunk = level.getChunkSource().getChunkNow(task.chunkX(), task.chunkZ());
            if (chunk == null) {
                continue;
            }

            int baseX = task.chunkX() << 4;
            int baseZ = task.chunkZ() << 4;
            LevelChunkSection[] sections = chunk.getSections();
            int minSecIdx = chunk.getSectionIndex(task.yLo());
            int maxSecIdx = chunk.getSectionIndex(task.yHi());

            for (int secIdx = Math.max(0, minSecIdx); secIdx <= Math.min(sections.length - 1, maxSecIdx); secIdx++) {
                LevelChunkSection section = sections[secIdx];
                if (section == null || section.hasOnlyAir()) {
                    continue;
                }
                int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
                int localYStart = Math.max(0, task.yLo() - secBaseY);
                int localYEnd = Math.min(15, task.yHi() - secBaseY);
                for (int ly = localYStart; ly <= localYEnd; ly++) {
                    int y = secBaseY + ly;
                    double dy = y + 0.5D - task.cy();
                    double dySqr = dy * dy;
                    for (int lx = 0; lx < 16; lx++) {
                        int x = baseX + lx;
                        double dx = x + 0.5D - task.cx();
                        double dxSqr = dx * dx + dySqr;
                        if (dxSqr > task.rSqr()) {
                            continue;
                        }
                        for (int lz = 0; lz < 16; lz++) {
                            int z = baseZ + lz;
                            double dz = z + 0.5D - task.cz();
                            double distSqr = dxSqr + dz * dz;
                            if (distSqr > task.rSqr()) {
                                continue;
                            }
                            BlockState state = section.getBlockState(lx, ly, lz);
                            if (!NukeExplosion.isLooseBlock(state)) {
                                continue;
                            }
                            double dist = Math.sqrt(distSqr);
                            double strength = 1.0D - (dist / task.radius());
                            if (strength <= 0.0D || level.random.nextDouble() > strength) {
                                continue;
                            }
                            BlockPos pos = new BlockPos(x, y, z);
                            if (task.budget().remaining <= 0) {
                                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                                continue;
                            }
                            java.util.List<ItemStack> drops = Block.getDrops(state, level, pos, null);
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                            task.budget().remaining--;
                            for (ItemStack drop : drops) {
                                ItemEntity item = new ItemEntity(level,
                                        x + 0.5D, y + 0.5D, z + 0.5D, drop);
                                item.setDeltaMovement(dx * 0.08D * strength,
                                        0.25D + strength * 0.5D,
                                        dz * 0.08D * strength);
                                level.addFreshEntity(item);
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
        long deadlineNanos = System.nanoTime() + MAX_PROCESS_NANOS;
        int budget = BLOCKS_PER_TICK;

        // 1. 优先处理玻璃与松散方块区块扫描（LevelChunkSection 快速路径）
        scanGlassChunks(level, CHUNKS_PER_TICK, deadlineNanos);
        scanLooseChunks(level, CHUNKS_PER_TICK, deadlineNanos);

        // 2. 分 tick 消化待扫描地表列
        if (System.nanoTime() < deadlineNanos) {
            scanColumns(level, COLUMNS_PER_TICK, deadlineNanos);
        }

        // 3. 玻璃优先写入：成本低，是「第二冲击波」最直观的表现
        while (budget > 0 && !glassEdits.isEmpty() && System.nanoTime() < deadlineNanos) {
            BlockPos pos = glassEdits.poll();
            if (NukeBlockRules.isFragileGlass(level.getBlockState(pos))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
            budget--;
        }

        // 4. 热辐射方块改写
        while (budget > 0 && !thermalEdits.isEmpty() && System.nanoTime() < deadlineNanos) {
            applyThermal(level, thermalEdits.poll());
            budget--;
        }

        if (thermalEdits.isEmpty() && glassEdits.isEmpty() && pendingColumns.isEmpty()
                && pendingGlassChunks.isEmpty() && pendingLooseChunks.isEmpty()) {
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
    private void applyThermal(ServerLevel level, ThermalEdit edit) {
        BlockPos pos = edit.pos();
        ThermalOrigin origin = edit.origin();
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
            double dist = Math.sqrt(pos.distToCenterSqr(origin.centerX(), pos.getY() + 0.5D, origin.centerZ()));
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
            queue.pendingColumns.clear();
            queue.pendingGlassChunks.clear();
            queue.pendingLooseChunks.clear();
            queue.glassEdits.clear();
        }
    }

    /** 服务器停止时清空所有维度的方块改写队列。 */
    public static void clearAll() {
        for (BlockEditQueue queue : QUEUES.values()) {
            queue.thermalEdits.clear();
            queue.pendingColumns.clear();
            queue.pendingGlassChunks.clear();
            queue.pendingLooseChunks.clear();
            queue.glassEdits.clear();
        }
        QUEUES.clear();
    }

    public static boolean isEmpty(ServerLevel level) {
        BlockEditQueue queue = QUEUES.get(level);
        return queue == null || (queue.thermalEdits.isEmpty() && queue.glassEdits.isEmpty()
                && queue.pendingColumns.isEmpty()
                && queue.pendingGlassChunks.isEmpty() && queue.pendingLooseChunks.isEmpty());
    }
}
