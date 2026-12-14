package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮塔 v5 火箭弹弹道与特种弹头统一管理器：
 * <ul>
 *   <li>支持直线无制导、直飞跟踪、顶攻（Top-Attack）三种弹道；</li>
 *   <li>地狱火火箭弹：目标上方最佳高度分裂成圆锥形缓降铝热剂子母弹，破坏铁块级及以下方块，造成高温火焰伤害；</li>
 *   <li>照明弹：高空激活，持续 5 分钟（6000 tick），通过稀疏 {@link Blocks#LIGHT} 光源网照亮 8 区块并原生兼容 Emberlens 光影；</li>
 *   <li>寒冰火箭弹：施加 26.4 冻结 Buff + 原版爆炸伤害 + 冻结伤害 + 结冰/堆雪 + 1.5× 半径内复刻 Spore CDU 净化。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretRocketManager {

    private static final Map<ResourceKey<Level>, LevelState> STATES = new ConcurrentHashMap<>();

    private static final class LevelState {
        final List<ActiveRocket> rockets = new ArrayList<>();
        final List<ThermiteSubmunition> thermites = new ArrayList<>();
        final List<ActiveFlare> flares = new ArrayList<>();
    }

    private static final class ActiveRocket {
        final int shooterId;
        final TurretRocketKind kind;
        final boolean guided;
        final boolean topAttack;
        int targetEntityId;
        Vec3 targetPos;
        Vec3 pos;
        Vec3 vel;
        int age;
        boolean diving;

        ActiveRocket(int shooterId, TurretRocketKind kind, boolean guided, boolean topAttack,
                     int targetEntityId, Vec3 targetPos, Vec3 pos, Vec3 vel) {
            this.shooterId = shooterId;
            this.kind = kind;
            this.guided = guided;
            this.topAttack = topAttack;
            this.targetEntityId = targetEntityId;
            this.targetPos = targetPos;
            this.pos = pos;
            this.vel = vel;
        }
    }

    private static final class ThermiteSubmunition {
        final int shooterId;
        Vec3 pos;
        Vec3 vel;
        int age;

        ThermiteSubmunition(int shooterId, Vec3 pos, Vec3 vel) {
            this.shooterId = shooterId;
            this.pos = pos;
            this.vel = vel;
        }
    }

    private static final class ActiveFlare {
        Vec3 pos;
        final long expireTick;
        final List<BlockPos> placedLights = new ArrayList<>();

        ActiveFlare(Vec3 pos, long expireTick) {
            this.pos = pos;
            this.expireTick = expireTick;
        }
    }

    private TurretRocketManager() {
    }

    public static void spawnRocket(ServerLevel level, Entity shooter, TurretRocketKind kind,
                                   Vec3 startPos, Vec3 dir, boolean guided, boolean topAttack,
                                   @Nullable LivingEntity targetEntity, @Nullable Vec3 targetBlockPos) {
        LevelState state = STATES.computeIfAbsent(level.dimension(), k -> new LevelState());
        Vec3 norm = dir.lengthSqr() < 1.0E-6D ? new Vec3(0, 0, 1) : dir.normalize();
        Vec3 tgt = targetEntity != null ? targetEntity.getBoundingBox().getCenter()
                : (targetBlockPos != null ? targetBlockPos : startPos.add(norm.scale(64.0D)));
        double speed = kind == TurretRocketKind.FLARE ? 1.45D : 1.75D;
        Vec3 vel = (guided && topAttack)
                ? norm.scale(0.65D).add(0, 1.15D, 0).normalize().scale(speed)
                : norm.scale(speed);
        state.rockets.add(new ActiveRocket(
                shooter.getId(), kind, guided, topAttack,
                targetEntity != null ? targetEntity.getId() : -1,
                tgt, startPos, vel));
        level.playSound(null, BlockPos.containing(startPos), SoundEvents.FIREWORK_ROCKET_LAUNCH,
                SoundSource.NEUTRAL, 1.0F, 0.85F);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        LevelState state = STATES.get(sl.dimension());
        if (state == null) return;

        tickRockets(sl, state);
        tickThermites(sl, state);
        tickFlares(sl, state);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            LevelState state = STATES.remove(sl.dimension());
            if (state != null) {
                for (ActiveFlare flare : state.flares) {
                    cleanupFlareLights(sl, flare);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerLevel sl : event.getServer().getAllLevels()) {
            LevelState state = STATES.remove(sl.dimension());
            if (state != null) {
                for (ActiveFlare flare : state.flares) {
                    cleanupFlareLights(sl, flare);
                }
            }
        }
        STATES.clear();
        RadarMapUnionManager.clearServerCache();
        com.fib.fib.network.packet.RadioMapSyncC2SPacket.clearRateLimitCache();
    }

    private static void tickRockets(ServerLevel sl, LevelState state) {
        Iterator<ActiveRocket> it = state.rockets.iterator();
        while (it.hasNext()) {
            ActiveRocket r = it.next();
            r.age++;
            if (r.age > 240) {
                it.remove();
                continue;
            }

            if (r.targetEntityId != -1) {
                Entity ent = sl.getEntity(r.targetEntityId);
                if (ent != null && ent.isAlive()) {
                    r.targetPos = ent.getBoundingBox().getCenter();
                }
            }

            // 制导修偏
            if (r.guided) {
                double speed = Math.max(1.2D, r.vel.length());
                Vec3 aimTarget = r.targetPos;
                if (r.topAttack && !r.diving) {
                    Vec3 apex = new Vec3(r.targetPos.x, r.targetPos.y + 24.0D, r.targetPos.z);
                    double horizDist = Math.hypot(r.pos.x - r.targetPos.x, r.pos.z - r.targetPos.z);
                    if (r.pos.y >= r.targetPos.y + 20.0D && horizDist < 12.0D) {
                        r.diving = true;
                    } else {
                        aimTarget = apex;
                    }
                }
                Vec3 desired = aimTarget.subtract(r.pos);
                if (desired.lengthSqr() > 1.0E-4D) {
                    Vec3 dNorm = desired.normalize();
                    Vec3 cNorm = r.vel.normalize();
                    r.vel = cNorm.lerp(dNorm, r.diving ? 0.35D : 0.18D).normalize().scale(speed);
                }
            } else if (r.kind != TurretRocketKind.FLARE) {
                r.vel = r.vel.add(0.0D, -0.015D, 0.0D);
            }

            // 照明弹高空激活判定
            if (r.kind == TurretRocketKind.FLARE && (r.age >= 28 || r.pos.y >= r.targetPos.y + 34.0D)) {
                activateFlare(sl, state, r.pos);
                it.remove();
                continue;
            }

            // 地狱火在目标上方最佳高度分裂
            if (r.kind == TurretRocketKind.HELLFIRE) {
                double horizDist = Math.hypot(r.pos.x - r.targetPos.x, r.pos.z - r.targetPos.z);
                if ((horizDist < 10.0D && r.pos.y >= r.targetPos.y + 12.0D && r.pos.y <= r.targetPos.y + 28.0D)
                        || (r.age > 18 && r.vel.y < -0.15D && r.pos.y > r.targetPos.y + 8.0D && horizDist < 16.0D)) {
                    splitHellfire(sl, state, r);
                    it.remove();
                    continue;
                }
            }

            Vec3 next = r.pos.add(r.vel);
            sl.sendParticles(r.kind == TurretRocketKind.CRYO ? ParticleTypes.SNOWFLAKE : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    r.pos.x, r.pos.y, r.pos.z, 2, 0.05, 0.05, 0.05, 0.01);
            if (r.kind == TurretRocketKind.HELLFIRE) {
                sl.sendParticles(ParticleTypes.FLAME, r.pos.x, r.pos.y, r.pos.z, 2, 0.04, 0.04, 0.04, 0.02);
            }

            Entity shooterEnt = sl.getEntity(r.shooterId);
            // 实体碰撞检查（起飞前 2 tick 且距炮塔 < 2.5 格不引爆，避免贴脸自爆）
            AABB sweep = new AABB(r.pos, next).inflate(0.65D);
            LivingEntity hitEntity = null;
            double bestD = Double.MAX_VALUE;
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, sweep,
                    ent -> ent.isAlive() && ent.getId() != r.shooterId)) {
                if (r.age <= 2 && shooterEnt != null && e.distanceToSqr(shooterEnt) < 6.25D) {
                    continue;
                }
                if (shooterEnt instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                        && !turret.canAutoDamageEntity(e)) {
                    continue;
                }
                double d = e.position().distanceToSqr(r.pos);
                if (d < bestD) {
                    bestD = d;
                    hitEntity = e;
                }
            }
            if (hitEntity != null) {
                detonateRocket(sl, state, r, hitEntity.getBoundingBox().getCenter());
                it.remove();
                continue;
            }

            // 方块碰撞检查（传入 shooter 避免卡住炮塔自身碰撞箱）
            var clip = sl.clip(new ClipContext(r.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooterEnt));
            if (clip.getType() != HitResult.Type.MISS) {
                detonateRocket(sl, state, r, clip.getLocation());
                it.remove();
                continue;
            }
            r.pos = next;
        }
    }

    private static void detonateRocket(ServerLevel sl, LevelState state, ActiveRocket r, Vec3 impact) {
        switch (r.kind) {
            case STANDARD_HE -> detonateStandardHe(sl, r.shooterId, impact);
            case HELLFIRE -> splitHellfire(sl, state, r);
            case FLARE -> activateFlare(sl, state, impact.add(0, 6.0D, 0));
            case CRYO -> detonateCryo(sl, r.shooterId, impact);
        }
    }

    private static void splitHellfire(ServerLevel sl, LevelState state, ActiveRocket r) {
        sl.playSound(null, BlockPos.containing(r.pos), SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 1.3F, 1.25F);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, r.pos.x, r.pos.y, r.pos.z, 1, 0, 0, 0, 0);

        int count = 14;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0D * i) / count + (sl.random.nextDouble() - 0.5D) * 0.25D;
            double spread = 0.20D + sl.random.nextDouble() * 0.26D;
            double vx = Math.cos(angle) * spread;
            double vz = Math.sin(angle) * spread;
            double vy = -0.18D - sl.random.nextDouble() * 0.14D;
            state.thermites.add(new ThermiteSubmunition(r.shooterId, r.pos, new Vec3(vx, vy, vz)));
        }
    }

    private static void tickThermites(ServerLevel sl, LevelState state) {
        Iterator<ThermiteSubmunition> it = state.thermites.iterator();
        while (it.hasNext()) {
            ThermiteSubmunition t = it.next();
            t.age++;
            if (t.age > 160) {
                it.remove();
                continue;
            }
            // 缓降物理
            t.vel = new Vec3(t.vel.x * 0.96D, Math.max(-0.36D, t.vel.y * 0.96D - 0.014D), t.vel.z * 0.96D);
            Vec3 next = t.pos.add(t.vel);

            sl.sendParticles(ParticleTypes.FLAME, t.pos.x, t.pos.y, t.pos.z, 2, 0.06, 0.06, 0.06, 0.01);
            if (t.age % 2 == 0) {
                sl.sendParticles(ParticleTypes.LAVA, t.pos.x, t.pos.y, t.pos.z, 1, 0.03, 0.03, 0.03, 0.0);
            }

            // 实体命中：高温火焰伤害 + 点燃
            AABB box = new AABB(t.pos, next).inflate(0.5D);
            boolean hitLiving = false;
            Entity thermShooter = sl.getEntity(t.shooterId);
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent.isAlive() && ent.getId() != t.shooterId)) {
                if (thermShooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                        && !turret.canAutoDamageEntity(e)) {
                    continue;
                }
                e.hurt(TurretDamageTypes.highTempFire(sl), 14.0F);
                e.setSecondsOnFire(6);
                hitLiving = true;
            }

            var clip = sl.clip(new ClipContext(t.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            if (hitLiving || clip.getType() != HitResult.Type.MISS) {
                Vec3 impact = clip.getType() != HitResult.Type.MISS ? clip.getLocation() : next;
                thermiteImpact(sl, t.shooterId, impact);
                it.remove();
                continue;
            }
            t.pos = next;
        }

        // 满天星成就判定（约 3 发地狱火规模同时在空中可见）
        if (state.thermites.size() >= 36) {
            for (ServerPlayer player : sl.players()) {
                int nearby = 0;
                for (ThermiteSubmunition t : state.thermites) {
                    if (t.pos.distanceToSqr(player.position()) <= 96.0D * 96.0D) {
                        nearby++;
                    }
                }
                if (nearby >= 36) {
                    TurretAdvancements.grant(player, TurretAdvancements.HELLFIRE_STARFIELD);
                }
            }
        }
    }

    private static void thermiteImpact(ServerLevel sl, int shooterId, Vec3 impact) {
        BlockPos center = BlockPos.containing(impact);
        sl.sendParticles(ParticleTypes.LAVA, impact.x, impact.y, impact.z, 6, 0.4, 0.2, 0.4, 0.05);

        Entity thermShooter = sl.getEntity(shooterId);
        boolean nearShooter = thermShooter != null && impact.distanceToSqr(thermShooter.position()) < 20.25D;
        if (!nearShooter) {
            // 铁块级及以下硬度破坏（iron block destroySpeed = 5.0F）
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos p = center.offset(dx, dy, dz);
                        BlockState bs = sl.getBlockState(p);
                        if (bs.isAir() || bs.is(Blocks.BEDROCK) || bs.is(Blocks.OBSIDIAN)) continue;
                        float hardness = bs.getDestroySpeed(sl, p);
                        if (hardness >= 0.0F && hardness <= 5.0F) {
                            sl.destroyBlock(p, false);
                        }
                    }
                }
            }

            // 生成地面明火
            for (int i = 0; i < 4; i++) {
                BlockPos firePos = center.offset(sl.random.nextInt(3) - 1, sl.random.nextInt(2), sl.random.nextInt(3) - 1);
                if (sl.getBlockState(firePos).isAir() && sl.getBlockState(firePos.below()).isSolid()) {
                    sl.setBlock(firePos, Blocks.FIRE.defaultBlockState(), 3);
                }
            }
        }

        // 溅射高温火焰伤害
        AABB splash = new AABB(impact, impact).inflate(2.5D);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, splash,
                ent -> ent.isAlive() && ent.getId() != shooterId)) {
            if (thermShooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                    && !turret.canAutoDamageEntity(e)) {
                continue;
            }
            e.hurt(TurretDamageTypes.highTempFire(sl), 10.0F);
            e.setSecondsOnFire(6);
        }
    }

    private static void detonateStandardHe(ServerLevel sl, int shooterId, Vec3 impact) {
        Entity shooter = sl.getEntity(shooterId);
        boolean nearShooter = shooter != null && impact.distanceToSqr(shooter.position()) < 20.25D;
        // 距离炮塔 <= 4.5 格时不破坏底座/掩体方块，且传入 shooter 作为伤害归属避免炸伤自身
        Level.ExplosionInteraction interaction = nearShooter
                ? Level.ExplosionInteraction.NONE
                : Level.ExplosionInteraction.BLOCK;
        sl.explode(shooter,
                com.fib.fib.init.damage.ModDamageTypes.source(sl, com.fib.fib.init.damage.ModDamageTypes.TURRET, shooter),
                null, impact.x, impact.y, impact.z, 3.8F, false, interaction);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, impact.x, impact.y, impact.z, 1, 0, 0, 0, 0);
    }

    private static void activateFlare(ServerLevel sl, LevelState state, Vec3 pos) {
        ActiveFlare flare = new ActiveFlare(pos, sl.getGameTime() + 6000L); // 5 分钟
        BlockPos center = BlockPos.containing(pos);

        // 照明范围随激活时离地高度动态变化：离地 <=10 格为 48 格（3 区块），离地 >=50 格达最大 128 格（8 区块）
        int groundY = sl.hasChunk(center.getX() >> 4, center.getZ() >> 4)
                ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ())
                : center.getY() - 20;
        double alt = Math.max(0.0D, pos.y - groundY);
        double ratio = Math.max(0.0D, Math.min(1.0D, (alt - 10.0D) / 40.0D));
        int radius = (int) Math.round(48.0D + ratio * 80.0D);
        int step = 16;
        BlockState light15 = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!sl.hasChunk(x >> 4, z >> 4)) continue;
                int surfaceY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos lp = new BlockPos(x, Math.min(sl.getMaxBuildHeight() - 2, surfaceY + 3), z);
                if (sl.getBlockState(lp).isAir()) {
                    sl.setBlock(lp, light15, 2);
                    flare.placedLights.add(lp);
                }
            }
        }
        state.flares.add(flare);
        sl.playSound(null, center, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 1.5F, 1.1F);
    }

    private static void tickFlares(ServerLevel sl, LevelState state) {
        long now = sl.getGameTime();
        Iterator<ActiveFlare> it = state.flares.iterator();
        while (it.hasNext()) {
            ActiveFlare f = it.next();
            if (now >= f.expireTick) {
                cleanupFlareLights(sl, f);
                it.remove();
                continue;
            }
            f.pos = f.pos.add(0.0D, -0.004D, 0.0D);
            if (now % 2 == 0) {
                sl.sendParticles(ParticleTypes.END_ROD, f.pos.x, f.pos.y, f.pos.z, 3, 0.25, 0.25, 0.25, 0.01);
                sl.sendParticles(ParticleTypes.FLAME, f.pos.x, f.pos.y, f.pos.z, 2, 0.15, 0.15, 0.15, 0.01);
            }
        }
    }

    private static void cleanupFlareLights(ServerLevel sl, ActiveFlare flare) {
        for (BlockPos p : flare.placedLights) {
            if (sl.isLoaded(p) && sl.getBlockState(p).is(Blocks.LIGHT)) {
                sl.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        flare.placedLights.clear();
    }

    private static void detonateCryo(ServerLevel sl, int shooterId, Vec3 impact) {
        float explosionRadius = 3.5F;
        Entity shooter = sl.getEntity(shooterId);

        // 原版爆炸伤害 + 新注册的冻结伤害
        sl.explode(shooter,
                com.fib.fib.init.damage.ModDamageTypes.source(sl, com.fib.fib.init.damage.ModDamageTypes.TURRET, shooter),
                null, impact.x, impact.y, impact.z, explosionRadius, false, Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.SNOWFLAKE, impact.x, impact.y, impact.z, 60, 2.2, 1.2, 2.2, 0.08);
        sl.playSound(null, BlockPos.containing(impact), SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 1.4F, 0.75F);

        MobEffect freezeEffect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(FIBMod.MOD_ID, "freezing"));
        AABB box = new AABB(impact, impact).inflate(explosionRadius + 1.0D);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                ent -> ent.isAlive() && ent.getId() != shooterId)) {
            if (shooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                    && !turret.canAutoDamageEntity(e)) {
                continue;
            }
            double d = e.position().distanceTo(impact);
            if (d > explosionRadius + 1.0D) continue;
            float falloff = (float) Math.max(0.35D, 1.0D - d / (explosionRadius + 1.0D));
            e.hurt(TurretDamageTypes.freeze(sl), 16.0F * falloff);
            e.setTicksFrozen(Math.max(e.getTicksFrozen(), 280));
            if (freezeEffect != null) {
                // 26.4 冻结 buff：528 tick（26.4 秒）
                e.addEffect(new MobEffectInstance(freezeEffect, 528, 1));
            }
        }

        // 爆炸半径内：冻结水 + 铺设/堆叠雪层
        int r = (int) Math.ceil(explosionRadius);
        double r2 = explosionRadius * explosionRadius;
        BlockPos center = BlockPos.containing(impact);
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos p = center.offset(dx, dy, dz);
                    BlockState bs = sl.getBlockState(p);
                    if (bs.is(Blocks.WATER)) {
                        sl.setBlock(p, Blocks.ICE.defaultBlockState(), 3);
                    } else if (bs.is(Blocks.SNOW)) {
                        int layers = bs.getValue(SnowLayerBlock.LAYERS);
                        if (layers < 8) {
                            sl.setBlock(p, bs.setValue(SnowLayerBlock.LAYERS, Math.min(8, layers + 2)), 3);
                        }
                    } else if (bs.isAir() && sl.getBlockState(p.below()).isSolid()) {
                        sl.setBlock(p, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2), 3);
                    }
                }
            }
        }

        // 1.5 倍爆炸半径内复刻 Spore CDU 效果
        TurretSporeCompat.applyCduEffect(sl, impact, explosionRadius * 1.5D);
        // 在爆心登记临时局部低温场，联动 Spore 低温削弱系统
        com.fib.fib.compat.sporecold.SporeColdManager.registerCryoRocketZone(sl, impact, explosionRadius);
    }
}
