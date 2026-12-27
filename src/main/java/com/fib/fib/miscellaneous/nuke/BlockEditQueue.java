package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.block.custom.nuke.ContaminatedSoilBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 区块级分 tick 核爆地形改写队列（高性能版）。
 *
 * <p>核心优化：</p>
 * <ul>
 *   <li><b>区块聚合 + 由近及远推进</b>：以 {@link ChunkPos} 为单位入队，消灭百万级碎对象分配；</li>
 *   <li><b>{@link FastChunkEditor} 直写</b>：直接改写 {@link LevelChunkSection}，每区块末尾统一刷高度图、光照段状态并发送单次整块数据包；</li>
 *   <li><b>调色板剪枝 {@code section.maybeHas(...)}</b>：O(调色板大小) 跳过不含玻璃/松散方块的整段；</li>
 *   <li><b>火球整段全包围快路径</b>：8 顶点全在火球内且无黑曜石/不可破坏方块的 16×16×16 段直接清空；</li>
 *   <li><b>绝不触发未加载区块</b>：超出视距的区块登记至 {@link PendingNukeChunksSavedData}，待玩家走近加载时无缝补完。</li>
 * </ul>
 */
public final class BlockEditQueue {

    /** 单 tick 队列处理时间预算（8 毫秒），严格保住 18~20 TPS。 */
    private static final long MAX_PROCESS_NANOS = 8_000_000L;

    /** 单 tick 最多处理多少个区块（防单 tick 客户端整块数据包瞬时过多）。 */
    private static final int MAX_CHUNKS_PER_TICK = 12;

    /** 热辐射从地表向下处理的深度（格）。 */
    public static final int SURFACE_DEPTH = 8;

    /** 流体最多向下清除的深度（格）。 */
    public static final int MAX_FLUID_DEPTH = 64;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
    private static final BlockState DEEPSLATE_DIAMOND = Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState();
    private static final BlockState FIRE = Blocks.FIRE.defaultBlockState();

    private static final Map<ServerLevel, BlockEditQueue> QUEUES = new ConcurrentHashMap<>();

    /** 一次核爆的松散方块共享掉落物预算（跨区块递减）。 */
    private static final class LooseDropBudget {
        int remaining;

        LooseDropBudget(int remaining) {
            this.remaining = remaining;
        }
    }

    /** 单区块核爆处理任务。 */
    private record ChunkBlastTask(
            int chunkX,
            int chunkZ,
            PendingNukeChunksSavedData.NukeRecord record,
            LooseDropBudget dropBudget
    ) {
    }

    private final Deque<ChunkBlastTask> chunkTasks = new ArrayDeque<>();

    private BlockEditQueue() {
    }

    public static BlockEditQueue get(ServerLevel level) {
        return QUEUES.computeIfAbsent(level, k -> new BlockEditQueue());
    }

    /**
     * 提交一次完整核爆的所有受影响区块：
     * <ul>
     *   <li>已加载区块按距爆心由近及远排序入队，分 tick 推进；</li>
     *   <li>未加载区块批量写入 {@link PendingNukeChunksSavedData}，日后加载时自动补完。</li>
     * </ul>
     */
    public static void submitNuke(ServerLevel level, BlockPos center, int maxLooseDrops) {
        BlockEditQueue queue = get(level);
        PendingNukeChunksSavedData pendingData = PendingNukeChunksSavedData.get(level);

        double cx = center.getX() + 0.5D;
        double cy = center.getY() + 0.5D;
        double cz = center.getZ() + 0.5D;

        PendingNukeChunksSavedData.NukeRecord record = pendingData.createRecord(
                cx, cy, cz,
                NukeExplosion.RADIUS_FIREBALL,
                NukeExplosion.RADIUS_BLAST,
                NukeExplosion.SOIL_SCORCH_RADIUS,
                NukeExplosion.RADIUS_SHOCKWAVE,
                NukeExplosion.RADIUS_THERMAL,
                NukeExplosion.RADIUS_SHOCKWAVE_2,
                NukeExplosion.BLAST_SURVIVE_RESISTANCE_SCALED,
                NukeExplosion.VERTICAL_HALF_HEIGHT
        );

        double maxRadius = Math.max(record.glassRadius,
                Math.max(record.thermalRadius, Math.max(record.blastRadius, record.scorchRadius)));
        double maxRadiusSqr = maxRadius * maxRadius;
        int chunkRadius = ((int) Math.ceil(maxRadius) >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        List<long[]> loadedSorted = new ArrayList<>();
        List<Long> unloadedKeys = new ArrayList<>();

        for (int cdx = -chunkRadius; cdx <= chunkRadius; cdx++) {
            for (int cdz = -chunkRadius; cdz <= chunkRadius; cdz++) {
                int chunkX = centerChunkX + cdx;
                int chunkZ = centerChunkZ + cdz;
                double minDistSqr = chunkMinHorizDistSqr(chunkX, chunkZ, cx, cz);
                if (minDistSqr > maxRadiusSqr) {
                    continue;
                }
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) != null) {
                    loadedSorted.add(new long[]{chunkX, chunkZ, Double.doubleToLongBits(minDistSqr)});
                } else {
                    unloadedKeys.add(ChunkPos.asLong(chunkX, chunkZ));
                }
            }
        }

        // 由近及远排序，配合火球与冲击波由内向外扩散的视觉观感
        loadedSorted.sort(Comparator.comparingDouble(a -> Double.longBitsToDouble(a[2])));

        LooseDropBudget budget = new LooseDropBudget(maxLooseDrops);
        for (long[] entry : loadedSorted) {
            queue.chunkTasks.add(new ChunkBlastTask((int) entry[0], (int) entry[1], record, budget));
        }

        if (!unloadedKeys.isEmpty()) {
            pendingData.registerUnloadedChunks(record, unloadedKeys);
        }
    }

    /**
     * 供 {@code ChunkEvent.Load} 调用：把刚加载的延迟标记区块推入队列，下一 tick 异步处理。
     */
    public static void submitDeferredChunk(ServerLevel level, ChunkPos pos,
                                           PendingNukeChunksSavedData.NukeRecord record) {
        get(level).chunkTasks.add(new ChunkBlastTask(pos.x, pos.z, record, null));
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
        int chunksProcessed = 0;

        while (chunksProcessed < MAX_CHUNKS_PER_TICK && !chunkTasks.isEmpty()) {
            if (chunksProcessed > 0 && System.nanoTime() >= deadlineNanos) {
                break;
            }
            ChunkBlastTask task = chunkTasks.poll();
            LevelChunk chunk = level.getChunkSource().getChunkNow(task.chunkX(), task.chunkZ());
            if (chunk == null) {
                // 等待期间被卸载了，回写延迟标记，下次加载时再补完
                PendingNukeChunksSavedData.get(level)
                        .registerSingleUnloadedChunk(task.record(), ChunkPos.asLong(task.chunkX(), task.chunkZ()));
                continue;
            }
            processChunk(level, chunk, task.record(), task.dropBudget());
            chunksProcessed++;
        }

        if (chunkTasks.isEmpty()) {
            QUEUES.remove(level);
        }
    }

    /** 对单个已加载区块一次性完成所有命中的核爆阶段并批量刷包。 */
    private static void processChunk(ServerLevel level, LevelChunk chunk,
                                     PendingNukeChunksSavedData.NukeRecord rec,
                                     LooseDropBudget dropBudget) {
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        double minHorizDistSqr = chunkMinHorizDistSqr(chunkX, chunkZ, rec.cx, rec.cz);

        FastChunkEditor editor = new FastChunkEditor(level, chunk);
        BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

        // 1. 火球与爆轰层（完整球体）
        if (minHorizDistSqr <= rec.blastRadius * rec.blastRadius) {
            applyBlastToChunk(level, chunk, editor, rec, scratchPos);
        }

        // 2. 表层焦土（爆心周围立即变污染土）
        if (minHorizDistSqr <= rec.scorchRadius * rec.scorchRadius) {
            applyScorchToChunk(level, chunk, editor, rec, scratchPos);
        }

        // 3. 第一冲击波：吹飞松散方块（使用调色板 maybeHas 剪枝）
        if (minHorizDistSqr <= rec.looseRadius * rec.looseRadius) {
            applyLooseToChunk(level, chunk, editor, rec, dropBudget, scratchPos);
        }

        // 4. 热辐射层：地表植被、木头碳化、水冰蒸发、零星点火（按列直接查区块高度图，零对象分配）
        if (minHorizDistSqr <= rec.thermalRadius * rec.thermalRadius) {
            applyThermalToChunk(level, chunk, editor, rec, scratchPos);
        }

        // 5. 第二冲击波：震碎玻璃（使用调色板 maybeHas 剪枝）
        if (minHorizDistSqr <= rec.glassRadius * rec.glassRadius) {
            applyGlassToChunk(chunk, editor, rec);
        }

        editor.flush();
    }

    // =========================================================================
    // 1. 火球与爆轰层
    // =========================================================================

    private static void applyBlastToChunk(ServerLevel level, LevelChunk chunk, FastChunkEditor editor,
                                          PendingNukeChunksSavedData.NukeRecord rec,
                                          BlockPos.MutableBlockPos scratchPos) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int rBlast = (int) Math.ceil(rec.blastRadius);
        int yLo = Math.max(level.getMinBuildHeight(), (int) Math.floor(rec.cy) - rBlast);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, (int) Math.ceil(rec.cy) + rBlast);

        double fireballR = rec.fireballRadius;
        double fireballRSqr = fireballR * fireballR;
        double coalOuterR = fireballR + NukeExplosion.COAL_BAND_WIDTH;
        double coalOuterRSqr = coalOuterR * coalOuterR;
        double blastRSqr = rec.blastRadius * rec.blastRadius;
        double lavaInnerRSqr = Math.max(14.0D * 14.0D, fireballRSqr);

        LevelChunkSection[] sections = chunk.getSections();
        int minSecIdx = Math.max(0, chunk.getSectionIndex(yLo));
        int maxSecIdx = Math.min(sections.length - 1, chunk.getSectionIndex(yHi));

        for (int secIdx = minSecIdx; secIdx <= maxSecIdx; secIdx++) {
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;

            // 快路径：整段 8 顶点全在火球内，且调色板不含黑曜石或不可破坏方块 -> 整段直接清空
            if (isSectionFullyInsideSphere(baseX, secBaseY, baseZ, rec.cx, rec.cy, rec.cz, fireballRSqr)
                    && !section.maybeHas(BlockEditQueue::needsSpecialFireballCheck)) {
                editor.clearSectionToAir(secIdx);
                continue;
            }

            int localYStart = Math.max(0, yLo - secBaseY);
            int localYEnd = Math.min(15, yHi - secBaseY);

            for (int ly = localYStart; ly <= localYEnd; ly++) {
                int y = secBaseY + ly;
                double dy = y + 0.5D - rec.cy;
                double dySqr = dy * dy;
                if (dySqr > blastRSqr) {
                    continue;
                }
                for (int lx = 0; lx < 16; lx++) {
                    int x = baseX + lx;
                    double dx = x + 0.5D - rec.cx;
                    double dxdySqr = dx * dx + dySqr;
                    if (dxdySqr > blastRSqr) {
                        continue;
                    }
                    for (int lz = 0; lz < 16; lz++) {
                        int z = baseZ + lz;
                        double dz = z + 0.5D - rec.cz;
                        double distSqr = dxdySqr + dz * dz;
                        if (distSqr > blastRSqr) {
                            continue;
                        }
                        BlockState state = section.getBlockState(lx, ly, lz);
                        if (state.isAir()) {
                            continue;
                        }

                        // 黑曜石 / 哭泣黑曜石 → 岩浆源
                        if (NukeBlockRules.isObsidian(state)) {
                            editor.setBlock(x, y, z, LAVA);
                            continue;
                        }

                        // 液体显式清除
                        if (!state.getFluidState().isEmpty() || NukeBlockRules.isWater(state)) {
                            editor.setBlock(x, y, z, AIR);
                            continue;
                        }

                        scratchPos.set(x, y, z);
                        if (distSqr <= fireballRSqr) {
                            if (NukeBlockRules.isDestructible(level, scratchPos, state)) {
                                editor.setBlock(x, y, z, AIR);
                            }
                        } else if (distSqr <= coalOuterRSqr) {
                            if (isCoalBlock(state)) {
                                editor.setBlock(x, y, z, DEEPSLATE_DIAMOND);
                            } else if (state.getBlock().getExplosionResistance() < rec.blastSurviveResistance
                                    && NukeBlockRules.isDestructible(level, scratchPos, state)) {
                                editor.setBlock(x, y, z, AIR);
                            }
                        } else {
                            if (distSqr >= lavaInnerRSqr && state.is(Blocks.STONE)
                                    && level.random.nextFloat() < 0.06F) {
                                editor.setBlock(x, y, z, LAVA);
                            } else if (state.getBlock().getExplosionResistance() < rec.blastSurviveResistance
                                    && NukeBlockRules.isDestructible(level, scratchPos, state)) {
                                editor.setBlock(x, y, z, AIR);
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean needsSpecialFireballCheck(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (NukeBlockRules.isObsidian(state)) {
            return true;
        }
        return state.getBlock().defaultDestroyTime() < 0.0F
                && state.getFluidState().isEmpty()
                && !NukeBlockRules.isWater(state);
    }

    private static boolean isCoalBlock(BlockState state) {
        return state.is(Blocks.COAL_ORE)
                || state.is(Blocks.DEEPSLATE_COAL_ORE)
                || state.is(Blocks.COAL_BLOCK);
    }

    // =========================================================================
    // 2. 表层焦土
    // =========================================================================

    private static void applyScorchToChunk(ServerLevel level, LevelChunk chunk, FastChunkEditor editor,
                                           PendingNukeChunksSavedData.NukeRecord rec,
                                           BlockPos.MutableBlockPos scratchPos) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        double rSqr = rec.scorchRadius * rec.scorchRadius;
        int yLo = Math.max(level.getMinBuildHeight(), (int) Math.floor(rec.cy) - 24);
        int yHiLimit = Math.min(level.getMaxBuildHeight() - 1, (int) Math.ceil(rec.cy) + 24);
        BlockState contaminatedSoil = ModBlocks.CONTAMINATED_SOIL.get().defaultBlockState();

        for (int lx = 0; lx < 16; lx++) {
            int x = baseX + lx;
            double dx = x + 0.5D - rec.cx;
            double dxSqr = dx * dx;
            if (dxSqr > rSqr) {
                continue;
            }
            for (int lz = 0; lz < 16; lz++) {
                int z = baseZ + lz;
                double dz = z + 0.5D - rec.cz;
                if (dxSqr + dz * dz > rSqr) {
                    continue;
                }
                int surfaceY = Math.min(yHiLimit, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) + 1);
                for (int y = surfaceY; y >= yLo; y--) {
                    BlockState state = getBlockStateInChunk(chunk, lx, y, lz);
                    if (state.isAir()) {
                        continue;
                    }
                    if (!ContaminatedSoilBlock.isContaminable(state)) {
                        break;
                    }
                    BlockState above = getBlockStateInChunk(chunk, lx, y + 1, lz);
                    scratchPos.set(x, y + 1, z);
                    if (!above.isSolidRender(level, scratchPos)) {
                        editor.setBlock(x, y, z, contaminatedSoil);
                    }
                    break;
                }
            }
        }
    }

    // =========================================================================
    // 3. 第一冲击波：松散方块
    // =========================================================================

    private static void applyLooseToChunk(ServerLevel level, LevelChunk chunk, FastChunkEditor editor,
                                          PendingNukeChunksSavedData.NukeRecord rec,
                                          LooseDropBudget dropBudget,
                                          BlockPos.MutableBlockPos scratchPos) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int yLo = Math.max(level.getMinBuildHeight(), (int) Math.floor(rec.cy) - 32);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, (int) Math.ceil(rec.cy) + 32);
        double rSqr = rec.looseRadius * rec.looseRadius;

        LevelChunkSection[] sections = chunk.getSections();
        int minSecIdx = Math.max(0, chunk.getSectionIndex(yLo));
        int maxSecIdx = Math.min(sections.length - 1, chunk.getSectionIndex(yHi));

        for (int secIdx = minSecIdx; secIdx <= maxSecIdx; secIdx++) {
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(NukeExplosion::isLooseBlock)) {
                continue; // 调色板剪枝：整段无松散方块直接 O(1) 跳过
            }
            int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
            int localYStart = Math.max(0, yLo - secBaseY);
            int localYEnd = Math.min(15, yHi - secBaseY);

            for (int ly = localYStart; ly <= localYEnd; ly++) {
                int y = secBaseY + ly;
                double dy = y + 0.5D - rec.cy;
                double dySqr = dy * dy;
                for (int lx = 0; lx < 16; lx++) {
                    int x = baseX + lx;
                    double dx = x + 0.5D - rec.cx;
                    double dxdySqr = dx * dx + dySqr;
                    if (dxdySqr > rSqr) {
                        continue;
                    }
                    for (int lz = 0; lz < 16; lz++) {
                        int z = baseZ + lz;
                        double dz = z + 0.5D - rec.cz;
                        double distSqr = dxdySqr + dz * dz;
                        if (distSqr > rSqr) {
                            continue;
                        }
                        BlockState state = section.getBlockState(lx, ly, lz);
                        if (!NukeExplosion.isLooseBlock(state)) {
                            continue;
                        }
                        double dist = Math.sqrt(distSqr);
                        double strength = 1.0D - (dist / rec.looseRadius);
                        if (strength <= 0.0D || level.random.nextDouble() > strength) {
                            continue;
                        }
                        editor.setBlock(x, y, z, AIR);
                        if (dropBudget != null && dropBudget.remaining > 0) {
                            scratchPos.set(x, y, z);
                            List<ItemStack> drops = Block.getDrops(state, level, scratchPos, null);
                            dropBudget.remaining--;
                            for (ItemStack drop : drops) {
                                ItemEntity item = new ItemEntity(level, x + 0.5D, y + 0.5D, z + 0.5D, drop);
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

    // =========================================================================
    // 4. 热辐射层（地表扫描 + 就地改写）
    // =========================================================================

    private static void applyThermalToChunk(ServerLevel level, LevelChunk chunk, FastChunkEditor editor,
                                            PendingNukeChunksSavedData.NukeRecord rec,
                                            BlockPos.MutableBlockPos scratchPos) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        double rSqr = rec.thermalRadius * rec.thermalRadius;
        int yLo = Math.max(level.getMinBuildHeight(), (int) Math.floor(rec.cy) - rec.outerHalfHeight);
        int ySearchTop = Math.min(level.getMaxBuildHeight() - 1, (int) Math.ceil(rec.cy) + 96);
        BlockState contaminatedSoil = ModBlocks.CONTAMINATED_SOIL.get().defaultBlockState();
        double netherWoodThresholdSqr = 85.0D * 85.0D;

        for (int lx = 0; lx < 16; lx++) {
            int x = baseX + lx;
            double dx = x + 0.5D - rec.cx;
            double dxSqr = dx * dx;
            if (dxSqr > rSqr) {
                continue;
            }
            for (int lz = 0; lz < 16; lz++) {
                int z = baseZ + lz;
                double dz = z + 0.5D - rec.cz;
                double horizSqr = dxSqr + dz * dz;
                if (horizSqr > rSqr) {
                    continue;
                }

                int searchTop = Math.min(ySearchTop,
                        chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) + 2);
                int skyline = -1;
                BlockState skylineState = null;
                for (int y = searchTop; y >= yLo; y--) {
                    BlockState st = getBlockStateInChunk(chunk, lx, y, lz);
                    if (!st.isAir()) {
                        skyline = y;
                        skylineState = st;
                        break;
                    }
                }
                if (skyline < yLo || skylineState == null) {
                    continue;
                }

                int bottom = Math.max(yLo, skyline - SURFACE_DEPTH);
                for (int y = skyline; y >= bottom; y--) {
                    BlockState st = (y == skyline) ? skylineState : getBlockStateInChunk(chunk, lx, y, lz);
                    if (st.isAir()) {
                        continue;
                    }
                    double dy = y + 0.5D - rec.cy;
                    if (horizSqr + dy * dy > rSqr) {
                        continue;
                    }
                    applyThermalBlock(level, chunk, editor, lx, lz, x, y, z, st,
                            horizSqr, netherWoodThresholdSqr, contaminatedSoil);
                }

                // 流体向下延伸清除
                if (NukeBlockRules.isWater(skylineState) || !skylineState.getFluidState().isEmpty()) {
                    int fluidBottom = Math.max(yLo, skyline - MAX_FLUID_DEPTH);
                    for (int y = skyline - 1; y >= fluidBottom; y--) {
                        BlockState fs = getBlockStateInChunk(chunk, lx, y, lz);
                        if (fs.getFluidState().isEmpty()
                                && !NukeBlockRules.isWater(fs)
                                && !NukeBlockRules.isIce(fs)) {
                            break;
                        }
                        double dy = y + 0.5D - rec.cy;
                        if (horizSqr + dy * dy > rSqr) {
                            continue;
                        }
                        editor.setBlock(x, y, z, AIR);
                    }
                }
            }
        }
    }

    private static void applyThermalBlock(ServerLevel level, LevelChunk chunk, FastChunkEditor editor,
                                          int lx, int lz, int x, int y, int z, BlockState state,
                                          double horizSqr, double netherWoodThresholdSqr,
                                          BlockState contaminatedSoil) {
        if (NukeBlockRules.isLeaves(state) || NukeBlockRules.isGroundVegetation(state)) {
            editor.setBlock(x, y, z, AIR);
            return;
        }
        if (NukeBlockRules.isSurfaceSoil(state)) {
            BlockState above = getBlockStateInChunk(chunk, lx, y + 1, lz);
            if (NukeBlockRules.isGroundVegetation(above)) {
                editor.setBlock(x, y + 1, z, AIR);
            }
            editor.setBlock(x, y, z, contaminatedSoil);
            return;
        }
        if (NukeBlockRules.isWood(state) || NukeBlockRules.isOtherWood(state)) {
            if (NukeBlockRules.isNetherWood(state) && horizSqr > netherWoodThresholdSqr) {
                return;
            }
            BlockState carbonized = carbonize(state);
            if (carbonized != state) {
                editor.setBlock(x, y, z, carbonized);
            }
            return;
        }
        if (NukeBlockRules.isIce(state) || NukeBlockRules.isWater(state)) {
            editor.setBlock(x, y, z, AIR);
            return;
        }
        if (level.random.nextFloat() < 0.004F && NukeBlockRules.canHoldDust(state)) {
            BlockState above = getBlockStateInChunk(chunk, lx, y + 1, lz);
            if (above.isAir()) {
                editor.setBlock(x, y + 1, z, FIRE);
            }
        }
    }

    // =========================================================================
    // 5. 第二冲击波：玻璃震碎
    // =========================================================================

    private static void applyGlassToChunk(LevelChunk chunk, FastChunkEditor editor,
                                          PendingNukeChunksSavedData.NukeRecord rec) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int yLo = Math.max(chunk.getMinBuildHeight(), (int) Math.floor(rec.cy) - rec.outerHalfHeight);
        int yHi = Math.min(chunk.getMaxBuildHeight() - 1, (int) Math.ceil(rec.cy) + rec.outerHalfHeight);
        double outerSqr = rec.glassRadius * rec.glassRadius;

        LevelChunkSection[] sections = chunk.getSections();
        int minSecIdx = Math.max(0, chunk.getSectionIndex(yLo));
        int maxSecIdx = Math.min(sections.length - 1, chunk.getSectionIndex(yHi));

        for (int secIdx = minSecIdx; secIdx <= maxSecIdx; secIdx++) {
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(NukeBlockRules::isFragileGlass)) {
                continue; // 调色板剪枝：整段无玻璃直接 O(1) 跳过
            }
            int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
            int localYStart = Math.max(0, yLo - secBaseY);
            int localYEnd = Math.min(15, yHi - secBaseY);

            for (int ly = localYStart; ly <= localYEnd; ly++) {
                int y = secBaseY + ly;
                double dy = y + 0.5D - rec.cy;
                double dySqr = dy * dy;
                for (int lx = 0; lx < 16; lx++) {
                    int x = baseX + lx;
                    double dx = x + 0.5D - rec.cx;
                    double dxdySqr = dx * dx + dySqr;
                    if (dxdySqr > outerSqr) {
                        continue;
                    }
                    for (int lz = 0; lz < 16; lz++) {
                        int z = baseZ + lz;
                        double dz = z + 0.5D - rec.cz;
                        if (dxdySqr + dz * dz > outerSqr) {
                            continue;
                        }
                        if (NukeBlockRules.isFragileGlass(section.getBlockState(lx, ly, lz))) {
                            editor.setBlock(x, y, z, AIR);
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // 几何与区块段辅助
    // =========================================================================

    private static BlockState getBlockStateInChunk(LevelChunk chunk, int lx, int worldY, int lz) {
        int secIdx = chunk.getSectionIndex(worldY);
        LevelChunkSection[] sections = chunk.getSections();
        if (secIdx < 0 || secIdx >= sections.length) {
            return AIR;
        }
        LevelChunkSection section = sections[secIdx];
        if (section == null || section.hasOnlyAir()) {
            return AIR;
        }
        return section.getBlockState(lx, worldY & 15, lz);
    }

    /** 区块水平 AABB 到爆心 (cx, cz) 的最短水平距离平方。 */
    private static double chunkMinHorizDistSqr(int chunkX, int chunkZ, double cx, double cz) {
        double minX = chunkX << 4;
        double maxX = minX + 16.0D;
        double minZ = chunkZ << 4;
        double maxZ = minZ + 16.0D;
        double dx = cx < minX ? minX - cx : (cx > maxX ? cx - maxX : 0.0D);
        double dz = cz < minZ ? minZ - cz : (cz > maxZ ? cz - maxZ : 0.0D);
        return dx * dx + dz * dz;
    }

    /** 16×16×16 区块段的最远顶点是否仍在球体内（是则整段完全被球体包含）。 */
    private static boolean isSectionFullyInsideSphere(int baseX, int baseY, int baseZ,
                                                      double cx, double cy, double cz,
                                                      double radiusSqr) {
        double maxDx = Math.max(Math.abs(baseX + 0.5D - cx), Math.abs(baseX + 15.5D - cx));
        double maxDy = Math.max(Math.abs(baseY + 0.5D - cy), Math.abs(baseY + 15.5D - cy));
        double maxDz = Math.max(Math.abs(baseZ + 0.5D - cz), Math.abs(baseZ + 15.5D - cz));
        return maxDx * maxDx + maxDy * maxDy + maxDz * maxDz <= radiusSqr;
    }

    private static BlockState carbonize(BlockState state) {
        if (state.getBlock() instanceof StairBlock) {
            BlockState stairs = ModBlocks.CARBONIZED_STAIRS.get().defaultBlockState();
            stairs = copyProperty(state, stairs, BlockStateProperties.HORIZONTAL_FACING);
            stairs = copyProperty(state, stairs, BlockStateProperties.HALF);
            stairs = copyProperty(state, stairs, BlockStateProperties.STAIRS_SHAPE);
            stairs = copyProperty(state, stairs, BlockStateProperties.WATERLOGGED);
            return stairs;
        }
        if (state.getBlock() instanceof SlabBlock) {
            BlockState slab = ModBlocks.CARBONIZED_SLAB.get().defaultBlockState();
            slab = copyProperty(state, slab, BlockStateProperties.SLAB_TYPE);
            slab = copyProperty(state, slab, BlockStateProperties.WATERLOGGED);
            return slab;
        }
        if (NukeBlockRules.isPlanks(state)) {
            return ModBlocks.CARBONIZED_PLANKS.get().defaultBlockState();
        }
        if (NukeBlockRules.isLog(state)) {
            var axisOpt = state.getOptionalValue(BlockStateProperties.AXIS);
            BlockState carbonized = ModBlocks.CARBONIZED_LOG.get().defaultBlockState();
            if (axisOpt.isPresent()) {
                return carbonized.setValue(BlockStateProperties.AXIS, axisOpt.get());
            }
            return carbonized;
        }
        return ModBlocks.CHARRED_WOOD_PILE.get().defaultBlockState();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copyProperty(BlockState from, BlockState to, Property prop) {
        if (!to.hasProperty(prop) || !from.hasProperty(prop)) {
            return to;
        }
        Comparable value = (Comparable) from.getValue(prop);
        return to.setValue(prop, value);
    }

    public static void clear(ServerLevel level) {
        BlockEditQueue queue = QUEUES.remove(level);
        if (queue != null) {
            queue.chunkTasks.clear();
        }
    }

    public static void clearAll() {
        QUEUES.values().forEach(q -> q.chunkTasks.clear());
        QUEUES.clear();
    }

    public static boolean isEmpty(ServerLevel level) {
        BlockEditQueue queue = QUEUES.get(level);
        return queue == null || queue.chunkTasks.isEmpty();
    }
}
