package com.fib.fib.miscellaneous.turret;

import com.fib.fib.init.damage.ModDamageTypes;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮塔 v5 火箭弹弹道与特种弹头统一管理器：
 * <ul>
 *   <li>支持直线无制导、直飞跟踪、顶攻（Top-Attack）三种弹道；</li>
 *   <li>地狱火铝热火箭弹：目标上方爆散白热铝热子母弹，落地形成持续 7 秒的铝热熔核，逐层垂直熔穿、遇水蒸汽爆裂、高穿甲熔甲并附带白热余烬灼烧；</li>
 *   <li>伞降照明火箭弹：高空开伞缓降 120 秒，8 格密网格均匀白昼照明 + 高空移动光源 + 敌对生物高亮显形与驱散隐身；</li>
 *   <li>寒冰低温火箭弹：施加 26.4 冻结 Buff + 原版爆炸伤害 + 冻结伤害 + 结冰/堆雪 + 1.5× 半径内复刻 Spore CDU 净化。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretRocketManager {

    private static final int MAX_BURN_POOLS_PER_LEVEL = 48;
    private static final int THERMITE_POOL_DURATION = 140; // 7 秒
    private static final int THERMITE_MAX_MELT_DEPTH = 4;

    private static final Map<ResourceKey<Level>, LevelState> STATES = new ConcurrentHashMap<>();

    private static final class LevelState {
        final List<ActiveRocket> rockets = new ArrayList<>();
        final List<ThermiteSubmunition> thermites = new ArrayList<>();
        final List<ThermiteBurnPool> burnPools = new ArrayList<>();
        final Map<UUID, ThermiteEmber> stuckEmbers = new ConcurrentHashMap<>();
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

    /**
     * 落地后的持续铝热熔核：7 秒内持续白热灼烧、逐层垂直熔穿、遇水蒸汽爆裂、融化护甲。
     */
    private static final class ThermiteBurnPool {
        final int shooterId;
        Vec3 pos;
        int age;
        int meltedDepth;
        boolean steamBurstDone;

        ThermiteBurnPool(int shooterId, Vec3 pos) {
            this.shooterId = shooterId;
            this.pos = pos;
        }
    }

    /**
     * 粘附在实体身上的白热铝热余烬（离开熔池后继续灼烧）。
     */
    private static final class ThermiteEmber {
        final int shooterId;
        long expireTick;
        long nextDamageTick;

        ThermiteEmber(int shooterId, long expireTick, long nextDamageTick) {
            this.shooterId = shooterId;
            this.expireTick = expireTick;
            this.nextDamageTick = nextDamageTick;
        }
    }

    /**
     * 高空伞降照明弹：120 秒缓降漂移、8 格均匀地表照明、高空移动核心光源、敌对目标高亮侦察。
     */
    private static final class ActiveFlare {
        Vec3 pos;
        final double driftX;
        final double driftZ;
        final long startTick;
        final long expireTick;
        final int lightRadius;
        @Nullable
        BlockPos coreLightPos;
        final List<BlockPos> placedLights = new ArrayList<>();

        ActiveFlare(Vec3 pos, double driftX, double driftZ, long startTick, long expireTick, int lightRadius) {
            this.pos = pos;
            this.driftX = driftX;
            this.driftZ = driftZ;
            this.startTick = startTick;
            this.expireTick = expireTick;
            this.lightRadius = lightRadius;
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
        tickBurnPools(sl, state);
        tickStuckEmbers(sl, state);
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

            if (r.targetEntityId >= 0) {
                Entity ent = sl.getEntity(r.targetEntityId);
                if (ent instanceof LivingEntity le && le.isAlive()) {
                    r.targetPos = le.getBoundingBox().getCenter();
                } else {
                    r.targetEntityId = -1;
                }
            }

            if (r.guided) {
                double speed = r.vel.length();
                Vec3 aimTarget = r.targetPos;
                if (r.topAttack) {
                    double horiz = Math.hypot(r.pos.x - r.targetPos.x, r.pos.z - r.targetPos.z);
                    if (!r.diving) {
                        if (horiz < 12.0D || r.age > 28) {
                            r.diving = true;
                        } else {
                            aimTarget = new Vec3(r.targetPos.x, r.targetPos.y + 24.0D, r.targetPos.z);
                        }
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

            // 伞降照明弹高空开伞激活（离目标点 36~44 格高空或飞行 30 tick 后）
            if (r.kind == TurretRocketKind.FLARE) {
                int groundY = sl.hasChunk(BlockPos.containing(r.pos).getX() >> 4, BlockPos.containing(r.pos).getZ() >> 4)
                        ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        BlockPos.containing(r.pos).getX(), BlockPos.containing(r.pos).getZ())
                        : (int) r.targetPos.y;
                if (r.age >= 30 || r.pos.y >= groundY + 38.0D) {
                    activateFlare(sl, state, r.pos);
                    it.remove();
                    continue;
                }
            }

            // 地狱火在目标上方最佳高度分裂成白热铝热星雨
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
                sl.sendParticles(ParticleTypes.END_ROD, r.pos.x, r.pos.y, r.pos.z, 1, 0.02, 0.02, 0.02, 0.01);
            } else if (r.kind == TurretRocketKind.FLARE) {
                sl.sendParticles(ParticleTypes.END_ROD, r.pos.x, r.pos.y, r.pos.z, 1, 0.03, 0.03, 0.03, 0.01);
            }

            Entity shooterEnt = sl.getEntity(r.shooterId);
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
            case FLARE -> activateFlare(sl, state, impact.add(0, 12.0D, 0));
            case CRYO -> detonateCryo(sl, r.shooterId, impact);
        }
    }

    // ==================== 地狱火铝热剂重设计 ====================

    private static void splitHellfire(ServerLevel sl, LevelState state, ActiveRocket r) {
        BlockPos pos = BlockPos.containing(r.pos);
        sl.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 1.4F, 1.35F);
        sl.playSound(null, pos, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 1.4F, 0.9F);
        sl.sendParticles(ParticleTypes.FLASH, r.pos.x, r.pos.y, r.pos.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, r.pos.x, r.pos.y, r.pos.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.END_ROD, r.pos.x, r.pos.y, r.pos.z, 24, 0.8, 0.6, 0.8, 0.14);

        int count = 16;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0D * i) / count + (sl.random.nextDouble() - 0.5D) * 0.28D;
            double spread = 0.18D + sl.random.nextDouble() * 0.28D;
            double vx = Math.cos(angle) * spread;
            double vz = Math.sin(angle) * spread;
            double vy = -0.14D - sl.random.nextDouble() * 0.14D;
            state.thermites.add(new ThermiteSubmunition(r.shooterId, r.pos, new Vec3(vx, vy, vz)));
        }
    }

    private static void tickThermites(ServerLevel sl, LevelState state) {
        Iterator<ThermiteSubmunition> it = state.thermites.iterator();
        while (it.hasNext()) {
            ThermiteSubmunition t = it.next();
            t.age++;
            if (t.age > 180) {
                it.remove();
                continue;
            }
            // 白热星雨缓降物理
            t.vel = new Vec3(t.vel.x * 0.965D, Math.max(-0.34D, t.vel.y * 0.965D - 0.012D), t.vel.z * 0.965D);
            Vec3 next = t.pos.add(t.vel);

            // 白热核心 + 垂挂浓白烟 + 飞溅铁水火星
            sl.sendParticles(ParticleTypes.END_ROD, t.pos.x, t.pos.y, t.pos.z, 1, 0.03, 0.03, 0.03, 0.01);
            sl.sendParticles(ParticleTypes.FLAME, t.pos.x, t.pos.y, t.pos.z, 2, 0.06, 0.06, 0.06, 0.015);
            if (t.age % 2 == 0) {
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, t.pos.x, t.pos.y + 0.15, t.pos.z, 1, 0.04, 0.06, 0.04, 0.01);
                sl.sendParticles(ParticleTypes.LAVA, t.pos.x, t.pos.y, t.pos.z, 1, 0.04, 0.04, 0.04, 0.02);
            }

            // 实体命中：直接高穿甲高温伤害 + 粘附白热余烬 + 落地生成熔核
            AABB box = new AABB(t.pos, next).inflate(0.55D);
            boolean hitLiving = false;
            Entity thermShooter = sl.getEntity(t.shooterId);
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent.isAlive() && ent.getId() != t.shooterId)) {
                if (thermShooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                        && !turret.canAutoDamageEntity(e)) {
                    continue;
                }
                applyThermiteDamage(sl, state, t.shooterId, e, 12.0F, 90, true);
                hitLiving = true;
            }

            var clip = sl.clip(new ClipContext(t.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, null));
            if (hitLiving || clip.getType() != HitResult.Type.MISS) {
                Vec3 impact = clip.getType() != HitResult.Type.MISS ? clip.getLocation() : next;
                spawnThermiteBurnPool(sl, state, t.shooterId, impact);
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

    private static void spawnThermiteBurnPool(ServerLevel sl, LevelState state, int shooterId, Vec3 impact) {
        sl.sendParticles(ParticleTypes.LAVA, impact.x, impact.y + 0.15, impact.z, 10, 0.45, 0.25, 0.45, 0.08);
        sl.sendParticles(ParticleTypes.END_ROD, impact.x, impact.y + 0.2, impact.z, 8, 0.35, 0.25, 0.35, 0.06);
        sl.playSound(null, BlockPos.containing(impact), SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.85F, 1.25F);

        if (state.burnPools.size() >= MAX_BURN_POOLS_PER_LEVEL) {
            state.burnPools.remove(0);
        }
        state.burnPools.add(new ThermiteBurnPool(shooterId, impact));
    }

    private static void tickBurnPools(ServerLevel sl, LevelState state) {
        Iterator<ThermiteBurnPool> it = state.burnPools.iterator();
        while (it.hasNext()) {
            ThermiteBurnPool pool = it.next();
            pool.age++;
            if (pool.age > THERMITE_POOL_DURATION) {
                it.remove();
                continue;
            }

            BlockPos center = BlockPos.containing(pool.pos);
            if (!sl.isLoaded(center)) {
                it.remove();
                continue;
            }

            // 1. 持续白热火花 + 滚滚浓烟 + 高温嘶鸣音效
            if (pool.age % 2 == 0) {
                sl.sendParticles(ParticleTypes.END_ROD, pool.pos.x, pool.pos.y + 0.15, pool.pos.z, 2, 0.45, 0.22, 0.45, 0.05);
                sl.sendParticles(ParticleTypes.FLAME, pool.pos.x, pool.pos.y + 0.12, pool.pos.z, 4, 0.55, 0.18, 0.55, 0.03);
            }
            if (pool.age % 4 == 0) {
                sl.sendParticles(ParticleTypes.LAVA, pool.pos.x, pool.pos.y + 0.15, pool.pos.z, 2, 0.35, 0.15, 0.35, 0.05);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pool.pos.x, pool.pos.y + 0.45, pool.pos.z, 1, 0.25, 0.2, 0.25, 0.02);
            }
            if (pool.age % 16 == 1) {
                sl.playSound(null, center, SoundEvents.FIRE_AMBIENT, SoundSource.NEUTRAL, 0.75F, 1.35F);
            }

            Entity thermShooter = sl.getEntity(pool.shooterId);
            boolean nearShooter = thermShooter != null && pool.pos.distanceToSqr(thermShooter.position()) < 20.25D;

            // 2. 遇水不灭，反而触发铝热蒸汽爆裂
            if (!pool.steamBurstDone && isTouchingWater(sl, center)) {
                pool.steamBurstDone = true;
                triggerThermiteSteamBurst(sl, state, pool, center, nearShooter);
            }

            // 3. 每 10 ticks（0.5 秒）持续高温熔蚀 + 熔甲 + 续期粘附余烬
            if (pool.age % 10 == 1) {
                AABB zone = new AABB(pool.pos, pool.pos).inflate(2.6D, 2.0D, 2.6D);
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, zone,
                        ent -> ent.isAlive() && ent.getId() != pool.shooterId)) {
                    if (thermShooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                            && !turret.canAutoDamageEntity(e)) {
                        continue;
                    }
                    applyThermiteDamage(sl, state, pool.shooterId, e, 7.5F, 60, true);
                }
            }

            // 4. 每 20 ticks（1 秒）逐层向下垂直熔穿（上限 4 层）
            if (!nearShooter && pool.age % 20 == 5 && pool.meltedDepth < THERMITE_MAX_MELT_DEPTH) {
                meltOneLayerDown(sl, pool, center);
            }
        }
    }

    private static boolean isTouchingWater(ServerLevel sl, BlockPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (sl.getFluidState(center.offset(dx, dy, dz)).is(Fluids.WATER)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void triggerThermiteSteamBurst(ServerLevel sl, LevelState state, ThermiteBurnPool pool,
                                                  BlockPos center, boolean nearShooter) {
        sl.playSound(null, center, SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 1.15F, 1.55F);
        sl.playSound(null, center, SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 1.4F, 0.85F);
        sl.sendParticles(ParticleTypes.CLOUD, pool.pos.x, pool.pos.y + 0.5, pool.pos.z, 36, 1.8, 1.1, 1.8, 0.12);
        sl.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, pool.pos.x, pool.pos.y + 0.6, pool.pos.z, 12, 1.2, 0.8, 1.2, 0.05);
        sl.sendParticles(ParticleTypes.LAVA, pool.pos.x, pool.pos.y + 0.4, pool.pos.z, 18, 1.5, 0.8, 1.5, 0.12);

        if (!nearShooter) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos p = center.offset(dx, dy, dz);
                        if (sl.getFluidState(p).is(Fluids.WATER)) {
                            sl.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            }
        }

        Entity thermShooter = sl.getEntity(pool.shooterId);
        AABB blast = new AABB(pool.pos, pool.pos).inflate(3.6D);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, blast,
                ent -> ent.isAlive() && ent.getId() != pool.shooterId)) {
            if (thermShooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret
                    && !turret.canAutoDamageEntity(e)) {
                continue;
            }
            applyThermiteDamage(sl, state, pool.shooterId, e, 12.0F, 80, false);
            Vec3 knock = e.position().subtract(pool.pos);
            if (knock.lengthSqr() > 1.0E-4D) {
                knock = knock.normalize();
                e.push(knock.x * 0.45D, 0.25D, knock.z * 0.45D);
            }
        }
    }

    private static void meltOneLayerDown(ServerLevel sl, ThermiteBurnPool pool, BlockPos center) {
        BlockPos under = center.below();
        // 先清理/炭化极小范围内的真菌附着物
        TurretSporeCompat.purifyBlocksOnly(sl, pool.pos, 2.0D);

        boolean sank = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                // 十字形优先集中熔穿，四角 40% 概率顺带烤焦
                if (dx != 0 && dz != 0 && sl.random.nextFloat() > 0.45F) {
                    continue;
                }
                BlockPos targetPos = under.offset(dx, 0, dz);
                if (!sl.isLoaded(targetPos)) continue;
                BlockState bs = sl.getBlockState(targetPos);
                if (bs.isAir() || bs.is(Blocks.BEDROCK) || bs.is(Blocks.OBSIDIAN)
                        || bs.is(Blocks.CRYING_OBSIDIAN) || bs.is(Blocks.REINFORCED_DEEPSLATE)) {
                    continue;
                }
                float hardness = bs.getDestroySpeed(sl, targetPos);
                if (hardness < 0.0F || hardness > 5.0F) {
                    continue;
                }

                if (bs.is(Blocks.SAND) || bs.is(Blocks.RED_SAND) || bs.is(Blocks.SANDSTONE) || bs.is(Blocks.RED_SANDSTONE)) {
                    sl.setBlock(targetPos, Blocks.GLASS.defaultBlockState(), 3);
                } else if (bs.is(Blocks.ICE) || bs.is(Blocks.PACKED_ICE) || bs.is(Blocks.BLUE_ICE)
                        || bs.is(Blocks.SNOW) || bs.is(Blocks.SNOW_BLOCK)
                        || bs.is(BlockTags.LOGS) || bs.is(BlockTags.PLANKS) || bs.is(BlockTags.LEAVES)) {
                    sl.setBlock(targetPos, Blocks.FIRE.defaultBlockState(), 3);
                    if (dx == 0 && dz == 0) sank = true;
                } else if (bs.is(Blocks.MAGMA_BLOCK)) {
                    // 已烤红的岩浆块在下一秒彻底熔穿
                    sl.destroyBlock(targetPos, false);
                    if (dx == 0 && dz == 0) sank = true;
                } else if (dx == 0 && dz == 0) {
                    // 中心柱直接先烤红或直接熔穿
                    if (pool.age >= 45 || hardness <= 2.5F) {
                        sl.destroyBlock(targetPos, false);
                        sank = true;
                    } else {
                        sl.setBlock(targetPos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                    }
                } else {
                    sl.setBlock(targetPos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                }
            }
        }

        // 表面留少许明火
        BlockPos firePos = center.offset(sl.random.nextInt(3) - 1, 0, sl.random.nextInt(3) - 1);
        if (sl.getBlockState(firePos).isAir() && sl.getBlockState(firePos.below()).isSolid()) {
            sl.setBlock(firePos, Blocks.FIRE.defaultBlockState(), 3);
        }

        if (sank) {
            pool.pos = pool.pos.add(0.0D, -1.0D, 0.0D);
            pool.meltedDepth++;
            sl.playSound(null, under, SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.7F, 1.1F);
        }
    }

    private static void applyThermiteDamage(ServerLevel sl, LevelState state, int shooterId,
                                            LivingEntity target, float baseDmg, int emberTicks, boolean meltArmor) {
        float dmg = SporeHierarchy.isSporeMob(target) ? baseDmg * 1.4F : baseDmg;
        // 铝热剂 2500°C 高温：抗火药水仅减免 50%，不再完全免疫
        boolean hasFireRes = target.hasEffect(MobEffects.FIRE_RESISTANCE);
        if (hasFireRes) {
            dmg *= 0.5F;
        }

        target.invulnerableTime = Math.min(target.invulnerableTime, 2);
        boolean hurt = target.hurt(ModDamageTypes.highTempFire(sl), dmg);
        if (!hurt && hasFireRes) {
            // 若高抗火导致高温火焰类型被拦截，回退为穿甲魔法/炮塔直伤确保 50% 穿透生效
            target.hurt(sl.damageSources().magic(), dmg);
        }
        target.setSecondsOnFire(6);

        if (meltArmor) {
            for (EquipmentSlot slot : new EquipmentSlot[]{
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack armor = target.getItemBySlot(slot);
                if (!armor.isEmpty() && armor.isDamageableItem()) {
                    armor.hurtAndBreak(2, target, ent -> ent.broadcastBreakEvent(slot));
                }
            }
        }

        if (emberTicks > 0) {
            long now = sl.getGameTime();
            state.stuckEmbers.compute(target.getUUID(), (k, old) -> {
                long newExpire = Math.max(old != null ? old.expireTick : 0L, now + emberTicks);
                long nextTick = old != null ? old.nextDamageTick : now + 15L;
                return new ThermiteEmber(shooterId, newExpire, nextTick);
            });
        }
    }

    private static void tickStuckEmbers(ServerLevel sl, LevelState state) {
        if (state.stuckEmbers.isEmpty()) return;
        long now = sl.getGameTime();
        Iterator<Map.Entry<UUID, ThermiteEmber>> it = state.stuckEmbers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ThermiteEmber> entry = it.next();
            ThermiteEmber ember = entry.getValue();
            if (now >= ember.expireTick) {
                it.remove();
                continue;
            }
            Entity ent = sl.getEntity(entry.getKey());
            if (!(ent instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }
            if (now % 4 == 0) {
                sl.sendParticles(ParticleTypes.END_ROD,
                        target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                        1, 0.25, 0.25, 0.25, 0.02);
                sl.sendParticles(ParticleTypes.LAVA,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        1, 0.2, 0.2, 0.2, 0.01);
            }
            if (now >= ember.nextDamageTick) {
                ember.nextDamageTick = now + 15L;
                applyThermiteDamage(sl, state, ember.shooterId, target, 4.0F, 0, false);
            }
        }
    }

    // ==================== 标准 HE ====================

    private static void detonateStandardHe(ServerLevel sl, int shooterId, Vec3 impact) {
        Entity shooter = sl.getEntity(shooterId);
        boolean nearShooter = shooter != null && impact.distanceToSqr(shooter.position()) < 20.25D;
        Level.ExplosionInteraction interaction = nearShooter
                ? Level.ExplosionInteraction.NONE
                : Level.ExplosionInteraction.BLOCK;
        sl.explode(shooter,
                com.fib.fib.init.damage.ModDamageTypes.source(sl, com.fib.fib.init.damage.ModDamageTypes.TURRET, shooter),
                null, impact.x, impact.y, impact.z, 3.8F, false, interaction);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, impact.x, impact.y, impact.z, 1, 0, 0, 0, 0);
    }

    // ==================== 军用伞降照明弹重设计 ====================

    private static void activateFlare(ServerLevel sl, LevelState state, Vec3 pos) {
        long now = sl.getGameTime();
        BlockPos center = BlockPos.containing(pos);

        // 开伞爆裂演出：白光闪爆 + 白色开伞烟环 + 爆裂声
        sl.playSound(null, center, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 1.8F, 1.15F);
        sl.sendParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
        for (int i = 0; i < 16; i++) {
            double ang = (Math.PI * 2.0D * i) / 16.0D;
            sl.sendParticles(ParticleTypes.CLOUD,
                    pos.x + Math.cos(ang) * 1.4D, pos.y + 1.2D, pos.z + Math.sin(ang) * 1.4D,
                    1, 0.15, 0.08, 0.15, 0.02);
        }

        // 均匀照明半径（32 ~ 56 格，按 8 格密网格铺设，彻底消除 16 格棋盘格暗区）
        int groundY = sl.hasChunk(center.getX() >> 4, center.getZ() >> 4)
                ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ())
                : center.getY() - 24;
        double alt = Math.max(0.0D, pos.y - groundY);
        double ratio = Math.max(0.0D, Math.min(1.0D, (alt - 12.0D) / 30.0D));
        int radius = (int) Math.round(32.0D + ratio * 24.0D);

        double driftAngle = sl.random.nextDouble() * Math.PI * 2.0D;
        double driftSpeed = 0.010D + sl.random.nextDouble() * 0.010D;
        ActiveFlare flare = new ActiveFlare(
                pos,
                Math.cos(driftAngle) * driftSpeed,
                Math.sin(driftAngle) * driftSpeed,
                now,
                now + 2400L, // 120 秒持久伞降照明
                radius
        );

        int step = 8;
        BlockState light15 = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!sl.hasChunk(x >> 4, z >> 4)) continue;
                int surfaceY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos lp = new BlockPos(x, Math.min(sl.getMaxBuildHeight() - 2, surfaceY + 2), z);
                if (sl.getBlockState(lp).isAir()) {
                    sl.setBlock(lp, light15, 2);
                    flare.placedLights.add(lp);
                }
            }
        }
        state.flares.add(flare);
    }

    private static void tickFlares(ServerLevel sl, LevelState state) {
        long now = sl.getGameTime();
        BlockState light15 = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
        Iterator<ActiveFlare> it = state.flares.iterator();
        while (it.hasNext()) {
            ActiveFlare f = it.next();
            long remaining = f.expireTick - now;
            BlockPos curBlock = BlockPos.containing(f.pos);

            // 到期或落地熄灭
            boolean hitGround = sl.isLoaded(curBlock) && !sl.getBlockState(curBlock).isAir()
                    && !sl.getBlockState(curBlock).is(Blocks.LIGHT);
            if (remaining <= 0 || hitGround) {
                cleanupFlareLights(sl, f);
                it.remove();
                continue;
            }

            // 慢速带伞飘落
            f.pos = f.pos.add(f.driftX, -0.012D, f.driftZ);
            BlockPos newCore = BlockPos.containing(f.pos);
            if (!newCore.equals(f.coreLightPos)) {
                if (f.coreLightPos != null && sl.isLoaded(f.coreLightPos)
                        && sl.getBlockState(f.coreLightPos).is(Blocks.LIGHT)) {
                    sl.setBlock(f.coreLightPos, Blocks.AIR.defaultBlockState(), 2);
                }
                if (sl.isLoaded(newCore) && sl.getBlockState(newCore).isAir()) {
                    sl.setBlock(newCore, light15, 2);
                    f.coreLightPos = newCore;
                } else {
                    f.coreLightPos = null;
                }
            }

            // 最后 10 秒闪烁衰减
            boolean flickering = remaining < 200 && ((now / 3) % 2 == 0);
            if (!flickering && now % 2 == 0) {
                // 底部刺眼暖白镁光核心
                sl.sendParticles(ParticleTypes.END_ROD, f.pos.x, f.pos.y, f.pos.z, 5, 0.22, 0.22, 0.22, 0.02);
                sl.sendParticles(ParticleTypes.FLAME, f.pos.x, f.pos.y - 0.15, f.pos.z, 2, 0.12, 0.12, 0.12, 0.01);
                if (now % 4 == 0) {
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, f.pos.x, f.pos.y, f.pos.z, 3, 0.3, 0.3, 0.3, 0.04);
                    // 细长发光白烟尾迹
                    sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, f.pos.x, f.pos.y + 0.5, f.pos.z, 1, 0.12, 0.15, 0.12, 0.01);
                    // 顶部白色降落伞伞盖轮廓
                    for (int i = 0; i < 4; i++) {
                        double ang = (Math.PI * 0.5D * i) + (now * 0.05D);
                        sl.sendParticles(ParticleTypes.CLOUD,
                                f.pos.x + Math.cos(ang) * 0.95D, f.pos.y + 2.3D, f.pos.z + Math.sin(ang) * 0.95D,
                                1, 0.08, 0.04, 0.08, 0.0);
                    }
                }
            }

            // 战场侦察增益：每 2 秒照亮范围内敌对目标并驱散隐身
            if (now % 40 == 0) {
                AABB revealBox = new AABB(
                        f.pos.x - f.lightRadius, sl.getMinBuildHeight(), f.pos.z - f.lightRadius,
                        f.pos.x + f.lightRadius, f.pos.y + 12.0D, f.pos.z + f.lightRadius);
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, revealBox, LivingEntity::isAlive)) {
                    boolean hostile = (e instanceof Enemy)
                            || (e instanceof FungalCultistEntity)
                            || SporeHierarchy.isSporeMob(e);
                    if (!hostile) continue;
                    double dx = e.getX() - f.pos.x;
                    double dz = e.getZ() - f.pos.z;
                    if (dx * dx + dz * dz > (double) f.lightRadius * f.lightRadius) continue;

                    e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 70, 0, false, false, true));
                    if (e.hasEffect(MobEffects.INVISIBILITY)) {
                        e.removeEffect(MobEffects.INVISIBILITY);
                    }
                }
            }
        }
    }

    private static void cleanupFlareLights(ServerLevel sl, ActiveFlare flare) {
        if (flare.coreLightPos != null && sl.isLoaded(flare.coreLightPos)
                && sl.getBlockState(flare.coreLightPos).is(Blocks.LIGHT)) {
            sl.setBlock(flare.coreLightPos, Blocks.AIR.defaultBlockState(), 2);
        }
        flare.coreLightPos = null;
        for (BlockPos p : flare.placedLights) {
            if (sl.isLoaded(p) && sl.getBlockState(p).is(Blocks.LIGHT)) {
                sl.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        flare.placedLights.clear();
    }

    // ==================== 寒冰低温火箭弹 ====================

    private static void detonateCryo(ServerLevel sl, int shooterId, Vec3 impact) {
        float explosionRadius = 3.5F;
        Entity shooter = sl.getEntity(shooterId);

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
            e.hurt(ModDamageTypes.freeze(sl), 16.0F * falloff);
            e.setTicksFrozen(Math.max(e.getTicksFrozen(), 280));
            if (freezeEffect != null) {
                e.addEffect(new MobEffectInstance(freezeEffect, 528, 1));
            }
        }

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

        TurretSporeCompat.applyCduEffect(sl, impact, explosionRadius * 1.5D);
        com.fib.fib.compat.sporecold.SporeColdManager.registerCryoRocketZone(sl, impact, explosionRadius);
    }
}
