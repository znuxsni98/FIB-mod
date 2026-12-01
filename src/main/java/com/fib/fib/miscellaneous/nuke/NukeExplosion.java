package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.init.damage.ModDamageTypes;
import com.fib.fib.init.effect.RadiationMobEffect;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.NukeFlashPacket;
import com.mojang.logging.LogUtils;
import com.fib.fib.FIBMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 核爆主结算引擎。
 *
 * <p>一次核爆被拆成四个阶段顺序推进，避免单 tick 卡死服务器：</p>
 * <ol>
 *   <li><b>瞬时阶段</b>：生物伤害（火球 / 爆轰 / 热辐射三层叠加）、8~16 格方块清除</li>
 *   <li><b>冲击波</b>：80 格吹飞 + 1 秒后反向拉扯；160 格震碎玻璃</li>
 *   <li><b>方块队列</b>：热辐射与第二冲击波的方块改写，按 tick 限量，见 {@link BlockEditQueue}</li>
 *   <li><b>余波</b>：辐射 debuff 与辐射尘区域注册，见 {@link FalloutZoneManager}</li>
 * </ol>
 */
public final class NukeExplosion {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 整体威力倍率。
     *
     * <p>作用在「方块破坏」半径与抗性阈值上：数值 1.8 表示火球 / 爆轰 / 热辐射
     * 能把原本炸不动的方块也炸掉，等效于威力提升到 1.8 倍。</p>
     */
    public static final double POWER_SCALE = 1.8D;

    /**
     * 外围层（辐射/冲击波/热辐射/辐射尘）的额外放大倍率。
     *
     * <p>只有火球与爆轰随装药量线性缩放，其余层按需求统一 ×1.2。</p>
     */
    public static final double OUTER_SCALE = 1.2D;

    /**
     * 煤炭相变带的宽度（格）。
     *
     * <p>贴着火球外缘，因为火球半径会随装药量变化，所以写成「火球半径 + 这个宽度」
     * 而不是固定数值——否则威力一调，煤带就整个落到火球里被直接清除掉了。</p>
     */
    public static final double COAL_BAND_WIDTH = 4.0D;

    /** 爆心周围立即烧成污染土的范围（格）。 */
    public static final double SOIL_SCORCH_RADIUS = 48.0D;

    /** 闪光/蘑菇云的广播范围（格）。 */
    public static final double FLASH_BROADCAST_RANGE = 800.0D;

    /**
     * 冲击波推方块时，允许多少个方块真正变成掉落物。
     *
     * <p>核爆一次会波及上万块松散方块（树叶、雪、沙砾），
     * 如果每块都生成 ItemEntity，光实体就有几千个，服务器直接被拖垮。
     * 这里只让靠近爆心的一部分「飞出去」，其余直接消失——观感损失极小，
     * 但能避免 1200+ 掉落物把 TPS 打崩。</p>
     */
    private static final int MAX_LOOSE_DROPS = 120;

    /** 音效相对闪光延迟多少 tick（实现「先光后声」）。 */
    public static final int SOUND_DELAY_TICKS = 12;

    /** 火球范围。 */
    public static final double RADIUS_FIREBALL = 8.0D * POWER_SCALE;
    /** 爆轰范围。 */
    public static final double RADIUS_BLAST = 16.0D * POWER_SCALE;
    /** 辐射范围。 */
    public static final double RADIUS_RADIATION = 60.0D * OUTER_SCALE;
    /** 第一冲击波范围。 */
    public static final double RADIUS_SHOCKWAVE = 80.0D * OUTER_SCALE;
    /** 热辐射范围。 */
    public static final double RADIUS_THERMAL = 100.0D * OUTER_SCALE;
    /** 辐射尘范围（单区块，保留常量供旧代码引用）。 */
    public static final double RADIUS_FALLOUT = RadiationHelper.FALLOUT_RADIUS;
    /** 第二冲击波范围。 */
    public static final double RADIUS_SHOCKWAVE_2 = 160.0D * OUTER_SCALE;

    /**
     * 爆轰范围能幸存方块的抗性阈值。
     * 原值是强化深板岩的 55；威力提升后按同样比例放宽，让更硬的方块也会被炸掉。
     */
    public static final float BLAST_SURVIVE_RESISTANCE_SCALED =
            (float) (NukeBlockRules.BLAST_SURVIVE_RESISTANCE * Math.sqrt(POWER_SCALE));

    /** 大范围方块处理时，以爆心为中心上下各取多少格（限制成薄饼状球壳）。 */
    public static final int VERTICAL_HALF_HEIGHT = 32;

    /** 热辐射致盲时长：5 分钟。 */
    private static final int THERMAL_BLINDNESS_TICKS = 6000;

    /**
     * 热辐射能穿透的掩体层数上限。
     *
     * <p>木头、泥土、砖墙这类薄结构挡不住核爆热辐射；超过 3 层实心方块
     * （约 3 格岩石）才算有效掩体。屋里的生物因此不再免疫。</p>
     */
    private static final int MAX_THERMAL_COVER = 3;

    /** 核爆是否造成热辐射失明（可由 /fibnuke blindness 切换）。 */
    private static boolean blindnessEnabled = true;

    public static boolean isBlindnessEnabled() {
        return blindnessEnabled;
    }

    /**
     * 设置核爆是否致盲。
     *
     * <p>同时广播给所有客户端，避免「服务端关了但客户端还在闪白」的错觉。</p>
     */
    public static void setBlindnessEnabled(boolean enabled) {
        blindnessEnabled = enabled;
        FIBMod.LOGGER.info("[FIBMod] 核爆致盲已{}", enabled ? "开启" : "关闭");
    }

    /** 核弹强加载票据。 */
    private static final net.minecraft.server.level.TicketType<ChunkPos> NUKE_TICKET =
            net.minecraft.server.level.TicketType.create("fib_nuke",
                    Comparator.comparingLong(ChunkPos::toLong));
    /** 每颗核弹强加载的区块半径。 */
    private static final int FORCE_LOAD_RADIUS = 2;

    /**
     * 区块票据等级（传给 {@code addRegionTicket}）。
     *
     * <p>Forge/原版内部会把它记成 {@code 33 - level}，数字越小加载得越"完整"：</p>
     * <ul>
     *   <li>31 → 2：实体 tick + 方块 tick，<b>会同步生成区块</b>（旧值，卡顿元凶）</li>
     *   <li>32 → 1：方块 tick</li>
     *   <li>33 → 0：仅常驻不卸载（{@code UNKNOWN}）</li>
     * </ul>
     * <p>核弹只需要「别被卸载」和「读得到方块」，取 33 即可，
     * 不会为了生成一颗调试核弹去同步加载 25 个区块。</p>
     */
    private static final int FORCE_LOAD_LEVEL = 33;

    /** 已被强加载的区块（按维度分桶）。 */
    private static final Map<ServerLevel, Set<Long>> FORCED = new ConcurrentHashMap<>();

    private NukeExplosion() {
    }

    /**
     * 执行一次核爆。
     *
     * @param level    所在维度（必须是服务端）
     * @param center   爆心
     * @param attacker 按下呼叫器的玩家（伤害无归属，此参数仅用于日志）
     */
    public static void detonate(ServerLevel level, Vec3 center, ServerPlayer attacker) {
        BlockPos centerPos = BlockPos.containing(center);
        LOGGER.info("[FIBMod] 核爆触发 @ {} dim={} by={}", centerPos,
                level.dimension().location(),
                attacker == null ? "SERVER" : attacker.getGameProfile().getName());

        // ---------- 0. 音效与闪光 ----------
        // 「先有光后有声」：闪光立即发出，音效延迟 SOUND_DELAY_TICKS 再播。
        // 现实里光速远快于声速，近距离核爆也是先看到白光、几秒后才听到轰鸣。
        broadcastFlash(level, center);
        scheduleSound(level, centerPos, SOUND_DELAY_TICKS);

        // ---------- 1. 生物伤害 ----------
        applyInstantEntityDamage(level, center);

        // ---------- 2. 小范围方块 ----------
        applyInstantBlocks(level, centerPos);

        // ---------- 3. 大范围方块进入分 tick 队列 ----------
        BlockEditQueue.submit(level, centerPos);
        BlockEditQueue.submitFragileGlass(level, centerPos);

        // ---------- 4. 冲击波 ----------
        applyShockwave(level, center);

        // ---------- 5. 辐射与辐射尘 ----------
        applyRadiation(level, center);
        FalloutSavedData.get(level).addZone(level, center, level.getGameTime());

        // ---------- 6. 粒子 ----------
        spawnExplosionParticles(level, center);

        LOGGER.info("[FIBMod] 核爆瞬时阶段完成 @ {}，方块队列与余波交由 tick 队列推进", centerPos);
    }

    // ==================================================================
    // 生物伤害
    // ==================================================================

    private static void applyInstantEntityDamage(ServerLevel level, Vec3 center) {
        AABB box = new AABB(center, center).inflate(RADIUS_THERMAL);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator());

        for (LivingEntity entity : targets) {
            double dist = entity.position().distanceTo(center);

            if (dist <= RADIUS_FIREBALL) {
                // 火球层：3000 火焰 + 5000 普通，死亡提示「XXX 被气化了」
                entity.getPersistentData().putBoolean(NukeEventHandler.VAPORIZED_TAG, true);
                hurtFire(level, entity, 3000.0F);
                if (entity.isAlive()) {
                    hurtNormal(level, entity, 5000.0F);
                }
            } else if (dist <= RADIUS_BLAST) {
                // 爆轰层：1000 火焰 + 800 普通，持续 3 秒。
                // 爆轰层不再判断遮挡——这个距离内建筑本身就会被推平，
                // 躲在屋里不该比站在外面更安全。
                scheduleBurst(level, entity, 1000.0F, 800.0F, 60);
            } else if (dist <= RADIUS_THERMAL) {
                // 热辐射层：600 火焰 + 200 普通，持续 5 秒。
                // 用「遮挡厚度」而不是「头顶能否看天」来判定：
                // 木屋、土墙这类薄掩体挡不住核爆热辐射，只有厚实的岩层才算掩体。
                int cover = countCoverThickness(level, entity, center);
                if (cover <= MAX_THERMAL_COVER) {
                    // 掩体越薄削弱越小：完全暴露 100%，刚好卡在阈值上 60%
                    float falloff = 1.0F - 0.10F * cover;
                    scheduleBurst(level, entity, 600.0F * falloff, 200.0F * falloff, 100);
                }
            }
        }

        // 热辐射致盲：100 格内看向爆心且视线通畅的玩家，失明 5 分钟（可被指令关闭）
        if (blindnessEnabled) {
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceTo(center) > RADIUS_THERMAL) {
                    continue;
                }
                Vec3 look = player.getViewVector(1.0F).normalize();
                Vec3 toCenter = center.subtract(player.getEyePosition()).normalize();
                if (look.dot(toCenter) > 0.35D && hasLineOfSight(level, player.getEyePosition(), center)) {
                    player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                            THERMAL_BLINDNESS_TICKS, 0, false, true, true));
                }
            }
        }
    }

    private static void hurtFire(ServerLevel level, LivingEntity entity, float amount) {
        entity.hurt(ModDamageTypes.source(level, ModDamageTypes.NUKE_FIRE), amount);
    }

    private static void hurtNormal(ServerLevel level, LivingEntity entity, float amount) {
        entity.hurt(ModDamageTypes.source(level, ModDamageTypes.NUKE), amount);
    }

    /** 把总量拆成 3 段，在 totalTicks 内打完。 */
    private static void scheduleBurst(ServerLevel level, LivingEntity entity, float fire, float normal, int totalTicks) {
        final int steps = 3;
        final int interval = Math.max(1, totalTicks / steps);
        UUID id = entity.getUUID();
        for (int i = 1; i <= steps; i++) {
            DelayedDamage.schedule(level, id, fire / steps, normal / steps, i * interval);
        }
    }

    // ==================================================================
    // 瞬时方块处理（8 / 16 格）
    // ==================================================================

    private static void applyInstantBlocks(ServerLevel level, BlockPos center) {
        int r16 = (int) Math.ceil(RADIUS_BLAST);

        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r16, -r16, -r16), center.offset(r16, r16, r16))) {
            double dist = Math.sqrt(pos.distToCenterSqr(
                    center.getX() + 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D));
            if (dist > RADIUS_BLAST) {
                continue;
            }

            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }

            // 黑曜石 / 哭泣黑曜石 → 岩浆源（优先于清除判断）
            if (NukeBlockRules.isObsidian(state)) {
                level.setBlock(pos, Blocks.LAVA.defaultBlockState(), 2);
                continue;
            }

            // 液体：必须显式清除。
            // 流体方块的 getDestroySpeed 是 -1，isDestructible 会把它判成"不可破坏"，
            // 所以水源永远不会被前面的通用清除逻辑处理到。
            if (!state.getFluidState().isEmpty() || NukeBlockRules.isWater(state)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                continue;
            }

            if (dist <= RADIUS_FIREBALL) {
                // 火球：清除一切可破坏方块
                if (NukeBlockRules.isDestructible(level, pos, state)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            } else if (dist <= RADIUS_FIREBALL + COAL_BAND_WIDTH) {
                // 火球外侧一条窄带：煤炭类 → 深板岩钻石矿（高温高压下的相变）
                if (isCoalBlock(state)) {
                    level.setBlock(pos, Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), 2);
                } else if (!survivesBlast(state) && NukeBlockRules.isDestructible(level, pos, state)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            } else {
                if (!survivesBlast(state) && NukeBlockRules.isDestructible(level, pos, state)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }

        // 爆心外一圈：表层土壤立即烧成污染土
        // （不必等辐射区慢慢扩散，这样爆后立刻就能看到焦土）
        scorchSurfaceSoil(level, center);

        // 爆轰层边缘：少量石头变岩浆源
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r16, -r16, -r16), center.offset(r16, r16, r16))) {
            double sqr = pos.distToCenterSqr(
                    center.getX() + 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            if (sqr < 14.0D * 14.0D || sqr > RADIUS_BLAST * RADIUS_BLAST) {
                continue;
            }
            if (level.getBlockState(pos).is(Blocks.STONE) && level.random.nextFloat() < 0.06F) {
                level.setBlock(pos, Blocks.LAVA.defaultBlockState(), 2);
            }
        }
    }

    /**
     * 把爆心周围一圈的表层土壤立即转换成污染土。
     *
     * <p>范围取 {@link #SOIL_SCORCH_RADIUS}，比辐射尘的缓慢同化快得多，
     * 这样核爆刚结束就能看到一圈焦土，而不是等游戏内好几天。</p>
     *
     * <p>只处理「上方是空气/植被」的方块，即真正的表层，避免把地下泥土全改掉。</p>
     */
    private static void scorchSurfaceSoil(ServerLevel level, BlockPos center) {
        int r = (int) Math.ceil(SOIL_SCORCH_RADIUS);
        double rSqr = SOIL_SCORCH_RADIUS * SOIL_SCORCH_RADIUS;
        int yLo = Math.max(level.getMinBuildHeight(), center.getY() - 16);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, center.getY() + 16);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = center.getX() - r; x <= center.getX() + r; x++) {
            for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                double dx = x + 0.5D - (center.getX() + 0.5D);
                double dz = z + 0.5D - (center.getZ() + 0.5D);
                if (dx * dx + dz * dz > rSqr) {
                    continue;
                }
                for (int y = yHi; y >= yLo; y--) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    if (!com.fib.fib.init.block.custom.nuke.ContaminatedSoilBlock.isContaminable(state)) {
                        // 遇到非土壤就停（已经是石头/水就不是表层了）
                        break;
                    }
                    // 只在「上方不是实心方块」时才算表层
                    BlockState above = level.getBlockState(cursor.above());
                    if (!above.isSolidRender(level, cursor.above())) {
                        level.setBlock(cursor.immutable(),
                                com.fib.fib.init.block.ModBlocks.CONTAMINATED_SOIL.get()
                                        .defaultBlockState(), 2);
                    }
                    break;
                }
            }
        }
    }

    /** 爆炸抗性达到阈值（随威力倍率放宽）的方块在爆轰范围幸存。 */
    private static boolean survivesBlast(BlockState state) {
        return state.getBlock().getExplosionResistance() >= BLAST_SURVIVE_RESISTANCE_SCALED;
    }

    private static boolean isCoalBlock(BlockState state) {
        return state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE)
                || state.is(Blocks.COAL_BLOCK);
    }

    // ==================================================================
    // 冲击波
    // ==================================================================

    /** 第一冲击波（80 格）：生物与非生物实体一起被吹飞，1 秒后反向拉扯回爆心。 */
    private static void applyShockwave(ServerLevel level, Vec3 center) {
        AABB box = new AABB(center, center).inflate(RADIUS_SHOCKWAVE);
        List<Entity> entities = level.getEntitiesOfClass(Entity.class, box,
                e -> !(e instanceof Projectile) && e.isAlive());

        for (Entity entity : entities) {
            Vec3 delta = entity.position().subtract(center);
            double dist = delta.length();
            if (dist < 0.5D || dist > RADIUS_SHOCKWAVE) {
                continue;
            }

            double strength = 1.0D - (dist / RADIUS_SHOCKWAVE);
            Vec3 dir = delta.normalize();
            Vec3 push = dir.scale(strength * 6.0D).add(0.0D, strength * 2.0D, 0.0D);
            entity.setDeltaMovement(entity.getDeltaMovement().add(push));
            entity.hurtMarked = true;
            entity.hasImpulse = true;
            entity.fallDistance = 0.0F;

            // 生物与 TNT 会被回拉，掉落物等不回拉，避免玩家物品被吸进爆心
            if (entity instanceof LivingEntity || entity instanceof PrimedTnt) {
                ShockwaveReturn.schedule(level, entity.getUUID(), center, 20);
            }
        }

        // 冲击波还能推动轻型方块（沙子、雪层、花、掉落中的方块等）
        pushLooseBlocks(level, center);
    }

    /**
     * 第一冲击波推动「松散方块」。
     *
     * <p>只处理真正会被风吹动的东西：雪层、沙子/沙砾类、花草、火把、掉落物形态的方块。
     * 石头、泥土这类不会被推走——否则一次核爆把地形推平会非常诡异，也很卡。</p>
     *
     * <p>实现上把可推动的方块直接变成掉落物再给一个初速度，
     * 这样它会被原版的 item 物理带着飞出去，观感最自然。</p>
     */
    private static void pushLooseBlocks(ServerLevel level, Vec3 center) {
        int r = (int) Math.ceil(RADIUS_SHOCKWAVE);
        int yLo = Math.max(level.getMinBuildHeight(), (int) center.y - 24);
        int yHi = Math.min(level.getMaxBuildHeight() - 1, (int) center.y + 24);
        double rSqr = RADIUS_SHOCKWAVE * RADIUS_SHOCKWAVE;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // 本 tick 允许生成的掉落物预算
        int dropBudget = MAX_LOOSE_DROPS;
        for (int x = (int) center.x - r; x <= (int) center.x + r; x++) {
            for (int z = (int) center.z - r; z <= (int) center.z + r; z++) {
                double dx = x + 0.5D - center.x;
                double dz = z + 0.5D - center.z;
                if (dx * dx + dz * dz > rSqr) {
                    continue;
                }
                for (int y = yLo; y <= yHi; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (!isLooseBlock(state)) {
                        continue;
                    }
                    double dy = y + 0.5D - center.y;
                    double distSqr = dx * dx + dy * dy + dz * dz;
                    if (distSqr > rSqr) {
                        continue;
                    }
                    double dist = Math.sqrt(distSqr);
                    double strength = 1.0D - (dist / RADIUS_SHOCKWAVE);
                    if (strength <= 0.0D) {
                        continue;
                    }

                    // 概率随距离衰减：近处几乎全部飞走，远处只有零星几块
                    if (level.random.nextDouble() > strength) {
                        continue;
                    }

                    // 变成掉落物并给初速度
                    BlockPos immutable = cursor.immutable();
                    // 超出上限的方块直接消失，不生成实体
                    if (dropBudget <= 0) {
                        level.removeBlock(immutable, false);
                        continue;
                    }
                    java.util.List<net.minecraft.world.item.ItemStack> drops =
                            Block.getDrops(state, level, immutable, null);
                    level.removeBlock(immutable, false);
                    dropBudget--;
                    for (net.minecraft.world.item.ItemStack drop : drops) {
                        net.minecraft.world.entity.item.ItemEntity item =
                                new net.minecraft.world.entity.item.ItemEntity(level,
                                        immutable.getX() + 0.5D, immutable.getY() + 0.5D,
                                        immutable.getZ() + 0.5D, drop);
                        item.setDeltaMovement(dx * 0.08D * strength,
                                0.25D + strength * 0.5D,
                                dz * 0.08D * strength);
                        level.addFreshEntity(item);
                    }
                }
            }
        }
    }

    /** 会被风吹动的方块。 */
    private static boolean isLooseBlock(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        return block == Blocks.SNOW            // 雪层
                || block == Blocks.SAND || block == Blocks.RED_SAND
                || block == Blocks.GRAVEL
                || block == Blocks.TORCH || block == Blocks.SOUL_TORCH
                || NukeBlockRules.isGroundVegetation(state)
                || state.is(net.minecraft.tags.BlockTags.LEAVES);
    }

    // ==================================================================
    // 辐射
    // ==================================================================

    private static void applyRadiation(ServerLevel level, Vec3 center) {
        AABB box = new AABB(center, center).inflate(RADIUS_FALLOUT);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator());

        for (LivingEntity entity : targets) {
            double dist = entity.position().distanceTo(center);
            int radLevel = RadiationHelper.levelForDistance(dist);
            if (radLevel >= RadiationMobEffect.LEVEL_MIN) {
                RadiationHelper.apply(entity, radLevel, level.random);
            }
        }
    }

    /** 暴露检测：从实体眼睛位置向上找，撞到任何可遮挡方块即判定为被掩体保护。 */
    public static boolean isExposedToSky(ServerLevel level, Entity entity) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(entity.getEyePosition()).mutable();
        int top = level.getMaxBuildHeight();
        for (int y = pos.getY(); y < top; y++) {
            pos.setY(y);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.canOcclude()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 统计「爆心 → 生物」这条线上挡了多少层实心方块。
     *
     * <p>用来替代 {@link #isExposedToSky}：后者只问「头顶能不能看到天」，
     * 于是木屋里、屋檐下的生物会被判定成「有掩体」而完全免疫热辐射——
     * 但爆坑边缘的木屋本身就会被冲击波推平，躲在里面不该更安全。</p>
     *
     * <p>这里沿视线逐格采样，只数 {@code canOcclude} 的方块，并跳过生物自身
     * 所处的那几格。返回值直接就是「挡了几层」。</p>
     */
    public static int countCoverThickness(ServerLevel level, LivingEntity entity, Vec3 blastCenter) {
        Vec3 from = blastCenter;
        Vec3 to = entity.getEyePosition();
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 0.1D) {
            return 0;
        }
        Vec3 dir = delta.normalize();
        // 每 0.5 格采样一次，避免漏掉薄墙；最多走 length 格
        int steps = (int) Math.ceil(length * 2.0D);
        int cover = 0;
        boolean lastWasSolid = false;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 1; i < steps; i++) {
            double t = i * 0.5D;
            if (t >= length - 0.6D) {
                break; // 贴近生物本身的部分不计入掩体
            }
            Vec3 p = from.add(dir.scale(t));
            cursor.set((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
            BlockState state = level.getBlockState(cursor);
            boolean solid = !state.isAir() && state.canOcclude();
            // 只在「进入实心块」时计数，连续同一堵墙算 1 层
            if (solid && !lastWasSolid) {
                cover++;
            }
            lastWasSolid = solid;
        }
        return cover;
    }

    // ==================================================================
    // 客户端广播与粒子
    // ==================================================================

    private static void broadcastFlash(ServerLevel level, Vec3 center) {
        for (ServerPlayer player : level.players()) {
            double dist = player.position().distanceTo(center);
            // 蘑菇云高 120 格、半径 46 格，远处玩家也应该看得见，
            // 所以广播范围放到 800 格（1.5 倍云高 + 足够的观景距离）。
            if (dist > FLASH_BROADCAST_RANGE) {
                continue;
            }
            float intensity = (float) Math.max(0.0D, 1.0D - dist / (RADIUS_SHOCKWAVE_2 * 1.5D));
            // 白屏只有直视爆心才播；但蘑菇云/冲击波凡在范围内都生成，
            // 否则「站在山后面观看」的玩家会看到一片空白。
            boolean visible = hasLineOfSight(level, player.getEyePosition(), center);
            ModMessages.sendToPlayer(new NukeFlashPacket(center, intensity, visible, dist), player);
        }
    }

    private static void spawnExplosionParticles(ServerLevel level, Vec3 center) {
        for (int i = 0; i < 60; i++) {
            double dx = (level.random.nextDouble() - 0.5D) * 16.0D;
            double dy = level.random.nextDouble() * 16.0D;
            double dz = (level.random.nextDouble() - 0.5D) * 16.0D;
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                    center.x + dx, center.y + dy, center.z + dz, 1, 0, 0, 0, 0);
        }
        for (int i = 0; i < 160; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double radius = level.random.nextDouble() * 24.0D;
            double dy = 8.0D + level.random.nextDouble() * 60.0D;
            level.sendParticles(ParticleTypes.LARGE_SMOKE,
                    center.x + Math.cos(angle) * radius, center.y + dy, center.z + Math.sin(angle) * radius,
                    1, 0, 0.15D, 0, 0.02D);
        }
        for (int i = 0; i < 200; i++) {
            double dx = (level.random.nextDouble() - 0.5D) * 200.0D;
            double dz = (level.random.nextDouble() - 0.5D) * 200.0D;
            double dy = level.random.nextDouble() * 40.0D;
            level.sendParticles(ParticleTypes.ASH,
                    center.x + dx, center.y + dy, center.z + dz, 1, 0, 0.05D, 0, 0.01D);
        }
    }

    // ==================================================================
    // 工具
    // ==================================================================

    public static boolean hasLineOfSight(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new net.minecraft.world.level.ClipContext(
                from, to,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                null)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    // ==================================================================
    // 区块强加载
    // ==================================================================

    /**
     * 强加载爆心周围区块，保证倒计时与核弹下落不被「玩家走远」打断。
     *
     * <p><b>{@code addRegionTicket} 的 level 参数取 {@link #FORCE_LOAD_LEVEL}，
     * 不要用 31。</b>{@code ServerChunkCache#addRegionTicket} 内部把它记成
     * {@code level = 33 - passed}，所以传 31 得到的是 <b>2</b>——
     * 也就是「实体 tick + 方块 tick」级别的完全加载。</p>
     *
     * <p>后果：<b>每生成一颗核弹就要同步加载并生成周围 25 个区块</b>，
     * 这既拖慢服务端（<i>生成调试核弹时的卡顿</i>），也让被加载的区块
     * 跑完整 tick 逻辑、平白加重负担。我们真正需要的只是
     * 「别被卸载」+「能取到方块数据」，即 level ≤ 33 就够。</p>
     */
    public static void forceLoad(ServerLevel level, BlockPos center) {
        Set<Long> set = FORCED.computeIfAbsent(level, k -> ConcurrentHashMap.newKeySet());
        ChunkPos origin = new ChunkPos(center);
        for (int dx = -FORCE_LOAD_RADIUS; dx <= FORCE_LOAD_RADIUS; dx++) {
            for (int dz = -FORCE_LOAD_RADIUS; dz <= FORCE_LOAD_RADIUS; dz++) {
                ChunkPos chunk = new ChunkPos(origin.x + dx, origin.z + dz);
                if (set.add(chunk.toLong())) {
                    level.getChunkSource().addRegionTicket(NUKE_TICKET, chunk,
                            FORCE_LOAD_LEVEL, chunk, true);
                }
            }
        }
    }

    /** 核弹爆炸或消失后释放强加载票据。 */
    public static void releaseForceLoad(ServerLevel level, BlockPos center) {
        Set<Long> set = FORCED.get(level);
        if (set == null) {
            return;
        }
        ChunkPos origin = new ChunkPos(center);
        for (int dx = -FORCE_LOAD_RADIUS; dx <= FORCE_LOAD_RADIUS; dx++) {
            for (int dz = -FORCE_LOAD_RADIUS; dz <= FORCE_LOAD_RADIUS; dz++) {
                ChunkPos chunk = new ChunkPos(origin.x + dx, origin.z + dz);
                if (set.remove(chunk.toLong())) {
                    level.getChunkSource().removeRegionTicket(NUKE_TICKET, chunk,
                            FORCE_LOAD_LEVEL, chunk, true);
                }
            }
        }
        if (set.isEmpty()) {
            FORCED.remove(level);
        }
    }

    // ==================================================================
    // 队列驱动
    // ==================================================================

    /** 由服务端 tick 事件统一驱动所有核爆相关队列。 */
    public static void tickQueues(ServerLevel level) {
        DelayedDamage.tickAll(level);
        ShockwaveReturn.tickAll(level);
        BlockEditQueue.tick(level);
        FalloutZoneManager.get(level).tick(level);
        DetonateLater.tickAll(level);
    }

    /** 方块改写队列是否已清空（调试命令用）。 */
    public static boolean isBlockQueueEmpty(ServerLevel level) {
        return BlockEditQueue.isEmpty(level);
    }

    /** 延迟引爆（调试命令用）：在 delayTicks 后再真正触发核爆。 */
    public static void detonateLater(ServerLevel level, Vec3 center, int delayTicks) {
        DetonateLater.schedule(level, center, delayTicks);
    }

    /**
     * 延迟播放核爆音效。
     *
     * <p>复用 {@link DetonateLater} 的延迟队列机制：把一个「只播音效」的任务排进去，
     * 到达时间后执行。这样闪光和声音就有先后差。</p>
     */
    private static void scheduleSound(ServerLevel level, BlockPos centerPos, int delayTicks) {
        DetonateLater.scheduleSound(level, centerPos, delayTicks);
    }

    /** 维度卸载时清理该维度的静态队列与强加载记录。 */
    public static void clearAll(ServerLevel level) {
        DelayedDamage.clear(level);
        ShockwaveReturn.clear(level);
        BlockEditQueue.clear(level);
        DetonateLater.clear(level);
        FORCED.remove(level);
    }

    /** 服务器关闭时清理所有维度的静态队列与强加载记录。 */
    public static void clearAll() {
        DelayedDamage.clearAll();
        ShockwaveReturn.clearAll();
        BlockEditQueue.clearAll();
        DetonateLater.clearAll();
        FORCED.clear();
    }

    // ==================================================================
    // 延迟伤害
    // ==================================================================

    private static final class DelayedDamage {
        private static final Map<ServerLevel, List<DelayedDamage>> QUEUE = new ConcurrentHashMap<>();

        private final UUID targetId;
        private final float fire;
        private final float normal;
        private int ticksLeft;

        private DelayedDamage(UUID targetId, float fire, float normal, int delay) {
            this.targetId = targetId;
            this.fire = fire;
            this.normal = normal;
            this.ticksLeft = delay;
        }

        static void schedule(ServerLevel level, UUID targetId, float fire, float normal, int delay) {
            QUEUE.computeIfAbsent(level, k -> new ArrayList<>())
                    .add(new DelayedDamage(targetId, fire, normal, delay));
        }

        private boolean tick(ServerLevel level) {
            if (--ticksLeft > 0) {
                return false;
            }
            Entity e = level.getEntity(targetId);
            if (e instanceof LivingEntity living && living.isAlive()) {
                if (fire > 0.0F) {
                    hurtFire(level, living, fire);
                }
                if (normal > 0.0F && living.isAlive()) {
                    hurtNormal(level, living, normal);
                }
            }
            return true;
        }

        static void tickAll(ServerLevel level) {
            List<DelayedDamage> list = QUEUE.get(level);
            if (list == null || list.isEmpty()) {
                return;
            }
            // 快照遍历：tick 期间也可能有新的伤害任务入队
            List<DelayedDamage> snapshot = new ArrayList<>(list);
            for (DelayedDamage task : snapshot) {
                if (task.tick(level)) {
                    list.remove(task);
                }
            }
        }

        static void clear(ServerLevel level) {
            QUEUE.remove(level);
        }

        static void clearAll() {
            QUEUE.clear();
        }
    }

    // ==================================================================
    // 冲击波回拉
    // ==================================================================

    private static final class ShockwaveReturn {
        private static final Map<ServerLevel, List<ShockwaveReturn>> QUEUE = new ConcurrentHashMap<>();

        private final UUID targetId;
        private final Vec3 center;
        private int ticksLeft;

        private ShockwaveReturn(UUID targetId, Vec3 center, int delay) {
            this.targetId = targetId;
            this.center = center;
            this.ticksLeft = delay;
        }

        static void schedule(ServerLevel level, UUID targetId, Vec3 center, int delay) {
            QUEUE.computeIfAbsent(level, k -> new ArrayList<>())
                    .add(new ShockwaveReturn(targetId, center, delay));
        }

        private boolean tick(ServerLevel level) {
            if (--ticksLeft > 0) {
                return false;
            }
            Entity e = level.getEntity(targetId);
            if (e != null && e.isAlive()) {
                Vec3 delta = center.subtract(e.position());
                double dist = delta.length();
                if (dist > 0.5D) {
                    Vec3 pull = delta.normalize().scale(Math.min(1.5D, dist * 0.05D));
                    e.setDeltaMovement(e.getDeltaMovement().add(pull));
                    e.hurtMarked = true;
                    e.hasImpulse = true;
                }
            }
            return true;
        }

        static void tickAll(ServerLevel level) {
            List<ShockwaveReturn> list = QUEUE.get(level);
            if (list == null || list.isEmpty()) {
                return;
            }
            List<ShockwaveReturn> snapshot = new ArrayList<>(list);
            for (ShockwaveReturn task : snapshot) {
                if (task.tick(level)) {
                    list.remove(task);
                }
            }
        }

        static void clear(ServerLevel level) {
            QUEUE.remove(level);
        }

        static void clearAll() {
            QUEUE.clear();
        }
    }

    // ==================================================================
    // 延迟引爆（调试用）
    // ==================================================================

    private static final class DetonateLater {
        private static final Map<ServerLevel, List<DetonateLater>> QUEUE = new ConcurrentHashMap<>();

        private final Vec3 center;
        private int ticksLeft;

        /** 非 null 时只播声音，不做任何爆炸结算。 */
        private final BlockPos soundAt;

        private DetonateLater(Vec3 center, int delay) {
            this.center = center;
            this.ticksLeft = delay;
            this.soundAt = null;
        }

        /** 纯音效任务：到点只播音效。 */
        private DetonateLater(BlockPos soundAt, int delay) {
            this.center = Vec3.atCenterOf(soundAt);
            this.ticksLeft = delay;
            this.soundAt = soundAt;
        }

        static void scheduleSound(ServerLevel level, BlockPos pos, int delay) {
            QUEUE.computeIfAbsent(level, k -> new ArrayList<>())
                    .add(new DetonateLater(pos, delay));
        }

        static void schedule(ServerLevel level, Vec3 center, int delay) {
            QUEUE.computeIfAbsent(level, k -> new ArrayList<>())
                    .add(new DetonateLater(center, delay));
        }

        private boolean tick(ServerLevel level) {
            if (this.soundAt != null) {
                if (--ticksLeft > 0) {
                    return false;
                }
                // 只播音效
                level.playSound(null, soundAt, SoundEvents.GENERIC_EXPLODE,
                        SoundSource.BLOCKS, 20.0F, 0.4F);
                level.playSound(null, soundAt, SoundEvents.LIGHTNING_BOLT_THUNDER,
                        SoundSource.WEATHER, 32.0F, 0.3F);
                return true;
            }
            if (--ticksLeft > 0) {
                // 每 10 tick 把剩余时间推给附近玩家，HUD 显示「核弹抵达倒计时」
                if (ticksLeft % 10 == 0) {
                    pushCountdown(level);
                }
                return false;
            }
            detonate(level, center, null);
            // 起爆后清掉倒计时显示
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceTo(center) <= NukeExplosion.RADIUS_SHOCKWAVE_2 * 2) {
                    ModMessages.sendToPlayer(
                            new com.fib.fib.network.packet.CallerLockSyncPacket(0, false, -1), player);
                }
            }
            return true;
        }

        /** 把剩余时间推给爆心附近的玩家。 */
        private void pushCountdown(ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceTo(center) > NukeExplosion.RADIUS_SHOCKWAVE_2 * 2) {
                    continue;
                }
                ModMessages.sendToPlayer(new com.fib.fib.network.packet.CallerLockSyncPacket(
                        0, false, ticksLeft), player);
            }
        }

        /**
         * 推进所有延迟任务。
         *
         * <p><b>必须先复制快照再遍历</b>：{@code tick()} 里可能触发 {@code detonate()}，
         * 而 {@code detonate()} 又会通过 {@code scheduleSound()} 往同一个 QUEUE
         * 插入新任务，直接在原列表上迭代会抛
         * {@code ConcurrentModificationException} 把服务器搞崩。</p>
         */
        static void tickAll(ServerLevel level) {
            List<DetonateLater> list = QUEUE.get(level);
            if (list == null || list.isEmpty()) {
                return;
            }
            // 快照：让 tick 期间新加入的任务留到下一 tick 处理
            List<DetonateLater> snapshot = new ArrayList<>(list);
            for (DetonateLater task : snapshot) {
                if (task.tick(level)) {
                    list.remove(task);
                }
            }
        }

        static void clear(ServerLevel level) {
            QUEUE.remove(level);
        }

        static void clearAll() {
            QUEUE.clear();
        }
    }
}
