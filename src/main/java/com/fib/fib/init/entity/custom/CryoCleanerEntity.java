package com.fib.fib.init.entity.custom;

import com.fib.fib.compat.sporecold.CryoFreezeManager;
import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.damage.ModDamageTypes;
import com.fib.fib.miscellaneous.turret.TurretSporeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 清理者（反真菌阵营）：身着黄色生化防护服的村民系外勤单位。
 * <ul>
 *   <li>装备低温喷射器（中近距持续冷雾冰冻伤害）与冰冻手雷（中远距范围冰冻 + 小范围 CDU 净化）；</li>
 *   <li>非战斗时主动搜索并净化周边小块 Spore 真菌污染方块（微型 CDU）；</li>
 *   <li>主动攻击低级感染者、真菌邪教徒及普通敌对怪物；</li>
 *   <li>默认对玩家中立，单名个体累计受到同一玩家 >= 5.0 点伤害时反击并呼叫 16 格内同类群攻。</li>
 * </ul>
 */
public class CryoCleanerEntity extends PathfinderMob implements GeoEntity {

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    private static final EntityDataAccessor<Boolean> DATA_SPRAYING =
            SynchedEntityData.defineId(CryoCleanerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_THROW_TICKS =
            SynchedEntityData.defineId(CryoCleanerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_CLEANING =
            SynchedEntityData.defineId(CryoCleanerEntity.class, EntityDataSerializers.BOOLEAN);

    private static final float PLAYER_AGGRO_DAMAGE_THRESHOLD = 5.0F;
    private static final long DAMAGE_MEMORY_TICKS = 600L; // 30s
    private static final int PLAYER_AGGRO_DURATION_TICKS = 1200; // 60s
    private static final double ALLY_ALERT_RADIUS = 16.0D;

    private final Map<UUID, Float> playerDamageTracker = new HashMap<>();
    private final Map<UUID, Long> playerLastHitTick = new HashMap<>();

    @Nullable
    private UUID hostilePlayerUuid;
    private int hostilePlayerTicks;
    private int projectileDodgeCooldown;

    public CryoCleanerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 8;
        if (this.getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 36.0D)
                .add(Attributes.ARMOR, 8.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.25D)
                .add(Attributes.MOVEMENT_SPEED, 0.30D)
                .add(Attributes.ATTACK_DAMAGE, 4.0D)
                .add(Attributes.FOLLOW_RANGE, 28.0D);
    }


    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 4, event ->
                event.setAndContinue(RawAnimation.begin().thenLoop("idle"))));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_SPRAYING, false);
        this.entityData.define(DATA_THROW_TICKS, 0);
        this.entityData.define(DATA_CLEANING, false);
    }

    public boolean isSpraying() {
        return this.entityData.get(DATA_SPRAYING);
    }

    public void setSpraying(boolean spraying) {
        this.entityData.set(DATA_SPRAYING, spraying);
    }

    public int getThrowTicks() {
        return this.entityData.get(DATA_THROW_TICKS);
    }

    public void setThrowTicks(int ticks) {
        this.entityData.set(DATA_THROW_TICKS, Math.max(0, ticks));
    }

    public boolean isCleaning() {
        return this.entityData.get(DATA_CLEANING);
    }

    public void setCleaning(boolean cleaning) {
        this.entityData.set(DATA_CLEANING, cleaning);
    }

    public boolean isHostileToPlayer(@Nullable Player player) {
        if (player == null || player.isCreative() || player.isSpectator()) return false;
        return this.hostilePlayerTicks > 0 && player.getUUID().equals(this.hostilePlayerUuid);
    }

    public void alertAgainstPlayer(Player player, int durationTicks) {
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        this.hostilePlayerUuid = player.getUUID();
        this.hostilePlayerTicks = Math.max(this.hostilePlayerTicks, durationTicks);
        this.setTarget(player);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(2, new CryoCombatGoal(this));
        this.goalSelector.addGoal(3, new CryoCleanInfectionGoal(this));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        // 仅对非玩家攻击者直接反击；玩家走 5 点累计伤害阈值逻辑
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                LivingEntity attacker = CryoCleanerEntity.this.getLastHurtByMob();
                if (attacker instanceof Player || attacker instanceof CryoCleanerEntity) {
                    return false;
                }
                return super.canUse();
            }
        });
        // 主动攻击被激怒的玩家
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                e -> e instanceof Player p && isHostileToPlayer(p)));
        // 优先猎杀真菌邪教徒
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, FungalCultistEntity.class, true));
        // 主动攻击低级感染者与普通敌对怪物
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
                this::isValidAutoTarget));
    }

    private boolean isValidAutoTarget(@Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity == this) return false;
        if (entity instanceof CryoCleanerEntity || entity instanceof AbstractVillager
                || entity instanceof IronGolem || entity instanceof Player) {
            return false;
        }
        if (entity instanceof FungalCultistEntity) return true;
        if (SporeHierarchy.isSporeMob(entity)) {
            int tier = SporeHierarchy.getMobTier(entity);
            // 优先主动清理低级感染者与进化体（tier 1~2）
            return tier <= SporeHierarchy.TIER_EVOLVED;
        }
        return entity instanceof Enemy;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    @Override
    public boolean canBeAffected(@NotNull MobEffectInstance effectInstance) {
        if (effectInstance.getEffect() == ModEffects.FREEZING.get()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(effectInstance.getEffect());
        if (id != null && "spore".equals(id.getNamespace())) {
            String path = id.getPath();
            if ("mycelium".equals(path) || "frostbite".equals(path) || "marker".equals(path)) {
                return false;
            }
        }
        return super.canBeAffected(effectInstance);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_FREEZING) || SporeHierarchy.isColdDamage(source)) {
            return false;
        }
        Entity attacker = source.getEntity();
        if (attacker instanceof CryoCleanerEntity) {
            return false;
        }

        float healthBefore = this.getHealth();
        boolean hurt = super.hurt(source, amount);
        if (!hurt || level().isClientSide) {
            return hurt;
        }

        if (attacker instanceof Player player && !player.isCreative() && !player.isSpectator()) {
            float dealt = Math.max(0.0F, healthBefore - this.getHealth());
            if (dealt <= 0.0F) {
                dealt = amount;
            }
            UUID uuid = player.getUUID();
            long now = level().getGameTime();
            Long lastTick = playerLastHitTick.get(uuid);
            float prev = (lastTick != null && now - lastTick <= DAMAGE_MEMORY_TICKS)
                    ? playerDamageTracker.getOrDefault(uuid, 0.0F)
                    : 0.0F;
            float total = prev + dealt;
            playerDamageTracker.put(uuid, total);
            playerLastHitTick.put(uuid, now);

            if (total >= PLAYER_AGGRO_DAMAGE_THRESHOLD) {
                alertAgainstPlayer(player, PLAYER_AGGRO_DURATION_TICKS);
                // 呼叫周围 16 格内的同类清理者一同反击
                AABB box = this.getBoundingBox().inflate(ALLY_ALERT_RADIUS);
                List<CryoCleanerEntity> allies = level().getEntitiesOfClass(
                        CryoCleanerEntity.class, box, ally -> ally != this && ally.isAlive());
                for (CryoCleanerEntity ally : allies) {
                    ally.alertAgainstPlayer(player, PLAYER_AGGRO_DURATION_TICKS);
                }
            }
        }
        return true;
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!level().isClientSide) {
            if (projectileDodgeCooldown > 0) {
                projectileDodgeCooldown--;
            } else if (this.tickCount % 5 == 0 && (this.getTarget() != null || this.getLastHurtByMob() != null)) {
                tryDodgeIncomingProjectiles();
            }
            if (getThrowTicks() > 0) {
                setThrowTicks(getThrowTicks() - 1);
            }
            if (this.hostilePlayerTicks > 0) {
                this.hostilePlayerTicks--;
                if (this.hostilePlayerTicks == 0) {
                    if (this.getTarget() instanceof Player p && p.getUUID().equals(this.hostilePlayerUuid)) {
                        this.setTarget(null);
                    }
                    this.hostilePlayerUuid = null;
                }
            }
            if (this.tickCount % 100 == 0 && !playerLastHitTick.isEmpty()) {
                long now = level().getGameTime();
                Iterator<Map.Entry<UUID, Long>> it = playerLastHitTick.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, Long> e = it.next();
                    if (now - e.getValue() > DAMAGE_MEMORY_TICKS) {
                        playerDamageTracker.remove(e.getKey());
                        it.remove();
                    }
                }
            }
        } else if (isSpraying() || isCleaning()) {
            spawnClientSprayParticles();
        }
    }


    /**
     * 感知并侧向闪避朝自己飞来的弹射物。
     */
    private void tryDodgeIncomingProjectiles() {
        if (!(level() instanceof ServerLevel sl)) return;
        if (!this.onGround() && !this.isInWater()) return;
        if (this.hasEffect(ModEffects.FROZEN_SOLID.get())) return;

        Vec3 selfCenter = this.getBoundingBox().getCenter();
        AABB scanBox = this.getBoundingBox().inflate(9.0D, 4.0D, 9.0D);
        List<Projectile> projectiles = sl.getEntitiesOfClass(Projectile.class, scanBox,
                p -> p.isAlive() && !p.onGround() && p.getOwner() != this
                        && !(p.getOwner() instanceof CryoCleanerEntity));
        if (projectiles.isEmpty()) return;

        for (Projectile proj : projectiles) {
            Vec3 vel = proj.getDeltaMovement();
            double speedSqr = vel.lengthSqr();
            if (speedSqr < 0.04D) continue;

            Vec3 toSelf = selfCenter.subtract(proj.position());
            double dist = toSelf.length();
            if (dist < 0.4D || dist > 9.5D) continue;

            Vec3 velDir = vel.normalize();
            double alignment = velDir.dot(toSelf.normalize());
            if (alignment < 0.78D) continue;

            // 计算弹道距自身中心的垂直偏移，确认有命中威胁
            Vec3 projected = proj.position().add(velDir.scale(dist));
            if (projected.distanceToSqr(selfCenter) > 3.24D) continue;

            // 计算水平垂直于弹道的左右侧闪方向
            Vec3 horizVel = new Vec3(vel.x, 0.0D, vel.z);
            Vec3 rightDir = horizVel.lengthSqr() > 1.0E-4D
                    ? new Vec3(-horizVel.z, 0.0D, horizVel.x).normalize()
                    : new Vec3(1.0D, 0.0D, 0.0D);
            Vec3 leftDir = rightDir.scale(-1.0D);

            boolean rightClear = isDodgeSpotSafe(sl, rightDir);
            boolean leftClear = isDodgeSpotSafe(sl, leftDir);
            Vec3 dodgeDir;
            if (rightClear && leftClear) {
                dodgeDir = this.random.nextBoolean() ? rightDir : leftDir;
            } else if (rightClear) {
                dodgeDir = rightDir;
            } else if (leftClear) {
                dodgeDir = leftDir;
            } else {
                // 两侧受阻则顺势斜后撤
                dodgeDir = new Vec3(velDir.x, 0.0D, velDir.z).normalize();
            }

            this.setDeltaMovement(dodgeDir.x * 0.68D, 0.24D, dodgeDir.z * 0.68D);
            this.hurtMarked = true;
            this.projectileDodgeCooldown = 28;
            sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, this.getSoundSource(), 0.5F, 1.45F);
            sl.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.2D, this.getZ(),
                    6, 0.25D, 0.1D, 0.25D, 0.04D);
            break;
        }
    }

    private boolean isDodgeSpotSafe(ServerLevel level, Vec3 dir) {
        BlockPos dest = BlockPos.containing(this.getX() + dir.x * 1.8D, this.getY(), this.getZ() + dir.z * 1.8D);
        return level.getBlockState(dest).getCollisionShape(level, dest).isEmpty()
                && level.getBlockState(dest.above()).getCollisionShape(level, dest.above()).isEmpty();
    }

    private void spawnClientSprayParticles() {
        if (this.tickCount % 2 != 0) return;
        Vec3 look = this.getViewVector(1.0F);
        Vec3 muzzle = this.getEyePosition().add(look.scale(0.85D)).add(0.0D, -0.25D, 0.0D);
        for (int i = 0; i < 2; i++) {
            double spreadX = (this.random.nextDouble() - 0.5D) * 0.14D;
            double spreadY = (this.random.nextDouble() - 0.5D) * 0.14D;
            double spreadZ = (this.random.nextDouble() - 0.5D) * 0.14D;
            level().addParticle(
                    i == 0 ? ParticleTypes.CLOUD : ParticleTypes.SNOWFLAKE,
                    muzzle.x, muzzle.y, muzzle.z,
                    look.x * 0.42D + spreadX, look.y * 0.42D + spreadY, look.z * 0.42D + spreadZ
            );
        }
    }

    /**
     * 低温喷射器锥形冰冻攻击判定（服务端每 10 tick 调用，匹配受击无敌帧避免伤害被吞）。
     */
    void performCryoSprayAttack(ServerLevel level) {
        LivingEntity primaryTarget = this.getTarget();
        Vec3 origin = this.getEyePosition().add(0.0D, -0.25D, 0.0D);
        Vec3 dir = this.getLookAngle();
        if (dir.lengthSqr() < 1.0E-4D) {
            dir = Vec3.directionFromRotation(this.getXRot(), this.yHeadRot);
        }
        dir = dir.normalize();
        double range = 10.0D;
        double minDot = Math.cos(Math.toRadians(45.0D));

        AABB box = this.getBoundingBox().inflate(range, 3.5D, range);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (target == this || target instanceof CryoCleanerEntity
                    || target instanceof AbstractVillager || target instanceof IronGolem) {
                continue;
            }
            if (target instanceof Player p && !isHostileToPlayer(p)) {
                continue;
            }
            Vec3 toTarget = target.getBoundingBox().getCenter().subtract(origin);
            double dist = toTarget.length();
            if (dist > range || dist < 0.05D) continue;
            // 主目标只要在射程且有视线即保底命中；其余目标按 45° 扇面溅射
            boolean isPrimary = (target == primaryTarget);
            if (!isPrimary && toTarget.normalize().dot(dir) < minDot) continue;
            if (!this.hasLineOfSight(target)) continue;

            float dmg = SporeHierarchy.isSporeMob(target) ? 11.0F : 8.0F;
            boolean hit = target.hurt(ModDamageTypes.freeze(level, this), dmg);
            if (!hit && target.invulnerableTime <= 10) {
                // 若自定义低温伤害类型被目标免疫或未注册，则回退为生物常规近战伤害保底造成伤害
                target.hurt(this.damageSources().mobAttack(this), dmg);
            }
            target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 100, target.getTicksFrozen() + 70));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));
            target.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 120, 0));
            if (SporeHierarchy.isSporeMob(target)) {
                SporeColdManager.applyCryoRocketFrostbite(target);
            }
            CryoFreezeManager.onCryoSprayHit(target, 10);
        }

        level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.POWDER_SNOW_STEP, this.getSoundSource(), 0.9F, 1.4F);
    }

    void throwCryoGrenadeAt(LivingEntity target) {
        if (level().isClientSide) return;
        CryoGrenadeEntity grenade = new CryoGrenadeEntity(level(), this);
        double dx = target.getX() - this.getX();
        double dy = target.getY(0.35D) - grenade.getY();
        double dz = target.getZ() - this.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        grenade.shoot(dx, dy + horiz * 0.22D, dz, 1.25F, 2.5F);
        level().addFreshEntity(grenade);
        this.setThrowTicks(12);
        this.playSound(SoundEvents.SNOWBALL_THROW, 0.9F, 0.85F);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (this.hostilePlayerUuid != null && this.hostilePlayerTicks > 0) {
            tag.putUUID("HostilePlayer", this.hostilePlayerUuid);
            tag.putInt("HostilePlayerTicks", this.hostilePlayerTicks);
        }
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("HostilePlayer")) {
            this.hostilePlayerUuid = tag.getUUID("HostilePlayer");
            this.hostilePlayerTicks = tag.getInt("HostilePlayerTicks");
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.VILLAGER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) {
        return SoundEvents.VILLAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VILLAGER_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.78F; // 防毒面具闷声质感
    }

    public static boolean checkCleanerSpawnRules(EntityType<CryoCleanerEntity> type,
                                                 ServerLevelAccessor level,
                                                 MobSpawnType reason,
                                                 BlockPos pos,
                                                 RandomSource random) {
        if (level.getRawBrightness(pos, 0) <= 8 || !checkMobSpawnRules(type, level, reason, pos, random)) {
            return false;
        }
        // 自然生成时限制 32 格内同类数量，避免平原/明亮区域成片堆积
        if (reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION) {
            AABB densityBox = new AABB(pos).inflate(32.0D, 16.0D, 32.0D);
            int nearby = level.getEntitiesOfClass(CryoCleanerEntity.class, densityBox, Entity::isAlive).size();
            return nearby < 4;
        }
        return true;
    }

    // ==================== 战斗 AI：低温喷射器 + 冰冻手雷 ====================

    private static final class CryoCombatGoal extends Goal {
        private final CryoCleanerEntity mob;
        private int grenadeCooldown = 40;
        private int sprayTickCounter = 0;

        CryoCombatGoal(CryoCleanerEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = mob.getTarget();
            return target != null && target.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = mob.getTarget();
            return target != null && target.isAlive() && mob.distanceToSqr(target) < 32.0D * 32.0D;
        }

        @Override
        public void stop() {
            mob.setSpraying(false);
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity target = mob.getTarget();
            if (target == null) return;

            mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
            double distSqr = mob.distanceToSqr(target);
            boolean canSee = mob.getSensing().hasLineOfSight(target);
            if (grenadeCooldown > 0) grenadeCooldown--;

            // 1. 中远距离（7~18 格）抛射冰冻手雷
            if (canSee && grenadeCooldown <= 0 && distSqr >= 49.0D && distSqr <= 324.0D) {
                mob.throwCryoGrenadeAt(target);
                grenadeCooldown = 140; // 7s 冷却
            }

            // 2. 面对高阶真菌（tier >= 3）保持距离后撤
            boolean highTierSpore = SporeHierarchy.isSporeMob(target)
                    && SporeHierarchy.getMobTier(target) >= SporeHierarchy.TIER_HYPER_MID;
            if (highTierSpore && distSqr < 49.0D) {
                Vec3 retreat = DefaultRandomPos.getPosAway(mob, 10, 4, target.position());
                if (retreat != null) {
                    mob.getNavigation().moveTo(retreat.x, retreat.y, retreat.z, 1.15D);
                }
            } else if (!canSee || distSqr > 64.0D) {
                mob.getNavigation().moveTo(target, 1.05D);
            } else if (distSqr < 9.0D) {
                // 太近时微微后退保持喷射舒适距
                Vec3 back = DefaultRandomPos.getPosAway(mob, 5, 2, target.position());
                if (back != null) {
                    mob.getNavigation().moveTo(back.x, back.y, back.z, 0.95D);
                }
            } else {
                mob.getNavigation().stop();
            }

            // 3. 中近距离（<= 9.5 格）持续喷射低温雾流（每 10 tick 结算一次完整伤害）
            boolean shouldSpray = canSee && distSqr <= 90.25D;
            mob.setSpraying(shouldSpray);
            if (shouldSpray && mob.level() instanceof ServerLevel sl) {
                mob.yBodyRot = mob.yHeadRot;
                sprayTickCounter++;
                if (sprayTickCounter >= 10) {
                    sprayTickCounter = 0;
                    mob.performCryoSprayAttack(sl);
                }
            } else {
                sprayTickCounter = 6; // 接近目标后很快打出第一段喷射伤害
            }
        }
    }

    // ==================== 微型 CDU AI：主动清理小块真菌感染 ====================

    private static final class CryoCleanInfectionGoal extends Goal {
        private final CryoCleanerEntity mob;
        @Nullable
        private BlockPos targetPos;
        private int scanCooldown = 30;
        private int cleanTicks = 0;

        CryoCleanInfectionGoal(CryoCleanerEntity mob) {
            this.mob = mob;
            this.scanCooldown = 40 + mob.getRandom().nextInt(60);
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!TurretSporeCompat.isSporeLoaded()) return false;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            if (scanCooldown > 0) {
                scanCooldown--;
                return false;
            }
            scanCooldown = 100 + mob.getRandom().nextInt(40);
            if (!(mob.level() instanceof ServerLevel sl)) return false;

            targetPos = findNearestInfectionBlock(sl, mob.blockPosition());
            return targetPos != null;
        }

        @Override
        public boolean canContinueToUse() {
            if (targetPos == null || (mob.getTarget() != null && mob.getTarget().isAlive())) {
                return false;
            }
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            return cleanTicks < 55 && TurretSporeCompat.isPurifiableSporeBlock(sl, targetPos)
                    && mob.blockPosition().distSqr(targetPos) <= 16.0D * 16.0D;
        }

        @Override
        public void start() {
            cleanTicks = 0;
            if (targetPos != null) {
                mob.getNavigation().moveTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, 0.95D);
            }
        }

        @Override
        public void stop() {
            mob.setCleaning(false);
            targetPos = null;
            cleanTicks = 0;
            scanCooldown = 140 + mob.getRandom().nextInt(40);
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (targetPos == null || !(mob.level() instanceof ServerLevel sl)) return;
            Vec3 center = Vec3.atCenterOf(targetPos);
            mob.getLookControl().setLookAt(center.x, center.y, center.z, 30.0F, 30.0F);

            double distSqr = mob.position().distanceToSqr(center);
            if (distSqr > 12.25D) { // > 3.5 格先走近
                mob.setCleaning(false);
                if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(center.x, center.y, center.z, 0.95D);
                }
                return;
            }

            mob.getNavigation().stop();
            mob.setCleaning(true);
            cleanTicks++;

            if (cleanTicks % 10 == 0) {
                sl.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y + 0.5D, center.z,
                        8, 0.6D, 0.4D, 0.6D, 0.02D);
                sl.playSound(null, center.x, center.y, center.z,
                        SoundEvents.POWDER_SNOW_STEP, mob.getSoundSource(), 0.7F, 1.35F);
            }

            if (cleanTicks >= 50) {
                int cleaned = TurretSporeCompat.purifyBlocksOnly(sl, center, 3.0D);
                SporeColdManager.registerCryoRocketZone(sl, center, 3.0F);
                if (cleaned > 0) {
                    sl.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 0.5D, center.z,
                            14, 1.2D, 0.6D, 1.2D, 0.03D);
                    sl.playSound(null, center.x, center.y, center.z,
                            SoundEvents.GLASS_BREAK, mob.getSoundSource(), 0.6F, 1.2F);
                }
                cleanTicks = 55;
            }
        }

        @Nullable
        private BlockPos findNearestInfectionBlock(ServerLevel level, BlockPos origin) {
            BlockPos best = null;
            double bestDistSqr = Double.MAX_VALUE;
            int radius = 8;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            int ox = origin.getX();
            int oy = origin.getY();
            int oz = origin.getZ();
            // 抽样 + 近距步进扫描 + 列级区块加载检查 + MutableBlockPos 零分配
            for (int dx = -radius; dx <= radius; dx += 2) {
                int x = ox + dx;
                for (int dz = -radius; dz <= radius; dz += 2) {
                    int z = oz + dz;
                    if (!level.hasChunk(x >> 4, z >> 4)) continue;
                    for (int dy = -2; dy <= 3; dy++) {
                        cursor.set(x, oy + dy, z);
                        double d2 = origin.distSqr(cursor);
                        if (d2 >= bestDistSqr) continue;
                        if (TurretSporeCompat.isPurifiableSporeState(level.getBlockState(cursor))) {
                            best = cursor.immutable();
                            bestDistSqr = d2;
                        }
                    }
                }
            }
            return best;
        }
    }
}
