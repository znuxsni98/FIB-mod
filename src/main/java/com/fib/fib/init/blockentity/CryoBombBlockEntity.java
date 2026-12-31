package com.fib.fib.init.blockentity;

import com.fib.fib.compat.sporecold.CryoBombColdZoneManager;
import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.gui.container.menu.CryoBombMenu;
import com.fib.fib.init.block.custom.CryoBombBlock;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.custom.CryoShrapnelEntity;
import com.fib.fib.miscellaneous.turret.TurretSporeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 冰冻炸弹方块实体。
 * <p>核心引爆效果：</p>
 * <ul>
 *   <li>破坏威力等同于闪电苦力怕（{@code 6.0F}）；</li>
 *   <li>爆心 1 个区块（16 格）内深度冰封 + 净化 Spore 真菌方块；</li>
 *   <li>半径 2 个区块（32 格）内产生渐薄积雪并冻结水面；</li>
 *   <li>向四周抛射 16 枚高速冰冻破片（每枚命中造成 30.0F / 15 颗心伤害）；</li>
 *   <li>按距离分 4 档施加递减冰冻伤害与冰冻 Buff 时长；</li>
 *   <li>登记 5 分钟 LSO 环境低温场（室温 20°C 基准下：中心 -60°C / 靠中心 -40°C / 靠里 -20°C / 边缘 +5°C）。</li>
 * </ul>
 */
public class CryoBombBlockEntity extends BlockEntity implements MenuProvider {

    public static final int DATA_COUNT = 4;
    public static final int DATA_COUNTDOWN_SECONDS = 0;
    public static final int DATA_ARMED = 1;
    public static final int DATA_REMAINING_TICKS = 2;
    public static final int DATA_REDSTONE_ENABLED = 3;

    public static final int MIN_COUNTDOWN_SECONDS = 3;
    public static final int MAX_COUNTDOWN_SECONDS = 120;

    /** 与原版闪电苦力怕一致的爆炸威力（3 * 2 = 6.0F）。 */
    public static final float BLAST_POWER = 9.0F;
    /** 深度冰封半径（1 个区块 = 16 格）。 */
    public static final int FREEZE_RADIUS = 16;
    /** 降雪与低温场半径（2 个区块 = 32 格）。 */
    public static final int SNOW_RADIUS = 32;
    /** 破片数量。 */
    public static final int SHRAPNEL_COUNT = 36;

    private int countdownSeconds = 10;
    private boolean armed = false;
    private int remainingTicks = 0;
    private boolean redstoneEnabled = true;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_COUNTDOWN_SECONDS -> countdownSeconds;
                case DATA_ARMED -> armed ? 1 : 0;
                case DATA_REMAINING_TICKS -> remainingTicks;
                case DATA_REDSTONE_ENABLED -> redstoneEnabled ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            switch (index) {
                case DATA_COUNTDOWN_SECONDS -> countdownSeconds = Mth.clamp(value, MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
                case DATA_ARMED -> armed = value != 0;
                case DATA_REMAINING_TICKS -> remainingTicks = Math.max(0, value);
                case DATA_REDSTONE_ENABLED -> redstoneEnabled = value != 0;
                default -> {
                }
            }
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public CryoBombBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CRYO_BOMB_BE.get(), pos, state);
    }

    public ContainerData getData() {
        return data;
    }

    public boolean isArmed() {
        return armed;
    }

    public boolean isRedstoneEnabled() {
        return redstoneEnabled;
    }

    public void setCountdownSeconds(int seconds) {
        if (armed) return;
        this.countdownSeconds = Mth.clamp(seconds, MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        setChanged();
    }

    public void adjustCountdownSeconds(int delta) {
        setCountdownSeconds(this.countdownSeconds + delta);
    }

    public void toggleRedstoneEnabled() {
        this.redstoneEnabled = !this.redstoneEnabled;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.BLOCKS, 0.6F, redstoneEnabled ? 1.2F : 0.85F);
        }
    }

    public void arm(@Nullable Player player) {
        if (armed || level == null || level.isClientSide) return;
        this.armed = true;
        this.remainingTicks = this.countdownSeconds * 20;
        syncArmedBlockState(true);
        setChanged();
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, 1.1F, 1.35F);
    }

    public void disarm() {
        if (!armed || level == null || level.isClientSide) return;
        this.armed = false;
        this.remainingTicks = 0;
        syncArmedBlockState(false);
        setChanged();
        level.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE,
                SoundSource.BLOCKS, 1.0F, 0.9F);
    }

    public void detonateNow() {
        if (level instanceof ServerLevel sl) {
            this.armed = false;
            this.remainingTicks = 0;
            executeDetonation(sl, worldPosition);
        }
    }

    private void syncArmedBlockState(boolean isArmed) {
        if (level == null) return;
        BlockState state = getBlockState();
        if (state.hasProperty(CryoBombBlock.ARMED) && state.getValue(CryoBombBlock.ARMED) != isArmed) {
            level.setBlock(worldPosition, state.setValue(CryoBombBlock.ARMED, isArmed), Block.UPDATE_ALL);
        }
    }

    // ==================== 服务端倒计时 Tick ====================

    public static void serverTick(Level level, BlockPos pos, BlockState state, CryoBombBlockEntity be) {
        if (level.isClientSide || !be.armed) return;

        be.remainingTicks--;

        // 随剩余时间加快的战术警报蜂鸣与液氮泄压粒子
        int interval = be.remainingTicks > 100 ? 20 : (be.remainingTicks > 40 ? 10 : 4);
        if (be.remainingTicks > 0 && be.remainingTicks % interval == 0) {
            float pitch = be.remainingTicks > 100 ? 1.0F : (be.remainingTicks > 40 ? 1.4F : 1.85F);
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.BLOCKS, 1.2F, pitch);
            if (level instanceof ServerLevel sl) {
                int count = be.remainingTicks <= 40 ? 12 : 5;
                sl.sendParticles(ParticleTypes.SNOWFLAKE,
                        pos.getX() + 0.5, pos.getY() + 0.75, pos.getZ() + 0.5,
                        count, 0.35, 0.25, 0.35, 0.04);
                if (be.remainingTicks <= 40) {
                    sl.sendParticles(ParticleTypes.CLOUD,
                            pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                            6, 0.4, 0.2, 0.4, 0.03);
                }
            }
        }

        if (be.remainingTicks <= 0) {
            be.armed = false;
            if (level instanceof ServerLevel sl) {
                executeDetonation(sl, pos);
            }
        }
    }

    // ==================== 核心引爆逻辑 ====================

    public static void executeDetonation(ServerLevel level, BlockPos pos) {
        // 先移除自身，避免爆炸连锁回调死循环
        if (level.getBlockState(pos).getBlock() instanceof CryoBombBlock) {
            level.removeBlock(pos, false);
        }
        executeDetonation(level, new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D));
    }

    public static void executeDetonation(ServerLevel level, Vec3 center) {
        double cx = center.x;
        double cy = center.y;
        double cz = center.z;
        BlockPos pos = BlockPos.containing(cx, cy, cz);

        // 1. 1.5 倍方块破坏爆炸（9.0F）
        level.explode(null, cx, cy, cz, BLAST_POWER, Level.ExplosionInteraction.TNT);

        // 2. 立即向四周高速抛射 36 枚径向破片 + 针对周围生物的定向破片（在覆雪前发射，避免被雪层阻挡）
        spawnCryoShrapnel(level, cx, cy + 0.65D, cz);

        // 3. 按距离立即施加高强度分级冰冻伤害与冰冻 Buff
        applyDistanceGradedFreezeDamage(level, center);

        // 4. 登记爆后 0~3 秒三段式极寒碎冰冲击波与二次破片
        CryoBombColdZoneManager.registerShockwave(level, center);

        // 5. 半径 1 个区块（16 格）内深度冰封 + 净化 Spore 真菌方块
        freezeCoreZone(level, pos);
        generateBlastIceSpikes(level, pos);
        TurretSporeCompat.purifyBlocksOnly(level, center, FREEZE_RADIUS);

        // 6. 半径 2 个区块（32 格）内产生渐薄积雪与冻结露天水面
        generateOuterSnowZone(level, pos);

        // 7. 登记 5 分钟 LSO 环境低温场（中心 -60°C / 靠中心 -40°C / 靠里 -20°C / 边缘 +5°C）
        CryoBombColdZoneManager.registerZone(level, pos, CryoBombColdZoneManager.DEFAULT_DURATION_TICKS);

        // 8. 声效与爆发寒潮粒子
        spawnDetonationEffects(level, cx, cy, cz);
    }

    /**
     * 爆心 1 个区块（16 格）内深度冰封：冻结水/岩浆、扑灭火焰、地表凝冰覆厚雪。
     */
    private static void freezeCoreZone(ServerLevel level, BlockPos origin) {
        RandomSource rand = level.getRandom();
        int r = FREEZE_RADIUS;
        int r2 = r * r;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int horiz2 = dx * dx + dz * dz;
                if (horiz2 > r2) continue;

                for (int dy = -10; dy <= 12; dy++) {
                    int dist2 = horiz2 + dy * dy;
                    if (dist2 > r2) continue;

                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(cursor)) continue;

                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) continue;

                    double dist = Math.sqrt(dist2);

                    if (state.is(Blocks.WATER)) {
                        Block iceType = dist <= 6.0D ? Blocks.BLUE_ICE
                                : (dist <= 11.0D ? Blocks.PACKED_ICE : Blocks.ICE);
                        level.setBlock(cursor, iceType.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (state.is(Blocks.LAVA)) {
                        Block cooled = state.getFluidState().isSource() ? Blocks.OBSIDIAN : Blocks.COBBLESTONE;
                        level.setBlock(cursor, cooled.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (state.is(Blocks.MAGMA_BLOCK)) {
                        level.setBlock(cursor, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (state.is(BlockTags.FLOWERS) || state.is(Blocks.GRASS)
                            || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN)
                            || state.is(Blocks.LARGE_FERN)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (state.isSolidRender(level, cursor)) {
                        BlockPos above = cursor.above();
                        BlockState aboveState = level.getBlockState(above);
                        if (aboveState.isAir() || aboveState.is(Blocks.SNOW)) {
                            // 内核地表部分凝结成浮冰/雪块
                            if (dist <= 10.0D && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)
                                    || state.is(Blocks.MYCELIUM) || state.is(Blocks.PODZOL)
                                    || state.is(Blocks.SAND))) {
                                float iceChance = dist <= 6.0D ? 0.45F : 0.20F;
                                if (rand.nextFloat() < iceChance) {
                                    Block crust = rand.nextFloat() < 0.55F ? Blocks.PACKED_ICE : Blocks.SNOW_BLOCK;
                                    level.setBlock(cursor, crust.defaultBlockState(), Block.UPDATE_CLIENTS);
                                }
                            }

                            // 表面堆积厚雪层
                            if (Blocks.SNOW.defaultBlockState().canSurvive(level, above)) {
                                int layers = dist <= 6.0D ? (3 + rand.nextInt(4))
                                        : (dist <= 12.0D ? (2 + rand.nextInt(3)) : (1 + rand.nextInt(2)));
                                if (aboveState.is(Blocks.SNOW)) {
                                    layers = Math.max(layers, aboveState.getValue(SnowLayerBlock.LAYERS));
                                }
                                level.setBlock(above, Blocks.SNOW.defaultBlockState()
                                        .setValue(SnowLayerBlock.LAYERS, Mth.clamp(layers, 1, 8)), Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 半径 2 个区块（32 格）内产生雪层与水面结冰（16–32 格渐薄过渡）。
     */
    private static void generateOuterSnowZone(ServerLevel level, BlockPos origin) {
        RandomSource rand = level.getRandom();
        int outerR = SNOW_RADIUS;
        int outerR2 = outerR * outerR;
        int innerR2 = FREEZE_RADIUS * FREEZE_RADIUS;

        for (int dx = -outerR; dx <= outerR; dx++) {
            for (int dz = -outerR; dz <= outerR; dz++) {
                int horiz2 = dx * dx + dz * dz;
                if (horiz2 > outerR2 || horiz2 <= innerR2) continue;

                double dist = Math.sqrt(horiz2);
                // 最外圈 28–32 格自然羽化过渡
                if (dist > 28.0D && rand.nextFloat() > 0.72F) continue;

                int wx = origin.getX() + dx;
                int wz = origin.getZ() + dz;
                if (!level.isLoaded(new BlockPos(wx, origin.getY(), wz))) continue;

                // 优先取地表高度，同时兼顾爆心附近高度层（室内/洞穴也能落雪）
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
                BlockPos targetSurface = null;
                if (Math.abs(topY - origin.getY()) <= 20) {
                    targetSurface = new BlockPos(wx, topY, wz);
                } else {
                    for (int dy = 10; dy >= -10; dy--) {
                        BlockPos check = new BlockPos(wx, origin.getY() + dy, wz);
                        BlockState st = level.getBlockState(check);
                        BlockState below = level.getBlockState(check.below());
                        if ((st.isAir() || st.is(Blocks.SNOW)) && !below.isAir()) {
                            targetSurface = check;
                            break;
                        }
                    }
                }

                if (targetSurface == null) continue;

                BlockPos belowPos = targetSurface.below();
                BlockState belowState = level.getBlockState(belowPos);
                if (belowState.is(Blocks.WATER)) {
                    level.setBlock(belowPos, Blocks.ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    continue;
                }

                BlockState surfState = level.getBlockState(targetSurface);
                if (surfState.is(Blocks.FIRE) || surfState.is(Blocks.SOUL_FIRE)) {
                    level.setBlock(targetSurface, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    surfState = Blocks.AIR.defaultBlockState();
                }

                if ((surfState.isAir() || surfState.is(Blocks.SNOW))
                        && Blocks.SNOW.defaultBlockState().canSurvive(level, targetSurface)) {
                    int layers = dist <= 22.0D ? (1 + rand.nextInt(3))
                            : (dist <= 28.0D ? (1 + rand.nextInt(2)) : 1);
                    if (surfState.is(Blocks.SNOW)) {
                        layers = Math.max(layers, surfState.getValue(SnowLayerBlock.LAYERS));
                    }
                    level.setBlock(targetSurface, Blocks.SNOW.defaultBlockState()
                            .setValue(SnowLayerBlock.LAYERS, Mth.clamp(layers, 1, 8)), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /**
     * 按距离分 4 档施加递减冰冻伤害与冰冻 Buff 时长。
     */
    private static void applyDistanceGradedFreezeDamage(ServerLevel level, Vec3 center) {
        AABB box = new AABB(center, center).inflate(SNOW_RADIUS);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);

        for (LivingEntity entity : entities) {
            double dist = entity.position().distanceTo(center);
            if (dist > SNOW_RADIUS) continue;

            float freezeDamage;
            int freezingTicks;
            int freezingAmp;
            int slowTicks;
            int slowAmp;
            int frozenTicksAdd;
            int sporeStacks;

            if (dist <= 8.0D) {
                // 核心区（-60°C）
                freezeDamage = 32.0F;
                freezingTicks = 600; // 30s
                freezingAmp = 2;
                slowTicks = 400;
                slowAmp = 2;
                frozenTicksAdd = 450;
                sporeStacks = 2;
            } else if (dist <= 16.0D) {
                // 靠中心区（-40°C）
                freezeDamage = 20.0F;
                freezingTicks = 400; // 20s
                freezingAmp = 1;
                slowTicks = 300;
                slowAmp = 1;
                frozenTicksAdd = 320;
                sporeStacks = 1;
            } else if (dist <= 24.0D) {
                // 靠里区（-20°C）
                freezeDamage = 10.0F;
                freezingTicks = 240; // 12s
                freezingAmp = 0;
                slowTicks = 200;
                slowAmp = 0;
                frozenTicksAdd = 200;
                sporeStacks = 1;
            } else {
                // 边缘区（+5°C）
                freezeDamage = 4.0F;
                freezingTicks = 120; // 6s
                freezingAmp = 0;
                slowTicks = 100;
                slowAmp = 0;
                frozenTicksAdd = 120;
                sporeStacks = 0;
            }

            // 先清零短暂无敌帧，确保爆炸之后的极寒冲击伤害完整结算；免疫 freeze 时回退 magic
            entity.invulnerableTime = 0;
            boolean hurt = entity.hurt(level.damageSources().freeze(), freezeDamage);
            if (!hurt && entity.isAlive()) {
                entity.invulnerableTime = 0;
                entity.hurt(level.damageSources().magic(), freezeDamage);
            }
            entity.setTicksFrozen(Math.min(entity.getTicksRequiredToFreeze() + 450,
                    entity.getTicksFrozen() + frozenTicksAdd));
            entity.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), freezingTicks, freezingAmp));
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, slowAmp));

            for (int s = 0; s < sporeStacks; s++) {
                SporeColdManager.applyCryoRocketFrostbite(entity);
            }
        }
    }

    /**
     * 径向抛射 16 枚高速冰冻破片（双仰角环：10 枚平射 + 6 枚高抛）。
     */
    private static void spawnCryoShrapnel(ServerLevel level, double cx, double cy, double cz) {
        RandomSource rand = level.getRandom();
        int lowRing = 16;
        int midRing = 12;
        int highRing = SHRAPNEL_COUNT - lowRing - midRing;

        for (int i = 0; i < lowRing; i++) {
            double yaw = (Math.PI * 2.0D * i) / lowRing + (rand.nextDouble() - 0.5D) * 0.18D;
            double pitch = 0.03D + rand.nextDouble() * 0.14D;
            double speed = 1.45D + rand.nextDouble() * 0.40D;
            spawnOneShrapnel(level, cx, cy, cz, yaw, pitch, speed);
        }

        for (int i = 0; i < midRing; i++) {
            double yaw = (Math.PI * 2.0D * i) / midRing + 0.20D + (rand.nextDouble() - 0.5D) * 0.22D;
            double pitch = 0.18D + rand.nextDouble() * 0.18D;
            double speed = 1.35D + rand.nextDouble() * 0.38D;
            spawnOneShrapnel(level, cx, cy + 0.15D, cz, yaw, pitch, speed);
        }

        for (int i = 0; i < highRing; i++) {
            double yaw = (Math.PI * 2.0D * i) / highRing + 0.35D + (rand.nextDouble() - 0.5D) * 0.26D;
            double pitch = 0.36D + rand.nextDouble() * 0.26D;
            double speed = 1.20D + rand.nextDouble() * 0.35D;
            spawnOneShrapnel(level, cx, cy + 0.25D, cz, yaw, pitch, speed);
        }

        // 针对 24 格内可见/邻近生物追加定向破片，避免目标从稀疏扇面缝隙漏掉
        Vec3 origin = new Vec3(cx, cy, cz);
        List<LivingEntity> nearby = level.getEntitiesOfClass(
                LivingEntity.class, new AABB(origin, origin).inflate(24.0D), LivingEntity::isAlive);
        for (LivingEntity target : nearby) {
            Vec3 aim = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D).subtract(origin);
            double dist = aim.length();
            if (dist < 0.3D || dist > 24.0D) continue;
            Vec3 dir = aim.normalize();
            int aimedCount = dist <= 10.0D ? 2 : 1;
            for (int k = 0; k < aimedCount; k++) {
                double spread = 0.06D;
                Vec3 vel = dir.add(
                        (rand.nextDouble() - 0.5D) * spread,
                        (rand.nextDouble() - 0.5D) * spread + 0.04D,
                        (rand.nextDouble() - 0.5D) * spread
                ).normalize().scale(1.65D + rand.nextDouble() * 0.35D);
                CryoShrapnelEntity shard = new CryoShrapnelEntity(
                        level, cx + dir.x * 0.6D, cy + dir.y * 0.4D, cz + dir.z * 0.6D);
                shard.setDeltaMovement(vel);
                level.addFreshEntity(shard);
            }
        }
    }

    private static void spawnOneShrapnel(ServerLevel level, double cx, double cy, double cz,
                                         double yaw, double pitch, double speed) {
        double vx = Math.cos(yaw) * Math.cos(pitch);
        double vy = Math.sin(pitch);
        double vz = Math.sin(yaw) * Math.cos(pitch);

        CryoShrapnelEntity shrapnel = new CryoShrapnelEntity(
                level, cx + vx * 0.75D, cy + vy * 0.4D, cz + vz * 0.75D);
        shrapnel.setDeltaMovement(vx * speed, vy * speed, vz * speed);
        level.addFreshEntity(shrapnel);
    }

    private static void spawnDetonationEffects(ServerLevel level, double cx, double cy, double cz) {
        level.playSound(null, cx, cy, cz, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4.0F, 0.75F);
        level.playSound(null, cx, cy, cz, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 3.5F, 0.6F);
        level.playSound(null, cx, cy, cz, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.BLOCKS, 3.0F, 0.55F);

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, cx, cy + 0.5, cz, 3, 1.5, 1.0, 1.5, 0.0);
        level.sendParticles(ParticleTypes.SNOWFLAKE, cx, cy + 1.0, cz, 260, 8.0, 4.0, 8.0, 0.22);
        level.sendParticles(ParticleTypes.CLOUD, cx, cy + 1.0, cz, 140, 7.0, 3.0, 7.0, 0.16);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, cx, cy + 0.8, cz, 60, 4.0, 2.0, 4.0, 0.25);
    }

    // ==================== NBT & MenuProvider ====================

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("CountdownSeconds", countdownSeconds);
        tag.putBoolean("Armed", armed);
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putBoolean("RedstoneEnabled", redstoneEnabled);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("CountdownSeconds")) {
            countdownSeconds = Mth.clamp(tag.getInt("CountdownSeconds"), MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS);
        }
        armed = tag.getBoolean("Armed");
        remainingTicks = Math.max(0, tag.getInt("RemainingTicks"));
        redstoneEnabled = !tag.contains("RedstoneEnabled") || tag.getBoolean("RedstoneEnabled");
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.fib_mod.cryo_bomb");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new CryoBombMenu(id, inv, this, this.data);
    }

    /**
     * 在爆心周围生成 8 根放射状斜向冰刺簇（外层浮冰 PACKED_ICE、核心与尖端蓝冰 BLUE_ICE）。
     * 仅替换空气/雪层/可替换植被，不覆盖容器或不可破坏方块。
     */
    private static void generateBlastIceSpikes(ServerLevel level, BlockPos center) {
        net.minecraft.util.RandomSource rand = level.getRandom();
        int spikeCount = 8;
        for (int i = 0; i < spikeCount; i++) {
            double angle = (Math.PI * 2.0D * i / spikeCount) + (rand.nextDouble() - 0.5D) * 0.35D;
            double dirX = Math.cos(angle);
            double dirZ = Math.sin(angle);
            double startDist = 1.6D + rand.nextDouble() * 1.4D;
            int length = 4 + rand.nextInt(3); // 4~6 格高

            // 找到该方向起点的地表高度（沿 Y 向下探测最多 5 格）
            int bx = center.getX() + (int) Math.round(dirX * startDist);
            int bz = center.getZ() + (int) Math.round(dirZ * startDist);
            int baseY = center.getY();
            for (int dy = 0; dy >= -5; dy--) {
                BlockPos check = new BlockPos(bx, center.getY() + dy, bz);
                if (!level.isLoaded(check)) continue;
                if (!level.getBlockState(check).isAir() && !level.getBlockState(check).canBeReplaced()) {
                    baseY = check.getY() + 1;
                    break;
                }
            }

            // 沿斜向上方向生长冰刺
            for (int step = 0; step < length; step++) {
                double progress = step / (double) Math.max(1, length - 1);
                double sx = bx + dirX * (step * 0.55D);
                double sy = baseY + step * 0.92D;
                double sz = bz + dirZ * (step * 0.55D);
                BlockPos sp = BlockPos.containing(sx, sy, sz);
                boolean isTip = step >= length - 2;
                BlockState iceState = isTip ? Blocks.BLUE_ICE.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
                placeIceSpikeBlock(level, sp, iceState);

                // 冰刺基部加粗（底部 2 层增加十字护冰）
                if (progress < 0.45D) {
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        if (rand.nextFloat() < 0.65F) {
                            placeIceSpikeBlock(level, sp.relative(d), Blocks.PACKED_ICE.defaultBlockState());
                        }
                    }
                    placeIceSpikeBlock(level, sp.below(), Blocks.PACKED_ICE.defaultBlockState());
                }
            }
        }
    }

    private static void placeIceSpikeBlock(ServerLevel level, BlockPos pos, BlockState iceState) {
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) return;
        BlockState existing = level.getBlockState(pos);
        if (existing.hasBlockEntity()) return;
        if (existing.isAir() || existing.canBeReplaced() || existing.is(Blocks.SNOW) || existing.is(Blocks.ICE)) {
            level.setBlock(pos, iceState, Block.UPDATE_ALL);
        }
    }

}
