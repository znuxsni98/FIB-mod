package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.FalloutSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.block.custom.nuke.ContaminatedSoilBlock;
import net.minecraft.world.level.block.Block;
import com.fib.fib.init.block.custom.nuke.RadioactiveDustBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 辐射尘区域的运行期行为（范围：单个区块）。
 *
 * <p>存档里的「区域列表」由 {@link FalloutSavedData} 持有，这里只负责每 tick 的表现与规则：</p>
 * <ul>
 *   <li>区块内匀速飘落的灰白粒子</li>
 *   <li>地表逐渐积起放射性灰尘（雪层，参考原版雪天的 {@code SnowLayerBlock} 逻辑逐步加高）</li>
 *   <li>区域内生物周期性获得 1~3 级辐射</li>
 * </ul>
 */
public final class FalloutZoneManager {

    private static final Map<ServerLevel, FalloutZoneManager> INSTANCES = new ConcurrentHashMap<>();

    /** 每隔多少 tick 做一次「地表积灰」扫描（放慢，避免灰尘长得太快）。 */
    private static final int DUST_INTERVAL = 400;
    /** 每次扫描最多处理多少列。 */
    private static final int DUST_COLUMNS_PER_PASS = 8;
    /** 灰尘的最大高度（层数）。12 层 = 1.5 格。 */
    public static final int MAX_DUST_LAYERS = RadioactiveDustBlock.MAX_HEIGHT + 4;

    /**
     * 灰尘层实际使用的方块。
     *
     * <p>用原版雪层是因为它自带 1~8 层的几何与「可叠高」特性，
     * 换自定义方块要重写一整套 {@code SnowLayerBlock} 逻辑。
     * 若后续有灰尘贴图，把这里换成自定义方块即可，其余逻辑不用动。</p>
     */
    private static final Block DUST_BLOCK = ModBlocks.RADIOACTIVE_DUST.get();
    /** 每隔多少 tick 给区域内生物补一次辐射。 */
    private static final int RADIATION_INTERVAL = 100;
    /** 粒子刷新间隔（tick）。 */
    private static final int PARTICLE_INTERVAL = 2;
    /** 每次刷新生成的粒子基准数量。 */
    private static final int PARTICLES_PER_BURST = 10;

    private FalloutZoneManager() {
    }

    public static FalloutZoneManager get(ServerLevel level) {
        return INSTANCES.computeIfAbsent(level, k -> new FalloutZoneManager());
    }

    public static void clearAll() {
        INSTANCES.clear();
    }

    /** 维度卸载时移除对应实例，避免持有已卸载的 ServerLevel 引用。 */
    public static void remove(ServerLevel level) {
        INSTANCES.remove(level);
    }

    /** 每 tick 推进一次（由 {@link NukeExplosion#tickQueues} 调用）。 */
    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        FalloutSavedData data = FalloutSavedData.get(level);

        if (now % 1200L == 0L) {
            data.prune(now);
        }
        if (data.zones().isEmpty()) {
            return;
        }

        if (now % PARTICLE_INTERVAL == 0L) {
            spawnAmbientParticles(level, data, now);
        }
        if (now % RADIATION_INTERVAL == 0L) {
            applyAmbientRadiation(level, data, now);
        }
        if (now % DUST_INTERVAL == 0L) {
            layDust(level, data, now);
        }
        if (now % 20L == 0L) {
            syncGreyness(level, data, now);
        }
    }

    /** 把「玩家所处区块的灰化强度」与迷雾开关同步给客户端，用于雾色渲染。 */
    private void syncGreyness(ServerLevel level, FalloutSavedData data, long now) {
        boolean fogEnabled = NukeSettings.get(level).isFog();
        for (var player : level.players()) {
            float amount = data.intensityAt(player.getX(), player.getZ(), now);
            ModMessages.sendToPlayer(new FalloutSyncPacket(amount, fogEnabled), player);
        }
    }

    /** 区块内的灰白飘落粒子：只在该区块有玩家时生成。 */
    private void spawnAmbientParticles(ServerLevel level, FalloutSavedData data, long now) {
        RandomSource random = level.random;
        for (var player : level.players()) {
            FalloutSavedData.Zone zone = data.zoneAt(player.getX(), player.getZ(), now);
            if (zone == null) {
                continue;
            }
            int minX = zone.chunkX * 16;
            int minZ = zone.chunkZ * 16;
            float remaining = zone.remaining(now);
            int count = Math.max(2, (int) (PARTICLES_PER_BURST * remaining));

            // 按辐射等级选择粒子表现：
            //   1~2 级：稀疏灰烬，像轻微的尘
            //   3 级  ：灰烬变密
            //   4~5 级：改用「下雪」那种持续密集飘落（SNOWFLAKE），
            //           视觉上像被污染的雪片，压迫感更强
            // 用污染强度映射到 1~5 级（强度衰减到 0.2 以下算已消散）
            int radLevel = Math.max(1, Math.min(5,
                    (int) Math.ceil(zone.intensity * 5.0F)));
            for (int i = 0; i < count; i++) {
                double px = minX + random.nextDouble() * 16.0D;
                double pz = minZ + random.nextDouble() * 16.0D;
                double py = player.getY() + 6.0D + random.nextDouble() * 14.0D;

                if (radLevel >= 4) {
                    // 高等级：密集雪片式飘落
                    level.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz,
                            3, 0.9D, -0.12D, 0.9D, 0.02D);
                    if (random.nextInt(4) == 0) {
                        level.sendParticles(ParticleTypes.WHITE_ASH, px, py, pz,
                                2, 0.5D, -0.09D, 0.5D, 0.015D);
                    }
                } else if (radLevel >= 3) {
                    // 3 级：灰烬转密
                    level.sendParticles(ParticleTypes.ASH, px, py, pz,
                            3, 0.4D, -0.09D, 0.4D, 0.015D);
                    if (random.nextInt(2) == 0) {
                        level.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz,
                                1, 0.4D, -0.08D, 0.4D, 0.012D);
                    }
                } else {
                    // 1~2 级：稀疏灰烬
                    level.sendParticles(ParticleTypes.ASH, px, py, pz,
                            1, 0.05D, -0.06D, 0.05D, 0.01D);
                    for (int k = 0; k < 2; k++) {
                        level.sendParticles(ParticleTypes.ASH,
                                px + (random.nextDouble() - 0.5D) * 2.0D,
                                py + (random.nextDouble() - 0.5D) * 2.0D,
                                pz + (random.nextDouble() - 0.5D) * 2.0D,
                                1, 0.0D, -0.05D, 0.0D, 0.008D);
                    }
                }
            }
        }
    }

    /** 区块内生物周期性补辐射（1~3 级；爆炸 6 天后整体降一级）。 */
    private void applyAmbientRadiation(ServerLevel level, FalloutSavedData data, long now) {
        for (FalloutSavedData.Zone zone : data.zones()) {
            if (zone.isExpired(now)) {
                continue;
            }
            AABB box = new AABB(
                    zone.chunkX * 16, level.getMinBuildHeight(), zone.chunkZ * 16,
                    zone.chunkX * 16 + 16, level.getMaxBuildHeight(), zone.chunkZ * 16 + 16);

            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !e.isSpectator())) {
                int radLevel = data.radiationLevelAt(entity.position(), now);
                if (radLevel <= 0) {
                    continue;
                }
                var existing = entity.getEffect(com.fib.fib.init.effect.ModEffects.RADIATION.get());
                if (existing != null && existing.getAmplifier() >= radLevel - 1
                        && existing.getDuration() > 600) {
                    continue;
                }
                entity.addEffect(com.fib.fib.init.effect.RadiationMobEffect
                        .makeInstance(radLevel, 2400, true));
            }
        }
    }

    /**
     * 在该区块地表积起「放射性灰尘」。
     *
     * <p><b>参考原版雪天逻辑</b>（{@code SnowLayerBlock} / {@code Level#tickPrecipitation}）：
     * 雪不是「在雪上再盖一层雪」，而是同一格的 {@code LAYERS} 属性从 1 递增到 8，
     * 满 8 层后才会继续往上长新的一格。这里照搬这个做法：</p>
     * <ol>
     *   <li>从区块内随机取一列，自上而下找工作面；</li>
     *   <li>若工作面本身就是雪层，就把它的 layers +1（最高 8）；</li>
     *   <li>若工作面上方是空气，就在上方放 1 层雪；</li>
     *   <li>其它情况（方块不实心、上方被占）跳过。</li>
     * </ol>
     */
    private void layDust(ServerLevel level, FalloutSavedData data, long now) {
        RandomSource random = level.random;
        for (FalloutSavedData.Zone zone : data.zones()) {
            if (zone.isExpired(now)) {
                continue;
            }
            float remaining = zone.remaining(now);
            int columns = Math.max(4, (int) (DUST_COLUMNS_PER_PASS * remaining));
            int minX = zone.chunkX * 16;
            int minZ = zone.chunkZ * 16;
            // 从爆心高度起步向下找工作面，避免整列扫描到基岩
            int startY = Math.min(level.getMaxBuildHeight() - 2, zone.y + 16);

            for (int i = 0; i < columns; i++) {
                int x = minX + random.nextInt(16);
                int z = minZ + random.nextInt(16);
                tryAccumulateDust(level, x, z, startY, random);
            }
        }
    }

    /**
     * 单列的积灰逻辑。
     *
     * <p>目标总高度是 {@link #MAX_DUST_LAYERS} 层（1.5 格）。原版雪层单格上限是 8 层（1 格），
     * 所以超过 1 格的部分要靠<b>上面再叠一层雪</b>来达成：</p>
     *
     * <pre>
     *   0~8  层：主格（地面上的那一格）的 LAYERS 递增
     *   9~12 层：主格保持 8 层，上方那一格的 LAYERS 从 1 增到 4（合计 12 层 = 1.5 格）
     * </pre>
     *
     * <p>这样既不会出现「雪上铺新雪方块」的空洞观感，也能稳定停在 1.5 格高。</p>
     */
    private void tryAccumulateDust(ServerLevel level, int x, int z, int startY, RandomSource random) {
        // 1) 自上而下找第一个非空气方块
        int groundY = -1;
        for (int y = startY; y > level.getMinBuildHeight(); y--) {
            if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                groundY = y;
                break;
            }
        }
        if (groundY < 0) {
            return;
        }

        BlockPos groundPos = new BlockPos(x, groundY, z);
        BlockState groundState = level.getBlockState(groundPos);

        // 1.5) 工作面本身就是辐射尘 → 直接加高。
        // 这一步必须放在最前面：向下找「第一个非空气」时，如果这一格已经是辐射尘，
        // 后面的所有分支都不匹配（它不是土壤、也不 canOcclude），
        // 结果就是灰尘永远只有 1 层、再也长不高——这正是之前「不能像雪一样堆叠」的原因。
        if (groundState.is(DUST_BLOCK)) {
            addOneLayer(level, groundPos, groundState);
            return;
        }

        // 2) 草方块 / 泥土 → 直接换成污染土（这就是「辐射区的草慢慢变成污染土」）
        if (ContaminatedSoilBlock.isContaminable(groundState)) {
            level.setBlock(groundPos, ModBlocks.CONTAMINATED_SOIL.get().defaultBlockState(), 2);
            return;
        }

        // 3) 工作面本身已是污染土 → 往它上面堆灰尘层
        if (groundState.is(ModBlocks.CONTAMINATED_SOIL.get())) {
            BlockPos above = groundPos.above();
            BlockState aboveState = level.getBlockState(above);
            if (aboveState.is(DUST_BLOCK)) {
                addOneLayer(level, above, aboveState);
            } else if (aboveState.isAir()) {
                level.setBlock(above, DUST_BLOCK.defaultBlockState()
                        .setValue(BlockStateProperties.LAYERS, 1), 3);
            }
            return;
        }

        // 4) 其它实心方块 → 在正上方铺一层灰尘
        if (!NukeBlockRules.canHoldDust(groundState)) {
            return;
        }
        BlockPos above = groundPos.above();
        BlockState aboveState = level.getBlockState(above);
        if (aboveState.is(DUST_BLOCK)) {
            addOneLayer(level, above, aboveState);
            return;
        }
        if (!aboveState.isAir()) {
            return;
        }
        level.setBlock(above, DUST_BLOCK.defaultBlockState()
                .setValue(BlockStateProperties.LAYERS, 1), 3);
    }

    /**
     * 给已经存在的雪层加一层，遵守「主格最多 8 层，整体最多 12 层（1.5 格）」。
     *
     * @param pos   雪层所在位置
     * @param state 该位置的雪层状态
     */
    private void addOneLayer(ServerLevel level, BlockPos pos, BlockState state) {
        int layers = state.getValue(RadioactiveDustBlock.LAYERS);

        // 主格还没满 8 层：直接加高
        if (layers < RadioactiveDustBlock.MAX_HEIGHT) {
            level.setBlock(pos, state.setValue(RadioactiveDustBlock.LAYERS, layers + 1), 3);
            return;
        }

        // 主格已满 8 层：在它上方再叠一层，最多补到 TOTAL 层
        BlockPos up = pos.above();
        BlockState upState = level.getBlockState(up);

        if (upState.is(DUST_BLOCK)) {
            int upLayers = upState.getValue(RadioactiveDustBlock.LAYERS);
            int total = RadioactiveDustBlock.MAX_HEIGHT + upLayers;
            if (total < MAX_DUST_LAYERS) {
                level.setBlock(up, upState.setValue(RadioactiveDustBlock.LAYERS, upLayers + 1), 3);
            }
            return;
        }

        if (upState.isAir() && MAX_DUST_LAYERS > RadioactiveDustBlock.MAX_HEIGHT) {
            level.setBlock(up, DUST_BLOCK.defaultBlockState()
                    .setValue(BlockStateProperties.LAYERS, 1), 3);
        }
    }
}
